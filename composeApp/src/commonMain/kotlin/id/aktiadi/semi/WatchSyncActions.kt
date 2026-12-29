package id.aktiadi.semi

import id.aktiadi.semi.core.domain.WatchActionRunner
import id.aktiadi.semi.core.model.WatchActionAck
import id.aktiadi.semi.core.model.WatchSyncCodec
import id.aktiadi.semi.core.ui.platform.WatchSyncBridge
import org.koin.mp.KoinPlatformTools

/**
 * Thin Koin-backed entrypoint for Android Wear OS WearableListenerService and iOS WatchConnectivity.
 */
object WatchSyncActions {
    private fun runner(): WatchActionRunner? =
        KoinPlatformTools.defaultContext().getOrNull()?.getOrNull<WatchActionRunner>()

    fun cachedSnapshotJson(): String? = WatchSyncBridge.loadSnapshotJson()

    suspend fun handleCommandJson(commandJson: String, platform: String): String {
        val command = WatchSyncCodec.decodeCommand(commandJson)
            ?: return WatchSyncCodec.encodeAck(
                WatchActionAck(
                    requestId = "",
                    success = false,
                    message = "Invalid watch command.",
                ),
            )
        val ack = runner()?.handleCommand(command, platform)
            ?: WatchActionAck(
                requestId = command.requestId,
                success = false,
                message = "Open SEMI on your phone to initialize.",
            )
        return WatchSyncCodec.encodeAck(ack)
    }
}
