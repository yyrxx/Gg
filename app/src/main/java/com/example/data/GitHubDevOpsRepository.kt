package com.example.data

import com.example.config.AppConfig
import com.example.model.ArtifactInfo
import com.example.model.CnameCheckResult
import com.example.model.GitHubPagesInfo
import com.example.model.PagesBuildInfo
import com.example.model.PagesSource
import com.example.model.RepoSecretItem
import com.example.model.RepoVariableItem
import com.example.model.WorkflowJobInfo
import com.example.model.WorkflowRunInfo
import com.example.model.WorkflowStepInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class GitHubDevOpsRepository(
    private val coreRepo: GitHubRepository
) {
    private val api: GitHubApiService get() = coreRepo.api

    // Dedicated client that does NOT follow redirects automatically so we can strip
    // GitHub's Authorization header before hitting Azure Blob Storage signed URLs.
    private val noRedirectClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    // ───────── GitHub Pages ─────────

    suspend fun fetchPagesInfo(owner: String, repo: String, branch: String): GitHubPagesInfo =
        withContext(Dispatchers.IO) {
            val pagesRes = api.getPages(owner, repo)
            val hasNoJekyll = checkFileExists(owner, repo, branch, ".nojekyll")
            val cnameCheck = checkCnameFile(owner, repo, branch)

            if (pagesRes.code() == 404) {
                return@withContext GitHubPagesInfo(
                    isEnabled = false,
                    hasNoJekyll = hasNoJekyll,
                    hasCnameFile = cnameCheck.exists,
                    cnameFileContent = cnameCheck.existingValue,
                    cnameFileSha = cnameCheck.sha
                )
            }
            if (!pagesRes.isSuccessful) {
                throw HttpException(pagesRes)
            }
            val dto = pagesRes.body() ?: return@withContext GitHubPagesInfo(isEnabled = false)

            val latestBuild = runCatching {
                val buildRes = api.getLatestPagesBuild(owner, repo)
                if (buildRes.isSuccessful) {
                    buildRes.body()?.let {
                        PagesBuildInfo(
                            status = it.status,
                            errorMessage = it.error?.message,
                            updatedAt = it.updatedAt
                        )
                    }
                } else {
                    null
                }
            }.getOrNull()

            GitHubPagesInfo(
                isEnabled = true,
                url = dto.url,
                status = dto.status,
                cname = dto.cname,
                custom404 = dto.custom404 ?: false,
                htmlUrl = dto.htmlUrl ?: dto.url,
                buildType = dto.buildType ?: "legacy",
                source = dto.source?.let { PagesSource(branch = it.branch, path = it.path) },
                httpsEnforced = dto.httpsEnforced ?: false,
                httpsCertificateState = dto.httpsCertificate?.state,
                httpsCertificateDescription = dto.httpsCertificate?.description,
                protectedDomainState = dto.protectedDomainState,
                pendingDomainUnverifiedAt = dto.pendingDomainUnverifiedAt,
                latestBuild = latestBuild,
                hasNoJekyll = hasNoJekyll,
                hasCnameFile = cnameCheck.exists,
                cnameFileContent = cnameCheck.existingValue,
                cnameFileSha = cnameCheck.sha
            )
        }

    suspend fun enablePages(
        owner: String,
        repo: String,
        buildType: String,
        branch: String,
        path: String
    ): Unit = withContext(Dispatchers.IO) {
        val req = if (buildType == "workflow") {
            CreatePagesRequestDto(buildType = "workflow", source = null)
        } else {
            CreatePagesRequestDto(
                buildType = "legacy",
                source = PagesSourceDto(branch = branch, path = path)
            )
        }
        val res = api.createPages(owner, repo, req)
        if (!res.isSuccessful) throw HttpException(res)
    }

    suspend fun updatePagesSource(
        owner: String,
        repo: String,
        buildType: String,
        branch: String,
        path: String
    ): Unit = withContext(Dispatchers.IO) {
        val req = if (buildType == "workflow") {
            UpdatePagesRequestDto(buildType = "workflow", source = null)
        } else {
            UpdatePagesRequestDto(
                buildType = "legacy",
                source = PagesSourceDto(branch = branch, path = path)
            )
        }
        val res = api.updatePages(owner, repo, req)
        if (!res.isSuccessful) throw HttpException(res)
    }

    suspend fun updatePagesCustomDomain(
        owner: String,
        repo: String,
        domain: String?
    ): Unit = withContext(Dispatchers.IO) {
        val cleaned = domain?.trim()?.ifBlank { null }
        val res = if (cleaned == null) {
            // Moshi omits null fields by default; GitHub API requires explicit {"cname":null} to clear a custom domain.
            val json = """{"cname":null}"""
            api.updatePagesRaw(
                owner,
                repo,
                json.toRequestBody("application/json; charset=utf-8".toMediaType())
            )
        } else {
            api.updatePages(
                owner,
                repo,
                UpdatePagesRequestDto(cname = cleaned)
            )
        }
        if (!res.isSuccessful) throw HttpException(res)
    }

    suspend fun setHttpsEnforced(
        owner: String,
        repo: String,
        enforced: Boolean
    ): Unit = withContext(Dispatchers.IO) {
        val res = api.updatePages(owner, repo, UpdatePagesRequestDto(httpsEnforced = enforced))
        if (!res.isSuccessful) throw HttpException(res)
    }

    suspend fun disablePages(owner: String, repo: String): Unit = withContext(Dispatchers.IO) {
        val res = api.deletePages(owner, repo)
        if (!res.isSuccessful && res.code() != 404) throw HttpException(res)
    }

    suspend fun addNoJekyllFile(owner: String, repo: String, branch: String): Unit =
        withContext(Dispatchers.IO) {
            coreRepo.saveTextFile(
                owner = owner,
                repo = repo,
                branch = branch,
                path = ".nojekyll",
                content = "",
                commitMessage = "Add .nojekyll for GitHub Pages",
                existingSha = null
            )
        }

    suspend fun checkCnameFile(owner: String, repo: String, branch: String): CnameCheckResult =
        withContext(Dispatchers.IO) {
            try {
                val (content, dto) = coreRepo.fetchTextFile(owner, repo, branch, "CNAME")
                CnameCheckResult(
                    exists = true,
                    existingValue = content.trim(),
                    sha = dto.sha
                )
            } catch (e: HttpException) {
                if (e.code() == 404) CnameCheckResult(false, null, null) else throw e
            } catch (_: BinaryOrLargeFileException) {
                CnameCheckResult(exists = true, existingValue = null, sha = null)
            }
        }

    suspend fun writeCnameFile(
        owner: String,
        repo: String,
        branch: String,
        domain: String,
        existingSha: String?
    ): Unit = withContext(Dispatchers.IO) {
        coreRepo.saveTextFile(
            owner = owner,
            repo = repo,
            branch = branch,
            path = "CNAME",
            content = domain.trim() + "\n",
            commitMessage = "Update CNAME to ${domain.trim()}",
            existingSha = existingSha
        )
    }

    suspend fun deleteCnameFile(
        owner: String,
        repo: String,
        branch: String
    ): Unit = withContext(Dispatchers.IO) {
        val check = checkCnameFile(owner, repo, branch)
        val sha = check.sha
        if (!check.exists || sha.isNullOrBlank()) return@withContext
        try {
            coreRepo.deleteFile(
                owner = owner,
                repo = repo,
                branch = branch,
                path = "CNAME",
                sha = sha,
                commitMessage = "Remove CNAME for GitHub Pages"
            )
        } catch (e: HttpException) {
            if (e.code() != 404) throw e
        }
    }

    private suspend fun checkFileExists(owner: String, repo: String, branch: String, path: String): Boolean {
        return try {
            api.getFileContent(owner, repo, GitHubRepository.encodePathSegments(path), branch)
            true
        } catch (_: Exception) {
            false
        }
    }

    // ───────── GitHub Actions & Artifacts ─────────

    suspend fun dispatchWorkflow(
        owner: String,
        repo: String,
        workflowFileName: String,
        ref: String
    ): Unit = withContext(Dispatchers.IO) {
        val res = api.dispatchWorkflow(
            owner = owner,
            repo = repo,
            workflowId = workflowFileName,
            request = DispatchWorkflowRequestDto(ref = ref)
        )
        if (!res.isSuccessful) throw HttpException(res)
    }

    suspend fun fetchWorkflowRuns(owner: String, repo: String, perPage: Int = 20): List<WorkflowRunInfo> =
        withContext(Dispatchers.IO) {
            api.getWorkflowRuns(owner, repo, perPage).workflowRuns.map { it.toDomain() }
        }

    suspend fun fetchWorkflowRun(owner: String, repo: String, runId: Long): WorkflowRunInfo =
        withContext(Dispatchers.IO) {
            api.getWorkflowRun(owner, repo, runId).toDomain()
        }

    suspend fun cancelWorkflowRun(owner: String, repo: String, runId: Long): Unit =
        withContext(Dispatchers.IO) {
            val res = api.cancelWorkflowRun(owner, repo, runId)
            if (!res.isSuccessful) throw HttpException(res)
        }

    suspend fun fetchRunJobs(owner: String, repo: String, runId: Long): List<WorkflowJobInfo> =
        withContext(Dispatchers.IO) {
            api.getWorkflowRunJobs(owner, repo, runId).jobs.map { job ->
                WorkflowJobInfo(
                    id = job.id,
                    name = job.name.orEmpty(),
                    status = job.status.orEmpty(),
                    conclusion = job.conclusion,
                    htmlUrl = job.htmlUrl,
                    startedAt = job.startedAt,
                    completedAt = job.completedAt,
                    steps = job.steps.orEmpty().map { step ->
                        WorkflowStepInfo(
                            name = step.name.orEmpty(),
                            status = step.status.orEmpty(),
                            conclusion = step.conclusion,
                            number = step.number,
                            startedAt = step.startedAt,
                            completedAt = step.completedAt
                        )
                    }
                )
            }
        }

    suspend fun fetchRunArtifacts(owner: String, repo: String, runId: Long): List<ArtifactInfo> =
        withContext(Dispatchers.IO) {
            api.getWorkflowRunArtifacts(owner, repo, runId).artifacts.map { it.toDomain() }
        }

    suspend fun fetchRepoArtifacts(owner: String, repo: String): List<ArtifactInfo> =
        withContext(Dispatchers.IO) {
            api.getRepoArtifacts(owner, repo).artifacts.map { it.toDomain() }
        }

    /**
     * Streams a GitHub Actions artifact ZIP safely:
     * 1. Requests the GitHub API endpoint with `Authorization: Bearer <token>` and `followRedirects(false)`.
     * 2. Follows the HTTP 302 `Location` signed URL WITHOUT sending the GitHub Authorization header.
     * 3. Never logs or stores the signed URL.
     */
    suspend fun downloadArtifactZip(
        owner: String,
        repo: String,
        artifactId: Long,
        targetFile: File,
        expectedBytes: Long,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val token = coreRepo.tokenStore.getToken()
            ?: throw IOException("Missing GitHub authentication token")

        val apiUrl = "${AppConfig.GITHUB_API_BASE_URL}repos/$owner/$repo/actions/artifacts/$artifactId/zip"
        val initialReq = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "GitiApp-Android/1.0")
            .header("Authorization", "Bearer $token")
            .build()

        noRedirectClient.newCall(initialReq).execute().use { initialRes ->
            if (initialRes.code in listOf(301, 302, 303, 307, 308)) {
                val signedLocation = initialRes.header("Location")
                    ?: throw IOException("Artifact redirect missing Location header")
                if (!signedLocation.startsWith("https://")) {
                    throw SecurityException("Refused non-HTTPS artifact redirect")
                }
                val downloadReq = Request.Builder()
                    .url(signedLocation)
                    .header("User-Agent", "GitiApp-Android/1.0")
                    .build()
                noRedirectClient.newCall(downloadReq).execute().use { fileRes ->
                    if (!fileRes.isSuccessful) {
                        throw IOException("Artifact download failed (HTTP ${fileRes.code})")
                    }
                    streamResponseToFile(fileRes, targetFile, expectedBytes, onProgress)
                }
            } else if (initialRes.isSuccessful) {
                streamResponseToFile(initialRes, targetFile, expectedBytes, onProgress)
            } else {
                throw IOException("Artifact API error (HTTP ${initialRes.code})")
            }
        }
        targetFile
    }

    private fun streamResponseToFile(
        response: okhttp3.Response,
        targetFile: File,
        expectedBytes: Long,
        onProgress: (Long, Long) -> Unit
    ) {
        val body = response.body ?: throw IOException("Empty artifact response body")
        val total = body.contentLength().takeIf { it > 0 } ?: expectedBytes
        val tempFile = File(targetFile.parentFile, targetFile.name + ".part")
        if (tempFile.exists()) tempFile.delete()
        try {
            var bytesReadTotal = 0L
            val buffer = ByteArray(16 * 1024)
            body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        bytesReadTotal += read
                        onProgress(bytesReadTotal, total)
                    }
                }
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    // ───────── Actions Secrets ─────────

    suspend fun listSecrets(owner: String, repo: String): List<RepoSecretItem> =
        withContext(Dispatchers.IO) {
            api.listRepoSecrets(owner, repo).secrets.map {
                RepoSecretItem(name = it.name, updatedAt = it.updatedAt)
            }
        }

    suspend fun upsertSecret(
        owner: String,
        repo: String,
        name: String,
        plaintextValue: String
    ): Unit = withContext(Dispatchers.IO) {
        val pubKey = api.getRepoPublicKey(owner, repo)
        val encrypted = GitHubSecretCrypto.encryptSecretForGitHub(plaintextValue, pubKey.key)
        val res = api.upsertRepoSecret(
            owner = owner,
            repo = repo,
            secretName = name.trim(),
            request = UpsertSecretRequestDto(encryptedValue = encrypted, keyId = pubKey.keyId)
        )
        if (!res.isSuccessful) throw HttpException(res)
    }

    suspend fun deleteSecret(owner: String, repo: String, name: String): Unit =
        withContext(Dispatchers.IO) {
            val res = api.deleteRepoSecret(owner, repo, name)
            if (!res.isSuccessful) throw HttpException(res)
        }

    // ───────── Actions Variables ─────────

    suspend fun listVariables(owner: String, repo: String): List<RepoVariableItem> =
        withContext(Dispatchers.IO) {
            api.listRepoVariables(owner, repo).variables.map {
                RepoVariableItem(name = it.name, value = it.value, updatedAt = it.updatedAt)
            }
        }

    suspend fun createVariable(
        owner: String,
        repo: String,
        name: String,
        value: String
    ): Unit = withContext(Dispatchers.IO) {
        val res = api.createRepoVariable(
            owner = owner,
            repo = repo,
            request = CreateVariableRequestDto(name = name.trim(), value = value)
        )
        if (!res.isSuccessful) throw HttpException(res)
    }

    suspend fun updateVariable(
        owner: String,
        repo: String,
        name: String,
        value: String
    ): Unit = withContext(Dispatchers.IO) {
        val res = api.updateRepoVariable(
            owner = owner,
            repo = repo,
            name = name.trim(),
            request = UpdateVariableRequestDto(name = name.trim(), value = value)
        )
        if (!res.isSuccessful) throw HttpException(res)
    }

    suspend fun deleteVariable(owner: String, repo: String, name: String): Unit =
        withContext(Dispatchers.IO) {
            val res = api.deleteRepoVariable(owner, repo, name)
            if (!res.isSuccessful) throw HttpException(res)
        }

    private fun WorkflowRunDto.toDomain() = WorkflowRunInfo(
        id = id,
        name = name ?: "Workflow",
        runNumber = runNumber,
        status = status.orEmpty(),
        conclusion = conclusion,
        event = event,
        headBranch = headBranch,
        headSha = headSha,
        htmlUrl = htmlUrl,
        createdAt = createdAt,
        runStartedAt = runStartedAt,
        updatedAt = updatedAt
    )

    private fun ArtifactDto.toDomain() = ArtifactInfo(
        id = id,
        name = name ?: "artifact-$id",
        sizeInBytes = sizeInBytes,
        expired = expired,
        createdAt = createdAt,
        expiresAt = expiresAt,
        workflowRunId = workflowRun?.id
    )
}
