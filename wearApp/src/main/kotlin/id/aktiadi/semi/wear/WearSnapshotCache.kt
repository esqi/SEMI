package id.aktiadi.semi.wear

import android.content.Context
import android.content.SharedPreferences
import id.aktiadi.semi.core.model.WatchSyncCodec
import id.aktiadi.semi.core.model.WatchSyncSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val WEAR_PREFS_NAME = "semi_wear_cache"
private const val KEY_SNAPSHOT_JSON = "watch_snapshot_json"

object WearSnapshotCache {
    private val _snapshot = MutableStateFlow<WatchSyncSnapshot?>(null)
    val snapshot: StateFlow<WatchSyncSnapshot?> = _snapshot

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val sp = context.applicationContext.getSharedPreferences(WEAR_PREFS_NAME, Context.MODE_PRIVATE)
                    _snapshot.value = WatchSyncCodec.decodeSnapshot(sp.getString(KEY_SNAPSHOT_JSON, null))
                    prefs = sp
                }
            }
        }
    }

    fun saveJson(json: String): WatchSyncSnapshot? {
        val decoded = WatchSyncCodec.decodeSnapshot(json) ?: return null
        save(decoded, encoded = json)
        return decoded
    }

    fun save(snapshot: WatchSyncSnapshot, encoded: String? = null) {
        synchronized(this) {
            val sp = prefs
            val current = _snapshot.value
            if (current != null &&
                current.updatedAtEpochMillis > 0L &&
                current.updatedAtEpochMillis > snapshot.updatedAtEpochMillis
            ) {
                return
            }
            val payload = encoded ?: WatchSyncCodec.encodeSnapshot(snapshot)
            sp?.edit()?.putString(KEY_SNAPSHOT_JSON, payload)?.apply()
            _snapshot.value = snapshot
        }
    }

    /**
     * Reverts to [rollback] only if the cache still matches [expectedOptimistic] so a late
     * failure/timeout never clobbers a newer action or fresh phone snapshot.
     */
    fun restoreIfMatches(expectedOptimistic: WatchSyncSnapshot?, rollback: WatchSyncSnapshot) {
        synchronized(this) {
            if (expectedOptimistic == null || _snapshot.value != expectedOptimistic) {
                return
            }
            val payload = WatchSyncCodec.encodeSnapshot(rollback)
            prefs?.edit()?.putString(KEY_SNAPSHOT_JSON, payload)?.apply()
            _snapshot.value = rollback
        }
    }
}
