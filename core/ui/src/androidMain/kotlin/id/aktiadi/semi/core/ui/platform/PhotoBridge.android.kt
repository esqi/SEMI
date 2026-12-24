package id.aktiadi.semi.core.ui.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

@Composable
actual fun rememberPhotoPickerLauncher(
    onPhotoSelected: (compressedJpeg: ByteArray) -> Unit,
    onError: (String) -> Unit,
): PhotoPickerLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestOnSelected by rememberUpdatedState(onPhotoSelected)
    val latestOnError by rememberUpdatedState(onError)

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val compressed = withContext(Dispatchers.IO) {
                    val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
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
    return remember(picker) {
        object : PhotoPickerLauncher {
            override fun launchGallery() {
                picker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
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
    require(maxBytes > 0) { "maxBytes must be positive" }
    require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val rawW = bounds.outWidth
    val rawH = bounds.outHeight
    if (rawW <= 0 || rawH <= 0) {
        throw IllegalArgumentException("Unable to decode image dimensions")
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
        val largestSide = max(working.width, working.height)
        if (largestSide > maxDimensionPx) {
            val scale = maxDimensionPx.toFloat() / largestSide.toFloat()
            val targetW = (working.width * scale).toInt().coerceAtLeast(1)
            val targetH = (working.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(working, targetW, targetH, true)
            if (scaled !== working) {
                working.recycle()
                working = scaled
            }
        }

        val out = ByteArrayOutputStream()
        var quality = 85
        while (quality >= 25) {
            out.reset()
            working.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= maxBytes) {
                return@withContext out.toByteArray()
            }
            quality -= 10
        }

        throw IllegalArgumentException(
            "Image could not be compressed below $maxBytes bytes (got ${out.size()} bytes)",
        )
    } finally {
        working.recycle()
    }
}
