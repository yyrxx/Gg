package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.config.AppConfig
import com.example.model.PreparedUploadPlan
import com.example.model.UploadLocalFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * معالج آمن لملفات ZIP والمجلدات والملفات الفردية عبر SAF.
 * - حماية إلزامية من Zip Slip و Zip Bomb.
 * - إزالة المجلد الجذري الوحيد تلقائياً وإجبارياً عند تجهيز ملفات ZIP.
 * - تجاهل الملفات المهملة (__MACOSX, .DS_Store, Thumbs.db, .git).
 */
class SafeZipAndFileProcessor(
    private val context: Context
) {

    suspend fun prepareZipArchive(
        zipUri: Uri,
        targetPrefix: String = ""
    ): PreparedUploadPlan = withContext(Dispatchers.IO) {
        val cleanPrefix = targetPrefix.trim().trim('/')
        val displayName = queryDisplayName(zipUri) ?: "archive.zip"
        val tempRoot = File(context.cacheDir, "giti_zip_${UUID.randomUUID()}")
        if (!tempRoot.mkdirs()) {
            throw IllegalStateException("Cannot create temporary extraction directory")
        }
        val canonicalRoot = tempRoot.canonicalPath + File.separator

        var entryCount = 0
        var totalUncompressedBytes = 0L
        var ignoredCount = 0
        val extractedEntries = mutableListOf<Pair<String, File>>()

        try {
            val inputStream = context.contentResolver.openInputStream(zipUri)
                ?: throw IllegalStateException("Cannot read selected ZIP archive")

            ZipInputStream(inputStream.buffered()).use { zis ->
                val buffer = ByteArray(8192)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val rawEntryName = entry.name ?: continue

                    entryCount++
                    if (entryCount > AppConfig.MAX_ZIP_ENTRIES) {
                        throw ZipSecurityException(ZipErrorReason.ZIP_BOMB)
                    }

                    // فحص أمني صارم ضد Zip Slip قبل أي معالجة
                    validateZipEntryPath(rawEntryName)

                    val normalizedRaw = rawEntryName
                        .replace('\\', '/')
                        .trimStart('/')
                    if (normalizedRaw.isBlank()) {
                        zis.closeEntry()
                        continue
                    }

                    if (shouldIgnorePath(normalizedRaw)) {
                        ignoredCount++
                        zis.closeEntry()
                        continue
                    }

                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }

                    val targetFile = File(tempRoot, normalizedRaw)
                    val canonicalTarget = targetFile.canonicalPath
                    if (!canonicalTarget.startsWith(canonicalRoot)) {
                        throw ZipSecurityException(ZipErrorReason.ZIP_SLIP)
                    }

                    targetFile.parentFile?.let { parent ->
                        if (!parent.exists()) parent.mkdirs()
                    }

                    var entryBytes = 0L
                    BufferedOutputStream(FileOutputStream(targetFile)).use { bos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read == -1) break
                            entryBytes += read
                            totalUncompressedBytes += read
                            if (totalUncompressedBytes > AppConfig.MAX_ZIP_UNCOMPRESSED_BYTES) {
                                throw ZipSecurityException(ZipErrorReason.ZIP_BOMB)
                            }
                            bos.write(buffer, 0, read)
                        }
                    }
                    zis.closeEntry()

                    if (entryBytes > AppConfig.MAX_SINGLE_FILE_BYTES) {
                        targetFile.delete()
                        ignoredCount++
                        continue
                    }

                    extractedEntries.add(normalizedRaw to targetFile)
                }
            }

            if (extractedEntries.isEmpty()) {
                cleanupTempDir(tempRoot.absolutePath)
                throw ZipSecurityException(ZipErrorReason.EMPTY)
            }

            // إزالة المجلد الجذري الوحيد تلقائياً وإجبارياً
            val strippedRoot = detectSingleRootFolder(extractedEntries.map { it.first })
            val finalFiles = extractedEntries.mapNotNull { (relPath, file) ->
                val withoutRoot = if (strippedRoot != null) {
                    relPath.removePrefix("$strippedRoot/")
                } else {
                    relPath
                }
                if (withoutRoot.isBlank()) return@mapNotNull null
                val finalPath = if (cleanPrefix.isEmpty()) withoutRoot else "$cleanPrefix/$withoutRoot"
                UploadLocalFile(
                    normalizedPath = finalPath,
                    absoluteTempPath = file.absolutePath,
                    contentUriString = null,
                    sizeBytes = file.length()
                )
            }

            if (finalFiles.isEmpty()) {
                cleanupTempDir(tempRoot.absolutePath)
                throw ZipSecurityException(ZipErrorReason.EMPTY)
            }

            PreparedUploadPlan(
                sourceLabel = displayName,
                files = finalFiles,
                ignoredCount = ignoredCount,
                strippedRootFolder = strippedRoot,
                totalBytes = finalFiles.sumOf { it.sizeBytes },
                tempDirToClean = tempRoot.absolutePath
            )
        } catch (e: Exception) {
            cleanupTempDir(tempRoot.absolutePath)
            throw e
        }
    }

    suspend fun prepareDocumentTree(
        treeUri: Uri,
        targetPrefix: String = ""
    ): PreparedUploadPlan = withContext(Dispatchers.IO) {
        val cleanPrefix = targetPrefix.trim().trim('/')
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootName = queryTreeDisplayName(treeUri, rootDocId) ?: "folder"
        val collected = mutableListOf<UploadLocalFile>()
        var ignoredCount = 0
        var seenEntries = 0
        var totalBytes = 0L

        fun walk(parentDocId: String, relativePrefix: String) {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: continue
                    val mime = cursor.getString(mimeIdx) ?: ""
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val relPath = if (relativePrefix.isEmpty()) name else "$relativePrefix/$name"

                    seenEntries++
                    if (seenEntries > AppConfig.MAX_ZIP_ENTRIES) {
                        throw ZipSecurityException(ZipErrorReason.ZIP_BOMB)
                    }

                    if (shouldIgnorePath(relPath)) {
                        ignoredCount++
                        continue
                    }

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walk(docId, relPath)
                    } else {
                        if (size > AppConfig.MAX_SINGLE_FILE_BYTES) {
                            ignoredCount++
                            continue
                        }
                        totalBytes += size
                        if (totalBytes > AppConfig.MAX_ZIP_UNCOMPRESSED_BYTES) {
                            throw ZipSecurityException(ZipErrorReason.ZIP_BOMB)
                        }
                        val finalPath = if (cleanPrefix.isEmpty()) relPath else "$cleanPrefix/$relPath"
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        collected.add(
                            UploadLocalFile(
                                normalizedPath = finalPath,
                                absoluteTempPath = null,
                                contentUriString = docUri.toString(),
                                sizeBytes = size,
                                mimeType = mime
                            )
                        )
                    }
                }
            }
        }

        walk(rootDocId, "")

        if (collected.isEmpty()) {
            throw ZipSecurityException(ZipErrorReason.EMPTY)
        }

        PreparedUploadPlan(
            sourceLabel = rootName,
            files = collected,
            ignoredCount = ignoredCount,
            strippedRootFolder = null,
            totalBytes = collected.sumOf { it.sizeBytes },
            tempDirToClean = null
        )
    }

    suspend fun prepareIndividualFiles(
        uris: List<Uri>,
        targetPrefix: String
    ): PreparedUploadPlan = withContext(Dispatchers.IO) {
        val cleanPrefix = targetPrefix.trim().trim('/')
        val collected = mutableListOf<UploadLocalFile>()
        var ignoredCount = 0

        for (uri in uris) {
            val name = queryDisplayName(uri) ?: continue
            val size = queryFileSize(uri)
            val relPath = if (cleanPrefix.isEmpty()) name else "$cleanPrefix/$name"
            if (shouldIgnorePath(relPath) || size > AppConfig.MAX_SINGLE_FILE_BYTES) {
                ignoredCount++
                continue
            }
            collected.add(
                UploadLocalFile(
                    normalizedPath = relPath,
                    absoluteTempPath = null,
                    contentUriString = uri.toString(),
                    sizeBytes = size
                )
            )
        }

        if (collected.isEmpty()) {
            throw ZipSecurityException(ZipErrorReason.EMPTY)
        }

        PreparedUploadPlan(
            sourceLabel = "${collected.size} files",
            files = collected,
            ignoredCount = ignoredCount,
            strippedRootFolder = null,
            totalBytes = collected.sumOf { it.sizeBytes },
            tempDirToClean = null
        )
    }

    fun readBytesForUpload(item: UploadLocalFile): ByteArray {
        return when {
            !item.absoluteTempPath.isNullOrBlank() -> File(item.absoluteTempPath).readBytes()
            !item.contentUriString.isNullOrBlank() -> {
                val uri = Uri.parse(item.contentUriString)
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Cannot open file stream: ${item.normalizedPath}")
            }
            else -> throw IllegalStateException("Missing file source: ${item.normalizedPath}")
        }
    }

    fun cleanupTempDir(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val dir = File(path)
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    /**
     * التحقق من المسار داخل ZIP لمنع هجمات Zip Slip:
     * رفض المسارات المطلقة أو المحتوية على أحرف محرك Windows أو المقطع `..`.
     */
    fun validateZipEntryPath(rawPath: String) {
        val unified = rawPath.replace('\\', '/')
        if (unified.startsWith("/") || unified.contains('\u0000')) {
            throw ZipSecurityException(ZipErrorReason.ZIP_SLIP)
        }
        // مثل C:/...
        if (unified.length >= 2 && unified[1] == ':' && unified[0].isLetter()) {
            throw ZipSecurityException(ZipErrorReason.ZIP_SLIP)
        }
        val segments = unified.split('/')
        if (segments.any { it == ".." }) {
            throw ZipSecurityException(ZipErrorReason.ZIP_SLIP)
        }
    }

    /**
     * إزالة المجلد الجذري الوحيد (إلزامي وتلقائي):
     * إذا كانت جميع الملفات داخل مجلد جذري واحد مثل `project-main/...`
     * نرجع اسم هذا المجلد ليتم حذفه من بداية جميع المسارات.
     */
    fun detectSingleRootFolder(paths: List<String>): String? {
        if (paths.isEmpty()) return null
        val firstSegments = mutableSetOf<String>()
        for (path in paths) {
            val slashIdx = path.indexOf('/')
            if (slashIdx <= 0) {
                // يوجد ملف في الجذر مباشرة -> لا يوجد مجلد جذري وحيد
                return null
            }
            firstSegments.add(path.substring(0, slashIdx))
            if (firstSegments.size > 1) return null
        }
        return firstSegments.firstOrNull()
    }

    fun shouldIgnorePath(relativePath: String): Boolean {
        val segments = relativePath.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return true
        if (segments.any { it in AppConfig.IGNORED_SEGMENT_NAMES }) return true
        val fileName = segments.last()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext in AppConfig.IGNORED_EXTENSIONS) return true
        if (fileName.startsWith("._")) return true
        return false
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun queryFileSize(uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    private fun queryTreeDisplayName(treeUri: Uri, docId: String): String? {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        return queryDisplayName(docUri)
    }
}
