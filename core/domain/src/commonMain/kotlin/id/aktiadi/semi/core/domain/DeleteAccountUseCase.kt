package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.UserId

/**
 * Classifies every household a user belongs to so account deletion never orphans a shared home.
 * - Solo owned (user is sole OWNER and the only member): auto-deleted.
 * - Non-sole-owner (MEMBER, VIEWER, or co-OWNER): user leaves cleanly.
 * - Shared sole-owner (user is sole OWNER and >1 member): blocks deletion until transferred or deleted.
 */
fun classifyHouseholdsForAccountDeletion(
    uid: UserId,
    householdsWithMembers: List<Pair<Household, List<HouseholdMember>>>,
): AccountDeletionPlan {
    val soloOwned = mutableListOf<Household>()
    val nonSoleOwner = mutableListOf<Household>()
    val blockingShared = mutableListOf<Household>()

    for ((household, members) in householdsWithMembers) {
        val self = members.firstOrNull { it.userId == uid }
        val isSoleOwner = self?.role == MemberRole.OWNER &&
            members.count { it.role == MemberRole.OWNER } <= 1
        when {
            !isSoleOwner -> nonSoleOwner += household
            members.size <= 1 -> soloOwned += household
            else -> blockingShared += household
        }
    }
    return AccountDeletionPlan(
        soloOwnedHouseholds = soloOwned,
        nonSoleOwnerHouseholds = nonSoleOwner,
        blockingSharedOwnedHouseholds = blockingShared,
    )
}

class DeleteAccountUseCase(
    private val authRepository: AuthRepository,
    private val householdRepository: HouseholdRepository,
) {
    suspend fun inspect(): AppResult<AccountDeletionPlan> =
        householdRepository.inspectAccountDeletionPlan()

    fun currentAuthProvider(): AuthProviderKind = authRepository.currentAuthProvider()

    /**
     * Re-verifies household state and re-authenticates BEFORE performing any destructive writes.
     */
    suspend fun execute(credential: ReauthCredential): AppResult<AccountDeletionPlan> {
        val plan = when (val inspection = householdRepository.inspectAccountDeletionPlan()) {
            is AppResult.Success -> inspection.data
            is AppResult.Failure -> return inspection
        }
        if (!plan.canProceed) {
            val names = plan.blockingSharedOwnedHouseholds.joinToString(", ") { "\"${it.name}\"" }
            return AppResult.Failure(
                AppError.Validation(
                    "Transfer ownership or delete shared home(s) first: $names.",
                ),
            )
        }

        if (credential is ReauthCredential.EmailPassword && credential.password.isEmpty()) {
            return AppResult.Failure(AppError.Validation("Enter your password to confirm account deletion.", field = "password"))
        }
        val provider = authRepository.currentAuthProvider()
        if (credential is ReauthCredential.None && provider != AuthProviderKind.OTHER) {
            return AppResult.Failure(
                AppError.Validation(
                    "Re-verification is required before deleting your account. Please verify your identity on a supported device or contact support.",
                ),
            )
        }

        when (val reauth = authRepository.reauthenticate(credential)) {
            is AppResult.Success -> Unit
            is AppResult.Failure -> return reauth
        }

        var modifiedHouseholds = false
        for (household in plan.nonSoleOwnerHouseholds) {
            when (val leaveResult = householdRepository.leaveHousehold(household.id)) {
                is AppResult.Success -> modifiedHouseholds = true
                is AppResult.Failure -> return leaveResult
            }
        }

        for (household in plan.soloOwnedHouseholds) {
            when (val deleteResult = householdRepository.deleteHousehold(household.id)) {
                is AppResult.Success -> modifiedHouseholds = true
                is AppResult.Failure -> return deleteResult
            }
        }

        return when (val finalResult = authRepository.deleteUserDataAndAuthAccount()) {
            is AppResult.Success -> AppResult.Success(plan)
            is AppResult.Failure -> if (modifiedHouseholds) {
                AppResult.Failure(
                    AppError.Unknown(
                        "Household cleanup finished, but deleting your account failed (${finalResult.error.message}). Please sign out, sign back in, and retry immediately.",
                        (finalResult.error as? AppError.Unknown)?.cause,
                    ),
                )
            } else {
                finalResult
            }
        }
    }
}
