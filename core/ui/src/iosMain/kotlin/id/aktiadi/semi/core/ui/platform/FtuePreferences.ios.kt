package id.aktiadi.semi.core.ui.platform

import platform.Foundation.NSUserDefaults

private const val KEY_SEEN_MARKS = "semi_ftue_seen_coach_marks"
private const val KEY_CHECKLIST_DISMISSED = "semi_ftue_checklist_dismissed"
private const val KEY_CHECKLIST_COLLAPSED = "semi_ftue_checklist_collapsed"
private const val KEY_HAS_COOKED_MEAL = "semi_ftue_has_cooked_meal"
private const val KEY_TOUR_SKIPPED = "semi_ftue_tour_skipped"

actual object FtuePreferences {
    actual fun load(): FtuePersistedData {
        val defaults = NSUserDefaults.standardUserDefaults
        val rawCsv = defaults.stringForKey(KEY_SEEN_MARKS).orEmpty()
        val seen = rawCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return FtuePersistedData(
            seenCoachMarkKeys = seen,
            checklistDismissed = defaults.boolForKey(KEY_CHECKLIST_DISMISSED),
            checklistCollapsed = defaults.boolForKey(KEY_CHECKLIST_COLLAPSED),
            hasCookedMeal = defaults.boolForKey(KEY_HAS_COOKED_MEAL),
            tourSkipped = defaults.boolForKey(KEY_TOUR_SKIPPED),
        )
    }

    actual fun save(data: FtuePersistedData) {
        val defaults = NSUserDefaults.standardUserDefaults
        defaults.setObject(data.seenCoachMarkKeys.joinToString(","), forKey = KEY_SEEN_MARKS)
        defaults.setBool(data.checklistDismissed, forKey = KEY_CHECKLIST_DISMISSED)
        defaults.setBool(data.checklistCollapsed, forKey = KEY_CHECKLIST_COLLAPSED)
        defaults.setBool(data.hasCookedMeal, forKey = KEY_HAS_COOKED_MEAL)
        defaults.setBool(data.tourSkipped, forKey = KEY_TOUR_SKIPPED)
    }

    actual fun clear() {
        val defaults = NSUserDefaults.standardUserDefaults
        defaults.removeObjectForKey(KEY_SEEN_MARKS)
        defaults.removeObjectForKey(KEY_CHECKLIST_DISMISSED)
        defaults.removeObjectForKey(KEY_CHECKLIST_COLLAPSED)
        defaults.removeObjectForKey(KEY_HAS_COOKED_MEAL)
        defaults.removeObjectForKey(KEY_TOUR_SKIPPED)
    }
}
