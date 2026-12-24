package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy
import kotlin.math.max

@Composable
actual fun rememberPhotoPickerLauncher(
    onPhotoSelected: (compressedJpeg: ByteArray) -> Unit,
    onError: (String) -> Unit,
): PhotoPickerLauncher = remember {
    object : PhotoPickerLauncher {
        override fun launchGallery() {
            // Wired to PHPickerViewController in SEMI-9 / SEMI-10 once running in Xcode.
            onError("Gallery picker requires iOS host integration")
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
actual suspend fun compressToJpeg(
    bytes: ByteArray,
    maxBytes: Int,
    maxDimensionPx: Int,
): ByteArray = withContext(Dispatchers.Default) {
    require(bytes.isNotEmpty()) { "Image bytes must not be empty" }
    require(maxBytes > 0) { "maxBytes must be positive" }
    require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }

    val nsData = bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.toULong())
    }
    val original = UIImage.imageWithData(nsData)
        ?: throw IllegalArgumentException("Unable to decode image data")

    val (origW, origH) = original.size.useContents { width to height }
    val largestSide = max(origW, origH)
    val resized = if (largestSide > maxDimensionPx && largestSide > 0.0) {
        val scale = maxDimensionPx.toDouble() / largestSide
        val targetW = (origW * scale).coerceAtLeast(1.0)
        val targetH = (origH * scale).coerceAtLeast(1.0)
        val renderer = UIGraphicsImageRenderer(size = CGSizeMake(targetW, targetH))
        renderer.imageWithActions {
            original.drawInRect(CGRectMake(0.0, 0.0, targetW, targetH))
        }
    } else {
        original
    }

    var quality = 0.85
    var lastSize = 0
    while (quality >= 0.25) {
        val data = UIImageJPEGRepresentation(resized, quality)
            ?: throw IllegalArgumentException("Unable to encode JPEG data")
        lastSize = data.length.toInt()
        if (lastSize <= maxBytes) {
            val out = ByteArray(lastSize)
            if (out.isNotEmpty()) {
                out.usePinned { pinned ->
                    memcpy(pinned.addressOf(0), data.bytes, data.length)
                }
            }
            return@withContext out
        }
        quality -= 0.1
    }

    throw IllegalArgumentException(
        "Image could not be compressed below $maxBytes bytes (got $lastSize bytes)",
    )
}
