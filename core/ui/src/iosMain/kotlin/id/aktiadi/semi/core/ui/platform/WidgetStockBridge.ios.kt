package id.aktiadi.semi.core.ui.platform

import id.aktiadi.semi.core.domain.WidgetSnapshotStore
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import platform.Foundation.NSUserDefaults

private const val KEY_SNAPSHOT_JSON = "semi_widget_snapshot_json"
private const val KEY_PINNED_PREFIX = "semi_widget_pinned_"

actual object WidgetStockBridge : WidgetSnapshotStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val _pinnedVersion = MutableStateFlow(0L)
    actual override val pinnedVersion: StateFlow<Long> = _pinnedVersion
    private val _snapshotFlow = MutableStateFlow(loadSnapshot())
    actual val snapshotFlow: StateFlow<WidgetStockSnapshot?> = _snapshotFlow

    actual override fun getPinnedIds(householdId: HouseholdId): Set<IngredientId> {
        val raw = NSUserDefaults.standardUserDefaults.stringArrayForKey("$KEY_PINNED_PREFIX${householdId.value}")
            ?: return emptySet()
        return raw.mapNotNull { (it as? String)?.let(::IngredientId) }.toSet()
    }

    actual override fun togglePin(householdId: HouseholdId, ingredientId: IngredientId): Set<IngredientId> {
        val key = "$KEY_PINNED_PREFIX${householdId.value}"
        val defaults = NSUserDefaults.standardUserDefaults
        val updated = (defaults.stringArrayForKey(key) ?: emptyList<Any>())
            .mapNotNull { it as? String }
            .toMutableSet()
        if (!updated.add(ingredientId.value)) updated.remove(ingredientId.value)
        defaults.setObject(updated.toList(), forKey = key)
        _pinnedVersion.update { it + 1L }
        return updated.map(::IngredientId).toSet()
    }

    actual override fun loadSnapshot(): WidgetStockSnapshot? {
        val raw = loadSnapshotJson() ?: return null
        return try {
            json.decodeFromString<WidgetStockSnapshot>(raw)
        } catch (_: Exception) {
            null
        }
    }

    actual fun loadSnapshotJson(): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(KEY_SNAPSHOT_JSON)

    actual override fun saveSnapshot(snapshot: WidgetStockSnapshot?) {
        val defaults = NSUserDefaults.standardUserDefaults
        val encoded = snapshot?.let { json.encodeToString(it) }
        if (encoded == null) {
            defaults.removeObjectForKey(KEY_SNAPSHOT_JSON)
        } else {
            defaults.setObject(encoded, forKey = KEY_SNAPSHOT_JSON)
        }
        _snapshotFlow.value = snapshot
    }

    actual override fun clearOnSignOut() {
        val defaults = NSUserDefaults.standardUserDefaults
        defaults.removeObjectForKey(KEY_SNAPSHOT_JSON)
        defaults.dictionaryRepresentation().keys
            .mapNotNull { it as? String }
            .filter { it.startsWith(KEY_PINNED_PREFIX) }
            .forEach { defaults.removeObjectForKey(it) }
        _snapshotFlow.value = null
        _pinnedVersion.update { it + 1L }
    }
}
