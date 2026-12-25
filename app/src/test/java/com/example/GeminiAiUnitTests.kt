package com.example

import com.example.data.GeminiAiService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiAiUnitTests {

    @Test
    fun sanitizeCommitMessage_cleansFencesQuotesAndEnforcesLength() {
        assertEquals(
            "fix: handle null sha in rename",
            GeminiAiService.sanitizeCommitMessage("`\"fix: handle null sha in rename.\"`\nExtra line", "App.kt", false)
        )
        assertEquals(
            "feat: add README.md",
            GeminiAiService.sanitizeCommitMessage("   \n  ", "README.md", true)
        )
        assertEquals(
            "chore: update Main.kt",
            GeminiAiService.sanitizeCommitMessage("", "Main.kt", false)
        )
        val longMsg = "a".repeat(120)
        assertEquals(72, GeminiAiService.sanitizeCommitMessage(longMsg, "Main.kt", false).length)
    }

    @Test
    fun truncateContextSnippet_respectsMaxChars() {
        assertEquals("short", GeminiAiService.truncateContextSnippet("short", 10))
        val truncated = GeminiAiService.truncateContextSnippet("0123456789ABCDEF", 10)
        assertTrue(truncated.startsWith("0123456789"))
        assertTrue(truncated.contains("[truncated]"))
    }

    @Test
    fun buildCommitPrompt_distinguishesNewAndUpdatedFiles() {
        val created = GeminiAiService.buildCommitPrompt("index.html", "", "<h1>Hi</h1>", isNewFile = true)
        assertTrue(created.contains("Create new file: index.html"))
        assertFalse(created.contains("Original snippet:"))

        val updated = GeminiAiService.buildCommitPrompt("index.html", "<h1>Old</h1>", "<h1>New</h1>", isNewFile = false)
        assertTrue(updated.contains("Update existing file: index.html"))
        assertTrue(updated.contains("Original snippet:"))
        assertTrue(updated.contains("<h1>New</h1>"))
    }

    @Test
    fun isTransientAiFailure_respectsHttpAndAppCheckBoundaries() {
        assertTrue(GeminiAiService.isTransientServerErrorMessage("Service unavailable (503)"))
        assertTrue(GeminiAiService.isTransientServerErrorMessage("HTTP 429 rate limit exceeded"))
        assertTrue(GeminiAiService.isTransientServerErrorMessage("504 deadline exceeded"))
        assertFalse(GeminiAiService.isTransientServerErrorMessage("HTTP 403 App Check token invalid"))
        assertFalse(GeminiAiService.isTransientServerErrorMessage("HTTP 400 invalid thinking level"))
        assertFalse(GeminiAiService.isTransientAiFailure(IllegalArgumentException("bad input")))
    }
}
