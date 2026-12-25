package com.example

import com.example.data.CreateTreeEntryRequest
import com.example.data.CreateTreeRequest
import com.example.data.GitHubRepository
import com.example.data.UpdateRepoRequest
import com.example.model.RepoItemType
import com.squareup.moshi.Moshi
import com.example.model.RepoTreeItem
import com.example.utils.BranchNameError
import com.example.utils.BranchNameValidationResult
import com.example.utils.FolderMoveError
import com.example.utils.FolderMoveValidationResult
import com.example.utils.PathError
import com.example.utils.PathValidationResult
import com.example.utils.RepoNameError
import com.example.utils.RepoNameValidationResult
import com.example.utils.RepoPathUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepoOpsUnitTests {

    @Test
    fun serializeCreateTreeRequest_explicitlyEmitsNullShaForDeletions() {
        val request = CreateTreeRequest(
            baseTree = "abc123base",
            tree = listOf(
                CreateTreeEntryRequest(path = "docs/new.md", mode = "100644", type = "blob", sha = "deadbeef"),
                CreateTreeEntryRequest(path = "docs/old.md", mode = "100644", type = "blob", sha = null)
            )
        )
        val json = GitHubRepository.serializeCreateTreeRequest(request)
        assertTrue("Expected base_tree in JSON: $json", json.contains("\"base_tree\":\"abc123base\""))
        assertTrue("Expected new entry sha in JSON: $json", json.contains("\"sha\":\"deadbeef\""))
        assertTrue("Expected explicit sha:null for deletion in JSON: $json", json.contains("\"sha\":null"))
    }

    @Test
    fun serializeCreateTreeRequest_omitsBaseTreeWhenNull() {
        val request = CreateTreeRequest(
            baseTree = null,
            tree = listOf(
                CreateTreeEntryRequest(path = "old.txt", sha = null)
            )
        )
        val json = GitHubRepository.serializeCreateTreeRequest(request)
        assertFalse("Did not expect base_tree when null: $json", json.contains("base_tree"))
        assertTrue("Expected explicit sha:null: $json", json.contains("\"sha\":null"))
    }

    @Test
    fun validateFilePath_acceptsValidAndNormalizes() {
        val res = RepoPathUtils.validateFilePath(" \\src\\\\main//App.kt ", currentPath = "src/old/App.kt")
        assertTrue(res is PathValidationResult.Valid)
        assertEquals("src/main/App.kt", (res as PathValidationResult.Valid).normalizedPath)
    }

    @Test
    fun validateFilePath_rejectsInvalidAndUnchanged() {
        assertEquals(PathError.EMPTY, (RepoPathUtils.validateFilePath("   ") as PathValidationResult.Invalid).error)
        assertEquals(PathError.TRAILING_SLASH, (RepoPathUtils.validateFilePath("src/") as PathValidationResult.Invalid).error)
        assertEquals(PathError.INVALID_SEGMENT, (RepoPathUtils.validateFilePath("../secret.txt") as PathValidationResult.Invalid).error)
        assertEquals(PathError.INVALID_SEGMENT, (RepoPathUtils.validateFilePath("src/./file.kt") as PathValidationResult.Invalid).error)
        assertEquals(PathError.SAME_AS_SOURCE, (RepoPathUtils.validateFilePath("src/file.kt", "src/file.kt") as PathValidationResult.Invalid).error)
    }

    @Test
    fun validateFolderDestination_blocksSelfAndDescendantAndSameParent() {
        val intoSelf = RepoPathUtils.validateFolderDestination("src/ui", "src/ui")
        assertEquals(FolderMoveError.INTO_SELF_OR_DESCENDANT, (intoSelf as FolderMoveValidationResult.Invalid).error)

        val intoChild = RepoPathUtils.validateFolderDestination("src/ui", "src/ui/components")
        assertEquals(FolderMoveError.INTO_SELF_OR_DESCENDANT, (intoChild as FolderMoveValidationResult.Invalid).error)

        val sameParent = RepoPathUtils.validateFolderDestination("src/ui", "src")
        assertEquals(FolderMoveError.SAME_AS_SOURCE, (sameParent as FolderMoveValidationResult.Invalid).error)

        val toRoot = RepoPathUtils.validateFolderDestination("src/ui", "")
        assertTrue(toRoot is FolderMoveValidationResult.Valid)
        assertEquals("ui", (toRoot as FolderMoveValidationResult.Valid).newFolderPath)

        val toOther = RepoPathUtils.validateFolderDestination("src/ui", "app/features")
        assertTrue(toOther is FolderMoveValidationResult.Valid)
        assertEquals("app/features/ui", (toOther as FolderMoveValidationResult.Valid).newFolderPath)
    }

    @Test
    fun computeFolderMoveMapping_preservesNestedHierarchy() {
        val tree = listOf(
            RepoTreeItem("src/ui", "ui", RepoItemType.DIR, 0, "t1"),
            RepoTreeItem("src/ui/Home.kt", "Home.kt", RepoItemType.FILE, 100, "s1"),
            RepoTreeItem("src/ui/sub/Card.kt", "Card.kt", RepoItemType.FILE, 200, "s2"),
            RepoTreeItem("src/data/Repo.kt", "Repo.kt", RepoItemType.FILE, 300, "s3")
        )
        val mapping = RepoPathUtils.computeFolderMoveMapping("src/ui", "app/ui", tree)
        assertEquals(2, mapping.size)
        assertEquals("app/ui/Home.kt", mapping[0].second)
        assertEquals("app/ui/sub/Card.kt", mapping[1].second)
    }

    @Test
    fun detectConflicts_catchesFileAndDirectoryCollisions() {
        val tree = listOf(
            RepoTreeItem("a/file.txt", "file.txt", RepoItemType.FILE, 10, "s1"),
            RepoTreeItem("b/file.txt", "file.txt", RepoItemType.FILE, 20, "s2"),
            RepoTreeItem("c", "c", RepoItemType.DIR, 0, "t1"),
            RepoTreeItem("c/inner.txt", "inner.txt", RepoItemType.FILE, 30, "s3"),
            RepoTreeItem("blocker", "blocker", RepoItemType.FILE, 40, "s4")
        )
        val exactConflict = RepoPathUtils.detectConflicts(
            targetPaths = listOf("b/file.txt"),
            movingOldPaths = setOf("a/file.txt"),
            allItems = tree
        )
        assertEquals(listOf("b/file.txt"), exactConflict)

        val dirConflict = RepoPathUtils.detectConflicts(
            targetPaths = listOf("c"),
            movingOldPaths = setOf("a/file.txt"),
            allItems = tree
        )
        assertEquals(listOf("c"), dirConflict)

        val parentFileConflict = RepoPathUtils.detectConflicts(
            targetPaths = listOf("blocker/nested.txt"),
            movingOldPaths = setOf("a/file.txt"),
            allItems = tree
        )
        assertEquals(listOf("blocker"), parentFileConflict)

        val noConflict = RepoPathUtils.detectConflicts(
            targetPaths = listOf("d/file.txt"),
            movingOldPaths = setOf("a/file.txt"),
            allItems = tree
        )
        assertTrue(noConflict.isEmpty())
    }

    @Test
    fun validateRepoName_enforcesGitHubRules() {
        val ok = RepoPathUtils.validateRepoName("my-awesome_repo.2", currentName = "old-repo")
        assertTrue(ok is RepoNameValidationResult.Valid)
        assertEquals("my-awesome_repo.2", (ok as RepoNameValidationResult.Valid).name)

        assertEquals(RepoNameError.EMPTY, (RepoPathUtils.validateRepoName("  ") as RepoNameValidationResult.Invalid).error)
        assertEquals(RepoNameError.UNCHANGED, (RepoPathUtils.validateRepoName("same", "same") as RepoNameValidationResult.Invalid).error)
        assertEquals(RepoNameError.RESERVED_NAME, (RepoPathUtils.validateRepoName("..") as RepoNameValidationResult.Invalid).error)
        assertEquals(RepoNameError.INVALID_CHARS, (RepoPathUtils.validateRepoName("bad name!") as RepoNameValidationResult.Invalid).error)
        assertEquals(RepoNameError.TOO_LONG, (RepoPathUtils.validateRepoName("a".repeat(101)) as RepoNameValidationResult.Invalid).error)
    }

    @Test
    fun validateBranchName_enforcesGitRefRules() {
        val index = RepoPathUtils.validateBranchName("index", currentBranch = "main")
        assertTrue(index is BranchNameValidationResult.Valid)
        assertEquals("index", (index as BranchNameValidationResult.Valid).name)

        val nested = RepoPathUtils.validateBranchName("release/v1.0", currentBranch = "main")
        assertTrue(nested is BranchNameValidationResult.Valid)

        assertEquals(BranchNameError.EMPTY, (RepoPathUtils.validateBranchName("   ") as BranchNameValidationResult.Invalid).error)
        assertEquals(BranchNameError.UNCHANGED, (RepoPathUtils.validateBranchName("main", "main") as BranchNameValidationResult.Invalid).error)
        assertEquals(BranchNameError.TOO_LONG, (RepoPathUtils.validateBranchName("a".repeat(251)) as BranchNameValidationResult.Invalid).error)
        assertEquals(BranchNameError.INVALID_FORMAT, (RepoPathUtils.validateBranchName("my branch") as BranchNameValidationResult.Invalid).error)
        assertEquals(BranchNameError.INVALID_FORMAT, (RepoPathUtils.validateBranchName("feat..v1") as BranchNameValidationResult.Invalid).error)
        assertEquals(BranchNameError.INVALID_FORMAT, (RepoPathUtils.validateBranchName("feat@{1}") as BranchNameValidationResult.Invalid).error)
        assertEquals(BranchNameError.INVALID_FORMAT, (RepoPathUtils.validateBranchName("main.lock") as BranchNameValidationResult.Invalid).error)
        assertEquals(BranchNameError.INVALID_FORMAT, (RepoPathUtils.validateBranchName("/main") as BranchNameValidationResult.Invalid).error)
        assertEquals(BranchNameError.INVALID_FORMAT, (RepoPathUtils.validateBranchName("main/") as BranchNameValidationResult.Invalid).error)
    }

    @Test
    fun updateRepoRequest_omitsNullFieldsForPatch() {
        val adapter = Moshi.Builder().build().adapter(UpdateRepoRequest::class.java)
        val visibilityJson = adapter.toJson(UpdateRepoRequest(isPrivate = true))
        assertEquals("{\"private\":true}", visibilityJson)

        val renameJson = adapter.toJson(UpdateRepoRequest(name = "new-repo"))
        assertEquals("{\"name\":\"new-repo\"}", renameJson)
    }
}
