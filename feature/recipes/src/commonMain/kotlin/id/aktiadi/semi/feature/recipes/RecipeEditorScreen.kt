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
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.RecipeValidation
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.QuantityFormatter
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.RecipeSource
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.ui.components.ErrorBanner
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
data class RecipeEditorRoute(val recipeId: String? = null)

data class RecipeEditorState(
    val activeHouseholdId: HouseholdId? = null,
    val editingRecipeId: RecipeId? = null,
    val recipeSource: RecipeSource = RecipeSource.USER,
    val title: String = "",
    val servingsText: String = "2",
    val prepMinutesText: String = "",
    val cookMinutesText: String = "",
    val recipeIngredients: List<RecipeIngredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val catalogIngredients: List<Ingredient> = emptyList(),
    val canEdit: Boolean = false,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
) {
    val isEditMode: Boolean get() = editingRecipeId != null
}

sealed interface RecipeEditorIntent {
    data class Init(val recipeId: RecipeId?) : RecipeEditorIntent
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
    ) : RecipeEditorIntent
    data class AddStep(val text: String) : RecipeEditorIntent
    data class RemoveStep(val index: Int) : RecipeEditorIntent
    data class MoveStep(val index: Int, val delta: Int) : RecipeEditorIntent
    data object Save : RecipeEditorIntent
    data object ClearError : RecipeEditorIntent
}

sealed interface RecipeEditorEffect {
    data class Saved(val recipeId: RecipeId) : RecipeEditorEffect
    data class IngredientCreated(val ingredient: Ingredient) : RecipeEditorEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
class RecipeEditorViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val recipeRepository: RecipeRepository,
    private val inventoryRepository: InventoryRepository,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
) : MviViewModel<RecipeEditorState, RecipeEditorIntent, RecipeEditorEffect>(RecipeEditorState()) {

    private val editingIdFlow = MutableStateFlow<RecipeId?>(null)
    private var populatedRecipeId: RecipeId? = null

    init {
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

            combine(ctxFlow, editingIdFlow) { (uid, active), rid ->
                Triple(uid, active, rid)
            }.flatMapLatest { (uid, active, rid) ->
                if (uid == null || active == null) {
                    flowOf(LoadedEditor())
                } else {
                    val catalogFlow = inventoryRepository.observeIngredients(active.id)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(emptyList())
                        }
                    val recipeFlow = if (rid == null) {
                        flowOf(null as Recipe?)
                    } else {
                        recipeRepository.observeRecipe(active.id, rid)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(null)
                            }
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
                    combine(catalogFlow, recipeFlow, canEditFlow) { catalog, recipe, canEdit ->
                        LoadedEditor(
                            householdId = active.id,
                            catalog = catalog.sortedBy { it.name.lowercase() },
                            existingRecipe = recipe,
                            canEdit = canEdit,
                        )
                    }
                }
            }.collect { loaded ->
                updateState { current ->
                    val householdSwitched = current.activeHouseholdId != null &&
                        loaded.householdId != null &&
                        current.activeHouseholdId != loaded.householdId
                    if (householdSwitched) {
                        populatedRecipeId = null
                        editingIdFlow.value = null
                    }
                    val existing = if (householdSwitched) null else loaded.existingRecipe
                    if (existing != null && existing.id != populatedRecipeId) {
                        populatedRecipeId = existing.id
                        current.copy(
                            activeHouseholdId = loaded.householdId,
                            editingRecipeId = existing.id,
                            recipeSource = existing.source,
                            title = existing.title,
                            servingsText = existing.servings.toString(),
                            prepMinutesText = existing.prepMinutes?.toString().orEmpty(),
                            cookMinutesText = existing.cookMinutes?.toString().orEmpty(),
                            recipeIngredients = existing.ingredients,
                            steps = existing.steps,
                            catalogIngredients = loaded.catalog,
                            canEdit = loaded.canEdit,
                        )
                    } else {
                        current.copy(
                            activeHouseholdId = loaded.householdId,
                            editingRecipeId = if (householdSwitched) null else current.editingRecipeId,
                            recipeSource = if (householdSwitched) RecipeSource.USER else current.recipeSource,
                            catalogIngredients = loaded.catalog,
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
        val canEdit: Boolean = false,
    )

    override fun reduce(state: RecipeEditorState, intent: RecipeEditorIntent): RecipeEditorState = when (intent) {
        is RecipeEditorIntent.TitleChanged -> state.copy(title = intent.value, errorMessage = null)
        is RecipeEditorIntent.ServingsChanged -> state.copy(servingsText = intent.value.filter(Char::isDigit).take(3), errorMessage = null)
        is RecipeEditorIntent.PrepMinutesChanged -> state.copy(prepMinutesText = intent.value.filter(Char::isDigit).take(4), errorMessage = null)
        is RecipeEditorIntent.CookMinutesChanged -> state.copy(cookMinutesText = intent.value.filter(Char::isDigit).take(4), errorMessage = null)
        is RecipeEditorIntent.AddIngredient -> state.copy(
            recipeIngredients = state.recipeIngredients + intent.item,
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
                editingIdFlow.value = intent.recipeId
                updateState { it.copy(editingRecipeId = intent.recipeId) }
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
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            val input = CreateIngredientInput(
                name = intent.name.trim(),
                defaultZone = intent.defaultZone,
                trackingMode = intent.trackingMode,
                baseUnit = intent.baseUnit.baseUnit,
                stapleLevel = if (intent.trackingMode == TrackingMode.LEVEL) StapleLevel.FULL else null,
            )
            when (val res = inventoryRepository.createIngredient(hid, input)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("ingredient_created", mapOf("source" to "recipe_editor"))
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
        val recipe = Recipe(
            id = current.editingRecipeId ?: RecipeId(""),
            title = current.title.trim(),
            servings = servings,
            source = current.recipeSource,
            ingredients = current.recipeIngredients,
            steps = current.steps.map { it.trim() }.filter { it.isNotEmpty() },
            prepMinutes = prep,
            cookMinutes = cook,
        )

        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = recipeRepository.upsertRecipe(hid, recipe)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent(
                        "recipe_saved",
                        mapOf(
                            "is_edit" to isEdit.toString(),
                            "ingredient_count" to recipe.ingredients.size.toString(),
                            "step_count" to recipe.steps.size.toString(),
                        ),
                    )
                    updateState { it.copy(isBusy = false, errorMessage = null) }
                    emitEffect(RecipeEditorEffect.Saved(res.data.id))
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "recipe_editor_save")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeEditorScreen(
    recipeId: RecipeId?,
    onBack: () -> Unit,
    onSaved: (RecipeId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecipeEditorViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showAddIngredientSheet by rememberSaveable { mutableStateOf(false) }
    var pendingCreatedIngredientId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftStepText by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(recipeId) {
        viewModel.onIntent(RecipeEditorIntent.Init(recipeId))
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is RecipeEditorEffect.Saved -> onSaved(effect.recipeId)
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
                title = { Text(if (state.isEditMode) "Edit Recipe" else "New Recipe") },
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
                        Text(if (state.isEditMode) "Save Changes" else "Create Recipe")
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

            itemsIndexed(state.recipeIngredients) { index, item ->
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
                                text = "${QuantityFormatter.formatCompactNumber(item.quantity)} ${item.unit.label}",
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

            item {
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

            itemsIndexed(state.steps) { index, step ->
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
            selectedCreatedId = pendingCreatedIngredientId,
            onConsumeCreatedId = { pendingCreatedIngredientId = null },
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            onClearError = { viewModel.onIntent(RecipeEditorIntent.ClearError) },
            onCreateIngredient = { name, zone, unit, mode ->
                viewModel.onIntent(RecipeEditorIntent.CreateIngredientInline(name, zone, unit, mode))
            },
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
    selectedCreatedId: String?,
    onConsumeCreatedId: () -> Unit,
    isBusy: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onCreateIngredient: (String, StorageZone, UnitType, TrackingMode) -> Unit,
    onAddIngredient: (RecipeIngredient) -> Unit,
    onDismiss: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showInlineCreate by rememberSaveable { mutableStateOf(false) }

    var newIngName by rememberSaveable { mutableStateOf("") }
    var newIngZoneName by rememberSaveable { mutableStateOf(StorageZone.FRIDGE.name) }
    var newIngUnitName by rememberSaveable { mutableStateOf(UnitType.GRAM.name) }
    var newIngModeName by rememberSaveable { mutableStateOf(TrackingMode.EXACT.name) }

    var qtyText by rememberSaveable { mutableStateOf("") }
    var unitName by rememberSaveable { mutableStateOf(UnitType.GRAM.name) }
    var isOptional by rememberSaveable { mutableStateOf(false) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    val selectedIngredient = catalogIngredients.firstOrNull { it.id.value == selectedId }

    LaunchedEffect(selectedCreatedId, catalogIngredients) {
        if (selectedCreatedId != null && catalogIngredients.any { it.id.value == selectedCreatedId }) {
            val ing = catalogIngredients.first { it.id.value == selectedCreatedId }
            selectedId = ing.id.value
            showInlineCreate = false
            unitName = ing.baseUnit.name
            qtyText = ""
            isOptional = false
            localError = null
            onClearError()
            onConsumeCreatedId()
        }
    }

    val compatibleUnits = remember(selectedIngredient?.baseUnit, selectedIngredient?.trackingMode) {
        val ing = selectedIngredient
        if (ing == null || ing.trackingMode == TrackingMode.LEVEL) {
            UnitType.entries
        } else {
            UnitType.entries.filter { it.family == ing.baseUnit.family }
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
                OutlinedTextField(
                    value = newIngName,
                    onValueChange = { newIngName = it },
                    label = { Text("Ingredient name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Default zone", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StorageZone.entries.forEach { z ->
                        FilterChip(
                            selected = newIngZoneName == z.name,
                            onClick = { newIngZoneName = z.name },
                            label = { Text(z.name.lowercase().replaceFirstChar(Char::uppercase)) },
                        )
                    }
                }
                Text("Base unit", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(UnitType.GRAM, UnitType.MILLILITER, UnitType.PIECE).forEach { u ->
                        FilterChip(
                            selected = newIngUnitName == u.name,
                            onClick = { newIngUnitName = u.name },
                            label = { Text(u.label) },
                        )
                    }
                }
                Text("Tracking mode", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = newIngModeName == TrackingMode.EXACT.name,
                        onClick = { newIngModeName = TrackingMode.EXACT.name },
                        label = { Text("Exact Qty") },
                    )
                    FilterChip(
                        selected = newIngModeName == TrackingMode.LEVEL.name,
                        onClick = { newIngModeName = TrackingMode.LEVEL.name },
                        label = { Text("Staple Level") },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        localError = null
                        onClearError()
                        showInlineCreate = false
                    }) { Text("Back") }
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            val zone = StorageZone.entries.firstOrNull { it.name == newIngZoneName } ?: StorageZone.FRIDGE
                            val unit = UnitType.entries.firstOrNull { it.name == newIngUnitName } ?: UnitType.GRAM
                            val mode = TrackingMode.entries.firstOrNull { it.name == newIngModeName } ?: TrackingMode.EXACT
                            onCreateIngredient(newIngName, zone, unit, mode)
                        },
                    ) { Text("Create & Select") }
                }
            } else if (selectedIngredient == null) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search ingredients") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                catalogIngredients.filter {
                    search.isBlank() || it.name.contains(search.trim(), ignoreCase = true)
                }.take(12).forEach { ing ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedId = ing.id.value
                                unitName = ing.baseUnit.name
                                qtyText = ""
                                isOptional = false
                                localError = null
                                onClearError()
                            }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(ing.name, style = MaterialTheme.typography.bodyLarge)
                        Text(ing.baseUnit.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
                TextButton(
                    onClick = {
                        newIngName = search.trim()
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
                    Text(selectedIngredient.name, style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        localError = null
                        onClearError()
                        selectedId = null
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
                        val unit = UnitType.entries.firstOrNull { it.name == unitName } ?: selectedIngredient.baseUnit
                        onAddIngredient(
                            RecipeIngredient(
                                ingredientId = selectedIngredient.id,
                                quantity = qty,
                                unit = unit,
                                isOptional = isOptional,
                                ingredientName = selectedIngredient.name,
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
