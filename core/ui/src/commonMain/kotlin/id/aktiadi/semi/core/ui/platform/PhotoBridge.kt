package id.aktiadi.semi.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import id.aktiadi.semi.core.domain.PhotoStorage

/**
 * Thin native bridge for gallery/camera capture and <= 150 KB JPEG compression.
 */
interface PhotoPickerLauncher {
    fun launchGallery()
    fun launchCamera()
}

const val DEFAULT_MAX_PHOTO_DIMENSION_PX = 1600

@Composable
expect fun rememberPhotoPickerLauncher(
    onPhotoSelected: (compressedJpeg: ByteArray) -> Unit,
    onError: (String) -> Unit = {},
): PhotoPickerLauncher

expect suspend fun compressToJpeg(
    bytes: ByteArray,
    maxBytes: Int = PhotoStorage.MAX_CLIENT_BYTES,
    maxDimensionPx: Int = DEFAULT_MAX_PHOTO_DIMENSION_PX,
): ByteArray

expect fun decodeImageBitmap(bytes: ByteArray): ImageBitmap?
