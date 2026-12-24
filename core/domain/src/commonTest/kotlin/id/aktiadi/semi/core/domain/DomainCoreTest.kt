package id.aktiadi.semi.core.domain

import kotlinx.coroutines.test.runTest
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.UserId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainCoreTest {
    @Test
    fun appResultMapsSuccessAndPreservesFailure() {
        val ok: AppResult<Int> = AppResult.Success(2)
        assertEquals(AppResult.Success(4), ok.map { it * 2 })

        val err: AppResult<Int> = AppResult.Failure(AppError.OfflineRequired("Need internet"))
        assertTrue(err.map { it * 2 } is AppResult.Failure)
        assertEquals(-1, err.getOrElse { -1 })
    }

    @Test
    fun sessionManagerSwitchesAndClearsActiveHousehold() = runTest {
        val manager = InMemorySessionManager(initialUserId = UserId("u1"))
        assertNull(manager.activeHouseholdId.value)

        manager.setActiveHousehold(HouseholdId("h1"))
        assertEquals(HouseholdId("h1"), manager.activeHouseholdId.value)

        manager.setActiveHousehold(HouseholdId("h2"))
        assertEquals(HouseholdId("h2"), manager.activeHouseholdId.value)

        manager.clearSession()
        assertNull(manager.activeHouseholdId.value)
        assertNull(manager.currentUserId.value)
    }
}
