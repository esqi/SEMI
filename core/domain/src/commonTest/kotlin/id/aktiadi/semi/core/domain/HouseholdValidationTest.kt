package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.UserId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HouseholdValidationTest {
    @Test
    fun validatesAuthInputs() {
        assertNull(HouseholdValidation.validateEmail("user@example.com"))
        assertNotNull(HouseholdValidation.validateEmail("not-an-email"))
        assertNull(HouseholdValidation.validatePassword("secret1"))
        assertNotNull(HouseholdValidation.validatePassword("123"))
        assertNull(
            HouseholdValidation.validateDisplayName("Partner"),
        )
        assertNotNull(HouseholdValidation.validateDisplayName("   "))
        // 34 CJK chars = 102 UTF-8 bytes (> 100 byte Firestore limit)
        assertNotNull(HouseholdValidation.validateDisplayName("あ".repeat(34)))
        assertNull(HouseholdValidation.validateDisplayName("あ".repeat(33)))
    }

    @Test
    fun validatesHouseholdAndBudgetFields() {
        assertNull(HouseholdValidation.validateHouseholdName("Our Home"))
        assertNotNull(HouseholdValidation.validateHouseholdName(""))
        // 45 CJK chars = 135 UTF-8 bytes (> 120 byte Firestore limit)
        assertNotNull(HouseholdValidation.validateHouseholdName("家".repeat(45)))
        assertNull(HouseholdValidation.validateHouseholdName("家".repeat(40)))
        assertNull(HouseholdValidation.validateCurrencyCode("idr"))
        assertNotNull(HouseholdValidation.validateCurrencyCode("RP"))
        assertNull(HouseholdValidation.validateBudgetCycleStartDay(1))
        assertNull(HouseholdValidation.validateBudgetCycleStartDay(28))
        assertNotNull(HouseholdValidation.validateBudgetCycleStartDay(0))
        assertNotNull(HouseholdValidation.validateBudgetCycleStartDay(29))
        assertNull(HouseholdValidation.validateMonthlyBudget(null))
        assertNull(HouseholdValidation.validateMonthlyBudget(0L))
        assertNotNull(HouseholdValidation.validateMonthlyBudget(-1L))
    }

    @Test
    fun normalizesAndValidatesInviteCodes() {
        val ok = HouseholdValidation.normalizeAndValidateInviteCode("  ab23cd ")
        assertIs<AppResult.Success<String>>(ok)
        assertEquals("AB23CD", ok.data)

        assertIs<AppResult.Failure>(HouseholdValidation.normalizeAndValidateInviteCode("AB"))
        assertIs<AppResult.Failure>(HouseholdValidation.normalizeAndValidateInviteCode("AB-23!"))
    }

    @Test
    fun preventsSoleOwnerFromLeaving() {
        val owner = UserId("owner-1")
        val member = UserId("member-1")
        val coOwner = UserId("owner-2")

        assertNotNull(
            HouseholdValidation.canLeaveHousehold(
                owner,
                listOf(
                    HouseholdMember(owner, "A", MemberRole.OWNER),
                    HouseholdMember(member, "B", MemberRole.MEMBER),
                ),
            ),
        )
        assertNull(
            HouseholdValidation.canLeaveHousehold(
                member,
                listOf(
                    HouseholdMember(owner, "A", MemberRole.OWNER),
                    HouseholdMember(member, "B", MemberRole.MEMBER),
                ),
            ),
        )
        assertNull(
            HouseholdValidation.canLeaveHousehold(
                owner,
                listOf(
                    HouseholdMember(owner, "A", MemberRole.OWNER),
                    HouseholdMember(coOwner, "B", MemberRole.OWNER),
                ),
            ),
        )
    }
}
