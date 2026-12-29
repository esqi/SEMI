package id.aktiadi.semi.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import id.aktiadi.semi.core.model.WatchSyncCodec
import id.aktiadi.semi.core.model.WatchSyncPaths

class WearSnapshotListenerService : WearableListenerService() {
    override fun onDataChanged(dataEvents: DataEventBuffer) {
        WearSnapshotCache.init(applicationContext)
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED && event.dataItem.uri.path == WatchSyncPaths.SNAPSHOT_PATH) {
                val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                val json = dataMap.getString(WatchSyncPaths.SNAPSHOT_KEY)
                if (!json.isNullOrBlank()) {
                    WearSnapshotCache.saveJson(json)
                }
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != WatchSyncPaths.ACK_PATH) {
            super.onMessageReceived(messageEvent)
            return
        }
        WearSnapshotCache.init(applicationContext)
        val raw = String(messageEvent.data, Charsets.UTF_8)
        val ack = WatchSyncCodec.decodeAck(raw) ?: return
        ack.snapshot?.let { WearSnapshotCache.save(it) }
    }
}
