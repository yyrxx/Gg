package com.example.utils

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * إدارة الملفات المؤقتة والكاش الفعلي داخل التطبيق (حزم Actions، ملفات APK المستخرجة، مجلدات ZIP المؤقتة).
 */
object AppCacheManager {

    private fun managedCacheTargets(cacheDir: File): List<File> {
        val targets = mutableListOf<File>()
        targets.add(File(cacheDir, "giti_artifacts"))
        targets.add(File(cacheDir, "giti_apks"))
        cacheDir.listFiles()?.forEach { child ->
            if (child.name.startsWith("giti_zip_")) {
                targets.add(child)
            }
        }
        return targets
    }

    private fun directorySize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { directorySize(it) } ?: 0L
    }

    suspend fun getCacheSizeBytes(context: Context): Long = withContext(Dispatchers.IO) {
        managedCacheTargets(context.cacheDir).sumOf { directorySize(it) }
    }

    suspend fun clearAppCache(context: Context): Long = withContext(Dispatchers.IO) {
        val targets = managedCacheTargets(context.cacheDir)
        val freed = targets.sumOf { directorySize(it) }
        targets.forEach { target ->
            runCatching {
                if (target.isDirectory) target.deleteRecursively()
                else if (target.exists()) target.delete()
            }
        }
        freed
    }
}
