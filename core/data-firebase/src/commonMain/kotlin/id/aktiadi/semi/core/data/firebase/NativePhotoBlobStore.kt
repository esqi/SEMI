package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.firestore.DocumentReference

/**
 * Native Firestore Blob/NSData adapter so `data` is persisted as Firestore `bytes`
 * (satisfying `firestore.rules` `data.data is bytes`), rather than a JSON/array list.
 */
internal expect suspend fun writeNativePhotoBlob(
    docRef: DocumentReference,
    ownerEntityType: String,
    ownerEntityId: String,
    mimeType: String,
    bytes: ByteArray,
    createdBy: String,
)

internal expect suspend fun readNativePhotoBlob(
    docRef: DocumentReference,
): ByteArray?
