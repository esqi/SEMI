package id.aktiadi.semi

import android.app.Application
import androidx.glance.appwidget.updateAll
import id.aktiadi.semi.core.ui.platform.WatchSyncBridge
import id.aktiadi.semi.core.ui.platform.WidgetStockBridge
import id.aktiadi.semi.watch.WearDataLayerPublisher
import id.aktiadi.semi.widget.QuickSubtractWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class SemiApplication : Application() {
    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        configureSemiAndroid(this)
        startKoin {
            androidContext(this@SemiApplication)
            modules(semiKoinModules())
        }
        WidgetStockBridge.onSnapshotUpdated = {
            widgetScope.launch {
                try {
                    QuickSubtractWidget().updateAll(this@SemiApplication)
                } catch (_: Exception) {
                    // Best-effort widget refresh; never crash host process.
                }
            }
        }
        WatchSyncBridge.setOnSnapshotPublished { snapshotJson ->
            WearDataLayerPublisher.publishAsync(this@SemiApplication, snapshotJson)
        }
    }
}
