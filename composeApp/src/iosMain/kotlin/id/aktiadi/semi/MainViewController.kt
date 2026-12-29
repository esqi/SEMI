package id.aktiadi.semi

import androidx.compose.ui.window.ComposeUIViewController
import id.aktiadi.semi.core.data.firebase.FirebaseInitializer
import id.aktiadi.semi.core.model.WatchActionAck
import id.aktiadi.semi.core.model.WatchSyncCodec
import id.aktiadi.semi.core.model.WatchSyncPaths
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import id.aktiadi.semi.core.ui.platform.ThemeController
import id.aktiadi.semi.core.ui.platform.WatchSyncBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.startKoin
import org.koin.mp.KoinPlatformTools
import platform.UIKit.UIViewController

private val intentScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

@Suppress("FunctionNaming")
fun MainViewController(): UIViewController = ComposeUIViewController {
    SemiApp()
}

fun initSemiIos() {
    ThemeController.refreshFromStorage()
    FirebaseInitializer.configureIfNeeded()
    if (KoinPlatformTools.defaultContext().getOrNull() == null) {
        startKoin {
            modules(semiKoinModules())
        }
    }
}

fun onDeepLink(url: String) {
    DeepLinkHandler.handleUrl(url)
}

fun getWidgetStockSnapshotJson(): String? = WidgetStockActions.cachedSnapshotJson()

fun getWatchSyncSnapshotJson(): String? = WatchSyncActions.cachedSnapshotJson()

fun registerWatchSnapshotListener(onSnapshotJson: (String) -> Unit) {
    WatchSyncBridge.setOnSnapshotPublished(onSnapshotJson)
    WatchSyncActions.cachedSnapshotJson()?.let(onSnapshotJson)
}

fun handleWatchCommandJson(
    commandJson: String,
    completion: (String) -> Unit,
) {
    var completed = false
    fun finish(ackJson: String) {
        if (!completed) {
            completed = true
            completion(ackJson)
        }
    }
    if (commandJson.encodeToByteArray().size > WatchSyncPaths.MAX_COMMAND_BYTES) {
        finish(
            WatchSyncCodec.encodeAck(
                WatchActionAck(requestId = "", success = false, message = "Command too large."),
            ),
        )
        return
    }
    val fallbackReqId = WatchSyncCodec.decodeCommand(commandJson)?.requestId.orEmpty()
    try {
        initSemiIos()
    } catch (_: Exception) {
        finish(
            WatchSyncCodec.encodeAck(
                WatchActionAck(requestId = fallbackReqId, success = false, message = "Failed to initialize SEMI."),
            ),
        )
        return
    }
    intentScope.launch {
        try {
            val rawAck = withTimeoutOrNull(WATCH_COMMAND_TIMEOUT_MS) {
                WatchSyncActions.handleCommandJson(commandJson, platform = "watch_os")
            } ?: WatchSyncCodec.encodeAck(
                WatchActionAck(requestId = fallbackReqId, success = false, message = "Sync timed out."),
            )
            val wireAck = if (rawAck.encodeToByteArray().size > WatchSyncPaths.MAX_ACK_BYTES) {
                WatchSyncCodec.decodeAck(rawAck)?.let {
                    WatchSyncCodec.encodeAck(it.copy(snapshot = null))
                } ?: rawAck
            } else {
                rawAck
            }
            finish(wireAck)
        } catch (_: CancellationException) {
            finish(
                WatchSyncCodec.encodeAck(
                    WatchActionAck(requestId = fallbackReqId, success = false, message = "Sync cancelled."),
                ),
            )
        } catch (_: Exception) {
            finish(
                WatchSyncCodec.encodeAck(
                    WatchActionAck(requestId = fallbackReqId, success = false, message = "Sync failed."),
                ),
            )
        }
    }
}

private const val WATCH_COMMAND_TIMEOUT_MS = 8_500L

fun quickSubtractFromIosIntent(
    ingredientId: String,
    completion: (Boolean, String) -> Unit,
) {
    var completed = false
    fun finish(success: Boolean, message: String) {
        if (!completed) {
            completed = true
            completion(success, message)
        }
    }
    try {
        initSemiIos()
    } catch (_: Exception) {
        finish(false, "Failed to initialize SEMI.")
        return
    }
    intentScope.launch {
        try {
            val outcome = WidgetStockActions.subtract(ingredientId, platform = "ios_intent")
            finish(outcome.success, outcome.message)
        } catch (_: CancellationException) {
            finish(false, "Stock update was cancelled.")
        } catch (_: Exception) {
            finish(false, "Failed to update stock.")
        }
    }
}

fun undoWidgetSubtractFromIosIntent(
    completion: (Boolean, String) -> Unit,
) {
    var completed = false
    fun finish(success: Boolean, message: String) {
        if (!completed) {
            completed = true
            completion(success, message)
        }
    }
    try {
        initSemiIos()
    } catch (_: Exception) {
        finish(false, "Failed to initialize SEMI.")
        return
    }
    intentScope.launch {
        try {
            val outcome = WidgetStockActions.undoLast(platform = "ios_intent")
            finish(outcome.success, outcome.message)
        } catch (_: CancellationException) {
            finish(false, "Undo was cancelled.")
        } catch (_: Exception) {
            finish(false, "Failed to undo stock update.")
        }
    }
}
