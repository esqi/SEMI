package id.aktiadi.semi

import androidx.compose.ui.window.ComposeUIViewController
import id.aktiadi.semi.core.data.firebase.FirebaseInitializer
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import id.aktiadi.semi.core.ui.platform.ThemeController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
    } catch (e: Exception) {
        finish(false, e.message ?: "Failed to initialize SEMI.")
        return
    }
    intentScope.launch {
        try {
            val outcome = WidgetStockActions.subtract(ingredientId, platform = "ios_intent")
            finish(outcome.success, outcome.message)
        } catch (_: CancellationException) {
            finish(false, "Stock update was cancelled.")
        } catch (e: Exception) {
            finish(false, e.message ?: "Failed to update stock.")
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
    } catch (e: Exception) {
        finish(false, e.message ?: "Failed to initialize SEMI.")
        return
    }
    intentScope.launch {
        try {
            val outcome = WidgetStockActions.undoLast(platform = "ios_intent")
            finish(outcome.success, outcome.message)
        } catch (_: CancellationException) {
            finish(false, "Undo was cancelled.")
        } catch (e: Exception) {
            finish(false, e.message ?: "Failed to undo stock update.")
        }
    }
}
