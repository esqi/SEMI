package id.aktiadi.semi.feature.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.CanonicalIngredientRepository
import id.aktiadi.semi.core.domain.CreateCanonicalIngredientInput
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpCanonicalIngredientRepository
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.RecipeValidation
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeGroup
import id.aktiadi.semi.core.model.RecipeGroupId
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.RecipeScope
import id.aktiadi.semi.core.model.RecipeSimilarityMatcher
import id.aktiadi.semi.core.model.RecipeSource
import id.aktiadi.semi.core.model.SimilarDishCandidate
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.displayLabel
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.IngredientFormFields
import id.aktiadi.semi.core.ui.components.IngredientFormValues
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data class RecipeEditorRoute(
    val recipeId: String? = null,
    val isGlobal: Boolean = true,
    val forkFromRecipeId: String? = null,
    val targetGroupId: String? = null,
)

data class RecipeEditorState(
    val activeHouseholdId: HouseholdId? = null,
    val editingRecipeId: RecipeId? = null,
    val isGlobal: Boolean = true,
    val isScopeLocked: Boolean = false,
    val selectedGroupId: RecipeGroupId? = null,
    val variantLabel: String = "",
    val recipeSource: RecipeSource = RecipeSource.USER,
    val title: String = "",
    val servingsText: String = "2",
    val prepMinutesText: String = "",
    val cookMinutesText: String = "",
    val recipeIngredients: List<RecipeIngredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val catalogIngredients: List<Ingredient> = emptyList(),
    val canonicalCatalog: List<CanonicalIngredient> = CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS,
    val recipeGroups: List<RecipeGroup> = emptyList(),
    val globalRecipes: List<Recipe> = emptyList(),
    val dismissedSimilarPrompt: Boolean = false,
    val canEdit: Boolean = false,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
) {
    val isEditMode: Boolean get() = editingRecipeId != null
    val selectedGroup: RecipeGroup? get() = selectedGroupId?.let { gid -> recipeGroups.firstOrNull { it.id == gid } }
    val similarDishCandidates: List<SimilarDishCandidate>
        get() {
            if (!isGlobal || selectedGroupId != null || dismissedSimilarPrompt || isEditMode) return emptyList()
            val cids = recipeIngredients.mapNotNull { it.canonicalIngredientId }.toSet()
            val byGroup = globalRecipes.filter { it.groupId != null }.groupBy { it.groupId!! }
            return RecipeSimilarityMatcher.findSimilarGroups(
                title = title,
                canonicalIngredientIds = cids,
                groups = recipeGroups,
                recipesByGroupId = byGroup,
                limit = 3,
            )
        }
}

sealed interface RecipeEditorIntent {
    data class Init(
        val recipeId: RecipeId?,
        val isGlobal: Boolean = true,
        val forkFromRecipeId: RecipeId? = null,
        val targetGroupId: RecipeGroupId? = null,
    ) : RecipeEditorIntent
    data class SetGlobal(val isGlobal: Boolean) : RecipeEditorIntent
    data class VariantLabelChanged(val value: String) : RecipeEditorIntent
    data class SelectGroup(val groupId: RecipeGroupId?) : RecipeEditorIntent
    data object DismissSimilarPrompt : RecipeEditorIntent
    data class TitleChanged(val value: String) : RecipeEditorIntent
    data class ServingsChanged(val value: String) : RecipeEditorIntent
    data class PrepMinutesChanged(val value: String) : RecipeEditorIntent
    data class CookMinutesChanged(val value: String) : RecipeEditorIntent
    data class AddIngredient(val item: RecipeIngredient) : RecipeEditorIntent
    data class RemoveIngredient(val index: Int) : RecipeEditorIntent
    data class CreateIngredientInline(
        val name: String,
        val defaultZone: StorageZone,
        val baseUnit: UnitType,
        val trackingMode: TrackingMode,
        val category: IngredientCategory = IngredientCategory.OTHER,
        val form: IngredientForm = IngredientForm.OTHER,
        val canonicalIngredientId: CanonicalIngredientId? = null,
        val lowStockThresholdText: String = "",
        val usualPackQtyText: String = "",
        val usualPackUnit: UnitType? = null,
        val kcalText: String = "",
        val sugarText: String = "",
        val sodiumText: String = "",
        val fatText: String = "",
        val proteinText: String = "",
        val carbsText: String = "",
    ) : RecipeEditorIntent
    data class AddStep(val text: String) : RecipeEditorIntent
    data class RemoveStep(val index: Int) : RecipeEditorIntent
    data class MoveStep(val index: Int, val delta: Int) : RecipeEditorIntent
    data object Save : RecipeEditorIntent
    data object ClearError : RecipeEditorIntent
}

sealed interface RecipeEditorEffect {
    data class Saved(val recipeId: RecipeId, val isGlobal: Boolean) : RecipeEditorEffect
    data class IngredientCreated(val ingredient: Ingredient) : RecipeEditorEffect
}

private data class EditorInitTarget(
    val recipeId: RecipeId?,
    val isGlobal: Boolean,
    val forkFromRecipeId: RecipeId?,
    val targetGroupId: RecipeGroupId?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class RecipeEditorViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val recipeRepository: RecipeRepository,
    private val inventoryRepository: InventoryRepository,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val canonicalIngredientRepository: CanonicalIngredientRepository = NoOpCanonicalIngredientRepository,
) : MviViewModel<RecipeEditorState, RecipeEditorIntent, RecipeEditorEffect>(RecipeEditorState()) {

    private val initTargetFlow = MutableStateFlow<EditorInitTarget?>(null)
    private var populatedKey: String? = null

    init {
        viewModelScope.launch {
            canonicalIngredientRepository.observeCatalog()
                .catch { e ->
                    if (e is CancellationException) throw e
                    emit(CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS)
                }
                .collect { catalog ->
                    updateState { it.copy(canonicalCatalog = catalog) }
                }
        }
        viewModelScope.launch {
            val ctxFlow = sessionManager.currentUserId
                .flatMapLatest { uid ->
                    if (uid == null) flowOf(null to emptyList<Household>())
                    else householdRepository.observeHouseholds(uid)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                        .map { uid to it }
                }
                .combine(sessionManager.activeHouseholdId) { (uid, homes), activeId ->
                    val active = homes.firstOrNull { it.id == activeId } ?: homes.firstOrNull()
                    uid to active
                }

            combine(ctxFlow, initTargetFlow) { (uid, active), target ->
                Triple(uid, active, target)
            }.flatMapLatest { (uid, active, target) ->
                if (uid == null || active == null) {
                    flowOf(LoadedEditor())
                } else {
                    val catalogFlow = inventoryRepository.observeIngredients(active.id)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                    val groupsFlow = recipeRepository.observeRecipeGroups()
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                    val globalRecipesFlow = recipeRepository.observeGlobalRecipes()
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                    val existingFlow = when {
                        target?.recipeId != null -> if (target.isGlobal) {
                            recipeRepository.observeGlobalRecipe(target.recipeId)
                        } else {
                            recipeRepository.observeRecipe(active.id, target.recipeId)
                        }
                        target?.forkFromRecipeId != null -> recipeRepository.observeGlobalRecipe(target.forkFromRecipeId)
                        else -> flowOf(null as Recipe?)
                    }.catch { e ->
                        if (e is CancellationException) throw e
                        emit(null)
                    }
                    val canEditFlow = householdRepository.observeMembers(active.id)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                        .map { members ->
                            val role = members.firstOrNull { it.userId == uid }?.role
                            role == MemberRole.OWNER || role == MemberRole.MEMBER
                        }
                    val metaFlow = combine(groupsFlow, globalRecipesFlow, canEditFlow) { g, r, c -> Triple(g, r, c) }
                    combine(catalogFlow, existingFlow, metaFlow) { catalog, recipe, (groups, globals, canEdit) ->
                        LoadedEditor(
                            householdId = active.id,
                            catalog = catalog.sortedBy { it.name.lowercase() },
                            existingRecipe = recipe,
                            recipeGroups = groups,
                            globalRecipes = globals,
                            canEdit = canEdit,
                            initTarget = target,
                        )
                    }
                }
            }.collect { loaded ->
                updateState { current ->
                    val householdSwitched = current.activeHouseholdId != null &&
                        loaded.householdId != null &&
                        current.activeHouseholdId != loaded.householdId
                    if (householdSwitched) {
                        populatedKey = null
                        initTargetFlow.value = null
                    }
                    val target = if (householdSwitched) null else loaded.initTarget
                    val existing = if (householdSwitched) null else loaded.existingRecipe
                    val popKey = target?.let { "${it.recipeId?.value}:${it.forkFromRecipeId?.value}:${it.isGlobal}" }

                    if (existing != null && popKey != null && popKey != populatedKey) {
                        populatedKey = popKey
                        val isFork = target.recipeId == null && target.forkFromRecipeId != null
                        current.copy(
                            activeHouseholdId = loaded.householdId,
                            editingRecipeId = if (isFork) null else existing.id,
                            isGlobal = if (isFork) true else existing.scope == RecipeScope.GLOBAL,
                            isScopeLocked = true,
                            selectedGroupId = target.targetGroupId ?: existing.groupId,
                            variantLabel = if (isFork) "" else existing.variantLabel.orEmpty(),
                            recipeSource = existing.source,
                            title = existing.title,
                            servingsText = existing.servings.toString(),
                            prepMinutesText = existing.prepMinutes?.toString().orEmpty(),
                            cookMinutesText = existing.cookMinutes?.toString().orEmpty(),
                            recipeIngredients = existing.ingredients,
                            steps = existing.steps,
                            catalogIngredients = loaded.catalog,
                            recipeGroups = loaded.recipeGroups,
                            globalRecipes = loaded.globalRecipes,
                            canEdit = loaded.canEdit,
                        )
                    } else {
                        current.copy(
                            activeHouseholdId = loaded.householdId,
                            editingRecipeId = if (householdSwitched) null else current.editingRecipeId,
                            isGlobal = if (householdSwitched) true else current.isGlobal,
                            isScopeLocked = if (householdSwitched) false else current.isScopeLocked,
                            selectedGroupId = if (householdSwitched) null else current.selectedGroupId,
                            variantLabel = if (householdSwitched) "" else current.variantLabel,
                            dismissedSimilarPrompt = if (householdSwitched) false else current.dismissedSimilarPrompt,
                            recipeSource = if (householdSwitched) RecipeSource.USER else current.recipeSource,
                            catalogIngredients = loaded.catalog,
                            recipeGroups = loaded.recipeGroups,
                            globalRecipes = loaded.globalRecipes,
                            canEdit = loaded.canEdit,
                            title = if (householdSwitched) "" else current.title,
                            servingsText = if (householdSwitched) "2" else current.servingsText,
                            prepMinutesText = if (householdSwitched) "" else current.prepMinutesText,
                            cookMinutesText = if (householdSwitched) "" else current.cookMinutesText,
                            recipeIngredients = if (householdSwitched) emptyList() else current.recipeIngredients,
                            steps = if (householdSwitched) emptyList() else current.steps,
                            errorMessage = if (householdSwitched) null else current.errorMessage,
                        )
                    }
                }
            }
        }
    }

    private data class LoadedEditor(
        val householdId: HouseholdId? = null,
        val catalog: List<Ingredient> = emptyList(),
        val existingRecipe: Recipe? = null,
        val recipeGroups: List<RecipeGroup> = emptyList(),
        val globalRecipes: List<Recipe> = emptyList(),
        val canEdit: Boolean = false,
        val initTarget: EditorInitTarget? = null,
    )

    override fun reduce(state: RecipeEditorState, intent: RecipeEditorIntent): RecipeEditorState = when (intent) {
        is RecipeEditorIntent.SetGlobal -> if (state.isScopeLocked) state else state.copy(isGlobal = intent.isGlobal, errorMessage = null)
        is RecipeEditorIntent.VariantLabelChanged -> state.copy(variantLabel = intent.value, errorMessage = null)
        is RecipeEditorIntent.SelectGroup -> state.copy(selectedGroupId = intent.groupId, errorMessage = null)
        RecipeEditorIntent.DismissSimilarPrompt -> state.copy(dismissedSimilarPrompt = true)
        is RecipeEditorIntent.TitleChanged -> state.copy(title = intent.value, dismissedSimilarPrompt = false, errorMessage = null)
        is RecipeEditorIntent.ServingsChanged -> state.copy(servingsText = intent.value.filter(Char::isDigit).take(3), errorMessage = null)
        is RecipeEditorIntent.PrepMinutesChanged -> state.copy(prepMinutesText = intent.value.filter(Char::isDigit).take(4), errorMessage = null)
        is RecipeEditorIntent.CookMinutesChanged -> state.copy(cookMinutesText = intent.value.filter(Char::isDigit).take(4), errorMessage = null)
        is RecipeEditorIntent.AddIngredient -> state.copy(
            recipeIngredients = state.recipeIngredients + intent.item,
            dismissedSimilarPrompt = false,
            errorMessage = null,
        )
        is RecipeEditorIntent.RemoveIngredient -> state.copy(
            recipeIngredients = state.recipeIngredients.filterIndexed { i, _ -> i != intent.index },
        )
        is RecipeEditorIntent.AddStep -> {
            val trimmed = intent.text.trim()
            if (trimmed.isEmpty()) state else state.copy(steps = state.steps + trimmed, errorMessage = null)
        }
        is RecipeEditorIntent.RemoveStep -> state.copy(
            steps = state.steps.filterIndexed { i, _ -> i != intent.index },
        )
        is RecipeEditorIntent.MoveStep -> {
            val target = intent.index + intent.delta
            if (intent.index !in state.steps.indices || target !in state.steps.indices) {
                state
            } else {
                val mutable = state.steps.toMutableList()
                val item = mutable.removeAt(intent.index)
                mutable.add(target, item)
                state.copy(steps = mutable)
            }
        }
        RecipeEditorIntent.ClearError -> state.copy(errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: RecipeEditorIntent) {
        when (intent) {
            is RecipeEditorIntent.Init -> {
                val target = EditorInitTarget(
                    recipeId = intent.recipeId,
                    isGlobal = intent.isGlobal,
                    forkFromRecipeId = intent.forkFromRecipeId,
                    targetGroupId = intent.targetGroupId,
                )
                initTargetFlow.value = target
                val lock = intent.recipeId != null || intent.forkFromRecipeId != null
                updateState {
                    it.copy(
                        editingRecipeId = intent.recipeId,
                        isGlobal = intent.isGlobal || intent.forkFromRecipeId != null,
                        isScopeLocked = lock,
                        selectedGroupId = intent.targetGroupId,
                        dismissedSimilarPrompt = false,
                    )
                }
            }
            is RecipeEditorIntent.CreateIngredientInline -> createIngredientInline(intent)
            RecipeEditorIntent.Save -> save()
            else -> Unit
        }
    }

    private fun createIngredientInline(intent: RecipeEditorIntent.CreateIngredientInline) {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return
        InventoryValidation.validateIngredientName(intent.name, current.catalogIngredients.map { it.name }.toSet())?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        val baseUnit = intent.baseUnit.baseUnit
        val threshold = when (val p = InventoryValidation.parseOptionalPositiveDouble(intent.lowStockThresholdText, "lowStockThreshold")) {
            is AppResult.Success -> p.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = p.error.message) }
                return
            }
        }
        val packQty = when (val p = InventoryValidation.parseOptionalPositiveDouble(intent.usualPackQtyText, "usualPack")) {
            is AppResult.Success -> p.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = p.error.message) }
                return
            }
        }
        val packUnit = if (packQty != null) (intent.usualPackUnit ?: baseUnit) else null
        InventoryValidation.validateUsualPack(packQty, packUnit, baseUnit)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        val nutrition = when (
            val p = InventoryValidation.parseOptionalNutrition(
                kcalText = intent.kcalText,
                sugarText = intent.sugarText,
                sodiumText = intent.sodiumText,
                fatText = intent.fatText,
                proteinText = intent.proteinText,
                carbsText = intent.carbsText,
            )
        ) {
            is AppResult.Success -> p.data
            is AppResult.Failure -> {
                updateState { s -> s.copy(errorMessage = p.error.message) }
                return
            }
        }
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            var resolvedCanonicalId = intent.canonicalIngredientId
            var resolvedForm = intent.form
            if (resolvedCanonicalId == null && intent.name.isNotBlank()) {
                val auto = CanonicalIngredientCatalog.findBestAutoLink(
                    name = intent.name,
                    category = intent.category,
                    form = resolvedForm,
                    overlay = current.canonicalCatalog,
                )
                if (auto != null) {
                    resolvedCanonicalId = auto.id
                    if (resolvedForm == IngredientForm.OTHER) resolvedForm = auto.form
                }
            }
            resolvedCanonicalId?.let { cid ->
                val conflict = current.catalogIngredients.firstOrNull { it.canonicalIngredientId == cid }
                if (conflict != null) {
                    updateState { it.copy(isBusy = false, errorMessage = "Already linked to \"${conflict.name}\" in your fridge.") }
                    return@launch
                }
            }
            val input = CreateIngredientInput(
                name = intent.name.trim(),
                defaultZone = intent.defaultZone,
                trackingMode = intent.trackingMode,
                baseUnit = baseUnit,
                stapleLevel = if (intent.trackingMode == TrackingMode.LEVEL) StapleLevel.FULL else null,
                lowStockThreshold = threshold,
                usualPackQty = packQty,
                usualPackUnit = packUnit,
                nutritionPer100Unit = nutrition,
                category = intent.category,
                canonicalIngredientId = resolvedCanonicalId,
                form = resolvedForm,
            )
            when (val res = inventoryRepository.createIngredient(hid, input)) {
                is AppResult.Success -> {
                    val createdName = intent.name.trim()
                    if (createdName.isNotEmpty()) {
                        if (resolvedCanonicalId != null) {
                            val _ = canonicalIngredientRepository.appendAlias(resolvedCanonicalId, createdName)
                        } else {
                            val canon = canonicalIngredientRepository.createOrReuse(
                                CreateCanonicalIngredientInput(
                                    canonicalName = createdName,
                                    baseConcept = CanonicalIngredientCatalog.slugifyConcept(createdName),
                                    form = resolvedForm,
                                    category = intent.category,
                                    defaultZone = intent.defaultZone,
                                    baseUnit = baseUnit,
                                    nutritionPer100Unit = nutrition,
                                ),
                            )
                            if (canon is AppResult.Success) {
                                val _ = inventoryRepository.bulkLinkCanonicalIngredients(
                                    hid,
                                    mapOf(res.data.id to (canon.data.id to canon.data.form)),
                                )
                            }
                        }
                    }
                    analyticsTracker.logEvent(
                        "ingredient_created",
                        mapOf("source" to "recipe_editor", "category" to intent.category.name, "form" to resolvedForm.name),
                    )
                    updateState {
                        it.copy(
                            isBusy = false,
                            catalogIngredients = (it.catalogIngredients + res.data).sortedBy { ing -> ing.name.lowercase() },
                        )
                    }
                    emitEffect(RecipeEditorEffect.IngredientCreated(res.data))
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "recipe_editor_create_ingredient")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun save() {
        val current = state.value
        val hid = current.activeHouseholdId ?: return
        if (!current.canEdit || current.isBusy) return

        val servings = current.servingsText.toIntOrNull() ?: 0
        val prep = current.prepMinutesText.takeIf { it.isNotBlank() }?.toIntOrNull()
        val cook = current.cookMinutesText.takeIf { it.isNotBlank() }?.toIntOrNull()
        val byId = current.catalogIngredients.associateBy { it.id }

        RecipeValidation.validateTitle(current.title)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        if (current.isGlobal) {
            RecipeValidation.validateVariantLabel(current.variantLabel)?.let {
                updateState { s -> s.copy(errorMessage = it.message) }
                return
            }
        }
        RecipeValidation.validateServings(servings)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        RecipeValidation.validateOptionalMinutes(prep, "prepMinutes")?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        RecipeValidation.validateOptionalMinutes(cook, "cookMinutes")?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        RecipeValidation.validateIngredients(current.recipeIngredients, byId)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }
        RecipeValidation.validateSteps(current.steps)?.let {
            updateState { s -> s.copy(errorMessage = it.message) }
            return
        }

        val isEdit = current.editingRecipeId != null
        val normalizedIngredients = current.recipeIngredients.map { req ->
            val withCanonical = if (req.canonicalIngredientId != null) {
                req
            } else {
                val local = byId[req.ingredientId]
                req.copy(
                    canonicalIngredientId = local?.canonicalIngredientId,
                    form = local?.form,
                )
            }
            if (current.isGlobal && withCanonical.canonicalIngredientId?.value?.isNotBlank() != true) {
                updateState { s ->
                    s.copy(
                        errorMessage = "Link every ingredient to a global canonical item before publishing.",
                    )
                }
                return
            }
            if (current.isGlobal) {
                withCanonical.copy(ingredientId = IngredientId(""))
            } else {
                withCanonical
            }
        }
        val recipe = Recipe(
            id = current.editingRecipeId ?: RecipeId(""),
            title = current.title.trim(),
            servings = servings,
            source = current.recipeSource,
            ingredients = normalizedIngredients,
            steps = current.steps.map { it.trim() }.filter { it.isNotEmpty() },
            prepMinutes = prep,
            cookMinutes = cook,
            scope = if (current.isGlobal) RecipeScope.GLOBAL else RecipeScope.HOUSEHOLD,
            groupId = if (current.isGlobal) current.selectedGroupId else null,
            variantLabel = if (current.isGlobal) current.variantLabel.trim().ifEmpty { null } else null,
        )

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            val res = if (current.isGlobal) {
                recipeRepository.upsertGlobalRecipe(
                    recipe = recipe,
                    targetGroupId = current.selectedGroupId,
                    newGroupTitle = current.title.trim(),
                )
            } else {
                recipeRepository.upsertRecipe(hid, recipe)
            }
            when (res) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "recipe_saved",
                        mapOf(
                            "is_edit" to isEdit.toString(),
                            "scope" to recipe.scope.name,
                            "ingredient_count" to recipe.ingredients.size.toString(),
                            "step_count" to recipe.steps.size.toString(),
                        ),
                    )
                    updateState { it.copy(isBusy = false, errorMessage = null) }
                    emitEffect(RecipeEditorEffect.Saved(res.data.id, current.isGlobal))
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "recipe_editor_save")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeEditorScreen(
    recipeId: RecipeId?,
    onBack: () -> Unit,
    onSaved: (RecipeId, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    initialIsGlobal: Boolean = true,
    forkFromRecipeId: RecipeId? = null,
    initialTargetGroupId: RecipeGroupId? = null,
    viewModel: RecipeEditorViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showAddIngredientSheet by rememberSaveable { mutableStateOf(false) }
    var pendingCreatedIngredientId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftStepText by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(recipeId, initialIsGlobal, forkFromRecipeId, initialTargetGroupId) {
        viewModel.onIntent(
            RecipeEditorIntent.Init(
                recipeId = recipeId,
                isGlobal = initialIsGlobal,
                forkFromRecipeId = forkFromRecipeId,
                targetGroupId = initialTargetGroupId,
            ),
        )
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is RecipeEditorEffect.Saved -> onSaved(effect.recipeId, effect.isGlobal)
                is RecipeEditorEffect.IngredientCreated -> {
                    pendingCreatedIngredientId = effect.ingredient.id.value
                }
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            state.isEditMode -> "Edit Recipe"
                            forkFromRecipeId != null -> "Fork as Variant"
                            else -> "New Recipe"
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.errorMessage?.takeIf { !showAddIngredientSheet }?.let { ErrorBanner(it) }
                Button(
                    onClick = { viewModel.onIntent(RecipeEditorIntent.Save) },
                    enabled = state.canEdit && !state.isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(if (state.isEditMode) "Save Changes" else if (state.isGlobal) "Publish Recipe" else "Save Private Recipe")
                    }
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                if (!state.canEdit) {
                    ErrorBanner("View-only members cannot edit recipes.")
                }
            }

            if (!state.isScopeLocked) {
                item {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            selected = state.isGlobal,
                            enabled = state.canEdit && !state.isBusy,
                            onClick = { viewModel.onIntent(RecipeEditorIntent.SetGlobal(true)) },
                        ) { Text("Global (Shared)") }
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            selected = !state.isGlobal,
                            enabled = state.canEdit && !state.isBusy,
                            onClick = { viewModel.onIntent(RecipeEditorIntent.SetGlobal(false)) },
                        ) { Text("Private (Household)") }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = state.title,
                            onValueChange = { viewModel.onIntent(RecipeEditorIntent.TitleChanged(it)) },
                            label = { Text("Recipe title") },
                            singleLine = true,
                            enabled = state.canEdit && !state.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (state.isGlobal) {
                            OutlinedTextField(
                                value = state.variantLabel,
                                onValueChange = { viewModel.onIntent(RecipeEditorIntent.VariantLabelChanged(it)) },
                                label = { Text("Variant label (optional, e.g. Spicy, Low Sodium)") },
                                singleLine = true,
                                enabled = state.canEdit && !state.isBusy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            state.selectedGroup?.let { grp ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Variant of: ${grp.canonicalTitle}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (!state.isEditMode && forkFromRecipeId == null) {
                                        TextButton(onClick = { viewModel.onIntent(RecipeEditorIntent.SelectGroup(null)) }) {
                                            Text("Detach")
                                        }
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.servingsText,
                                onValueChange = { viewModel.onIntent(RecipeEditorIntent.ServingsChanged(it)) },
                                label = { Text("Servings") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                enabled = state.canEdit && !state.isBusy,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.prepMinutesText,
                                onValueChange = { viewModel.onIntent(RecipeEditorIntent.PrepMinutesChanged(it)) },
                                label = { Text("Prep min") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                enabled = state.canEdit && !state.isBusy,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.cookMinutesText,
                                onValueChange = { viewModel.onIntent(RecipeEditorIntent.CookMinutesChanged(it)) },
                                label = { Text("Cook min") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                enabled = state.canEdit && !state.isBusy,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (state.similarDishCandidates.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Similar dish found — add as a variant?",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                TextButton(onClick = { viewModel.onIntent(RecipeEditorIntent.DismissSimilarPrompt) }) {
                                    Text("Keep Separate")
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.similarDishCandidates.forEach { candidate ->
                                    AssistChip(
                                        onClick = { viewModel.onIntent(RecipeEditorIntent.SelectGroup(candidate.group.id)) },
                                        label = { Text("Attach: ${candidate.group.canonicalTitle}") },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Ingredients (${state.recipeIngredients.size})", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(
                        onClick = {
                            viewModel.onIntent(RecipeEditorIntent.ClearError)
                            showAddIngredientSheet = true
                        },
                        enabled = state.canEdit && !state.isBusy,
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Add")
                    }
                }
            }

            itemsIndexed(
                items = state.recipeIngredients,
                key = { index, item -> "${item.canonicalIngredientId?.value ?: item.ingredientId.value}-${item.form?.name.orEmpty()}-$index" },
                contentType = { _, _ -> "recipe_ingredient" },
            ) { index, item ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (item.isOptional) "${item.ingredientName.ifBlank { "Ingredient" }} (optional)" else item.ingredientName.ifBlank { "Ingredient" },
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = buildString {
                                    append("${QuantityFormatter.formatCompactNumber(item.quantity)} ${item.unit.label}")
                                    item.form?.takeIf { it != IngredientForm.OTHER }?.let { append(" • ${it.displayLabel}") }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { viewModel.onIntent(RecipeEditorIntent.RemoveIngredient(index)) },
                            enabled = !state.isBusy,
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            item(contentType = "steps_header") {
                Text("Steps (${state.steps.size})", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = draftStepText,
                        onValueChange = { draftStepText = it },
                        label = { Text("Add a step") },
                        enabled = state.canEdit && !state.isBusy,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = {
                            if (draftStepText.isNotBlank()) {
                                viewModel.onIntent(RecipeEditorIntent.AddStep(draftStepText))
                                draftStepText = ""
                            }
                        },
                        enabled = state.canEdit && !state.isBusy && draftStepText.isNotBlank(),
                    ) {
                        Text("Add")
                    }
                }
            }

            itemsIndexed(
                items = state.steps,
                key = { index, _ -> "step-$index" },
                contentType = { _, _ -> "recipe_step" },
            ) { index, step ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${index + 1}. $step",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { viewModel.onIntent(RecipeEditorIntent.MoveStep(index, -1)) },
                            enabled = index > 0 && !state.isBusy,
                        ) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
                        }
                        IconButton(
                            onClick = { viewModel.onIntent(RecipeEditorIntent.MoveStep(index, 1)) },
                            enabled = index < state.steps.lastIndex && !state.isBusy,
                        ) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
                        }
                        IconButton(
                            onClick = { viewModel.onIntent(RecipeEditorIntent.RemoveStep(index)) },
                            enabled = !state.isBusy,
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove step", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showAddIngredientSheet) {
        AddRecipeIngredientSheet(
            catalogIngredients = state.catalogIngredients,
            canonicalCatalog = state.canonicalCatalog,
            selectedCreatedId = pendingCreatedIngredientId,
            onConsumeCreatedId = { pendingCreatedIngredientId = null },
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onClearError = { viewModel.onIntent(RecipeEditorIntent.ClearError) },
            onCreateIngredient = { viewModel.onIntent(it) },
            onAddIngredient = { item ->
                viewModel.onIntent(RecipeEditorIntent.AddIngredient(item))
                showAddIngredientSheet = false
            },
            onDismiss = {
                pendingCreatedIngredientId = null
                viewModel.onIntent(RecipeEditorIntent.ClearError)
                showAddIngredientSheet = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddRecipeIngredientSheet(
    catalogIngredients: List<Ingredient>,
    canonicalCatalog: List<CanonicalIngredient>,
    selectedCreatedId: String?,
    onConsumeCreatedId: () -> Unit,
    isBusy: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onCreateIngredient: (RecipeEditorIntent.CreateIngredientInline) -> Unit,
    onAddIngredient: (RecipeIngredient) -> Unit,
    onDismiss: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var selectedLocalId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedCanonicalId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedDisplayName by rememberSaveable { mutableStateOf("") }
    var selectedBaseUnitName by rememberSaveable { mutableStateOf(UnitType.GRAM.name) }
    var selectedFormName by rememberSaveable { mutableStateOf<String?>(null) }
    var showInlineCreate by rememberSaveable { mutableStateOf(false) }
    var newIngForm by remember { mutableStateOf(IngredientFormValues()) }

    var qtyText by rememberSaveable { mutableStateOf("") }
    var unitName by rememberSaveable { mutableStateOf(UnitType.GRAM.name) }
    var isOptional by rememberSaveable { mutableStateOf(false) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    val hasSelection = selectedLocalId != null || selectedCanonicalId != null
    val selectedBaseUnit = UnitType.entries.firstOrNull { it.name == selectedBaseUnitName } ?: UnitType.GRAM
    val selectedLocal = catalogIngredients.firstOrNull { it.id.value == selectedLocalId }

    LaunchedEffect(selectedCreatedId, catalogIngredients) {
        if (selectedCreatedId != null && catalogIngredients.any { it.id.value == selectedCreatedId }) {
            val ing = catalogIngredients.first { it.id.value == selectedCreatedId }
            selectedLocalId = ing.id.value
            selectedCanonicalId = ing.canonicalIngredientId?.value
            selectedDisplayName = ing.name
            selectedBaseUnitName = ing.baseUnit.name
            selectedFormName = ing.form.name
            showInlineCreate = false
            unitName = ing.baseUnit.name
            qtyText = ""
            isOptional = false
            localError = null
            onClearError()
            onConsumeCreatedId()
        }
    }

    val compatibleUnits = remember(selectedBaseUnit, selectedLocal?.trackingMode) {
        if (selectedLocal?.trackingMode == TrackingMode.LEVEL) {
            UnitType.entries
        } else {
            UnitType.entries.filter { it.family == selectedBaseUnit.family }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                if (showInlineCreate) "New Ingredient" else "Add Recipe Ingredient",
                style = MaterialTheme.typography.titleLarge,
            )
            (localError ?: errorMessage)?.let { ErrorBanner(it) }

            if (showInlineCreate) {
                IngredientFormFields(
                    values = newIngForm,
                    onValuesChange = { newIngForm = it },
                    enabled = !isBusy,
                    moreDetailsInitiallyExpanded = false,
                    canonicalCatalog = canonicalCatalog,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        localError = null
                        onClearError()
                        showInlineCreate = false
                    }) { Text("Back") }
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            onCreateIngredient(
                                RecipeEditorIntent.CreateIngredientInline(
                                    name = newIngForm.name,
                                    defaultZone = newIngForm.defaultZone,
                                    baseUnit = newIngForm.baseUnit,
                                    trackingMode = newIngForm.trackingMode,
                                    category = newIngForm.category,
                                    form = newIngForm.form,
                                    canonicalIngredientId = newIngForm.canonicalIngredientId,
                                    lowStockThresholdText = newIngForm.lowStockThresholdText,
                                    usualPackQtyText = newIngForm.usualPackQtyText,
                                    usualPackUnit = newIngForm.usualPackUnit,
                                    kcalText = newIngForm.kcalText,
                                    sugarText = newIngForm.sugarText,
                                    sodiumText = newIngForm.sodiumText,
                                    fatText = newIngForm.fatText,
                                    proteinText = newIngForm.proteinText,
                                    carbsText = newIngForm.carbsText,
                                ),
                            )
                        },
                    ) { Text("Create & Select") }
                }
            } else if (!hasSelection) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search fridge or global catalog") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val q = search.trim()
                val localHits = catalogIngredients.filter {
                    q.isBlank() || it.name.contains(q, ignoreCase = true)
                }.take(8)
                val localCanonicalIds = localHits.mapNotNull { it.canonicalIngredientId }.toSet()
                val globalHits = if (q.length >= 2) {
                    CanonicalIngredientCatalog.findMatches(
                        query = q,
                        overlay = canonicalCatalog,
                        catalogAlreadyMerged = true,
                        limit = 8,
                    ).map { it.canonical }.filterNot { it.id in localCanonicalIds }
                } else {
                    emptyList()
                }
                if (localHits.isNotEmpty()) {
                    Text("In Your Fridge", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    localHits.forEach { ing ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedLocalId = ing.id.value
                                    selectedCanonicalId = ing.canonicalIngredientId?.value
                                    selectedDisplayName = ing.name
                                    selectedBaseUnitName = ing.baseUnit.name
                                    selectedFormName = ing.form.name
                                    unitName = ing.baseUnit.name
                                    qtyText = ""
                                    isOptional = false
                                    localError = null
                                    onClearError()
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(ing.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(ing.baseUnit.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
                if (globalHits.isNotEmpty()) {
                    Text("Global Catalog", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    globalHits.forEach { canon ->
                        val matchingFridge = catalogIngredients.firstOrNull { it.canonicalIngredientId == canon.id }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedLocalId = matchingFridge?.id?.value
                                    selectedCanonicalId = canon.id.value
                                    selectedDisplayName = matchingFridge?.name ?: canon.canonicalName
                                    selectedBaseUnitName = (matchingFridge?.baseUnit ?: canon.baseUnit).name
                                    selectedFormName = canon.form.name
                                    unitName = (matchingFridge?.baseUnit ?: canon.baseUnit).name
                                    qtyText = ""
                                    isOptional = false
                                    localError = null
                                    onClearError()
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(canon.canonicalName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "${canon.form.displayLabel}${if (matchingFridge != null) " • In fridge" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(canon.baseUnit.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
                TextButton(
                    onClick = {
                        newIngForm = IngredientFormValues().withName(q)
                        showInlineCreate = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(" Create New Ingredient")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(selectedDisplayName, style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        localError = null
                        onClearError()
                        selectedLocalId = null
                        selectedCanonicalId = null
                    }) { Text("Change") }
                }
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("Quantity") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    compatibleUnits.forEach { u ->
                        FilterChip(
                            selected = unitName == u.name,
                            onClick = { unitName = u.name },
                            label = { Text(u.label) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Optional / garnish", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isOptional, onCheckedChange = { isOptional = it })
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val qty = qtyText.replace(',', '.').toDoubleOrNull()
                        if (qty == null || !qty.isFinite() || qty <= 0.0) {
                            localError = "Enter a quantity greater than 0."
                            return@Button
                        }
                        val unit = UnitType.entries.firstOrNull { it.name == unitName } ?: selectedBaseUnit
                        val parsedForm = selectedFormName?.let { raw ->
                            IngredientForm.entries.firstOrNull { it.name == raw }
                        }
                        onAddIngredient(
                            RecipeIngredient(
                                ingredientId = IngredientId(selectedLocalId.orEmpty()),
                                quantity = qty,
                                unit = unit,
                                isOptional = isOptional,
                                ingredientName = selectedDisplayName,
                                canonicalIngredientId = selectedCanonicalId?.let(::CanonicalIngredientId),
                                form = parsedForm,
                            ),
                        )
                    },
                ) {
                    Text("Add to Recipe")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
