package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Timestamp
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.PreparedMealRepository
import id.aktiadi.semi.core.domain.PreparedMealValidation
import id.aktiadi.semi.core.model.FoodCategory
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.NutritionMetrics
import id.aktiadi.semi.core.model.PreparedMeal
import id.aktiadi.semi.core.model.PreparedMealId
import id.aktiadi.semi.core.model.PreparedMealStatus
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.StorageZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

private class MealConflictException(val error: AppError) : Exception(error.message)

private suspend fun <T> runMealCall(block: suspend () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: MealConflictException) {
    AppResult.Failure(e.error)
} catch (e: Exception) {
    AppResult.Failure(e.toAppError())
}

/**
 * Shared typed DTO for GitLive 3.0.0 deserialization (KB-016):
 * avoids DocumentSnapshot.get<Map<String, Any?>> SerializationException at runtime.
 */
@Serializable
internal data class FirestoreNutritionMetrics(
    val kcal: Double? = null,
    val sugarGrams: Double? = null,
    val sodiumMg: Double? = null,
    val fatGrams: Double? = null,
    val proteinGrams: Double? = null,
    val carbsGrams: Double? = null,
) {
    fun toModel(): NutritionMetrics? = NutritionMetrics(
        kcal = kcal?.takeIf { it.isFinite() && it >= 0.0 },
        sugarGrams = sugarGrams?.takeIf { it.isFinite() && it >= 0.0 },
        sodiumMg = sodiumMg?.takeIf { it.isFinite() && it >= 0.0 },
        fatGrams = fatGrams?.takeIf { it.isFinite() && it >= 0.0 },
        proteinGrams = proteinGrams?.takeIf { it.isFinite() && it >= 0.0 },
        carbsGrams = carbsGrams?.takeIf { it.isFinite() && it >= 0.0 },
    ).takeIf { it.hasAnyMetric }
}

internal fun NutritionMetrics.toFirestoreMap(): Map<String, Any>? {
    val map = mutableMapOf<String, Any>()
    kcal?.takeIf { it.isFinite() && it >= 0.0 }?.let { map["kcal"] = it }
    sugarGrams?.takeIf { it.isFinite() && it >= 0.0 }?.let { map["sugarGrams"] = it }
    sodiumMg?.takeIf { it.isFinite() && it >= 0.0 }?.let { map["sodiumMg"] = it }
    fatGrams?.takeIf { it.isFinite() && it >= 0.0 }?.let { map["fatGrams"] = it }
    proteinGrams?.takeIf { it.isFinite() && it >= 0.0 }?.let { map["proteinGrams"] = it }
    carbsGrams?.takeIf { it.isFinite() && it >= 0.0 }?.let { map["carbsGrams"] = it }
    return map.takeIf { it.isNotEmpty() }
}

class FirestorePreparedMealRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : PreparedMealRepository {

    override fun observeAvailableMeals(householdId: HouseholdId): Flow<List<PreparedMeal>> =
        mealsRef(householdId)
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toActivePreparedMealOrNull() }
                    .filter { it.status == PreparedMealStatus.AVAILABLE && it.servingsRemaining > 0 }
                    .sortedWith(
                        compareBy<PreparedMeal> { it.recommendedEatBy }
                            .thenBy { it.title.lowercase() },
                    )
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override suspend fun saveLeftover(
        householdId: HouseholdId,
        meal: PreparedMeal,
    ): AppResult<PreparedMeal> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))

        val cleanTitle = meal.title.trim()
        PreparedMealValidation.validateTitle(cleanTitle)?.let { return AppResult.Failure(it) }
        PreparedMealValidation.validateServings(meal.servingsInitial, meal.servingsRemaining)?.let {
            return AppResult.Failure(it)
        }
        PreparedMealValidation.validateZone(meal.zone)?.let { return AppResult.Failure(it) }
        PreparedMealValidation.validateCostPerServing(meal.costPerServingMinor)?.let {
            return AppResult.Failure(it)
        }
        InventoryValidation.validateNutrition(meal.nutritionPerServing)?.let {
            return AppResult.Failure(it)
        }

        return runMealCall {
            val ref = mealsRef(householdId).document
            val data = mutableMapOf<String, Any>(
                "title" to cleanTitle,
                "servingsInitial" to meal.servingsInitial,
                "servingsRemaining" to meal.servingsRemaining,
                "zone" to meal.zone.name,
                "foodCategory" to meal.foodCategory.name,
                "cookedAt" to epochMillisToTimestamp(meal.cookedAtEpochMillis),
                "recommendedEatBy" to meal.recommendedEatBy.toString(),
                "costPerServingMinor" to meal.costPerServingMinor,
                "status" to PreparedMealStatus.AVAILABLE.name,
                "createdAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            meal.recipeId?.value?.takeIf { it.isNotBlank() }?.let { data["recipeId"] = it }
            meal.nutritionPerServing?.toFirestoreMap()?.let { data["nutritionPerServing"] = it }
            ref.set(data)

            meal.copy(
                id = PreparedMealId(ref.id),
                title = cleanTitle,
                status = PreparedMealStatus.AVAILABLE,
            )
        }
    }

    override suspend fun markEaten(
        householdId: HouseholdId,
        mealId: PreparedMealId,
        servings: Int,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (mealId.value.isBlank() || servings <= 0) {
            return AppResult.Failure(AppError.Validation("Invalid servings update."))
        }
        return runMealCall {
            val ref = mealsRef(householdId).document(mealId.value)
            firestore.runTransaction {
                val existing = get(ref).toActivePreparedMealOrNull()
                    ?: throw MealConflictException(AppError.NotFound("This leftover is no longer available."))
                if (existing.status != PreparedMealStatus.AVAILABLE || existing.servingsRemaining <= 0) {
                    throw MealConflictException(AppError.Validation("This leftover has already been finished or discarded."))
                }
                val nextRemaining = (existing.servingsRemaining - servings).coerceAtLeast(0)
                val nextStatus = if (nextRemaining == 0) PreparedMealStatus.EATEN else PreparedMealStatus.AVAILABLE
                update(
                    ref,
                    mapOf<String, Any?>(
                        "servingsRemaining" to nextRemaining,
                        "status" to nextStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                )
            }
        }
    }

    override suspend fun discard(
        householdId: HouseholdId,
        mealId: PreparedMealId,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (mealId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("Invalid meal ID."))
        }
        return runMealCall {
            val ref = mealsRef(householdId).document(mealId.value)
            firestore.runTransaction {
                val existing = get(ref).toActivePreparedMealOrNull()
                    ?: throw MealConflictException(AppError.NotFound("This leftover is no longer available."))
                if (existing.status != PreparedMealStatus.AVAILABLE) {
                    throw MealConflictException(AppError.Validation("This leftover has already been finished or discarded."))
                }
                update(
                    ref,
                    mapOf<String, Any?>(
                        "servingsRemaining" to 0,
                        "status" to PreparedMealStatus.DISCARDED.name,
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                )
            }
        }
    }

    private fun mealsRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("preparedMeals")

    private fun DocumentSnapshot.toActivePreparedMealOrNull(): PreparedMeal? {
        if (!exists || getOrNull<Timestamp>("deletedAt") != null) return null
        val title = getOrNull<String>("title")?.takeIf { it.isNotBlank() } ?: return null
        val servingsInitial = readIntField("servingsInitial")?.takeIf { it > 0 } ?: return null
        val servingsRemaining = readIntField("servingsRemaining")?.coerceIn(0, servingsInitial) ?: 0
        val zone = getOrNull<String>("zone")
            ?.let { raw -> StorageZone.entries.firstOrNull { it.name == raw } }
            ?.takeIf { it != StorageZone.PANTRY }
            ?: StorageZone.FRIDGE
        val category = getOrNull<String>("foodCategory")
            ?.let { raw -> FoodCategory.entries.firstOrNull { it.name == raw } }
            ?: FoodCategory.GENERAL
        val cookedAt = getOrNull<Timestamp>("cookedAt")
            ?.let { it.seconds * 1000L + (it.nanoseconds / 1_000_000L) }
            ?: return null
        val eatBy = parseLocalDateField("recommendedEatBy") ?: return null
        val costPerServing = getOrNull<Long>("costPerServingMinor")?.takeIf { it >= 0L } ?: 0L
        val status = getOrNull<String>("status")
            ?.let { raw -> PreparedMealStatus.entries.firstOrNull { it.name == raw } }
            ?: PreparedMealStatus.AVAILABLE
        val recipeId = getOrNull<String>("recipeId")?.takeIf { it.isNotBlank() }?.let(::RecipeId)
        val nutrition = try {
            getOrNull<FirestoreNutritionMetrics>("nutritionPerServing")?.toModel()
        } catch (_: Exception) {
            null
        }

        return PreparedMeal(
            id = PreparedMealId(id),
            recipeId = recipeId,
            title = title,
            servingsInitial = servingsInitial,
            servingsRemaining = servingsRemaining,
            zone = zone,
            foodCategory = category,
            cookedAtEpochMillis = cookedAt,
            recommendedEatBy = eatBy,
            costPerServingMinor = costPerServing,
            nutritionPerServing = nutrition,
            status = status,
        )
    }

    private fun DocumentSnapshot.readIntField(field: String): Int? {
        val asLong = try {
            getOrNull<Long>(field)?.toInt()
        } catch (_: Exception) {
            null
        }
        if (asLong != null) return asLong
        return try {
            getOrNull<Double>(field)?.toInt()
        } catch (_: Exception) {
            null
        }
    }

    private fun DocumentSnapshot.parseLocalDateField(field: String): LocalDate? {
        val raw = try {
            getOrNull<String>(field)
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            LocalDate.parse(raw.take(10))
        } catch (_: Exception) {
            null
        }
    }

    private fun epochMillisToTimestamp(epochMillis: Long): Timestamp {
        val rem = epochMillis % 1000L
        val seconds = if (rem < 0L) (epochMillis / 1000L) - 1L else epochMillis / 1000L
        val nanos = (if (rem < 0L) rem + 1000L else rem) * 1_000_000L
        return Timestamp(seconds, nanos.toInt())
    }
}
