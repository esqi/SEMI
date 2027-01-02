package id.aktiadi.semi.core.ui.platform

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import id.aktiadi.semi.core.model.FeedbackDiagnostics
import java.io.File

private const val FEEDBACK_ATTACHMENTS_DIR = "feedback_attachments"
private const val STALE_ATTACHMENT_MAX_AGE_MS = 60 * 60 * 1000L

@Composable
actual fun rememberFeedbackActions(
    screen: String,
    themeMode: String,
): PlatformFeedbackActions {
    val context = LocalContext.current
    val (appVersion, buildNumber) = remember(context) { readAndroidAppVersion(context) }
    val diagnostics = remember(appVersion, buildNumber, screen, themeMode) {
        FeedbackDiagnostics(
            appVersion = appVersion,
            buildNumber = buildNumber,
            platform = "Android",
            osVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            screen = screen,
            themeMode = themeMode,
        )
    }
    return remember(context, diagnostics) {
        PlatformFeedbackActions(
            diagnostics = diagnostics,
            sendEmail = { recipient, subject, body, screenshotJpeg ->
                launchAndroidFeedbackEmail(context, recipient, subject, body, screenshotJpeg)
            },
            copyToClipboard = { text ->
                copyAndroidText(context, text)
            },
        )
    }
}

private fun readAndroidAppVersion(context: Context): Pair<String, String> = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val versionName = info.versionName?.takeIf { it.isNotBlank() } ?: "0.1.0"
    val versionCode = info.longVersionCode.toString()
    versionName to versionCode
} catch (_: Exception) {
    "0.1.0" to "1"
}

private fun launchAndroidFeedbackEmail(
    context: Context,
    recipient: String,
    subject: String,
    body: String,
    screenshotJpeg: ByteArray?,
): Boolean {
    val activity = context.findFeedbackActivity()
    val launcher = activity ?: context
    return if (screenshotJpeg != null && screenshotJpeg.isNotEmpty()) {
        val uri = writeFeedbackScreenshot(context, screenshotJpeg) ?: return false
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("feedback_screenshot", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Send Feedback").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (activity == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startSafely(launcher, chooser)
    } else {
        val mailtoIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            if (activity == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(launcher, mailtoIntent)) {
            true
        } else {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            val chooser = Intent.createChooser(fallback, "Send Feedback").apply {
                if (activity == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startSafely(launcher, chooser)
        }
    }
}

private fun writeFeedbackScreenshot(context: Context, bytes: ByteArray): Uri? = try {
    val dir = File(context.cacheDir, FEEDBACK_ATTACHMENTS_DIR).apply { val _ = mkdirs() }
    val cutoff = System.currentTimeMillis() - STALE_ATTACHMENT_MAX_AGE_MS
    dir.listFiles()?.forEach { old ->
        if (old.isFile && old.lastModified() < cutoff) {
            val _ = old.delete()
        }
    }
    val file = File(dir, "semi-feedback-${System.currentTimeMillis()}.jpg")
    file.writeBytes(bytes)
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
} catch (_: Exception) {
    null
}

private fun startSafely(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

private fun copyAndroidText(context: Context, text: String): Boolean = try {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    manager.setPrimaryClip(ClipData.newPlainText("SEMI Feedback", text))
    true
} catch (_: Exception) {
    false
}

private tailrec fun Context.findFeedbackActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findFeedbackActivity()
    else -> null
}
