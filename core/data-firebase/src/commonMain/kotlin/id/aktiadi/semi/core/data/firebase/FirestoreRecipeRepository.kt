package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Timestamp
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.RecipeValidation
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.RecipeSource
import id.aktiadi.semi.core.model.UnitType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/**
 * Typed DTO for GitLive 3.0.0 deserialization (KB-016):
 * DocumentSnapshot.get<List<Map<String, Any?>>> throws SerializationException at runtime.
 */
@Serializable
private data class FirestoreRecipeIngredient(
    val ingredientId: String = "",
    val ingredientName: String = "",
    val quantity: Double = 0.0,
    val unit: String = "",
    val isOptional: Boolean = false,
)

class FirestoreRecipeRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : RecipeRepository {

    override fun observeRecipes(householdId: HouseholdId): Flow<List<Recipe>> =
        recipesRef(householdId)
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toActiveRecipeOrNull() }
                    .sortedBy { it.title.lowercase() }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override fun observeRecipe(householdId: HouseholdId, recipeId: RecipeId): Flow<Recipe?> =
        recipesRef(householdId)
            .document(recipeId.value)
            .snapshots
            .map { it.toActiveRecipeOrNull() }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(null)
            }

    override suspend fun upsertRecipe(
        householdId: HouseholdId,
        recipe: Recipe,
    ): AppResult<Recipe> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))

        val cleanTitle = recipe.title.trim()
        val cleanSteps = recipe.steps.map { it.trim() }.filter { it.isNotEmpty() }

        RecipeValidation.validateTitle(cleanTitle)?.let { return AppResult.Failure(it) }
        RecipeValidation.validateServings(recipe.servings)?.let { return AppResult.Failure(it) }
        RecipeValidation.validateOptionalMinutes(recipe.prepMinutes, "prepMinutes")?.let { return AppResult.Failure(it) }
        RecipeValidation.validateOptionalMinutes(recipe.cookMinutes, "cookMinutes")?.let { return AppResult.Failure(it) }
        RecipeValidation.validateIngredients(recipe.ingredients)?.let { return AppResult.Failure(it) }
        RecipeValidation.validateSteps(cleanSteps)?.let { return AppResult.Failure(it) }

        return runFirebaseCall {
            val isCreate = recipe.id.value.isBlank()
            val ref = if (isCreate) {
                recipesRef(householdId).document
            } else {
                recipesRef(householdId).document(recipe.id.value)
            }

            val serializedIngredients = recipe.ingredients.map { item ->
                mutableMapOf<String, Any>(
                    "ingredientId" to item.ingredientId.value,
                    "quantity" to item.quantity,
                    "unit" to item.unit.name,
                    "isOptional" to item.isOptional,
                ).apply {
                    item.ingredientName.trim().takeIf { it.isNotEmpty() }?.let {
                        this["ingredientName"] = it
                    }
                }
            }

            if (isCreate) {
                val data = mutableMapOf<String, Any>(
                    "title" to cleanTitle,
                    "servings" to recipe.servings,
                    "source" to recipe.source.name,
                    "ingredients" to serializedIngredients,
                    "steps" to cleanSteps,
                    "createdAt" to FieldValue.serverTimestamp,
                    "updatedAt" to FieldValue.serverTimestamp,
                )
                recipe.prepMinutes?.let { data["prepMinutes"] = it }
                recipe.cookMinutes?.let { data["cookMinutes"] = it }
                ref.set(data)
            } else {
                val data = mutableMapOf<String, Any?>(
                    "title" to cleanTitle,
                    "servings" to recipe.servings,
                    "source" to recipe.source.name,
                    "ingredients" to serializedIngredients,
                    "steps" to cleanSteps,
                    "prepMinutes" to (recipe.prepMinutes ?: FieldValue.delete),
                    "cookMinutes" to (recipe.cookMinutes ?: FieldValue.delete),
                    "updatedAt" to FieldValue.serverTimestamp,
                )
                ref.update(data)
            }

            recipe.copy(
                id = RecipeId(ref.id),
                title = cleanTitle,
                steps = cleanSteps,
            )
        }
    }

    override suspend fun deleteRecipe(
        householdId: HouseholdId,
        recipeId: RecipeId,
    ): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (recipeId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("Invalid recipe ID.", field = "recipeId"))
        }
        return runFirebaseCall {
            recipesRef(householdId).document(recipeId.value).update(
                mapOf<String, Any?>(
                    "deletedAt" to FieldValue.serverTimestamp,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
        }
    }

    private fun recipesRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("recipes")

    private fun DocumentSnapshot.toActiveRecipeOrNull(): Recipe? {
        if (!exists || getOrNull<Timestamp>("deletedAt") != null) return null
        val title = getOrNull<String>("title")?.takeIf { it.isNotBlank() } ?: return null
        val servings = readPositiveServings()
        val source = getOrNull<String>("source")
            ?.let { raw -> RecipeSource.entries.firstOrNull { it.name == raw } }
            ?: RecipeSource.USER
        val rawIngredients = try {
            getOrNull<List<FirestoreRecipeIngredient>>("ingredients").orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        val ingredients = rawIngredients.mapNotNull { it.toRecipeIngredientOrNull() }
        val steps = try {
            getOrNull<List<String>>("steps").orEmpty().filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
        val prepMinutes = getOrNull<Long>("prepMinutes")?.toInt()?.takeIf { it >= 0 }
        val cookMinutes = getOrNull<Long>("cookMinutes")?.toInt()?.takeIf { it >= 0 }

        return Recipe(
            id = RecipeId(id),
            title = title,
            servings = servings,
            source = source,
            ingredients = ingredients,
            steps = steps,
            prepMinutes = prepMinutes,
            cookMinutes = cookMinutes,
        )
    }

    private fun DocumentSnapshot.readPositiveServings(): Int {
        val asLong = try {
            getOrNull<Long>("servings")?.toInt()?.takeIf { it > 0 }
        } catch (_: Exception) {
            null
        }
        if (asLong != null) return asLong
        val asDouble = try {
            getOrNull<Double>("servings")?.toInt()?.takeIf { it > 0 }
        } catch (_: Exception) {
            null
        }
        return asDouble ?: 1
    }

    private fun FirestoreRecipeIngredient.toRecipeIngredientOrNull(): RecipeIngredient? {
        val ingId = ingredientId.takeIf { it.isNotBlank() } ?: return null
        val safeQty = quantity.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val parsedUnit = UnitType.entries.firstOrNull {
            it.name == unit || it.label.equals(unit, ignoreCase = true)
        } ?: UnitType.GRAM
        return RecipeIngredient(
            ingredientId = IngredientId(ingId),
            quantity = safeQty,
            unit = parsedUnit,
            isOptional = isOptional,
            ingredientName = ingredientName,
        )
    }
}
