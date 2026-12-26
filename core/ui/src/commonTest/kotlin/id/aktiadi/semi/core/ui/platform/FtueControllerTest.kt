package id.aktiadi.semi.core.ui.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FtueControllerTest {

    @Test
    fun enqueueQueuesUnseenAndIgnoresSeenOrDuplicate() {
        val machine = FtueStateMachine(
            FtuePersistedData(seenCoachMarkKeys = setOf(CoachMarkId.HOME_SWITCHER.key)),
        )

        // Already seen -> stays inactive
        assertNull(machine.enqueueIfUnseen(CoachMarkId.HOME_SWITCHER).activeCoachMark)

        // Enqueue 2 unseen marks -> first active, second queued
        assertEquals(CoachMarkId.FRIDGE_ADD_ITEM, machine.enqueueIfUnseen(CoachMarkId.FRIDGE_ADD_ITEM).activeCoachMark)
        assertEquals(CoachMarkId.FRIDGE_ADD_ITEM, machine.enqueueIfUnseen(CoachMarkId.FRIDGE_QUICK_ADJUST).activeCoachMark)
        assertEquals(CoachMarkId.FRIDGE_ADD_ITEM, machine.enqueueIfUnseen(CoachMarkId.FRIDGE_QUICK_ADJUST).activeCoachMark)

        val (firstDismissed, afterFirst) = machine.dismissActive()
        assertEquals(CoachMarkId.FRIDGE_ADD_ITEM, firstDismissed)
        assertEquals(CoachMarkId.FRIDGE_QUICK_ADJUST, afterFirst.activeCoachMark)
        assertTrue(CoachMarkId.FRIDGE_ADD_ITEM in afterFirst.seenCoachMarks)

        val (secondDismissed, afterSecond) = machine.dismissActive()
        assertEquals(CoachMarkId.FRIDGE_QUICK_ADJUST, secondDismissed)
        assertNull(afterSecond.activeCoachMark)
    }

    @Test
    fun skipAllClearsQueueAndBlocksFutureEnqueuesUntilReset() {
        val machine = FtueStateMachine()
        machine.enqueueIfUnseen(CoachMarkId.HOME_SWITCHER)
        machine.enqueueIfUnseen(CoachMarkId.RECIPES_MATCHER)

        val skipped = machine.skipAllCoachMarks()
        assertTrue(skipped.tourSkipped)
        assertNull(skipped.activeCoachMark)
        assertEquals(CoachMarkId.entries.toSet(), skipped.seenCoachMarks)

        assertNull(machine.enqueueIfUnseen(CoachMarkId.SHOPPING_BUDGET_COMPLETE).activeCoachMark)

        val reset = machine.resetAll()
        assertFalse(reset.tourSkipped)
        assertFalse(reset.checklistDismissed)
        assertTrue(reset.seenCoachMarks.isEmpty())
        assertEquals(CoachMarkId.HOME_SWITCHER, machine.enqueueIfUnseen(CoachMarkId.HOME_SWITCHER).activeCoachMark)
    }

    @Test
    fun checklistCollapseDismissAndCookedFlagsPersistInSnapshot() {
        val machine = FtueStateMachine()
        assertFalse(machine.snapshot().checklistCollapsed)
        assertTrue(machine.toggleChecklistCollapsed().checklistCollapsed)
        assertFalse(machine.toggleChecklistCollapsed().checklistCollapsed)

        assertTrue(machine.markMealCooked().hasCookedMeal)
        assertTrue(machine.dismissChecklist().checklistDismissed)

        val persisted = machine.toPersistedData()
        assertTrue(persisted.hasCookedMeal)
        assertTrue(persisted.checklistDismissed)

        // resetAll restores checklist & tips while keeping hasCookedMeal intact
        val afterReset = machine.resetAll()
        assertFalse(afterReset.checklistDismissed)
        assertTrue(afterReset.hasCookedMeal)
    }

    @Test
    fun deferActiveUnblocksQueueWithoutMarkingSeen() {
        val machine = FtueStateMachine()
        machine.enqueueIfUnseen(CoachMarkId.PURCHASE_PACK_PHOTO)
        machine.enqueueIfUnseen(CoachMarkId.HOME_SWITCHER)

        val afterDefer = machine.deferActive()
        assertEquals(CoachMarkId.HOME_SWITCHER, afterDefer.activeCoachMark)
        assertFalse(CoachMarkId.PURCHASE_PACK_PHOTO in afterDefer.seenCoachMarks)

        // Visiting LogPurchase again re-shows the deferred mark cleanly
        machine.dismissActive()
        assertEquals(CoachMarkId.PURCHASE_PACK_PHOTO, machine.enqueueIfUnseen(CoachMarkId.PURCHASE_PACK_PHOTO).activeCoachMark)
    }
}
