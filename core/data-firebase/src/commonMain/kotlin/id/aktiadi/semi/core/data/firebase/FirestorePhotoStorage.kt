package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.firestore.FirebaseFirestore
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.model.PhotoOwnerType

/**
 * Spark-compatible PhotoStorage storing compressed <= 150 KB JPEG/WebP blobs
 * in `households/{householdId}/photoBlobs/{photoId}` as native Firestore `bytes`,
 * fetched lazily on tap.
 */
class FirestorePhotoStorage(
    private val firestore: FirebaseFirestore,
    private val sessionManager: SessionManager,
) : PhotoStorage {
    private val supportedMimeTypes = setOf("image/jpeg", "image/webp")

    override suspend fun savePhoto(
        householdId: HouseholdId,
        ownerType: PhotoOwnerType,
        ownerEntityId: String,
        mimeType: String,
        bytes: ByteArray,
    ): AppResult<PhotoId> {
        val uid = sessionManager.currentUserId.value?.value
            ?: return AppResult.Failure(AppError.PermissionDenied("User must be signed in to upload photos"))
        if (householdId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("householdId must not be blank", field = "householdId"))
        }
        if (ownerEntityId.length !in 1..128) {
            return AppResult.Failure(
                AppError.Validation("ownerEntityId must be between 1 and 128 characters", field = "ownerEntityId"),
            )
        }
        if (mimeType !in supportedMimeTypes) {
            return AppResult.Failure(AppError.Validation("Unsupported photo format: $mimeType", field = "mimeType"))
        }
        if (bytes.isEmpty() || bytes.size > PhotoStorage.MAX_CLIENT_BYTES) {
            return AppResult.Failure(
                AppError.Validation(
                    "Photo must be between 1 byte and ${PhotoStorage.MAX_CLIENT_BYTES} bytes",
                    field = "bytes",
                ),
            )
        }
        return runFirebaseCall {
            val docRef = firestore
                .collection("households")
                .document(householdId.value)
                .collection("photoBlobs")
                .document
            writeNativePhotoBlob(
                docRef = docRef,
                ownerEntityType = ownerType.name,
                ownerEntityId = ownerEntityId,
                mimeType = mimeType,
                bytes = bytes,
                createdBy = uid,
            )
            PhotoId(docRef.id)
        }
    }

    override suspend fun getPhoto(householdId: HouseholdId, photoId: PhotoId): AppResult<ByteArray> {
        if (householdId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("householdId must not be blank", field = "householdId"))
        }
        if (photoId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("photoId must not be blank", field = "photoId"))
        }
        return runFirebaseCall {
            val docRef = firestore
                .collection("households")
                .document(householdId.value)
                .collection("photoBlobs")
                .document(photoId.value)
            readNativePhotoBlob(docRef)
                ?: throw IllegalStateException("NOT_FOUND: photo ${photoId.value}")
        }
    }

    override suspend fun deletePhoto(householdId: HouseholdId, photoId: PhotoId): AppResult<Unit> {
        if (householdId.value.isBlank() || photoId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("householdId and photoId must not be blank"))
        }
        return runFirebaseCall {
            firestore
                .collection("households")
                .document(householdId.value)
                .collection("photoBlobs")
                .document(photoId.value)
                .delete()
        }
    }
}
