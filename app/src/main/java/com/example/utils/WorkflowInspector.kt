package com.example.utils

import com.example.model.IssueSeverity
import com.example.model.RepoItemType
import com.example.model.RepoTreeItem
import com.example.model.WorkflowValidationIssue
import com.example.model.WorkflowValidationReport

object WorkflowInspector {

    const val WORKFLOWS_DIR = ".github/workflows/"

    private val WORKFLOW_IN_DIR_REGEX = Regex("^\\.github/workflows/[^/]+\\.ya?ml$", RegexOption.IGNORE_CASE)
    private val WORKFLOW_DISPATCH_REGEX = Regex("(?m)^\\s*workflow_dispatch\\s*:")
    private val PUSH_TRIGGER_REGEX = Regex("(?m)^\\s*push\\s*:")
    private val UPLOAD_ARTIFACT_REGEX = Regex("actions/upload-artifact")
    private val MISPLACED_WORKFLOW_NAMES = setOf(
        "build.yml", "build.yaml",
        "android.yml", "android.yaml",
        "ci.yml", "ci.yaml",
        "release.yml", "release.yaml",
        "apk.yml", "apk.yaml",
        "workflow.yml", "workflow.yaml"
    )

    fun isWorkflowInCorrectDir(path: String): Boolean = WORKFLOW_IN_DIR_REGEX.matches(path)

    fun findWorkflowPaths(treeItems: List<RepoTreeItem>): List<String> {
        return treeItems
            .asSequence()
            .filter { it.type == RepoItemType.FILE && isWorkflowInCorrectDir(it.path) }
            .map { it.path }
            .sortedWith(
                compareBy<String>(
                    {
                        val name = it.substringAfterLast('/').lowercase()
                        if (name == "build.yml" || name == "build.yaml") 0 else 1
                    },
                    { it.lowercase() }
                )
            )
            .toList()
    }

    fun targetPathForMisplaced(sourcePath: String): String {
        val fileName = sourcePath.substringAfterLast('/')
        return "$WORKFLOWS_DIR$fileName"
    }

    fun inspect(
        treeItems: List<RepoTreeItem>,
        workflowContent: String?,
        workflowSha: String?,
        isArabic: Boolean,
        selectedWorkflowPath: String? = null
    ): WorkflowValidationReport {
        val filePaths = treeItems
            .asSequence()
            .filter { it.type == RepoItemType.FILE }
            .map { it.path }
            .toSet()

        val availableWorkflows = findWorkflowPaths(treeItems)
        val existsCorrectly = availableWorkflows.isNotEmpty()
        val matchedPath = when {
            selectedWorkflowPath != null && availableWorkflows.any { it.equals(selectedWorkflowPath, ignoreCase = true) } ->
                availableWorkflows.first { it.equals(selectedWorkflowPath, ignoreCase = true) }
            availableWorkflows.isNotEmpty() -> availableWorkflows.first()
            else -> ""
        }

        val misplaced = filePaths
            .filter { path ->
                val name = path.substringAfterLast('/').lowercase()
                name in MISPLACED_WORKFLOW_NAMES && !isWorkflowInCorrectDir(path)
            }
            .sorted()

        val hasGradleWrapper = filePaths.any { it.equals("gradlew", ignoreCase = true) }
        val hasGradleBuildFiles = filePaths.any {
            val lower = it.lowercase()
            lower == "build.gradle.kts" || lower == "build.gradle" ||
                lower == "settings.gradle.kts" || lower == "settings.gradle"
        }

        val content = workflowContent.orEmpty()
        val hasDispatch = content.isNotBlank() && WORKFLOW_DISPATCH_REGEX.containsMatchIn(content)
        val hasPush = content.isNotBlank() && PUSH_TRIGGER_REGEX.containsMatchIn(content)
        val hasUploadArtifact = content.isNotBlank() && UPLOAD_ARTIFACT_REGEX.containsMatchIn(content)

        val issues = mutableListOf<WorkflowValidationIssue>()

        if (!existsCorrectly) {
            if (misplaced.isNotEmpty()) {
                val target = targetPathForMisplaced(misplaced.first())
                issues.add(
                    WorkflowValidationIssue(
                        severity = IssueSeverity.ERROR,
                        message = if (isArabic) {
                            "تم العثور على ${misplaced.first()} خارج مجلد .github/workflows/."
                        } else {
                            "Found ${misplaced.first()} outside .github/workflows/."
                        },
                        suggestion = if (isArabic) {
                            "انقل الملف إلى $target لكي يتعرف عليه GitHub Actions."
                        } else {
                            "Move the file to $target so GitHub Actions detects it."
                        }
                    )
                )
            } else {
                issues.add(
                    WorkflowValidationIssue(
                        severity = IssueSeverity.ERROR,
                        message = if (isArabic) {
                            "لم يُعثر على أي ملف Workflow (.yml أو .yaml) داخل .github/workflows/."
                        } else {
                            "No workflow file (.yml or .yaml) was found inside .github/workflows/."
                        },
                        suggestion = if (isArabic) {
                            "ارفع أي ملف .yml أو .yaml إلى المسار .github/workflows/ (الاسم لا يهم)."
                        } else {
                            "Upload any .yml or .yaml file into .github/workflows/ (any filename works)."
                        }
                    )
                )
            }
        }

        if (!hasGradleWrapper) {
            issues.add(
                WorkflowValidationIssue(
                    severity = IssueSeverity.WARNING,
                    message = if (isArabic) {
                        "ملف gradlew غير موجود في جذر المستودع."
                    } else {
                        "gradlew wrapper is missing at repository root."
                    },
                    suggestion = if (isArabic) {
                        "قد يفشل البناء إذا لم يكن gradle/wrapper وملف gradlew مرفوعَين."
                    } else {
                        "Android builds typically fail unless gradlew and gradle/wrapper are committed."
                    }
                )
            )
        }

        if (!hasGradleBuildFiles) {
            issues.add(
                WorkflowValidationIssue(
                    severity = IssueSeverity.ERROR,
                    message = if (isArabic) {
                        "لم يتم العثور على ملفات إعداد Gradle (settings.gradle / build.gradle)."
                    } else {
                        "No Gradle config files found (settings.gradle / build.gradle)."
                    },
                    suggestion = if (isArabic) {
                        "تأكد من رفع ملفات مشروع Android في جذر المستودع."
                    } else {
                        "Ensure your Android project root files are uploaded."
                    }
                )
            )
        }

        if (existsCorrectly && workflowContent != null) {
            if (!hasDispatch) {
                issues.add(
                    WorkflowValidationIssue(
                        severity = IssueSeverity.ERROR,
                        message = if (isArabic) {
                            "ملف $matchedPath لا يحتوي على المشغّل workflow_dispatch."
                        } else {
                            "Workflow file $matchedPath is missing the workflow_dispatch trigger."
                        },
                        suggestion = if (isArabic) {
                            "أضف workflow_dispatch: تحت قسم on: حتى يمكن تشغيل البناء يدوياً من التطبيق."
                        } else {
                            "Add workflow_dispatch: under on: to enable manual runs from the app."
                        }
                    )
                )
            }
            if (!hasUploadArtifact) {
                issues.add(
                    WorkflowValidationIssue(
                        severity = IssueSeverity.WARNING,
                        message = if (isArabic) {
                            "لا توجد خطوة actions/upload-artifact في $matchedPath."
                        } else {
                            "No actions/upload-artifact step found in $matchedPath."
                        },
                        suggestion = if (isArabic) {
                            "أضف خطوة رفع ملف APK كـ Artifact لتتمكن من تنزيله وتثبيته من التطبيق."
                        } else {
                            "Add actions/upload-artifact so the built APK can be downloaded in-app."
                        }
                    )
                )
            }
        }

        return WorkflowValidationReport(
            workflowPath = matchedPath,
            availableWorkflowPaths = availableWorkflows,
            existsInCorrectLocation = existsCorrectly,
            workflowContent = workflowContent,
            workflowSha = workflowSha,
            misplacedWorkflowPaths = misplaced,
            hasGradleWrapper = hasGradleWrapper,
            hasGradleBuildFiles = hasGradleBuildFiles,
            hasWorkflowDispatch = hasDispatch,
            hasPushTrigger = hasPush,
            hasUploadArtifactStep = hasUploadArtifact,
            issues = issues
        )
    }
}
