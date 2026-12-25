package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.model.ExtractedApkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

class InsufficientStorageException(message: String) : Exception(message)
class CorruptArtifactException(message: String) : Exception(message)

class ArtifactManager(private val context: Context) {

    private val artifactsDir: File
        get() = File(context.cacheDir, "giti_artifacts").apply { mkdirs() }

    private val apksDir: File
        get() = File(context.cacheDir, "giti_apks").apply { mkdirs() }

    fun getTargetZipFile(artifactId: Long, artifactName: String): File {
        val safeName = sanitizeFileName(artifactName).ifBlank { "artifact_$artifactId" }
        return File(artifactsDir, "${artifactId}_$safeName.zip")
    }

    fun hasSufficientSpace(expectedBytes: Long): Boolean {
        return try {
            val stat = StatFs(context.cacheDir.absolutePath)
            val required = (expectedBytes.coerceAtLeast(1024L * 1024L) * 3L) + (16L * 1024L * 1024L)
            stat.availableBytes >= required
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Safely extracts `.apk` files from a downloaded GitHub Actions artifact ZIP,
     * defending against Zip Slip and excessive uncompressed size.
     */
    suspend fun extractApks(artifactId: Long, zipFile: File): List<ExtractedApkInfo> =
        withContext(Dispatchers.IO) {
            if (!zipFile.exists() || zipFile.length() == 0L) {
                throw CorruptArtifactException("ZIP file is empty or missing")
            }

            val destRoot = File(apksDir, "run_$artifactId").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }
            val canonicalRoot = destRoot.canonicalPath + File.separator
            val extracted = mutableListOf<ExtractedApkInfo>()
            var totalBytesExtracted = 0L
            val maxTotalBytes = 500L * 1024L * 1024L // 500 MB safety ceiling
            val buffer = ByteArray(16 * 1024)

            try {
                ZipInputStream(FileInputStream(zipFile)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val rawName = entry.name
                        if (!entry.isDirectory && rawName.lowercase().endsWith(".apk")) {
                            val cleanBaseName = sanitizeFileName(rawName.substringAfterLast('/'))
                            val outFile = File(destRoot, cleanBaseName)
                            if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                                throw SecurityException("Blocked unsafe ZIP entry path")
                            }
                            var fileBytes = 0L
                            FileOutputStream(outFile).use { fos ->
                                while (true) {
                                    val read = zis.read(buffer)
                                    if (read <= 0) break
                                    totalBytesExtracted += read
                                    fileBytes += read
                                    if (totalBytesExtracted > maxTotalBytes) {
                                        throw InsufficientStorageException("Extracted APK exceeds safety size limit")
                                    }
                                    fos.write(buffer, 0, read)
                                }
                            }
                            if (fileBytes > 0L) {
                                extracted.add(
                                    ExtractedApkInfo(
                                        fileName = cleanBaseName,
                                        absolutePath = outFile.absolutePath,
                                        sizeBytes = fileBytes
                                    )
                                )
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } catch (e: ZipException) {
                destRoot.deleteRecursively()
                throw CorruptArtifactException(e.message ?: "Invalid ZIP archive")
            }
            extracted
        }

    fun getFileProviderUri(file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, file)
    }

    fun canInstallUnknownApps(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createInstallApkIntent(apkFile: File): Intent {
        val uri = getFileProviderUri(apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createShareFileIntent(file: File, mimeType: String, chooserTitle: String): Intent {
        val uri = getFileProviderUri(file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Saves an APK or ZIP file into the public Downloads directory via MediaStore (API 29+).
     * On API 24–28, callers should launch SAF CreateDocument and invoke [copyFileToUri].
     */
    suspend fun saveToDownloadsMediaStore(sourceFile: File, displayName: String, mimeType: String): Uri? =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, sanitizeFileName(displayName))
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext null
            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, bufferSize = 16 * 1024)
                    }
                } ?: throw IllegalStateException("Unable to open Downloads output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                itemUri
            } catch (e: Exception) {
                resolver.delete(itemUri, null, null)
                throw e
            }
        }

    suspend fun copyFileToUri(sourceFile: File, destinationUri: Uri) = withContext(Dispatchers.IO) {
        val out = context.contentResolver.openOutputStream(destinationUri)
            ?: throw IllegalStateException("Cannot open destination URI")
        out.use { outputStream ->
            FileInputStream(sourceFile).use { inputStream ->
                inputStream.copyTo(outputStream, bufferSize = 16 * 1024)
            }
        }
    }

    fun cleanupOldArtifacts() {
        runCatching {
            val cutoff = System.currentTimeMillis() - (24L * 60L * 60L * 1000L)
            artifactsDir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
        }
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_')
            .take(120)
            .ifBlank { "artifact" }
    }
}
