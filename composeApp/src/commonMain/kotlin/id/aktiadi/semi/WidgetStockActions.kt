package id.aktiadi.semi

import id.aktiadi.semi.core.domain.WidgetActionOutcome
import id.aktiadi.semi.core.domain.WidgetStockActionRunner
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import id.aktiadi.semi.core.ui.platform.WidgetStockBridge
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

    fun cachedSnapshotJson(): String? = WidgetStockBridge.loadSnapshotJson()
}
