package id.aktiadi.semi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedbackModelsTest {
    private val sampleDiagnostics = FeedbackDiagnostics(
        appVersion = "0.1.42",
        buildNumber = "420",
        platform = "Android",
        osVersion = "Android 16 (API 36)",
        screen = "Manage Home",
        themeMode = "SYSTEM",
    )

    @Test
    fun validateRejectsBlankAndOversizedUtf8Inputs() {
        assertNotNull(FeedbackLinkBuilder.validate("   ", "details"))
        assertNull(FeedbackLinkBuilder.validate("Crash on save", ""))
        // 54 Japanese chars = 162 UTF-8 bytes > 160 bytes cap
        val longSummaryCjk = "あ".repeat(54)
        assertNotNull(FeedbackLinkBuilder.validate(longSummaryCjk, "ok"))
        val okSummaryCjk = "あ".repeat(53) // 159 bytes
        assertNull(FeedbackLinkBuilder.validate(okSummaryCjk, "ok"))
        // 501 emojis = 2004 UTF-8 bytes > 2000 bytes cap
        val longDetails = "\uD83D\uDE00".repeat(501)
        assertNotNull(FeedbackLinkBuilder.validate("Summary", longDetails))
    }

    @Test
    fun emailSubjectSanitizesNewlinesAndBodyIncludesDiagnostics() {
        val draft = FeedbackDraft(
            category = FeedbackCategory.BUG,
            area = FeedbackArea.FRIDGE,
            summary = "Milk count\r\nwrong",
            details = "Expected 1L remaining.",
            hasScreenshot = true,
            diagnostics = sampleDiagnostics,
        )
        val subject = FeedbackLinkBuilder.buildEmailSubject(draft)
        assertFalse(subject.contains('\n'))
        assertFalse(subject.contains('\r'))
        assertEquals("[SEMI Bug] Fridge & Pantry Stock: Milk count wrong", subject)

        val body = FeedbackLinkBuilder.buildEmailBody(draft)
        assertTrue(body.contains("Category: Bug Report"))
        assertTrue(body.contains("Area: Fridge & Pantry Stock"))
        assertTrue(body.contains("Expected 1L remaining."))
        assertTrue(body.contains("Screenshot: Attached"))
        assertTrue(body.contains("SEMI 0.1.42 (420)"))
        assertTrue(body.contains("Android (Android 16 (API 36))"))

        val mailto = FeedbackLinkBuilder.buildMailtoUrl(draft)
        assertTrue(mailto.startsWith("mailto:support@aktiadi.id?subject="))
        assertTrue(mailto.contains("&body="))
        assertFalse(mailto.contains(" "))
    }

    @Test
    fun githubIssueUrlsMatchTemplatesAndClampLength() {
        val bugUrl = FeedbackLinkBuilder.buildGitHubIssueUrl(
            FeedbackDraft(FeedbackCategory.BUG, FeedbackArea.SHOPPING, "Tax rounding", "Off by 1", true, sampleDiagnostics),
        )
        assertTrue(bugUrl.contains("template=bug-report.yml"))
        assertTrue(bugUrl.contains("labels=bug%2Ctester-feedback"))
        assertTrue(bugUrl.contains("title=%5BBug%5D%3A%20Tax%20rounding"))
        assertTrue(bugUrl.contains("area=Shopping%20List%20%26%20Stores"))
        assertTrue(bugUrl.contains("&description="))

        val ideaUrl = FeedbackLinkBuilder.buildGitHubIssueUrl(
            FeedbackDraft(FeedbackCategory.IDEA, FeedbackArea.RECIPES, "Voice step", "Hands free", false, sampleDiagnostics),
        )
        assertTrue(ideaUrl.contains("template=suggest-idea.yml"))
        assertTrue(ideaUrl.contains("labels=idea%2Ctester-feedback"))
        assertTrue(ideaUrl.contains("&idea="))

        val otherUrl = FeedbackLinkBuilder.buildGitHubIssueUrl(
            FeedbackDraft(FeedbackCategory.OTHER, FeedbackArea.OTHER, "Great app", "Love it", false, sampleDiagnostics),
        )
        assertTrue(otherUrl.contains("template=feedback.yml"))
        assertTrue(otherUrl.contains("labels=feedback%2Ctester-feedback"))
        assertTrue(otherUrl.contains("&details="))

        // Long UTF-8 details are clamped safely under MAX_URL_LENGTH without trailing broken %XX.
        val longDraft = FeedbackDraft(
            category = FeedbackCategory.BUG,
            area = FeedbackArea.FRIDGE,
            summary = "Long report",
            details = "テスト".repeat(600),
            hasScreenshot = false,
            diagnostics = sampleDiagnostics,
        )
        val clamped = FeedbackLinkBuilder.buildGitHubIssueUrl(longDraft)
        assertTrue(clamped.length <= FeedbackLinkBuilder.MAX_URL_LENGTH)
        assertFalse(Regex("%[0-9A-F]?$").containsMatchIn(clamped))
    }

    @Test
    fun copyableMarkdownAndPercentEncoderWork() {
        val draft = FeedbackDraft(
            category = FeedbackCategory.OTHER,
            area = FeedbackArea.WIDGETS_WATCH,
            summary = "Watch sync delay",
            details = "",
            hasScreenshot = false,
            diagnostics = sampleDiagnostics,
        )
        val md = FeedbackLinkBuilder.buildCopyableMarkdown(draft)
        assertTrue(md.contains("## [SEMI Feedback] Watch sync delay"))
        assertTrue(md.contains("**Area:** Widgets & Watch"))
        assertTrue(md.contains("(none provided)"))
        assertEquals("A-Z_0.9~%20%C3%A9", FeedbackLinkBuilder.percentEncodeUtf8("A-Z_0.9~ é"))
        // Truncating right after a complete multi-byte UTF-8 char preserves it; splitting mid-char drops only that char.
        assertEquals("%C3%A9", FeedbackLinkBuilder.truncatePercentEncoded("%C3%A9A", 6))
        assertEquals("A", FeedbackLinkBuilder.truncatePercentEncoded("A%E3%83%86", 4))
    }
}
