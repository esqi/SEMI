package id.aktiadi.semi.core.ui.platform

import android.content.Context
import android.content.SharedPreferences
import id.aktiadi.semi.core.domain.WatchSnapshotStore
import id.aktiadi.semi.core.model.WatchSyncCodec
import id.aktiadi.semi.core.model.WatchSyncSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val WATCH_PREFS_NAME = "semi_watch_sync"
private const val KEY_WATCH_SNAPSHOT_JSON = "watch_snapshot_json"

actual object WatchSyncBridge : WatchSnapshotStore {
    private val _snapshotFlow = MutableStateFlow<WatchSyncSnapshot?>(null)
    actual val snapshotFlow: StateFlow<WatchSyncSnapshot?> = _snapshotFlow

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var onSnapshotPublished: ((String) -> Unit)? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val sp = context.applicationContext.getSharedPreferences(WATCH_PREFS_NAME, Context.MODE_PRIVATE)
                    _snapshotFlow.value = WatchSyncCodec.decodeSnapshot(sp.getString(KEY_WATCH_SNAPSHOT_JSON, null))
                    prefs = sp
                }
            }
        }
    }

    actual fun setOnSnapshotPublished(listener: ((String) -> Unit)?) {
        onSnapshotPublished = listener
    }

    actual override fun loadSnapshot(): WatchSyncSnapshot? =
        WatchSyncCodec.decodeSnapshot(loadSnapshotJson())

    actual fun loadSnapshotJson(): String? = synchronized(this) {
        prefs?.getString(KEY_WATCH_SNAPSHOT_JSON, null)
    }

    actual override fun saveSnapshot(snapshot: WatchSyncSnapshot?) {
        val encoded = synchronized(this) {
            val sp = prefs ?: return@synchronized null
            val json = snapshot?.let { WatchSyncCodec.encodeSnapshot(it) }
            val editor = sp.edit()
            if (json == null) editor.remove(KEY_WATCH_SNAPSHOT_JSON) else editor.putString(KEY_WATCH_SNAPSHOT_JSON, json)
            editor.apply()
            _snapshotFlow.value = snapshot
            json
        }
        if (encoded != null) {
            onSnapshotPublished?.invoke(encoded)
        }
    }

    actual override fun clearOnSignOut() {
        val signedOut = WatchSyncSnapshot(
            signedIn = false,
            updatedAtEpochMillis = System.currentTimeMillis(),
        )
        val signedOutJson = WatchSyncCodec.encodeSnapshot(signedOut)
        val shouldNotify = synchronized(this) {
            val sp = prefs ?: return@synchronized false
            sp.edit().putString(KEY_WATCH_SNAPSHOT_JSON, signedOutJson).apply()
            _snapshotFlow.value = signedOut
            true
        }
        if (shouldNotify) {
            onSnapshotPublished?.invoke(signedOutJson)
        }
    }
}
