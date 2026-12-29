package id.aktiadi.semi.core.ui.platform

import id.aktiadi.semi.core.domain.WatchSnapshotStore
import id.aktiadi.semi.core.model.WatchSyncCodec
import id.aktiadi.semi.core.model.WatchSyncSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.Foundation.NSUserDefaults
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private const val KEY_WATCH_SNAPSHOT_JSON = "semi_watch_snapshot_json"

@OptIn(ExperimentalTime::class)
actual object WatchSyncBridge : WatchSnapshotStore {
    private val _snapshotFlow = MutableStateFlow(loadSnapshot())
    actual val snapshotFlow: StateFlow<WatchSyncSnapshot?> = _snapshotFlow

    private var onSnapshotPublished: ((String) -> Unit)? = null

    actual fun setOnSnapshotPublished(listener: ((String) -> Unit)?) {
        onSnapshotPublished = listener
    }

    actual override fun loadSnapshot(): WatchSyncSnapshot? =
        WatchSyncCodec.decodeSnapshot(loadSnapshotJson())

    actual fun loadSnapshotJson(): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(KEY_WATCH_SNAPSHOT_JSON)

    actual override fun saveSnapshot(snapshot: WatchSyncSnapshot?) {
        val defaults = NSUserDefaults.standardUserDefaults
        val encoded = snapshot?.let { WatchSyncCodec.encodeSnapshot(it) }
        if (encoded == null) {
            defaults.removeObjectForKey(KEY_WATCH_SNAPSHOT_JSON)
        } else {
            defaults.setObject(encoded, forKey = KEY_WATCH_SNAPSHOT_JSON)
        }
        _snapshotFlow.value = snapshot
        if (encoded != null) {
            onSnapshotPublished?.invoke(encoded)
        }
    }

    actual override fun clearOnSignOut() {
        val signedOut = WatchSyncSnapshot(
            signedIn = false,
            updatedAtEpochMillis = Clock.System.now().toEpochMilliseconds(),
        )
        val encoded = WatchSyncCodec.encodeSnapshot(signedOut)
        NSUserDefaults.standardUserDefaults.setObject(encoded, forKey = KEY_WATCH_SNAPSHOT_JSON)
        _snapshotFlow.value = signedOut
        onSnapshotPublished?.invoke(encoded)
    }
}
