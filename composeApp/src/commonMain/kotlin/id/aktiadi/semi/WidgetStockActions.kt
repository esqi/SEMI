package id.aktiadi.semi

import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.WidgetActionOutcome
import id.aktiadi.semi.core.domain.WidgetStockActionRunner
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import id.aktiadi.semi.core.ui.platform.WidgetStockBridge
import kotlinx.coroutines.flow.StateFlow
import org.koin.mp.KoinPlatformTools

/**
 * Thin Koin-backed entrypoint for Android Glance ActionCallbacks and iOS App Intents.
 */
object WidgetStockActions {
    private fun runner(): WidgetStockActionRunner? =
        KoinPlatformTools.defaultContext().getOrNull()?.getOrNull<WidgetStockActionRunner>()

    suspend fun subtract(ingredientId: String, platform: String): WidgetActionOutcome =
        runner()?.subtract(ingredientId, platform)
            ?: WidgetActionOutcome(false, "Open SEMI to initialize your kitchen.")

    suspend fun undoLast(platform: String): WidgetActionOutcome =
        runner()?.undoLast(platform)
            ?: WidgetActionOutcome(false, "Open SEMI to initialize your kitchen.")

    suspend fun refresh(): WidgetStockSnapshot? = runner()?.refreshFromFirestore()

    fun cachedSnapshot(): WidgetStockSnapshot? = WidgetStockBridge.loadSnapshot()

    fun observeSnapshot(): StateFlow<WidgetStockSnapshot?> = WidgetStockBridge.snapshotFlow

    fun cachedSnapshotJson(): String? = WidgetStockBridge.loadSnapshotJson()

    fun reportError(throwable: Throwable, operation: String) {
        try {
            KoinPlatformTools.defaultContext().getOrNull()
                ?.getOrNull<ErrorReporter>()
                ?.recordNonFatal(throwable, mapOf("operation" to operation))
        } catch (_: Exception) {
            // Best-effort telemetry from widget error hook; never mask the original composition error.
        }
    }
}
