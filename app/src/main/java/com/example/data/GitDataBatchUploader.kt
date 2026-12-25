package com.example.data

import android.util.Base64
import com.example.model.FailedUploadFile
import com.example.model.PreparedUploadPlan
import com.example.model.UploadLocalFile
import com.example.model.UploadProgressState
import com.example.model.UploadStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

data class BatchUploadResult(
    val commitSha: String?,
    val uploadedBlobShas: Map<String, String>,
    val seededFilePath: String?,
    val failedFiles: List<FailedUploadFile>
) {
    val isFullSuccess: Boolean get() = commitSha != null && failedFiles.isEmpty()
}

/**
 * Enhanced Git Data API batch uploader:
 * - Rate-limit friendly concurrency (4 parallel blob uploads)
 * - Single backoff retry on transient HTTP 429/502/503/504 responses
 * - Preserves completed blob SHAs across retries so completed files are NEVER re-uploaded
 * - Reports completed, remaining, and failed counts plus per-file error reasons
 * - Cleans up temp files only after full commit success (kept alive when retry is possible)
 */
class GitDataBatchUploader(
    private val repository: GitHubRepository,
    private val fileProcessor: SafeZipAndFileProcessor
) {

    suspend fun uploadPlan(
        owner: String,
        repo: String,
        branch: String,
        commitMessage: String,
        plan: PreparedUploadPlan,
        previouslyUploadedBlobs: Map<String, String> = emptyMap(),
        previouslySeededFile: String? = null,
        errorMapper: (Throwable) -> String = { it.message ?: "Upload failed" },
        onProgress: (UploadProgressState) -> Unit
    ): BatchUploadResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val api = repository.api
        val total = plan.files.size
        val safeBranch = GitHubRepository.encodePathSegments(branch)

        val blobShaMap = ConcurrentHashMap<String, String>(previouslyUploadedBlobs)
        var seededPath = previouslySeededFile

        onProgress(
            UploadProgressState(
                stage = UploadStage.PREPARING_BRANCH,
                isLocked = true,
                uploadedFiles = blobShaMap.size + (if (seededPath != null) 1 else 0),
                totalFiles = total,
                completedCount = blobShaMap.size + (if (seededPath != null) 1 else 0),
                remainingCount = (total - blobShaMap.size - (if (seededPath != null) 1 else 0)).coerceAtLeast(0),
                progressFraction = 0.05f,
                ignoredCount = plan.ignoredCount,
                strippedRootFolder = plan.strippedRootFolder
            )
        )

        // Ensure branch and base commit exist (auto-seed empty repository)
        val existingHead = try {
            val ref = api.getBranchRef(owner, repo, safeBranch)
            val commit = api.getCommit(owner, repo, ref.refObject.sha)
            HeadInfo(commitSha = commit.sha, treeSha = commit.tree.sha, filesAlreadySeeded = seededPath)
        } catch (e: HttpException) {
            if (e.code() == 409 || e.code() == 404) {
                val firstFile = plan.files.first()
                val firstBytes = fileProcessor.readBytesForUpload(firstFile)
                val firstBase64 = Base64.encodeToString(firstBytes, Base64.NO_WRAP)
                api.putFileContent(
                    owner = owner,
                    repo = repo,
                    path = GitHubRepository.encodePathSegments(firstFile.normalizedPath),
                    request = PutContentRequest(
                        message = commitMessage.ifBlank { "Initial commit via Giti App" },
                        content = firstBase64,
                        branch = branch,
                        sha = null
                    )
                )
                val seededRef = api.getBranchRef(owner, repo, safeBranch)
                val seededCommit = api.getCommit(owner, repo, seededRef.refObject.sha)
                seededPath = firstFile.normalizedPath
                HeadInfo(
                    commitSha = seededCommit.sha,
                    treeSha = seededCommit.tree.sha,
                    filesAlreadySeeded = firstFile.normalizedPath
                )
            } else {
                throw e
            }
        }

        // Only upload files that were neither seeded nor previously uploaded into blobShaMap
        val filesToUpload: List<UploadLocalFile> = plan.files.filter { item ->
            item.normalizedPath != seededPath && !blobShaMap.containsKey(item.normalizedPath)
        }

        val initialCompleted = blobShaMap.size + (if (seededPath != null) 1 else 0)
        val completedCounter = AtomicInteger(initialCompleted)
        val failedList = CopyOnWriteArrayList<FailedUploadFile>()
        val failedCounter = AtomicInteger(0)
        val semaphore = Semaphore(BATCH_CONCURRENCY)

        if (filesToUpload.isNotEmpty()) {
            coroutineScope {
                filesToUpload.map { item ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            try {
                                val sha = uploadBlobWithRetry(owner, repo, item)
                                blobShaMap[item.normalizedPath] = sha
                                val done = completedCounter.incrementAndGet()
                                val failed = failedCounter.get()
                                val remaining = (total - done - failed).coerceAtLeast(0)
                                val fraction = 0.08f + (done.toFloat() / total.coerceAtLeast(1)) * 0.72f
                                onProgress(
                                    UploadProgressState(
                                        stage = UploadStage.UPLOADING_BLOBS,
                                        isLocked = true,
                                        uploadedFiles = done,
                                        totalFiles = total,
                                        completedCount = done,
                                        failedCount = failed,
                                        remainingCount = remaining,
                                        failedFiles = failedList.toList(),
                                        currentFileName = item.normalizedPath,
                                        progressFraction = fraction.coerceIn(0f, 0.80f),
                                        ignoredCount = plan.ignoredCount,
                                        strippedRootFolder = plan.strippedRootFolder
                                    )
                                )
                            } catch (e: Exception) {
                                val reason = errorMapper(e)
                                failedList.add(FailedUploadFile(path = item.normalizedPath, errorMessage = reason))
                                val done = completedCounter.get()
                                val failed = failedCounter.incrementAndGet()
                                val remaining = (total - done - failed).coerceAtLeast(0)
                                onProgress(
                                    UploadProgressState(
                                        stage = UploadStage.UPLOADING_BLOBS,
                                        isLocked = true,
                                        uploadedFiles = done,
                                        totalFiles = total,
                                        completedCount = done,
                                        failedCount = failed,
                                        remainingCount = remaining,
                                        failedFiles = failedList.toList(),
                                        currentFileName = item.normalizedPath,
                                        progressFraction = (0.08f + ((done + failed).toFloat() / total.coerceAtLeast(1)) * 0.72f).coerceIn(0f, 0.80f),
                                        ignoredCount = plan.ignoredCount,
                                        strippedRootFolder = plan.strippedRootFolder
                                    )
                                )
                            }
                        }
                    }
                }.awaitAll()
            }
        }

        // If any files failed, keep temp files & completed blob SHAs so the user can retry failed only
        if (failedList.isNotEmpty()) {
            val done = completedCounter.get()
            val failed = failedList.size
            val elapsed = System.currentTimeMillis() - startTime
            onProgress(
                UploadProgressState(
                    stage = UploadStage.ERROR,
                    isLocked = false,
                    uploadedFiles = done,
                    totalFiles = total,
                    completedCount = done,
                    failedCount = failed,
                    remainingCount = 0,
                    failedFiles = failedList.toList(),
                    canRetryFailed = true,
                    progressFraction = (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 0.85f),
                    ignoredCount = plan.ignoredCount,
                    strippedRootFolder = plan.strippedRootFolder,
                    errorMessage = failedList.firstOrNull()?.errorMessage,
                    elapsedMs = elapsed
                )
            )
            return@withContext BatchUploadResult(
                commitSha = null,
                uploadedBlobShas = blobShaMap.toMap(),
                seededFilePath = seededPath,
                failedFiles = failedList.toList()
            )
        }

        // Build complete tree entries from all uploaded blobs
        val treeEntries = plan.files
            .filter { it.normalizedPath != seededPath }
            .mapNotNull { item ->
                val sha = blobShaMap[item.normalizedPath] ?: return@mapNotNull null
                CreateTreeEntryRequest(
                    path = item.normalizedPath,
                    mode = "100644",
                    type = "blob",
                    sha = sha
                )
            }

        if (treeEntries.isEmpty()) {
            fileProcessor.cleanupTempDir(plan.tempDirToClean)
            val elapsed = System.currentTimeMillis() - startTime
            onProgress(
                UploadProgressState(
                    stage = UploadStage.SUCCESS,
                    isLocked = false,
                    uploadedFiles = total,
                    totalFiles = total,
                    completedCount = total,
                    failedCount = 0,
                    remainingCount = 0,
                    progressFraction = 1f,
                    ignoredCount = plan.ignoredCount,
                    strippedRootFolder = plan.strippedRootFolder,
                    commitSha = existingHead.commitSha,
                    elapsedMs = elapsed
                )
            )
            return@withContext BatchUploadResult(
                commitSha = existingHead.commitSha,
                uploadedBlobShas = blobShaMap.toMap(),
                seededFilePath = seededPath,
                failedFiles = emptyList()
            )
        }

        onProgress(
            UploadProgressState(
                stage = UploadStage.CREATING_TREE,
                isLocked = true,
                uploadedFiles = total,
                totalFiles = total,
                completedCount = total,
                failedCount = 0,
                remainingCount = 0,
                progressFraction = 0.85f,
                ignoredCount = plan.ignoredCount,
                strippedRootFolder = plan.strippedRootFolder
            )
        )

        var currentBaseTreeSha = existingHead.treeSha
        for (chunk in treeEntries.chunked(400)) {
            val createdTree = api.createTree(
                owner = owner,
                repo = repo,
                request = CreateTreeRequest(baseTree = currentBaseTreeSha, tree = chunk)
            )
            currentBaseTreeSha = createdTree.sha
        }

        onProgress(
            UploadProgressState(
                stage = UploadStage.CREATING_COMMIT,
                isLocked = true,
                uploadedFiles = total,
                totalFiles = total,
                completedCount = total,
                failedCount = 0,
                remainingCount = 0,
                progressFraction = 0.92f,
                ignoredCount = plan.ignoredCount,
                strippedRootFolder = plan.strippedRootFolder
            )
        )

        val newCommit = api.createCommit(
            owner = owner,
            repo = repo,
            request = CreateCommitRequest(
                message = commitMessage.ifBlank { "Upload project files via Giti App" },
                tree = currentBaseTreeSha,
                parents = listOf(existingHead.commitSha)
            )
        )

        onProgress(
            UploadProgressState(
                stage = UploadStage.UPDATING_REF,
                isLocked = true,
                uploadedFiles = total,
                totalFiles = total,
                completedCount = total,
                failedCount = 0,
                remainingCount = 0,
                progressFraction = 0.97f,
                ignoredCount = plan.ignoredCount,
                strippedRootFolder = plan.strippedRootFolder
            )
        )

        api.updateBranchRef(
            owner = owner,
            repo = repo,
            branch = safeBranch,
            request = UpdateRefRequest(sha = newCommit.sha, force = false)
        )

        onProgress(
            UploadProgressState(
                stage = UploadStage.CLEANING_UP,
                isLocked = true,
                uploadedFiles = total,
                totalFiles = total,
                completedCount = total,
                failedCount = 0,
                remainingCount = 0,
                progressFraction = 0.99f,
                ignoredCount = plan.ignoredCount,
                strippedRootFolder = plan.strippedRootFolder
            )
        )

        fileProcessor.cleanupTempDir(plan.tempDirToClean)

        val elapsed = System.currentTimeMillis() - startTime
        onProgress(
            UploadProgressState(
                stage = UploadStage.SUCCESS,
                isLocked = false,
                uploadedFiles = total,
                totalFiles = total,
                completedCount = total,
                failedCount = 0,
                remainingCount = 0,
                progressFraction = 1f,
                ignoredCount = plan.ignoredCount,
                strippedRootFolder = plan.strippedRootFolder,
                commitSha = newCommit.sha,
                elapsedMs = elapsed
            )
        )

        BatchUploadResult(
            commitSha = newCommit.sha,
            uploadedBlobShas = blobShaMap.toMap(),
            seededFilePath = seededPath,
            failedFiles = emptyList()
        )
    }

    private suspend fun uploadBlobWithRetry(
        owner: String,
        repo: String,
        item: UploadLocalFile
    ): String {
        val bytes = fileProcessor.readBytesForUpload(item)
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val request = CreateBlobRequest(content = b64, encoding = "base64")
        return try {
            repository.api.createBlob(owner = owner, repo = repo, request = request).sha
        } catch (e: HttpException) {
            if (e.code() in listOf(429, 502, 503, 504)) {
                val retryAfterSec = e.response()?.headers()?.get("Retry-After")?.toLongOrNull()
                val waitMs = ((retryAfterSec ?: 2L).coerceIn(1L, 10L)) * 1000L
                delay(waitMs)
                repository.api.createBlob(owner = owner, repo = repo, request = request).sha
            } else {
                throw e
            }
        }
    }

    private data class HeadInfo(
        val commitSha: String,
        val treeSha: String,
        val filesAlreadySeeded: String?
    )

    companion object {
        private const val BATCH_CONCURRENCY = 4
    }
}
