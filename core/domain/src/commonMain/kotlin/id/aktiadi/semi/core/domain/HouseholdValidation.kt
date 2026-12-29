package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.InviteCodeGenerator
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.UserId

object HouseholdValidation {
    private val emailRegex = Regex("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")
    private val currencyRegex = Regex("^[A-Z]{3}$")

    fun validateEmail(email: String): AppError.Validation? {
        val trimmed = email.trim()
        return when {
            trimmed.isEmpty() -> AppError.Validation("Email is required.")
            trimmed.length > 254 || !emailRegex.matches(trimmed) -> AppError.Validation("Enter a valid email address.")
            else -> null
        }
    }

    fun validatePassword(password: String): AppError.Validation? = when {
        password.isEmpty() -> AppError.Validation("Password is required.")
        password.length < 6 -> AppError.Validation("Password must be at least 6 characters.")
        else -> null
    }

    fun validateDisplayName(displayName: String): AppError.Validation? {
        val trimmed = displayName.trim()
        return when {
            trimmed.isEmpty() -> AppError.Validation("Display name is required.")
            trimmed.encodeToByteArray().size > 100 -> AppError.Validation("Display name must be 100 bytes or fewer.")
            else -> null
        }
    }

    fun validateHouseholdName(name: String): AppError.Validation? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> AppError.Validation("Home name is required.")
            trimmed.encodeToByteArray().size > 120 -> AppError.Validation("Home name must be 120 bytes or fewer.")
            else -> null
        }
    }

    fun validateCurrencyCode(code: String): AppError.Validation? {
        val normalized = code.trim().uppercase()
        return if (currencyRegex.matches(normalized)) {
            null
        } else {
            AppError.Validation("Currency code must be a 3-letter ISO code (e.g. IDR, USD).")
        }
    }

    fun validateBudgetCycleStartDay(day: Int): AppError.Validation? =
        if (day in 1..28) null else AppError.Validation("Budget cycle start day must be between 1 and 28.")

    fun validateMonthlyBudget(amountMinor: Long?): AppError.Validation? =
        if (amountMinor == null || amountMinor >= 0L) null else AppError.Validation("Monthly grocery budget cannot be negative.")

    fun normalizeAndValidateInviteCode(raw: String): AppResult<String> {
        val normalized = InviteCodeGenerator.normalize(raw)
        if (normalized.length !in 4..32) {
            return AppResult.Failure(AppError.Validation("Invite code must be 4–32 characters."))
        }
        if (!normalized.all { it in 'A'..'Z' || it in '0'..'9' }) {
            return AppResult.Failure(AppError.Validation("Invite code can only contain letters and numbers."))
        }
        return AppResult.Success(normalized)
    }

    fun canLeaveHousehold(currentUserId: UserId, members: List<HouseholdMember>): AppError.Validation? {
        val self = members.firstOrNull { it.userId == currentUserId }
            ?: return AppError.Validation("You are not a member of this home.")
        if (self.role != MemberRole.OWNER) return null
        val otherOwners = members.count { it.role == MemberRole.OWNER && it.userId != currentUserId }
        return if (otherOwners == 0) {
            AppError.Validation("Transfer ownership to another member before leaving, or delete this home.")
        } else {
            null
        }
    }
}
