package id.aktiadi.semi.core.model

enum class FeedbackCategory(
    val displayLabel: String,
    val subjectPrefix: String,
    val githubTemplate: String,
    val githubLabel: String,
    val analyticsKey: String,
) {
    BUG(
        displayLabel = "Bug Report",
        subjectPrefix = "[SEMI Bug]",
        githubTemplate = "bug-report.yml",
        githubLabel = "bug",
        analyticsKey = "bug",
    ),
    IDEA(
        displayLabel = "Feature Idea",
        subjectPrefix = "[SEMI Idea]",
        githubTemplate = "suggest-idea.yml",
        githubLabel = "idea",
        analyticsKey = "idea",
    ),
    OTHER(
        displayLabel = "General Feedback",
        subjectPrefix = "[SEMI Feedback]",
        githubTemplate = "feedback.yml",
        githubLabel = "feedback",
        analyticsKey = "other",
    ),
}

enum class FeedbackArea(val displayLabel: String) {
    FRIDGE("Fridge & Pantry Stock"),
    RECIPES("Recipes & Meal Ideas"),
    SHOPPING("Shopping List & Stores"),
    HOUSEHOLD("Sharing / Household"),
    WIDGETS_WATCH("Widgets & Watch"),
    AUTH("Sign-In & Account"),
    OTHER("General / Other"),
}

/**
 * Non-PII diagnostic metadata attached to bug reports and feedback.
 * Never includes email, uid, display name, household name, or invite codes.
 */
data class FeedbackDiagnostics(
    val appVersion: String,
    val buildNumber: String,
    val platform: String,
    val osVersion: String,
    val screen: String,
    val themeMode: String,
) {
    fun formattedBlock(): String = buildString {
        appendLine("App: SEMI $appVersion ($buildNumber)")
        appendLine("Platform: $platform ($osVersion)")
        appendLine("Screen: $screen")
        append("Theme: $themeMode")
    }

    fun compactSummary(): String = "$platform $osVersion • v$appVersion ($buildNumber) • $screen • $themeMode"
}

data class FeedbackDraft(
    val category: FeedbackCategory,
    val area: FeedbackArea,
    val summary: String,
    val details: String,
    val hasScreenshot: Boolean,
    val diagnostics: FeedbackDiagnostics,
)

object FeedbackLinkBuilder {
    const val SUPPORT_EMAIL = "support@aktiadi.id"
    const val GITHUB_NEW_ISSUE_BASE = "https://github.com/esqi/SEMI/issues/new"
    const val WEB_FEEDBACK_URL = "https://semi.aktiadi.id/feedback"
    const val MAX_SUMMARY_BYTES = 160
    const val MAX_DETAILS_BYTES = 2000
    internal const val MAX_URL_LENGTH = 3800

    fun validate(summary: String, details: String): String? {
        val cleanSummary = summary.trim()
        if (cleanSummary.isEmpty()) {
            return "Please enter a short summary."
        }
        if (cleanSummary.encodeToByteArray().size > MAX_SUMMARY_BYTES) {
            return "Summary must be at most $MAX_SUMMARY_BYTES UTF-8 bytes."
        }
        if (details.trim().encodeToByteArray().size > MAX_DETAILS_BYTES) {
            return "Details must be at most $MAX_DETAILS_BYTES UTF-8 bytes."
        }
        return null
    }

    fun buildEmailSubject(draft: FeedbackDraft): String {
        val singleLine = sanitizeSingleLine(draft.summary).take(120)
        return "${draft.category.subjectPrefix} ${draft.area.displayLabel}: $singleLine"
    }

    fun buildEmailBody(draft: FeedbackDraft): String = buildString {
        appendLine("Category: ${draft.category.displayLabel}")
        appendLine("Area: ${draft.area.displayLabel}")
        appendLine("Summary: ${sanitizeSingleLine(draft.summary)}")
        appendLine()
        val cleanDetails = draft.details.trim()
        appendLine("Details:")
        appendLine(if (cleanDetails.isNotEmpty()) cleanDetails else "(none provided)")
        if (draft.hasScreenshot) {
            appendLine()
            appendLine("Screenshot: Attached (compressed <= 150 KB JPEG).")
        }
        appendLine()
        appendLine("--- Diagnostics (No Personal Info) ---")
        append(draft.diagnostics.formattedBlock())
    }

    fun buildMailtoUrl(
        draft: FeedbackDraft,
        recipient: String = SUPPORT_EMAIL,
    ): String {
        val subject = percentEncodeUtf8(buildEmailSubject(draft))
        val body = percentEncodeUtf8(buildEmailBody(draft))
        return "mailto:$recipient?subject=$subject&body=$body"
    }

    fun buildGitHubIssueUrl(draft: FeedbackDraft): String {
        val cleanSummary = sanitizeSingleLine(draft.summary).take(120)
        val titlePrefix = when (draft.category) {
            FeedbackCategory.BUG -> "[Bug]: "
            FeedbackCategory.IDEA -> "[Idea]: "
            FeedbackCategory.OTHER -> "[Feedback]: "
        }
        val bodyFieldId = when (draft.category) {
            FeedbackCategory.BUG -> "description"
            FeedbackCategory.IDEA -> "idea"
            FeedbackCategory.OTHER -> "details"
        }
        val initialDetails = buildString {
            val cleanDetails = draft.details.trim()
            append(if (cleanDetails.isNotEmpty()) cleanDetails else cleanSummary)
            if (draft.hasScreenshot) {
                append("\n\n*(Please attach your screenshot below before submitting.)*")
            }
        }
        val versionLabel = "${draft.diagnostics.appVersion} (${draft.diagnostics.buildNumber})"
        val baseParams = listOf(
            "template" to draft.category.githubTemplate,
            "labels" to "${draft.category.githubLabel},tester-feedback",
            "title" to "$titlePrefix$cleanSummary",
            "area" to draft.area.displayLabel,
            "platform" to draft.diagnostics.platform,
            "app_version" to versionLabel,
            "diagnostics" to draft.diagnostics.formattedBlock(),
        )
        val baseQuery = baseParams.joinToString("&") { (k, v) -> "$k=${percentEncodeUtf8(v)}" }
        val prefix = "$GITHUB_NEW_ISSUE_BASE?$baseQuery&$bodyFieldId="
        val remaining = (MAX_URL_LENGTH - prefix.length).coerceAtLeast(0)
        var encodedDetails = percentEncodeUtf8(initialDetails)
        if (encodedDetails.length > remaining) {
            encodedDetails = truncatePercentEncoded(encodedDetails, remaining)
        }
        return prefix + encodedDetails
    }

    fun buildCopyableMarkdown(draft: FeedbackDraft): String = buildString {
        appendLine("## ${draft.category.subjectPrefix} ${sanitizeSingleLine(draft.summary)}")
        appendLine("- **Area:** ${draft.area.displayLabel}")
        appendLine("- **Platform:** ${draft.diagnostics.platform} (${draft.diagnostics.osVersion})")
        appendLine("- **App:** SEMI ${draft.diagnostics.appVersion} (${draft.diagnostics.buildNumber})")
        appendLine("- **Screen:** ${draft.diagnostics.screen}")
        appendLine("- **Theme:** ${draft.diagnostics.themeMode}")
        if (draft.hasScreenshot) {
            appendLine("- **Screenshot:** Ready to attach")
        }
        appendLine()
        appendLine("### Details")
        val cleanDetails = draft.details.trim()
        append(if (cleanDetails.isNotEmpty()) cleanDetails else "(none provided)")
    }

    private fun sanitizeSingleLine(value: String): String =
        value.replace("\r", " ").replace("\n", " ").replace(Regex("\\s+"), " ").trim()

    internal fun truncatePercentEncoded(encoded: String, maxLen: Int): String {
        if (encoded.length <= maxLen) return encoded
        var cut = maxLen
        // Never split a %XX triplet.
        if (cut >= 1 && encoded[cut - 1] == '%') cut -= 1
        else if (cut >= 2 && encoded[cut - 2] == '%') cut -= 2
        // Only step back when the cut actually lands inside a multi-byte UTF-8 continuation sequence (%80..%BF).
        if (isPercentContinuation(encoded, cut)) {
            while (cut >= 3 && isPercentContinuation(encoded, cut - 3)) {
                cut -= 3
            }
            if (cut >= 3 && isPercentLeadByte(encoded, cut - 3)) {
                cut -= 3
            }
        }
        return encoded.substring(0, cut.coerceAtLeast(0))
    }

    private fun isPercentContinuation(encoded: String, index: Int): Boolean {
        if (index < 0 || index + 2 >= encoded.length || encoded[index] != '%') return false
        val hi = encoded[index + 1].uppercaseChar()
        return hi == '8' || hi == '9' || hi == 'A' || hi == 'B'
    }

    private fun isPercentLeadByte(encoded: String, index: Int): Boolean {
        if (index < 0 || index + 2 >= encoded.length || encoded[index] != '%') return false
        val hi = encoded[index + 1].uppercaseChar()
        return hi == 'C' || hi == 'D' || hi == 'E' || hi == 'F'
    }

    fun percentEncodeUtf8(value: String): String {
        val hex = "0123456789ABCDEF"
        val bytes = value.encodeToByteArray()
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val u = b.toInt() and 0xFF
                val isUnreserved = (u in 'A'.code..'Z'.code) ||
                    (u in 'a'.code..'z'.code) ||
                    (u in '0'.code..'9'.code) ||
                    u == '-'.code ||
                    u == '_'.code ||
                    u == '.'.code ||
                    u == '~'.code
                if (isUnreserved) {
                    append(u.toChar())
                } else {
                    append('%')
                    append(hex[u ushr 4])
                    append(hex[u and 0x0F])
                }
            }
        }
    }
}
