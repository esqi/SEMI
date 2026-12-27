package id.aktiadi.semi.core.ui.platform

import android.content.Context
import android.content.SharedPreferences
import id.aktiadi.semi.core.domain.WidgetSnapshotStore
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json

private const val PREFS_NAME = "semi_widget_prefs"
private const val KEY_SNAPSHOT_JSON = "widget_snapshot_json"
private const val KEY_PINNED_PREFIX = "pinned_"

actual object WidgetStockBridge : WidgetSnapshotStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val _pinnedVersion = MutableStateFlow(0L)
    actual override val pinnedVersion: StateFlow<Long> = _pinnedVersion
    private val _snapshotFlow = MutableStateFlow<WidgetStockSnapshot?>(null)
    actual val snapshotFlow: StateFlow<WidgetStockSnapshot?> = _snapshotFlow

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    var onSnapshotUpdated: (() -> Unit)? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    _snapshotFlow.value = decodeSnapshot(sp.getString(KEY_SNAPSHOT_JSON, null))
                    prefs = sp
                }
            }
        }
    }

    actual override fun getPinnedIds(householdId: HouseholdId): Set<IngredientId> {
        val raw = prefs?.getStringSet("$KEY_PINNED_PREFIX${householdId.value}", null) ?: return emptySet()
        return raw.map(::IngredientId).toSet()
    }

    actual override fun togglePin(householdId: HouseholdId, ingredientId: IngredientId): Set<IngredientId> =
        synchronized(this) {
            val sp = prefs ?: return@synchronized emptySet()
            val key = "$KEY_PINNED_PREFIX${householdId.value}"
            val updated = (sp.getStringSet(key, null) ?: emptySet()).toMutableSet()
            if (!updated.add(ingredientId.value)) updated.remove(ingredientId.value)
            sp.edit().putStringSet(key, updated).apply()
            _pinnedVersion.update { it + 1L }
            updated.map(::IngredientId).toSet()
        }

    actual override fun loadSnapshot(): WidgetStockSnapshot? = decodeSnapshot(loadSnapshotJson())

    private fun decodeSnapshot(raw: String?): WidgetStockSnapshot? {
        if (raw == null) return null
        return try {
            json.decodeFromString<WidgetStockSnapshot>(raw)
        } catch (_: Exception) {
            null
        }
    }

    actual fun loadSnapshotJson(): String? = prefs?.getString(KEY_SNAPSHOT_JSON, null)

    actual override fun saveSnapshot(snapshot: WidgetStockSnapshot?) {
        val updated = synchronized(this) {
            val sp = prefs ?: return@synchronized false
            val encoded = snapshot?.let { json.encodeToString(it) }
            val editor = sp.edit()
            if (encoded == null) editor.remove(KEY_SNAPSHOT_JSON) else editor.putString(KEY_SNAPSHOT_JSON, encoded)
            editor.apply()
            _snapshotFlow.value = snapshot
            true
        }
        if (updated) onSnapshotUpdated?.invoke()
    }

    actual override fun clearOnSignOut() {
        synchronized(this) {
            val sp = prefs ?: return@synchronized
            val editor = sp.edit().remove(KEY_SNAPSHOT_JSON)
            sp.all.keys.filter { it.startsWith(KEY_PINNED_PREFIX) }.forEach { editor.remove(it) }
            editor.apply()
            _snapshotFlow.value = null
            _pinnedVersion.update { it + 1L }
        }
        onSnapshotUpdated?.invoke()
    }
}
