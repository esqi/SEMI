package id.aktiadi.semi.watch

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import id.aktiadi.semi.WatchSyncActions
import id.aktiadi.semi.core.model.WatchActionAck
import id.aktiadi.semi.core.model.WatchSyncCodec
import id.aktiadi.semi.core.model.WatchSyncPaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class SemiWearableListenerService : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != WatchSyncPaths.COMMAND_PATH) {
            super.onMessageReceived(messageEvent)
            return
        }
        val rawBytes = messageEvent.data
        if (rawBytes.size > WatchSyncPaths.MAX_COMMAND_BYTES) {
            return
        }
        val sourceNodeId = messageEvent.sourceNodeId
        val payload = String(rawBytes, Charsets.UTF_8)

        // Play Services invokes onMessageReceived on a background binder thread.
        // Executing synchronously with a bounded timeout prevents onDestroy() from cancelling mid-write.
        runBlocking {
            val ackJson = withTimeoutOrNull(COMMAND_TIMEOUT_MS) {
                WatchSyncActions.handleCommandJson(payload, platform = "wear_os")
            } ?: WatchSyncCodec.encodeAck(
                WatchActionAck(
                    requestId = WatchSyncCodec.decodeCommand(payload)?.requestId.orEmpty(),
                    success = false,
                    message = "Sync timed out.",
                ),
            )

            // Guard against Wear OS MessageClient's ~100 KB limit; full snapshot is already pushed via DataClient.
            val wireAckJson = if (ackJson.toByteArray(Charsets.UTF_8).size > WatchSyncPaths.MAX_ACK_BYTES) {
                val decoded = WatchSyncCodec.decodeAck(ackJson)
                if (decoded != null) {
                    WatchSyncCodec.encodeAck(decoded.copy(snapshot = null))
                } else {
                    ackJson
                }
            } else {
                ackJson
            }

            try {
                Wearable.getMessageClient(applicationContext)
                    .sendMessage(sourceNodeId, WatchSyncPaths.ACK_PATH, wireAckJson.toByteArray(Charsets.UTF_8))
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best-effort ack delivery; watch will time out or reconcile on next snapshot.
            }
        }
    }

    private companion object {
        const val COMMAND_TIMEOUT_MS = 8_500L
    }
}
