package id.aktiadi.semi.core.ui.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CoachMarkId(
    val key: String,
    val title: String,
    val body: String,
) {
    HOME_SWITCHER(
        key = "home_switcher",
        title = "Your Home & Settings",
        body = "Switch homes, share an invite code with your partner, or turn on Biometric App Lock here.",
    ),
    FRIDGE_ADD_ITEM(
        key = "fridge_add_item",
        title = "Exact & Level Tracking",
        body = "Add ingredients with Exact units (g/mL/pcs) or simple Level mode (Full/Low/Out) for pantry staples like salt and oil.",
    ),
    FRIDGE_QUICK_ADJUST(
        key = "fridge_quick_adjust",
        title = "Smart FEFO Quick Reduce",
        body = "Tap − to deduct earliest-expiring stock first, or open ⋮ for bigger steps, custom reduce, or clear all. Add stock from Log Purchase.",
    ),
    PURCHASE_PACK_PHOTO(
        key = "purchase_pack_photo",
        title = "One Entry Updates Everything",
        body = "Log total price, pack size, and optional receipt photos — SEMI refills your Fridge and learns your cheapest store.",
    ),
    RECIPES_MATCHER(
        key = "recipes_matcher",
        title = "Cook Expiring Food First",
        body = "Meals using soon-to-expire stock rise to the top. Tap Cook This to auto-deduct stock and save leftovers for tomorrow.",
    ),
    SHOPPING_BUDGET_COMPLETE(
        key = "shopping_budget_complete",
        title = "Budget Cap & Complete Trip",
        body = "Set a trip budget cap, prioritize Must-Haves, and tap Complete Trip to move checked items straight into your Fridge.",
    ),
    ;

    companion object {
        fun fromKey(key: String): CoachMarkId? = entries.firstOrNull { it.key == key }
    }
}

data class FtuePersistedData(
    val seenCoachMarkKeys: Set<String> = emptySet(),
    val checklistDismissed: Boolean = false,
    val checklistCollapsed: Boolean = false,
    val hasCookedMeal: Boolean = false,
    val tourSkipped: Boolean = false,
)

expect object FtuePreferences {
    fun load(): FtuePersistedData
    fun save(data: FtuePersistedData)
    fun clear()
}

data class FtueState(
    val seenCoachMarks: Set<CoachMarkId> = emptySet(),
    val checklistDismissed: Boolean = false,
    val checklistCollapsed: Boolean = false,
    val hasCookedMeal: Boolean = false,
    val tourSkipped: Boolean = false,
    val activeCoachMark: CoachMarkId? = null,
)

/**
 * Pure, unit-testable state machine governing SEMI's contextual coach marks and Home checklist.
 */
class FtueStateMachine(initial: FtuePersistedData = FtuePersistedData()) {
    private val seen = initial.seenCoachMarkKeys.mapNotNull(CoachMarkId::fromKey).toMutableSet()
    private var checklistDismissed = initial.checklistDismissed
    private var checklistCollapsed = initial.checklistCollapsed
    private var hasCookedMeal = initial.hasCookedMeal
    private var tourSkipped = initial.tourSkipped
    private var active: CoachMarkId? = null
    private val pendingQueue = ArrayDeque<CoachMarkId>()

    fun snapshot(): FtueState = FtueState(
        seenCoachMarks = seen.toSet(),
        checklistDismissed = checklistDismissed,
        checklistCollapsed = checklistCollapsed,
        hasCookedMeal = hasCookedMeal,
        tourSkipped = tourSkipped,
        activeCoachMark = active,
    )

    fun toPersistedData(): FtuePersistedData = FtuePersistedData(
        seenCoachMarkKeys = seen.mapTo(mutableSetOf()) { it.key },
        checklistDismissed = checklistDismissed,
        checklistCollapsed = checklistCollapsed,
        hasCookedMeal = hasCookedMeal,
        tourSkipped = tourSkipped,
    )

    fun enqueueIfUnseen(id: CoachMarkId): FtueState {
        if (tourSkipped || id in seen || active == id || id in pendingQueue) {
            return snapshot()
        }
        if (active == null) {
            active = id
        } else {
            pendingQueue.addLast(id)
        }
        return snapshot()
    }

    fun dismissActive(): Pair<CoachMarkId?, FtueState> {
        val dismissed = active ?: return null to snapshot()
        seen += dismissed
        active = pendingQueue.removeFirstOrNull()
        return dismissed to snapshot()
    }

    /** Clears an active mark whose target left composition without marking it seen. */
    fun deferActive(): FtueState {
        if (active == null) return snapshot()
        active = pendingQueue.removeFirstOrNull()
        return snapshot()
    }

    fun skipAllCoachMarks(): FtueState {
        tourSkipped = true
        seen.addAll(CoachMarkId.entries)
        active = null
        pendingQueue.clear()
        return snapshot()
    }

    fun toggleChecklistCollapsed(): FtueState {
        checklistCollapsed = !checklistCollapsed
        return snapshot()
    }

    fun dismissChecklist(): FtueState {
        checklistDismissed = true
        return snapshot()
    }

    fun markMealCooked(): FtueState {
        hasCookedMeal = true
        return snapshot()
    }

    fun resetAll(): FtueState {
        seen.clear()
        checklistDismissed = false
        checklistCollapsed = false
        tourSkipped = false
        active = null
        pendingQueue.clear()
        return snapshot()
    }
}

object FtueController {
    private val machine by lazy { FtueStateMachine(FtuePreferences.load()) }
    private val _state = MutableStateFlow(machine.snapshot())
    val state: StateFlow<FtueState> = _state.asStateFlow()

    fun enqueueIfUnseen(id: CoachMarkId) {
        _state.value = machine.enqueueIfUnseen(id)
    }

    fun dismissActive(): CoachMarkId? {
        val (dismissed, next) = machine.dismissActive()
        if (dismissed != null) {
            FtuePreferences.save(machine.toPersistedData())
        }
        _state.value = next
        return dismissed
    }

    fun deferActive() {
        _state.value = machine.deferActive()
    }

    fun skipAllCoachMarks() {
        _state.value = machine.skipAllCoachMarks()
        FtuePreferences.save(machine.toPersistedData())
    }

    fun toggleChecklistCollapsed() {
        _state.value = machine.toggleChecklistCollapsed()
        FtuePreferences.save(machine.toPersistedData())
    }

    fun dismissChecklist() {
        _state.value = machine.dismissChecklist()
        FtuePreferences.save(machine.toPersistedData())
    }

    fun markMealCooked() {
        _state.value = machine.markMealCooked()
        FtuePreferences.save(machine.toPersistedData())
    }

    fun resetAll() {
        _state.value = machine.resetAll()
        FtuePreferences.save(machine.toPersistedData())
    }
}
