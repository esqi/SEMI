package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType

/**
 * Spark-compatible photo storage abstraction.
 * Phase 1 stores compressed <= 150 KB JPEG/WebP blobs inside Firestore `photoBlobs`.
 */
interface PhotoStorage {
    suspend fun savePhoto(
        householdId: HouseholdId,
        ownerType: PhotoOwnerType,
        ownerEntityId: String,
        mimeType: String,
        bytes: ByteArray,
    ): AppResult<PhotoId>

    suspend fun getPhoto(householdId: HouseholdId, photoId: PhotoId): AppResult<ByteArray>

    suspend fun deletePhoto(householdId: HouseholdId, photoId: PhotoId): AppResult<Unit>

    companion object {
        const val MAX_CLIENT_BYTES = 153_600 // 150 KB target (rules hard cap is 160 KB / 163,840 bytes)
    }
}
