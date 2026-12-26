package id.aktiadi.semi.core.ui.platform

import android.content.Context
import android.content.SharedPreferences

private const val FTUE_PREFS_NAME = "semi_ftue_prefs"
private const val KEY_SEEN_MARKS = "seen_coach_marks"
private const val KEY_CHECKLIST_DISMISSED = "checklist_dismissed"
private const val KEY_CHECKLIST_COLLAPSED = "checklist_collapsed"
private const val KEY_HAS_COOKED_MEAL = "has_cooked_meal"
private const val KEY_TOUR_SKIPPED = "tour_skipped"

actual object FtuePreferences {
    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    prefs = context.applicationContext.getSharedPreferences(FTUE_PREFS_NAME, Context.MODE_PRIVATE)
                }
            }
        }
    }

    actual fun load(): FtuePersistedData {
        val p = prefs ?: return FtuePersistedData()
        return FtuePersistedData(
            seenCoachMarkKeys = p.getStringSet(KEY_SEEN_MARKS, emptySet()).orEmpty().toSet(),
            checklistDismissed = p.getBoolean(KEY_CHECKLIST_DISMISSED, false),
            checklistCollapsed = p.getBoolean(KEY_CHECKLIST_COLLAPSED, false),
            hasCookedMeal = p.getBoolean(KEY_HAS_COOKED_MEAL, false),
            tourSkipped = p.getBoolean(KEY_TOUR_SKIPPED, false),
        )
    }

    actual fun save(data: FtuePersistedData) {
        prefs?.edit()
            ?.putStringSet(KEY_SEEN_MARKS, data.seenCoachMarkKeys)
            ?.putBoolean(KEY_CHECKLIST_DISMISSED, data.checklistDismissed)
            ?.putBoolean(KEY_CHECKLIST_COLLAPSED, data.checklistCollapsed)
            ?.putBoolean(KEY_HAS_COOKED_MEAL, data.hasCookedMeal)
            ?.putBoolean(KEY_TOUR_SKIPPED, data.tourSkipped)
            ?.apply()
    }

    actual fun clear() {
        prefs?.edit()?.clear()?.apply()
    }
}
