package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.interpretObjCPointerOrNull
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSNumber
import platform.Foundation.dataWithBytes
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.math.max

private const val MAX_RAW_IMAGE_BYTES = 20L * 1024L * 1024L
private const val MAX_SOURCE_DIMENSION_PX = 12_000
private const val MAX_DISPLAY_DIMENSION_PX = 2_048

private val activePickerDelegates = mutableSetOf<NSObject>()

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberPhotoPickerLauncher(
    onPhotoSelected: (compressedJpeg: ByteArray) -> Unit,
    onError: (String) -> Unit,
): PhotoPickerLauncher {
    val scope = rememberCoroutineScope()
    val latestOnSelected by rememberUpdatedState(onPhotoSelected)
    val latestOnError by rememberUpdatedState(onError)

    return remember {
        fun handleUiImage(image: UIImage) {
            scope.launch {
                try {
                    val compressed = withContext(Dispatchers.Default) {
                        val rawData = UIImageJPEGRepresentation(image, 0.9)
                            ?: throw IllegalArgumentException("Unable to encode selected image")
                        compressToJpeg(rawData.toByteArray())
                    }
                    latestOnSelected(compressed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    latestOnError(e.message ?: "Failed to process image")
                }
            }
        }

        object : PhotoPickerLauncher {
            override fun launchGallery() {
                val presenter = findTopViewController()
                if (presenter == null) {
                    latestOnError("Unable to present gallery picker")
                    return
                }
                val config = PHPickerConfiguration().apply {
                    selectionLimit = 1
                    filter = PHPickerFilter.imagesFilter()
                }
                val picker = PHPickerViewController(configuration = config)
                val delegate = object : NSObject(), PHPickerViewControllerDelegateProtocol {
                    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                        picker.dismissViewControllerAnimated(true, completion = null)
                        activePickerDelegates.remove(this)
                        AppLockController.endExternalFlow("photo_gallery")
                        val first = didFinishPicking.firstOrNull() as? PHPickerResult ?: return
                        val provider = first.itemProvider
                        if (!provider.hasItemConformingToTypeIdentifier("public.image")) {
                            latestOnError("Selected item is not a supported image.")
                            return
                        }
                        provider.loadDataRepresentationForTypeIdentifier("public.image") { data, err ->
                            if (err != null) {
                                scope.launch { latestOnError(err.localizedDescription) }
                                return@loadDataRepresentationForTypeIdentifier
                            }
                            if (data == null) return@loadDataRepresentationForTypeIdentifier
                            scope.launch {
                                try {
                                    val compressed = withContext(Dispatchers.Default) {
                                        compressToJpeg(data.toByteArray())
                                    }
                                    latestOnSelected(compressed)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    latestOnError(e.message ?: "Failed to process image")
                                }
                            }
                        }
                    }
                }
                if (presenter.presentedViewController != null) {
                    latestOnError("Another picker is already open.")
                    return
                }
                activePickerDelegates.add(delegate)
                picker.delegate = delegate
                AppLockController.beginExternalFlow("photo_gallery")
                presenter.presentViewController(picker, animated = true, completion = null)
            }

            override fun launchCamera() {
                if (!UIImagePickerController.isSourceTypeAvailable(
                        UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera,
                    )
                ) {
                    latestOnError("Camera is not available on this device.")
                    return
                }
                val presenter = findTopViewController()
                if (presenter == null) {
                    latestOnError("Unable to present camera")
                    return
                }
                val picker = UIImagePickerController().apply {
                    sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
                    allowsEditing = false
                }
                val delegate = object : NSObject(),
                    UIImagePickerControllerDelegateProtocol,
                    UINavigationControllerDelegateProtocol {
                    override fun imagePickerController(
                        picker: UIImagePickerController,
                        didFinishPickingMediaWithInfo: Map<Any?, *>,
                    ) {
                        picker.dismissViewControllerAnimated(true, completion = null)
                        activePickerDelegates.remove(this)
                        AppLockController.endExternalFlow("photo_camera")
                        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
                            ?: return
                        handleUiImage(image)
                    }

                    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                        picker.dismissViewControllerAnimated(true, completion = null)
                        activePickerDelegates.remove(this)
                        AppLockController.endExternalFlow("photo_camera")
                    }
                }
                if (presenter.presentedViewController != null) {
                    latestOnError("Another picker is already open.")
                    return
                }
                activePickerDelegates.add(delegate)
                picker.delegate = delegate
                AppLockController.beginExternalFlow("photo_camera")
                presenter.presentViewController(picker, animated = true, completion = null)
            }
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
    require(bytes.size.toLong() <= MAX_RAW_IMAGE_BYTES) { "Selected image exceeds maximum allowed size" }
    require(maxBytes > 0) { "maxBytes must be positive" }
    require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }

    val nsData = bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.toULong())
    }
    val dims = readImagePixelDimensions(nsData)
        ?: throw IllegalArgumentException("Unable to decode image dimensions")
    if (dims.first > MAX_SOURCE_DIMENSION_PX || dims.second > MAX_SOURCE_DIMENSION_PX) {
        throw IllegalArgumentException("Image dimensions are too large to process safely")
    }
    val candidateDims = listOf(maxDimensionPx, 1280, 1024, 800)
        .filter { it <= maxDimensionPx }
        .distinct()
    var lastSize = 0
    for (dim in candidateDims) {
        val encoded = autoreleasepool {
            val resized = createDownsampledUiImage(nsData, dim)
                ?: UIImage.imageWithData(nsData)?.let { original ->
                    val (origW, origH) = original.size.useContents { width to height }
                    val largestSide = max(origW, origH)
                    if (largestSide > dim && largestSide > 0.0) {
                        val scale = dim.toDouble() / largestSide
                        val targetW = (origW * scale).coerceAtLeast(1.0)
                        val targetH = (origH * scale).coerceAtLeast(1.0)
                        val renderer = UIGraphicsImageRenderer(size = CGSizeMake(targetW, targetH))
                        renderer.imageWithActions {
                            original.drawInRect(CGRectMake(0.0, 0.0, targetW, targetH))
                        }
                    } else {
                        original
                    }
                }
                ?: throw IllegalArgumentException("Unable to decode image data")

            var hit: ByteArray? = null
            for (qualityPercent in 85 downTo 25 step 10) {
                autoreleasepool {
                    val data = UIImageJPEGRepresentation(resized, qualityPercent / 100.0)
                        ?: throw IllegalArgumentException("Unable to encode JPEG data")
                    lastSize = data.length.toInt()
                    if (lastSize <= maxBytes && hit == null) {
                        hit = data.toByteArray()
                    }
                }
                if (hit != null) break
            }
            hit
        }
        if (encoded != null) return@withContext encoded
    }

    throw IllegalArgumentException(
        "Image could not be compressed below $maxBytes bytes (got $lastSize bytes)",
    )
}

@OptIn(ExperimentalForeignApi::class)
actual fun decodeImageBitmap(bytes: ByteArray): ImageBitmap? {
    if (bytes.isEmpty() || bytes.size.toLong() > MAX_RAW_IMAGE_BYTES) return null
    return try {
        val nsData = bytes.usePinned { pinned ->
            NSData.dataWithBytes(pinned.addressOf(0), bytes.size.toULong())
        }
        val dims = readImagePixelDimensions(nsData) ?: return null
        if (dims.first > MAX_SOURCE_DIMENSION_PX || dims.second > MAX_SOURCE_DIMENSION_PX) return null
        val displayBytes = if (max(dims.first, dims.second) > MAX_DISPLAY_DIMENSION_PX) {
            val downsampled = createDownsampledUiImage(nsData, MAX_DISPLAY_DIMENSION_PX) ?: return null
            UIImageJPEGRepresentation(downsampled, 0.9)?.toByteArray() ?: return null
        } else {
            bytes
        }
        SkiaImage.makeFromEncoded(displayBytes).toComposeImageBitmap()
    } catch (_: Exception) {
        null
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun readImagePixelDimensions(nsData: NSData): Pair<Int, Int>? {
    val cfData = CFBridgingRetain(nsData) ?: return null
    val source = try {
        CGImageSourceCreateWithData(cfData as CFDataRef, null)
    } finally {
        CFRelease(cfData)
    } ?: return null
    try {
        val propsRef = CGImageSourceCopyPropertiesAtIndex(source, 0u, null) ?: return null
        try {
            val wPtr = CFDictionaryGetValue(propsRef, kCGImagePropertyPixelWidth) ?: return null
            val hPtr = CFDictionaryGetValue(propsRef, kCGImagePropertyPixelHeight) ?: return null
            val w = interpretObjCPointerOrNull<NSNumber>(wPtr.rawValue)?.intValue ?: return null
            val h = interpretObjCPointerOrNull<NSNumber>(hPtr.rawValue)?.intValue ?: return null
            if (w <= 0 || h <= 0) return null
            return w to h
        } finally {
            CFRelease(propsRef)
        }
    } finally {
        CFRelease(source)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun createDownsampledUiImage(nsData: NSData, maxDimensionPx: Int): UIImage? {
    val cfData = CFBridgingRetain(nsData) ?: return null
    val source = try {
        CGImageSourceCreateWithData(cfData as CFDataRef, null)
    } finally {
        CFRelease(cfData)
    } ?: return null
    try {
        val alwaysKey = CFBridgingRelease(CFRetain(kCGImageSourceCreateThumbnailFromImageAlways))
        val transformKey = CFBridgingRelease(CFRetain(kCGImageSourceCreateThumbnailWithTransform))
        val maxSizeKey = CFBridgingRelease(CFRetain(kCGImageSourceThumbnailMaxPixelSize))
        val opts = mapOf<Any?, Any?>(
            alwaysKey to true,
            transformKey to true,
            maxSizeKey to maxDimensionPx,
        )
        val cfOpts = CFBridgingRetain(opts) ?: return null
        val cgImage = try {
            CGImageSourceCreateThumbnailAtIndex(source, 0u, cfOpts as CFDictionaryRef)
        } finally {
            CFRelease(cfOpts)
        } ?: return null
        return try {
            UIImage.imageWithCGImage(cgImage)
        } finally {
            CFRelease(cgImage)
        }
    } finally {
        CFRelease(source)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val sizeLong = length.toLong()
    require(sizeLong in 0L..MAX_RAW_IMAGE_BYTES) { "Selected image exceeds maximum allowed size" }
    val size = sizeLong.toInt()
    val out = ByteArray(size)
    if (out.isNotEmpty()) {
        out.usePinned { pinned ->
            memcpy(pinned.addressOf(0), this.bytes, this.length)
        }
    }
    return out
}

private fun findTopViewController(): UIViewController? {
    val keyWindow = UIApplication.sharedApplication.connectedScenes
        .filterIsInstance<UIWindowScene>()
        .flatMap { it.windows.filterIsInstance<UIWindow>() }
        .firstOrNull { it.isKeyWindow() }
        ?: return null
    var top = keyWindow.rootViewController ?: return null
    while (top.presentedViewController != null) {
        top = top.presentedViewController!!
    }
    return top
}
