package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import id.aktiadi.semi.core.model.FeedbackDiagnostics
import id.aktiadi.semi.core.model.FeedbackLinkBuilder
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.UIKit.UIPasteboard
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberFeedbackActions(
    screen: String,
    themeMode: String,
): PlatformFeedbackActions {
    val diagnostics = remember(screen, themeMode) {
        val info = NSBundle.mainBundle.infoDictionary
        val version = (info?.get("CFBundleShortVersionString") as? String)?.takeIf { it.isNotBlank() } ?: "0.1.0"
        val build = (info?.get("CFBundleVersion") as? String)?.takeIf { it.isNotBlank() } ?: "1"
        val device = UIDevice.currentDevice
        FeedbackDiagnostics(
            appVersion = version,
            buildNumber = build,
            platform = "iOS",
            osVersion = "${device.systemName} ${device.systemVersion}",
            screen = screen,
            themeMode = themeMode,
        )
    }
    return remember(diagnostics) {
        PlatformFeedbackActions(
            diagnostics = diagnostics,
            sendEmail = { recipient, subject, body, screenshotJpeg ->
                launchIosFeedback(recipient, subject, body, screenshotJpeg)
            },
            copyToClipboard = { text ->
                UIPasteboard.generalPasteboard.string = text
                true
            },
        )
    }
}

@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
private fun launchIosFeedback(
    recipient: String,
    subject: String,
    body: String,
    screenshotJpeg: ByteArray?,
): Boolean {
    if (screenshotJpeg != null && screenshotJpeg.isNotEmpty()) {
        val nsData = screenshotJpeg.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = screenshotJpeg.size.toULong())
        }
        val fileUrl = NSURL.fileURLWithPath("${NSTemporaryDirectory()}semi-feedback.jpg")
        val wroteFile = nsData.writeToURL(fileUrl, atomically = true)
        val textItem = formatPlainEmailText(recipient, subject, body)
        val items = if (wroteFile) listOf(textItem, fileUrl) else listOf(textItem)
        return presentShareSheet(items)
    }

    val mailtoStr = "mailto:$recipient?subject=${FeedbackLinkBuilder.percentEncodeUtf8(subject)}" +
        "&body=${FeedbackLinkBuilder.percentEncodeUtf8(body)}"
    val mailtoUrl = NSURL.URLWithString(mailtoStr)
    if (mailtoUrl != null) {
        val fallbackText = formatPlainEmailText(recipient, subject, body)
        UIApplication.sharedApplication.openURL(
            url = mailtoUrl,
            options = emptyMap<Any?, Any>(),
            completionHandler = { opened ->
                if (!opened) {
                    dispatch_async(dispatch_get_main_queue()) {
                        val _ = presentShareSheet(listOf(fallbackText))
                    }
                }
            },
        )
        return true
    }
    return presentShareSheet(listOf(formatPlainEmailText(recipient, subject, body)))
}

private fun formatPlainEmailText(recipient: String, subject: String, body: String): String = buildString {
    appendLine("To: $recipient")
    appendLine("Subject: $subject")
    appendLine()
    append(body)
}

@OptIn(ExperimentalForeignApi::class)
private fun presentShareSheet(items: List<Any>): Boolean {
    val rootController = activeTopViewController() ?: return false
    val activityController = UIActivityViewController(
        activityItems = items,
        applicationActivities = null,
    )
    activityController.popoverPresentationController?.let { popover ->
        val sourceView = rootController.view
        if (sourceView != null) {
            popover.sourceView = sourceView
            val midX = sourceView.bounds.useContents { origin.x + size.width / 2.0 }
            val midY = sourceView.bounds.useContents { origin.y + size.height / 2.0 }
            popover.sourceRect = CGRectMake(midX, midY, 1.0, 1.0)
        }
    }
    rootController.presentViewController(activityController, animated = true, completion = null)
    return true
}

private fun activeTopViewController(): UIViewController? {
    val scenes = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>()
    val activeScene = scenes.firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
        ?: scenes.firstOrNull()
    val window = activeScene?.windows
        ?.filterIsInstance<UIWindow>()
        ?.firstOrNull { it.isKeyWindow() }
        ?: activeScene?.windows?.filterIsInstance<UIWindow>()?.firstOrNull()
    var top = window?.rootViewController
    while (top?.presentedViewController != null) {
        top = top.presentedViewController
    }
    return top
}
