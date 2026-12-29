package id.aktiadi.semi.core.ui.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.max

private const val MAX_RAW_IMAGE_BYTES = 20 * 1024 * 1024 // 20 MiB
private const val MAX_SOURCE_DIMENSION_PX = 12_000
private const val MAX_DISPLAY_DIMENSION_PX = 2_048

private fun InputStream.readBytesLimited(maxBytes: Int): ByteArray {
    val buffer = ByteArray(8 * 1024)
    val out = ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = read(buffer)
        if (read == -1) break
        total += read
        if (total > maxBytes) {
            throw IllegalArgumentException("Selected image exceeds maximum allowed size.")
        }
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

@Composable
actual fun rememberPhotoPickerLauncher(
    onPhotoSelected: (compressedJpeg: ByteArray) -> Unit,
    onError: (String) -> Unit,
): PhotoPickerLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestOnSelected by rememberUpdatedState(onPhotoSelected)
    val latestOnError by rememberUpdatedState(onError)
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        AppLockController.endExternalFlow("photo_gallery")
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val compressed = withContext(Dispatchers.IO) {
                    val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytesLimited(MAX_RAW_IMAGE_BYTES) }
                        ?: throw IllegalArgumentException("Unable to read selected image")
                    compressToJpeg(raw)
                }
                latestOnSelected(compressed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                latestOnError(e.message ?: "Failed to process image")
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        AppLockController.endExternalFlow("photo_camera")
        val path = pendingCameraPath
        pendingCameraPath = null
        if (path == null) return@rememberLauncherForActivityResult
        val file = File(path)
        if (!success) {
            try {
                file.delete()
            } catch (_: Exception) {
                // Best-effort temp cleanup.
            }
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val compressed = withContext(Dispatchers.IO) {
                    val raw = file.inputStream().use { it.readBytesLimited(MAX_RAW_IMAGE_BYTES) }
                    compressToJpeg(raw)
                }
                latestOnSelected(compressed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                latestOnError(e.message ?: "Failed to process camera photo")
            } finally {
                withContext(Dispatchers.IO) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    return remember(context, galleryPicker, cameraLauncher) {
        object : PhotoPickerLauncher {
            override fun launchGallery() {
                AppLockController.beginExternalFlow("photo_gallery")
                try {
                    galleryPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                } catch (e: Exception) {
                    AppLockController.endExternalFlow("photo_gallery")
                    latestOnError(e.message ?: "Gallery is unavailable on this device")
                }
            }

            override fun launchCamera() {
                var tempFile: File? = null
                var flowStarted = false
                try {
                    val dir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
                    tempFile = File.createTempFile("semi_photo_", ".jpg", dir)
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        tempFile,
                    )
                    pendingCameraPath = tempFile.absolutePath
                    AppLockController.beginExternalFlow("photo_camera")
                    flowStarted = true
                    cameraLauncher.launch(uri)
                } catch (e: Exception) {
                    if (flowStarted) AppLockController.endExternalFlow("photo_camera")
                    pendingCameraPath = null
                    try {
                        tempFile?.delete()
                    } catch (_: Exception) {
                        // Best-effort temp cleanup.
                    }
                    latestOnError(e.message ?: "Camera is unavailable on this device")
                }
            }
        }
    }
}

actual suspend fun compressToJpeg(
    bytes: ByteArray,
    maxBytes: Int,
    maxDimensionPx: Int,
): ByteArray = withContext(Dispatchers.Default) {
    require(bytes.isNotEmpty()) { "Image bytes must not be empty" }
    require(bytes.size <= MAX_RAW_IMAGE_BYTES) { "Selected image exceeds maximum allowed size" }
    require(maxBytes > 0) { "maxBytes must be positive" }
    require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val rawW = bounds.outWidth
    val rawH = bounds.outHeight
    if (rawW <= 0 || rawH <= 0) {
        throw IllegalArgumentException("Unable to decode image dimensions")
    }
    if (rawW > MAX_SOURCE_DIMENSION_PX || rawH > MAX_SOURCE_DIMENSION_PX) {
        throw IllegalArgumentException("Image dimensions are too large to process safely")
    }

    var sampleSize = 1
    while (max(rawW / sampleSize, rawH / sampleSize) > maxDimensionPx * 2) {
        sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        ?: throw IllegalArgumentException("Unable to decode image bitmap")

    var working = decoded
    try {
        working = applyExifOrientationAndScale(working, bytes, maxDimensionPx)
        val candidateDims = listOf(maxDimensionPx, 1280, 1024, 800)
            .filter { it <= maxDimensionPx }
            .distinct()
        val out = ByteArrayOutputStream()
        for (dim in candidateDims) {
            val largestSide = max(working.width, working.height)
            if (largestSide > dim) {
                val scale = dim.toFloat() / largestSide.toFloat()
                val targetW = (working.width * scale).toInt().coerceAtLeast(1)
                val targetH = (working.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(working, targetW, targetH, true)
                if (scaled !== working) {
                    working.recycle()
                    working = scaled
                }
            }

            var quality = 85
            while (quality >= 25) {
                out.reset()
                working.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (out.size() <= maxBytes) {
                    return@withContext out.toByteArray()
                }
                quality -= 10
            }
        }

        throw IllegalArgumentException(
            "Image could not be compressed below $maxBytes bytes (got ${out.size()} bytes)",
        )
    } finally {
        if (!working.isRecycled) working.recycle()
    }
}

private fun applyExifOrientationAndScale(bitmap: Bitmap, bytes: ByteArray, maxDimensionPx: Int): Bitmap {
    val orientation = try {
        ExifInterface(ByteArrayInputStream(bytes))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val matrix = Matrix()
    val hasExifTransform = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> { matrix.postRotate(90f); true }
        ExifInterface.ORIENTATION_ROTATE_180 -> { matrix.postRotate(180f); true }
        ExifInterface.ORIENTATION_ROTATE_270 -> { matrix.postRotate(270f); true }
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> { matrix.postScale(-1f, 1f); true }
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> { matrix.postScale(1f, -1f); true }
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
            true
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
            true
        }
        else -> false
    }
    val largestSide = max(bitmap.width, bitmap.height)
    val needsScale = largestSide > maxDimensionPx
    if (!hasExifTransform && !needsScale) return bitmap
    if (needsScale) {
        val scale = maxDimensionPx.toFloat() / largestSide.toFloat()
        matrix.postScale(scale, scale)
    }
    val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (transformed !== bitmap) {
        bitmap.recycle()
    }
    return transformed
}

actual fun decodeImageBitmap(bytes: ByteArray): ImageBitmap? {
    if (bytes.isEmpty() || bytes.size > MAX_RAW_IMAGE_BYTES) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0 || rawW > MAX_SOURCE_DIMENSION_PX || rawH > MAX_SOURCE_DIMENSION_PX) {
            return null
        }
        var sampleSize = 1
        while (max(rawW / sampleSize, rawH / sampleSize) > MAX_DISPLAY_DIMENSION_PX) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
