package id.aktiadi.semi.watch

import android.content.Context
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import id.aktiadi.semi.core.model.WatchSyncPaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

object WearDataLayerPublisher {
    private val publishScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val publishMutex = Mutex()

    fun publishAsync(context: Context, snapshotJson: String) {
        val appContext = context.applicationContext
        publishScope.launch {
            publish(appContext, snapshotJson)
        }
    }

    suspend fun publish(context: Context, snapshotJson: String) {
        publishMutex.withLock {
            try {
                val request = PutDataMapRequest.create(WatchSyncPaths.SNAPSHOT_PATH).apply {
                    dataMap.putString(WatchSyncPaths.SNAPSHOT_KEY, snapshotJson)
                    dataMap.putLong(WatchSyncPaths.TIMESTAMP_KEY, System.currentTimeMillis())
                }.asPutDataRequest().setUrgent()
                Wearable.getDataClient(context.applicationContext).putDataItem(request).await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best-effort relay to paired Wear OS watch; never crash phone host process.
            }
        }
    }
}
