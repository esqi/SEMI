package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.Direction
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Timestamp
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.RecipeValidation
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeGroup
import id.aktiadi.semi.core.model.RecipeGroupId
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.RecipeScope
import id.aktiadi.semi.core.model.RecipeSource
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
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
internal data class FirestoreRecipeIngredient(
    val ingredientId: String = "",
    val ingredientName: String = "",
    val quantity: Double = 0.0,
    val unit: String = "",
    val isOptional: Boolean = false,
    val canonicalIngredientId: String = "",
    val form: String = "",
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
                    .mapNotNull { it.toActiveRecipeOrNull(RecipeScope.HOUSEHOLD) }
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
            .map { it.toActiveRecipeOrNull(RecipeScope.HOUSEHOLD) }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(null)
            }

    override fun observeGlobalRecipes(): Flow<List<Recipe>> =
        globalRecipesRef()
            .orderBy("updatedAt", Direction.DESCENDING)
            .limit(GLOBAL_RECIPES_LIMIT)
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toActiveRecipeOrNull(RecipeScope.GLOBAL) }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override fun observeRecipeGroups(): Flow<List<RecipeGroup>> =
        recipeGroupsRef()
            .orderBy("updatedAt", Direction.DESCENDING)
            .limit(GLOBAL_GROUPS_LIMIT)
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toRecipeGroupOrNull() }
                    .sortedBy { it.canonicalTitle.lowercase() }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override fun observeGlobalRecipe(recipeId: RecipeId): Flow<Recipe?> =
        globalRecipesRef()
            .document(recipeId.value)
            .snapshots
            .map { it.toActiveRecipeOrNull(RecipeScope.GLOBAL) }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(null)
            }

    override fun observeGroupVariants(groupId: RecipeGroupId): Flow<List<Recipe>> =
        globalRecipesRef()
            .where { "groupId" equalTo groupId.value }
            .orderBy("updatedAt", Direction.DESCENDING)
            .limit(GROUP_VARIANTS_LIMIT)
            .snapshots
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { it.toActiveRecipeOrNull(RecipeScope.GLOBAL) }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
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

            val serializedIngredients = serializeIngredients(recipe.ingredients)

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
                scope = RecipeScope.HOUSEHOLD,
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

    override suspend fun upsertGlobalRecipe(
        recipe: Recipe,
        targetGroupId: RecipeGroupId?,
        newGroupTitle: String?,
        newGroupAliases: List<String>,
    ): AppResult<Recipe> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))

        val cleanTitle = recipe.title.trim()
        val cleanVariantLabel = recipe.variantLabel?.trim()?.takeIf { it.isNotEmpty() }
        val cleanSteps = recipe.steps.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanGroupTitle = (newGroupTitle ?: cleanTitle).trim()
        val cleanAliases = (listOf(cleanGroupTitle) + newGroupAliases)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { CanonicalIngredientCatalog.normalizeText(it) }

        val isCreate = recipe.id.value.isBlank()
        val effectiveTargetGroupId = targetGroupId?.takeIf { it.value.isNotBlank() }
            ?: if (!isCreate) recipe.groupId?.takeIf { it.value.isNotBlank() } else null
        val createsNewGroup = effectiveTargetGroupId == null

        RecipeValidation.validateTitle(cleanTitle)?.let { return AppResult.Failure(it) }
        RecipeValidation.validateVariantLabel(cleanVariantLabel)?.let { return AppResult.Failure(it) }
        RecipeValidation.validateServings(recipe.servings)?.let { return AppResult.Failure(it) }
        RecipeValidation.validateOptionalMinutes(recipe.prepMinutes, "prepMinutes")?.let { return AppResult.Failure(it) }
        RecipeValidation.validateOptionalMinutes(recipe.cookMinutes, "cookMinutes")?.let { return AppResult.Failure(it) }
        RecipeValidation.validateIngredients(recipe.ingredients)?.let { return AppResult.Failure(it) }
        RecipeValidation.validateSteps(cleanSteps)?.let { return AppResult.Failure(it) }
        if (createsNewGroup) {
            RecipeValidation.validateGroupTitle(cleanGroupTitle)?.let { return AppResult.Failure(it) }
            RecipeValidation.validateGroupAliases(cleanAliases)?.let { return AppResult.Failure(it) }
        }

        if (recipe.ingredients.any { it.canonicalIngredientId?.value?.isNotBlank() != true }) {
            return AppResult.Failure(
                AppError.Validation("Every ingredient in a global recipe must be linked to a canonical ingredient."),
            )
        }
        val sanitizedIngredients = recipe.ingredients.map { item ->
            item.copy(ingredientId = IngredientId(""))
        }

        return runFirebaseCall {
            val resolvedGroupRef = if (!createsNewGroup) {
                recipeGroupsRef().document(effectiveTargetGroupId.value)
            } else {
                recipeGroupsRef().document
            }
            val resolvedGroupId = RecipeGroupId(resolvedGroupRef.id)
            val recipeRef = if (isCreate) {
                globalRecipesRef().document
            } else {
                globalRecipesRef().document(recipe.id.value)
            }

            val serializedIngredients = serializeIngredients(sanitizedIngredients)
            if (isCreate || createsNewGroup) {
                val wb = firestore.batch()
                if (createsNewGroup) {
                    val tokens = CanonicalIngredientCatalog.tokenize(*cleanAliases.toTypedArray())
                    wb.set(
                        resolvedGroupRef,
                        mapOf(
                            "canonicalTitle" to cleanGroupTitle,
                            "aliases" to cleanAliases,
                            "searchTokens" to tokens,
                            "createdBy" to uid,
                            "createdAt" to FieldValue.serverTimestamp,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    )
                }
                if (isCreate) {
                    val recipeData = mutableMapOf<String, Any>(
                        "groupId" to resolvedGroupId.value,
                        "title" to cleanTitle,
                        "servings" to recipe.servings,
                        "source" to recipe.source.name,
                        "ingredients" to serializedIngredients,
                        "steps" to cleanSteps,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp,
                        "updatedAt" to FieldValue.serverTimestamp,
                    )
                    cleanVariantLabel?.let { recipeData["variantLabel"] = it }
                    recipe.prepMinutes?.let { recipeData["prepMinutes"] = it }
                    recipe.cookMinutes?.let { recipeData["cookMinutes"] = it }
                    wb.set(recipeRef, recipeData)
                } else {
                    val updateData = mutableMapOf<String, Any?>(
                        "groupId" to resolvedGroupId.value,
                        "title" to cleanTitle,
                        "variantLabel" to (cleanVariantLabel ?: FieldValue.delete),
                        "servings" to recipe.servings,
                        "source" to recipe.source.name,
                        "ingredients" to serializedIngredients,
                        "steps" to cleanSteps,
                        "prepMinutes" to (recipe.prepMinutes ?: FieldValue.delete),
                        "cookMinutes" to (recipe.cookMinutes ?: FieldValue.delete),
                        "updatedAt" to FieldValue.serverTimestamp,
                    )
                    wb.update(recipeRef, updateData)
                }
                wb.commit()
            } else {
                val updateData = mutableMapOf<String, Any?>(
                    "groupId" to resolvedGroupId.value,
                    "title" to cleanTitle,
                    "variantLabel" to (cleanVariantLabel ?: FieldValue.delete),
                    "servings" to recipe.servings,
                    "source" to recipe.source.name,
                    "ingredients" to serializedIngredients,
                    "steps" to cleanSteps,
                    "prepMinutes" to (recipe.prepMinutes ?: FieldValue.delete),
                    "cookMinutes" to (recipe.cookMinutes ?: FieldValue.delete),
                    "updatedAt" to FieldValue.serverTimestamp,
                )
                recipeRef.update(updateData)
            }

            recipe.copy(
                id = RecipeId(recipeRef.id),
                title = cleanTitle,
                variantLabel = cleanVariantLabel,
                ingredients = sanitizedIngredients,
                steps = cleanSteps,
                scope = RecipeScope.GLOBAL,
                groupId = resolvedGroupId,
                createdBy = if (isCreate) UserId(uid) else recipe.createdBy,
            )
        }
    }

    override suspend fun deleteGlobalRecipe(recipeId: RecipeId): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (recipeId.value.isBlank()) {
            return AppResult.Failure(AppError.Validation("Invalid recipe ID.", field = "recipeId"))
        }
        return runFirebaseCall {
            globalRecipesRef().document(recipeId.value).update(
                mapOf<String, Any?>(
                    "deletedAt" to FieldValue.serverTimestamp,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
        }
    }

    override suspend fun publishHouseholdRecipeToGlobal(
        householdId: HouseholdId,
        recipeId: RecipeId,
        targetGroupId: RecipeGroupId?,
        newGroupTitle: String?,
        variantLabel: String?,
        canonicalMapping: Map<IngredientId, Pair<CanonicalIngredientId, IngredientForm>>,
    ): AppResult<Recipe> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        val privateRecipe = try {
            recipesRef(householdId).document(recipeId.value).get()
                .toActiveRecipeOrNull(RecipeScope.HOUSEHOLD)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return AppResult.Failure(e.toAppError())
        } ?: return AppResult.Failure(AppError.NotFound("Household recipe not found."))

        val mappedIngredients = privateRecipe.ingredients.map { item ->
            val mapped = canonicalMapping[item.ingredientId]
            val cid = item.canonicalIngredientId ?: mapped?.first
            val form = item.form ?: mapped?.second
            item.copy(
                canonicalIngredientId = cid,
                form = form,
            )
        }
        val candidate = privateRecipe.copy(
            id = RecipeId(""),
            ingredients = mappedIngredients,
            scope = RecipeScope.GLOBAL,
            groupId = targetGroupId,
            variantLabel = variantLabel,
        )
        return upsertGlobalRecipe(
            recipe = candidate,
            targetGroupId = targetGroupId,
            newGroupTitle = newGroupTitle ?: privateRecipe.title,
        )
    }

    override suspend fun appendGroupAlias(groupId: RecipeGroupId, alias: String): AppResult<Unit> {
        auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        val trimmed = alias.trim()
        RecipeValidation.validateGroupAliases(listOf(trimmed))?.let { return AppResult.Failure(it) }
        val normalizedNew = CanonicalIngredientCatalog.normalizeText(trimmed)
        return runFirebaseCall {
            val docRef = recipeGroupsRef().document(groupId.value)
            firestore.runTransaction {
                val existing = get(docRef).toRecipeGroupOrNull() ?: return@runTransaction
                if (existing.aliases.any { CanonicalIngredientCatalog.normalizeText(it) == normalizedNew }) {
                    return@runTransaction
                }
                if (existing.aliases.size >= RecipeValidation.MAX_GROUP_ALIASES) return@runTransaction
                val mergedAliases = existing.aliases + trimmed
                val mergedTokens = LinkedHashSet<String>(existing.searchTokens)
                for (tok in CanonicalIngredientCatalog.tokenize(*mergedAliases.toTypedArray())) {
                    if (mergedTokens.size >= CanonicalIngredientCatalog.MAX_SEARCH_TOKENS) break
                    mergedTokens.add(tok)
                }
                update(
                    docRef,
                    mapOf(
                        "aliases" to mergedAliases,
                        "searchTokens" to mergedTokens.toList(),
                        "updatedAt" to FieldValue.serverTimestamp,
                    ),
                )
            }
        }
    }

    private fun serializeIngredients(ingredients: List<RecipeIngredient>): List<Map<String, Any>> =
        ingredients.map { item ->
            mutableMapOf<String, Any>(
                "ingredientId" to item.ingredientId.value,
                "quantity" to item.quantity,
                "unit" to item.unit.name,
                "isOptional" to item.isOptional,
            ).apply {
                item.ingredientName.trim().takeIf { it.isNotEmpty() }?.let {
                    this["ingredientName"] = it
                }
                item.canonicalIngredientId?.value?.takeIf { it.isNotBlank() }?.let {
                    this["canonicalIngredientId"] = it
                }
                item.form?.let { this["form"] = it.name }
            }
        }

    private fun recipesRef(householdId: HouseholdId) =
        firestore.collection("households").document(householdId.value).collection("recipes")

    private fun globalRecipesRef() = firestore.collection("globalRecipes")

    private fun recipeGroupsRef() = firestore.collection("recipeGroups")

    private fun DocumentSnapshot.toRecipeGroupOrNull(): RecipeGroup? {
        if (!exists) return null
        val title = getOrNull<String>("canonicalTitle")?.takeIf { it.isNotBlank() } ?: return null
        val aliases = try {
            getOrNull<List<String>>("aliases").orEmpty().filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
        val tokens = try {
            getOrNull<List<String>>("searchTokens").orEmpty().filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
        val createdBy = getOrNull<String>("createdBy")?.takeIf { it.isNotBlank() }?.let(::UserId)
        return RecipeGroup(
            id = RecipeGroupId(id),
            canonicalTitle = title,
            aliases = aliases,
            searchTokens = tokens,
            createdBy = createdBy,
        )
    }

    private fun DocumentSnapshot.toActiveRecipeOrNull(scope: RecipeScope): Recipe? {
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
        val groupId = getOrNull<String>("groupId")?.takeIf { it.isNotBlank() }?.let(::RecipeGroupId)
        val variantLabel = getOrNull<String>("variantLabel")?.takeIf { it.isNotBlank() }
        val createdBy = getOrNull<String>("createdBy")?.takeIf { it.isNotBlank() }?.let(::UserId)

        return Recipe(
            id = RecipeId(id),
            title = title,
            servings = servings,
            source = source,
            ingredients = ingredients,
            steps = steps,
            prepMinutes = prepMinutes,
            cookMinutes = cookMinutes,
            scope = scope,
            groupId = groupId,
            variantLabel = variantLabel,
            createdBy = createdBy,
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
        val hasLocal = ingredientId.isNotBlank()
        val hasCanonical = canonicalIngredientId.isNotBlank()
        if (!hasLocal && !hasCanonical) return null
        val safeQty = quantity.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val parsedUnit = UnitType.entries.firstOrNull {
            it.name == unit || it.label.equals(unit, ignoreCase = true)
        } ?: UnitType.GRAM
        val parsedForm = form.takeIf { it.isNotBlank() }?.let { raw ->
            IngredientForm.entries.firstOrNull { it.name == raw }
        }
        return RecipeIngredient(
            ingredientId = IngredientId(ingredientId),
            quantity = safeQty,
            unit = parsedUnit,
            isOptional = isOptional,
            ingredientName = ingredientName,
            canonicalIngredientId = if (hasCanonical) CanonicalIngredientId(canonicalIngredientId) else null,
            form = parsedForm,
        )
    }

    private companion object {
        const val GLOBAL_RECIPES_LIMIT = 100
        const val GLOBAL_GROUPS_LIMIT = 100
        const val GROUP_VARIANTS_LIMIT = 50
    }
}
