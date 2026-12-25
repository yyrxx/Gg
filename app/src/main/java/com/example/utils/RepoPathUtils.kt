package com.example.utils

import com.example.model.RepoItemType
import com.example.model.RepoTreeItem

enum class PathError {
    EMPTY,
    INVALID_SEGMENT,
    TRAILING_SLASH,
    SAME_AS_SOURCE
}

sealed class PathValidationResult {
    data class Valid(val normalizedPath: String) : PathValidationResult()
    data class Invalid(val error: PathError) : PathValidationResult()
}

enum class FolderMoveError {
    INVALID_PATH,
    SAME_AS_SOURCE,
    INTO_SELF_OR_DESCENDANT,
    EMPTY_SOURCE_FOLDER
}

sealed class FolderMoveValidationResult {
    data class Valid(
        val sourceFolder: String,
        val destinationFolder: String,
        val newFolderPath: String
    ) : FolderMoveValidationResult()

    data class Invalid(val error: FolderMoveError) : FolderMoveValidationResult()
}

enum class RepoNameError {
    EMPTY,
    INVALID_CHARS,
    RESERVED_NAME,
    TOO_LONG,
    UNCHANGED
}

sealed class RepoNameValidationResult {
    data class Valid(val name: String) : RepoNameValidationResult()
    data class Invalid(val error: RepoNameError) : RepoNameValidationResult()
}

enum class BranchNameError {
    EMPTY,
    INVALID_FORMAT,
    TOO_LONG,
    UNCHANGED
}

sealed class BranchNameValidationResult {
    data class Valid(val name: String) : BranchNameValidationResult()
    data class Invalid(val error: BranchNameError) : BranchNameValidationResult()
}

/**
 * أدوات التحقق من مسارات الملفات والمجلدات وأسماء المستودعات في GitHub.
 * نقية (Pure Kotlin) بالكامل لتسهيل اختبارها بوحدات اختبار JVM.
 */
object RepoPathUtils {

    private val repoNameRegex = Regex("^[A-Za-z0-9._-]+$")

    fun normalizePath(rawPath: String): String {
        return rawPath
            .replace('\\', '/')
            .trim()
            .replace(Regex("/+"), "/")
            .trim('/')
    }

    fun normalizeDestinationFolder(rawFolder: String): String {
        val cleaned = rawFolder.replace('\\', '/').trim().replace(Regex("/+"), "/").trim('/')
        return if (cleaned == "/" || cleaned == ".") "" else cleaned
    }

    fun validateFilePath(rawPath: String, currentPath: String? = null): PathValidationResult {
        val replaced = rawPath.replace('\\', '/').trim()
        if (replaced.isEmpty()) return PathValidationResult.Invalid(PathError.EMPTY)
        if (replaced.endsWith('/')) return PathValidationResult.Invalid(PathError.TRAILING_SLASH)
        if (replaced.contains('\u0000') || replaced.any { it.code < 0x20 }) {
            return PathValidationResult.Invalid(PathError.INVALID_SEGMENT)
        }
        val normalized = normalizePath(replaced)
        if (normalized.isEmpty()) return PathValidationResult.Invalid(PathError.EMPTY)

        val segments = normalized.split('/')
        if (segments.any { it.isBlank() || it == "." || it == ".." }) {
            return PathValidationResult.Invalid(PathError.INVALID_SEGMENT)
        }
        if (currentPath != null && normalized == normalizePath(currentPath)) {
            return PathValidationResult.Invalid(PathError.SAME_AS_SOURCE)
        }
        return PathValidationResult.Valid(normalized)
    }

    fun validateFolderDestination(
        sourceFolder: String,
        targetFolderRaw: String
    ): FolderMoveValidationResult {
        val src = normalizePath(sourceFolder)
        if (src.isEmpty()) {
            return FolderMoveValidationResult.Invalid(FolderMoveError.EMPTY_SOURCE_FOLDER)
        }
        val replacedDest = targetFolderRaw.replace('\\', '/').trim()
        if (replacedDest.contains('\u0000') || replacedDest.any { it.code < 0x20 }) {
            return FolderMoveValidationResult.Invalid(FolderMoveError.INVALID_PATH)
        }
        val dest = normalizeDestinationFolder(replacedDest)
        if (dest.isNotEmpty()) {
            val segments = dest.split('/')
            if (segments.any { it.isBlank() || it == "." || it == ".." }) {
                return FolderMoveValidationResult.Invalid(FolderMoveError.INVALID_PATH)
            }
        }
        val folderName = src.substringAfterLast('/')
        val currentParent = src.substringBeforeLast('/', "")
        if (dest == currentParent) {
            return FolderMoveValidationResult.Invalid(FolderMoveError.SAME_AS_SOURCE)
        }
        if (dest == src || dest.startsWith("$src/")) {
            return FolderMoveValidationResult.Invalid(FolderMoveError.INTO_SELF_OR_DESCENDANT)
        }
        val newFolderPath = if (dest.isEmpty()) folderName else "$dest/$folderName"
        return FolderMoveValidationResult.Valid(
            sourceFolder = src,
            destinationFolder = dest,
            newFolderPath = newFolderPath
        )
    }

    fun computeFileMovePath(sourceFilePath: String, destinationFolderRaw: String): PathValidationResult {
        val src = normalizePath(sourceFilePath)
        val fileName = src.substringAfterLast('/')
        val dest = normalizeDestinationFolder(destinationFolderRaw)
        if (dest.isNotEmpty()) {
            val segments = dest.split('/')
            if (segments.any { it.isBlank() || it == "." || it == ".." }) {
                return PathValidationResult.Invalid(PathError.INVALID_SEGMENT)
            }
        }
        val target = if (dest.isEmpty()) fileName else "$dest/$fileName"
        return validateFilePath(target, currentPath = src)
    }

    fun computeFolderMoveMapping(
        sourceFolder: String,
        newFolderPath: String,
        allItems: List<RepoTreeItem>
    ): List<Pair<RepoTreeItem, String>> {
        val srcPrefix = normalizePath(sourceFolder) + "/"
        val dstBase = normalizePath(newFolderPath)
        return allItems
            .filter { it.type == RepoItemType.FILE && it.path.startsWith(srcPrefix) }
            .map { item ->
                val relative = item.path.removePrefix(srcPrefix)
                item to "$dstBase/$relative"
            }
    }

    /**
     * يكتشف التعارضات مع الملفات أو المجلدات الموجودة مسبقاً في الشجرة.
     * يتحقق من:
     * 1. وجود ملف آخر بنفس المسار الهدف.
     * 2. وجود مجلد بنفس المسار الهدف (لا يمكن وضع ملف مكان مجلد).
     * 3. وجود ملف يعترض أحد المجلدات الأب للمسار الهدف.
     */
    fun detectConflicts(
        targetPaths: List<String>,
        movingOldPaths: Set<String>,
        allItems: List<RepoTreeItem>
    ): List<String> {
        val remainingFiles = allItems
            .filter { it.type == RepoItemType.FILE && it.path !in movingOldPaths }
            .map { it.path }
            .toSet()

        val remainingDirs = mutableSetOf<String>()
        remainingFiles.forEach { filePath ->
            var parent = filePath.substringBeforeLast('/', "")
            while (parent.isNotEmpty()) {
                remainingDirs.add(parent)
                parent = parent.substringBeforeLast('/', "")
            }
        }

        val conflicts = linkedSetOf<String>()
        targetPaths.forEach { rawTarget ->
            val target = normalizePath(rawTarget)
            if (target in remainingFiles || target in remainingDirs) {
                conflicts.add(target)
                return@forEach
            }
            var parent = target.substringBeforeLast('/', "")
            while (parent.isNotEmpty()) {
                if (parent in remainingFiles) {
                    conflicts.add(parent)
                    break
                }
                parent = parent.substringBeforeLast('/', "")
            }
        }
        return conflicts.toList()
    }

    fun availableDestinationFolders(
        allItems: List<RepoTreeItem>,
        excludedPrefix: String? = null
    ): List<String> {
        val dirs = linkedSetOf<String>()
        allItems.forEach { item ->
            if (item.type == RepoItemType.DIR) {
                val clean = normalizePath(item.path)
                val excluded = excludedPrefix != null && (
                    clean == excludedPrefix || clean.startsWith("$excludedPrefix/")
                )
                if (!excluded) dirs.add(clean)
            }
        }
        return dirs.sortedBy { it.lowercase() }
    }

    fun validateRepoName(rawName: String, currentName: String? = null): RepoNameValidationResult {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return RepoNameValidationResult.Invalid(RepoNameError.EMPTY)
        if (trimmed.length > 100) return RepoNameValidationResult.Invalid(RepoNameError.TOO_LONG)
        if (trimmed == "." || trimmed == "..") {
            return RepoNameValidationResult.Invalid(RepoNameError.RESERVED_NAME)
        }
        if (!repoNameRegex.matches(trimmed)) {
            return RepoNameValidationResult.Invalid(RepoNameError.INVALID_CHARS)
        }
        if (currentName != null && trimmed == currentName.trim()) {
            return RepoNameValidationResult.Invalid(RepoNameError.UNCHANGED)
        }
        return RepoNameValidationResult.Valid(trimmed)
    }

    /**
     * يتحقق من صحة اسم الفرع وفق قواعد git check-ref-format.
     */
    fun validateBranchName(
        rawName: String,
        currentBranch: String? = null
    ): BranchNameValidationResult {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return BranchNameValidationResult.Invalid(BranchNameError.EMPTY)
        if (trimmed.length > 250) return BranchNameValidationResult.Invalid(BranchNameError.TOO_LONG)
        if (trimmed == "@") return BranchNameValidationResult.Invalid(BranchNameError.INVALID_FORMAT)
        if (trimmed.startsWith('/') || trimmed.endsWith('/') ||
            trimmed.startsWith('.') || trimmed.endsWith('.') ||
            trimmed.endsWith(".lock")
        ) {
            return BranchNameValidationResult.Invalid(BranchNameError.INVALID_FORMAT)
        }
        if (trimmed.contains("//") || trimmed.contains("..") || trimmed.contains("@{")) {
            return BranchNameValidationResult.Invalid(BranchNameError.INVALID_FORMAT)
        }
        val forbiddenChars = setOf(' ', '\t', '\r', '\n', '~', '^', ':', '?', '*', '[', '\\')
        if (trimmed.any { it.code < 0x20 || it.code == 0x7F || it in forbiddenChars }) {
            return BranchNameValidationResult.Invalid(BranchNameError.INVALID_FORMAT)
        }
        val segments = trimmed.split('/')
        if (segments.any { it.isEmpty() || it.startsWith('.') || it.endsWith(".lock") }) {
            return BranchNameValidationResult.Invalid(BranchNameError.INVALID_FORMAT)
        }
        if (currentBranch != null && trimmed == currentBranch.trim()) {
            return BranchNameValidationResult.Invalid(BranchNameError.UNCHANGED)
        }
        return BranchNameValidationResult.Valid(trimmed)
    }
}
