package id.aktiadi.semi.core.data.firebase

import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.FieldValue
import com.google.firebase.serialization.setData
import dev.gitlive.firebase.firestore.DocumentReference
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal actual suspend fun writeNativePhotoBlob(
    docRef: DocumentReference,
    ownerEntityType: String,
    ownerEntityId: String,
    mimeType: String,
    bytes: ByteArray,
    createdBy: String,
) {
    val payload = mapOf<String, Any>(
        "ownerEntityType" to ownerEntityType,
        "ownerEntityId" to ownerEntityId,
        "mimeType" to mimeType,
        "byteSize" to bytes.size,
        "data" to Blob.fromBytes(bytes),
        "createdBy" to createdBy,
        "createdAt" to FieldValue.serverTimestamp(),
    )
    suspendCancellableCoroutine { cont ->
        docRef.compat.setData(payload)
            .addOnSuccessListener { if (cont.isActive) cont.resume(Unit) }
            .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
    }
}

internal actual suspend fun readNativePhotoBlob(
    docRef: DocumentReference,
): ByteArray? = suspendCancellableCoroutine { cont ->
    docRef.compat.get()
        .addOnSuccessListener { snapshot ->
            if (!cont.isActive) return@addOnSuccessListener
            if (!snapshot.exists()) {
                cont.resume(null)
            } else {
                cont.resume(snapshot.getBlob("data")?.toBytes())
            }
        }
        .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
}
