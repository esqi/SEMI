package id.aktiadi.semi.feature.household

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.HouseholdValidation
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.NoOpAnalyticsTracker
import id.aktiadi.semi.core.domain.NoOpErrorReporter
import id.aktiadi.semi.core.domain.NoOpInventoryRepository
import id.aktiadi.semi.core.domain.NoOpPreparedMealRepository
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.NoOpRecipeRepository
import id.aktiadi.semi.core.domain.PreparedMealRepository
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.reportIfUnexpected
import id.aktiadi.semi.core.model.BudgetCycleCalculator
import id.aktiadi.semi.core.model.CurrencySpec
import id.aktiadi.semi.core.model.ExpiryEvaluator
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PreparedMeal
import id.aktiadi.semi.core.model.PreparedMealId
import id.aktiadi.semi.core.model.Purchase
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.formatEpochMillisDate
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.CoachMarkEffect
import id.aktiadi.semi.core.ui.components.EmptyStateView
import id.aktiadi.semi.core.ui.components.ExpiryBadge
import id.aktiadi.semi.core.ui.components.LeftoverMealCard
import id.aktiadi.semi.core.ui.components.MoneyText
import id.aktiadi.semi.core.ui.components.coachMarkTarget
import id.aktiadi.semi.core.ui.mvi.MviViewModel
import id.aktiadi.semi.core.ui.platform.CoachMarkId
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import id.aktiadi.semi.core.ui.platform.FtueController
import id.aktiadi.semi.core.ui.theme.SemiThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

@Serializable
data object HomeRoute

data class HomeState(
    val activeHousehold: Household? = null,
    val households: List<Household> = emptyList(),
    val monthlySpent: Money = Money(0L, "IDR"),
    val expiringSoonCount: Int = 0,
    val leftovers: List<PreparedMeal> = emptyList(),
    val recentPurchases: List<Purchase> = emptyList(),
    val canEdit: Boolean = false,
    val hasStockedKitchen: Boolean = false,
    val hasSavedRecipe: Boolean = false,
    val errorMessage: String? = null,
    val isBusy: Boolean = false,
    val today: LocalDate = todayLocalDate(),
) {
    val leftoverCount: Int get() = leftovers.size
    val hasMultipleMembers: Boolean get() = (activeHousehold?.memberIds?.size ?: 0) > 1
    val householdName: String get() = activeHousehold?.name ?: "My Home"
    val monthlyBudget: Money?
        get() = activeHousehold?.let { h ->
            h.monthlyGroceryBudgetMinor?.let { Money(it, h.currencyCode) }
        }
}

sealed interface HomeIntent {
    data object Refresh : HomeIntent
    data class SwitchHousehold(val id: HouseholdId) : HomeIntent
    data class CreateHousehold(val name: String, val currencyCode: String) : HomeIntent
    data class JoinByCode(val code: String) : HomeIntent
    data class EatOneLeftover(val mealId: PreparedMealId) : HomeIntent
    data class DiscardLeftover(val mealId: PreparedMealId) : HomeIntent
    data object ClearError : HomeIntent
}

sealed interface HomeEffect {
    data object HouseholdCreated : HomeEffect
    data object HouseholdJoined : HomeEffect
    data object LeftoverDiscarded : HomeEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val sessionManager: SessionManager,
    private val householdRepository: HouseholdRepository,
    private val analyticsTracker: AnalyticsTracker = NoOpAnalyticsTracker,
    private val errorReporter: ErrorReporter = NoOpErrorReporter,
    private val inventoryRepository: InventoryRepository = NoOpInventoryRepository,
    private val purchaseRepository: PurchaseRepository = NoOpPurchaseRepository,
    private val preparedMealRepository: PreparedMealRepository = NoOpPreparedMealRepository,
    private val recipeRepository: RecipeRepository = NoOpRecipeRepository,
    private val todayProvider: () -> LocalDate = { todayLocalDate() },
) : MviViewModel<HomeState, HomeIntent, HomeEffect>(HomeState(today = todayProvider())) {

    private data class HomeSnapshot(
        val households: List<Household>,
        val active: Household?,
        val expiringSoonCount: Int,
        val hasIngredients: Boolean,
        val hasRecipes: Boolean,
        val purchases: List<Purchase>,
        val leftovers: List<PreparedMeal>,
        val canEdit: Boolean,
    )

    init {
        viewModelScope.launch {
            sessionManager.currentUserId
                .flatMapLatest { uid ->
                    if (uid == null) {
                        flowOf(null to emptyList<Household>())
                    } else {
                        householdRepository.observeHouseholds(uid)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                            .map { uid to it }
                    }
                }
                .combine(sessionManager.activeHouseholdId) { (uid, households), activeId ->
                    val active = households.firstOrNull { it.id == activeId } ?: households.firstOrNull()
                    Triple(uid, households, active)
                }
                .flatMapLatest { (uid, households, active) ->
                    if (uid == null || active == null) {
                        flowOf(HomeSnapshot(households, null, 0, false, false, emptyList(), emptyList(), false))
                    } else {
                        val ingredientsFlow = inventoryRepository.observeIngredients(active.id)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                            .map { ingredients ->
                                val today = todayProvider()
                                ingredients.isNotEmpty() to ingredients.count { ExpiryEvaluator.isExpiringOrExpired(it.nearestExpiry, today) }
                            }
                        val recipesFlow = recipeRepository.observeRecipes(active.id)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                            .map { it.isNotEmpty() }
                        val purchasesFlow = purchaseRepository.observePurchases(active.id)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
                            }
                        val leftoversFlow = preparedMealRepository.observeAvailableMeals(active.id)
                            .catch { e ->
                                if (e is CancellationException) throw e
                                emit(emptyList())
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
                        combine(ingredientsFlow, recipesFlow, purchasesFlow, leftoversFlow, canEditFlow) { (hasIng, expiringCount), hasRecipes, purchases, leftovers, canEdit ->
                            HomeSnapshot(households, active, expiringCount, hasIng, hasRecipes, purchases, leftovers, canEdit)
                        }
                    }
                }
                .collect { snap ->
                    val active = snap.active
                    val currency = active?.currencyCode ?: "IDR"
                    val today = todayProvider()
                    val spentMinor = if (active != null) {
                        BudgetCycleCalculator.sumCycleSpendMinor(
                            purchases = snap.purchases,
                            today = today,
                            cycleStartDay = active.budgetCycleStartDay,
                            currencyCode = active.currencyCode,
                        )
                    } else {
                        0L
                    }
                    updateState { state ->
                        state.copy(
                            households = snap.households,
                            activeHousehold = active,
                            monthlySpent = Money(spentMinor, currency),
                            expiringSoonCount = snap.expiringSoonCount,
                            leftovers = snap.leftovers,
                            recentPurchases = snap.purchases.take(5),
                            canEdit = snap.canEdit,
                            hasStockedKitchen = snap.hasIngredients || snap.purchases.isNotEmpty(),
                            hasSavedRecipe = snap.hasRecipes,
                            today = today,
                        )
                    }
                }
        }
    }

    override fun reduce(state: HomeState, intent: HomeIntent): HomeState = when (intent) {
        HomeIntent.Refresh -> state
        HomeIntent.ClearError -> state.copy(errorMessage = null)
        else -> state
    }

    override fun handleIntent(intent: HomeIntent) {
        when (intent) {
            is HomeIntent.SwitchHousehold -> viewModelScope.launch {
                sessionManager.setActiveHousehold(intent.id)
                analyticsTracker.logEvent("household_switched")
            }
            is HomeIntent.CreateHousehold -> createHousehold(intent.name, intent.currencyCode)
            is HomeIntent.JoinByCode -> joinByCode(intent.code)
            is HomeIntent.EatOneLeftover -> eatOneLeftover(intent.mealId)
            is HomeIntent.DiscardLeftover -> discardLeftover(intent.mealId)
            else -> Unit
        }
    }

    private fun eatOneLeftover(mealId: PreparedMealId) {
        val current = state.value
        val hid = current.activeHousehold?.id ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = preparedMealRepository.markEaten(hid, mealId, servings = 1)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("leftover_eaten")
                    updateState { it.copy(isBusy = false) }
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "home_eat_leftover")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun discardLeftover(mealId: PreparedMealId) {
        val current = state.value
        val hid = current.activeHousehold?.id ?: return
        if (!current.canEdit || current.isBusy) return
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = preparedMealRepository.discard(hid, mealId)) {
                is AppResult.Success -> {
                    analyticsTracker.logEvent("leftover_discarded")
                    updateState { it.copy(isBusy = false) }
                    emitEffect(HomeEffect.LeftoverDiscarded)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "home_discard_leftover")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun createHousehold(name: String, currencyCode: String) {
        if (state.value.isBusy) return
        val err = HouseholdValidation.validateHouseholdName(name)
            ?: HouseholdValidation.validateCurrencyCode(currencyCode)
        if (err != null) {
            updateState { it.copy(errorMessage = err.message) }
            return
        }
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = householdRepository.createHousehold(name, currencyCode)) {
                is AppResult.Success -> {
                    sessionManager.setActiveHousehold(res.data.id)
                    analyticsTracker.logEvent(
                        "household_created",
                        mapOf("source" to "home", "currency" to currencyCode),
                    )
                    updateState { it.copy(isBusy = false, errorMessage = null) }
                    emitEffect(HomeEffect.HouseholdCreated)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "home_create_household")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    private fun joinByCode(code: String) {
        if (state.value.isBusy) return
        val normalized = when (val v = HouseholdValidation.normalizeAndValidateInviteCode(code)) {
            is AppResult.Success -> v.data
            is AppResult.Failure -> {
                updateState { it.copy(errorMessage = v.error.message) }
                return
            }
        }
        updateState { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            when (val res = householdRepository.redeemInviteByCode(normalized)) {
                is AppResult.Success -> {
                    DeepLinkHandler.consume()
                    sessionManager.setActiveHousehold(res.data)
                    analyticsTracker.logEvent("household_joined", mapOf("source" to "home"))
                    updateState { it.copy(isBusy = false, errorMessage = null) }
                    emitEffect(HomeEffect.HouseholdJoined)
                }
                is AppResult.Failure -> {
                    errorReporter.reportIfUnexpected(res.error, "home_join_household")
                    updateState { it.copy(isBusy = false, errorMessage = res.error.message) }
                }
            }
        }
    }
}

val householdModule = module {
    viewModelOf(::AuthViewModel)
    viewModel {
        OnboardingViewModel(
            authRepository = get(),
            householdRepository = get(),
            sessionManager = get(),
            deleteAccountUseCase = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
    viewModel {
        HomeViewModel(
            sessionManager = get(),
            householdRepository = get(),
            analyticsTracker = get(),
            errorReporter = get(),
            inventoryRepository = get(),
            purchaseRepository = get(),
            preparedMealRepository = get(),
            recipeRepository = get(),
        )
    }
    viewModel {
        ManageHomeViewModel(
            authRepository = get(),
            householdRepository = get(),
            sessionManager = get(),
            deleteAccountUseCase = get(),
            analyticsTracker = get(),
            errorReporter = get(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    onOpenManageHome: () -> Unit = {},
    onLogPurchase: () -> Unit = {},
    onOpenPurchase: (PurchaseId) -> Unit = {},
    onOpenFridge: () -> Unit = {},
    onOpenRecipes: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ftueState by FtueController.state.collectAsStateWithLifecycle()
    val pendingInvite by DeepLinkHandler.pendingInvite.collectAsStateWithLifecycle()
    var showSwitcher by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }
    var discardMealId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(pendingInvite) {
        if (pendingInvite != null) {
            viewModel.onIntent(HomeIntent.ClearError)
            showSwitcher = false
            showCreateDialog = false
            showJoinDialog = false
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                HomeEffect.HouseholdCreated -> showCreateDialog = false
                HomeEffect.HouseholdJoined -> showJoinDialog = false
                HomeEffect.LeftoverDiscarded -> discardMealId = null
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.clickable { showSwitcher = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = state.householdName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Switch home",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenManageHome,
                        modifier = Modifier.coachMarkTarget(CoachMarkId.HOME_SWITCHER),
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = "Manage Home")
                    }
                },
            )
        },
    ) { innerPadding ->
        CoachMarkEffect(id = CoachMarkId.HOME_SWITCHER)
        val hasCookedOrLeftovers = ftueState.hasCookedMeal || state.leftovers.isNotEmpty()
        val allChecklistDone = state.hasStockedKitchen &&
            state.hasSavedRecipe &&
            hasCookedOrLeftovers &&
            state.hasMultipleMembers
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.errorMessage?.takeIf { !showCreateDialog && !showJoinDialog && pendingInvite == null && discardMealId == null }?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (state.canEdit && !ftueState.checklistDismissed && !allChecklistDone) {
                FtueChecklistCard(
                    hasStockedKitchen = state.hasStockedKitchen,
                    hasSavedRecipe = state.hasSavedRecipe,
                    hasCookedOrLeftovers = hasCookedOrLeftovers,
                    hasMultipleMembers = state.hasMultipleMembers,
                    isCollapsed = ftueState.checklistCollapsed,
                    onToggleCollapsed = { FtueController.toggleChecklistCollapsed() },
                    onDismiss = { FtueController.dismissChecklist() },
                    onOpenFridge = onOpenFridge,
                    onOpenRecipes = onOpenRecipes,
                    onOpenManageHome = onOpenManageHome,
                )
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Monthly Groceries Budget", style = MaterialTheme.typography.titleMedium)
                    val budget = state.monthlyBudget
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MoneyText(state.monthlySpent)
                        if (budget != null) {
                            Text("of", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            MoneyText(budget)
                        } else {
                            Text("spent", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (budget != null && budget.amountMinor > 0L) {
                        val ratio = state.monthlySpent.amountMinor.toFloat() / budget.amountMinor.toFloat()
                        val barColor = when {
                            ratio > 1f -> SemiThemeTokens.semantics.dangerRed
                            ratio >= 0.8f -> SemiThemeTokens.semantics.warnAmber
                            else -> SemiThemeTokens.semantics.freshGreen
                        }
                        LinearProgressIndicator(
                            progress = { ratio.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = barColor,
                        )
                        val isUnderOrAt = state.monthlySpent.amountMinor <= budget.amountMinor
                        val statusText = if (isUnderOrAt) {
                            "Remaining: ${Money(budget.amountMinor - state.monthlySpent.amountMinor, budget.currencyCode).format()}"
                        } else {
                            "Over budget by ${Money(state.monthlySpent.amountMinor - budget.amountMinor, budget.currencyCode).format()}"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isUnderOrAt) MaterialTheme.colorScheme.onSurfaceVariant else barColor,
                            )
                            state.activeHousehold?.let { active ->
                                Text(
                                    text = "Cycle resets on day ${active.budgetCycleStartDay}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    ExpiryBadge(
                        label = if (state.expiringSoonCount == 0) "No items expiring soon" else "${state.expiringSoonCount} expiring soon",
                        status = if (state.expiringSoonCount == 0) FreshnessStatus.SAFE else FreshnessStatus.EAT_TODAY,
                    )
                }
            }
            if (state.canEdit) {
                Button(
                    onClick = onLogPurchase,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("  Log Purchase")
                }
            }
            if (state.leftovers.isNotEmpty()) {
                Text("Eat First (Leftovers)", style = MaterialTheme.typography.titleMedium)
                val currency = state.activeHousehold?.currencyCode ?: "IDR"
                state.leftovers.take(3).forEach { meal ->
                    LeftoverMealCard(
                        meal = meal,
                        currencyCode = currency,
                        today = state.today,
                        canEdit = state.canEdit,
                        isBusy = state.isBusy,
                        onEatOne = { viewModel.onIntent(HomeIntent.EatOneLeftover(meal.id)) },
                        onDiscard = {
                            viewModel.onIntent(HomeIntent.ClearError)
                            discardMealId = meal.id.value
                        },
                    )
                }
            }
            if (state.recentPurchases.isEmpty()) {
                EmptyStateView(
                    title = "Welcome to ${state.householdName}",
                    subtitle = "Log a grocery trip or add your first ingredient to unlock leftovers, recipe matches, and budget tracking.",
                    actionLabel = if (state.canEdit) "Log Grocery Trip" else null,
                    onAction = if (state.canEdit) onLogPurchase else null,
                )
            } else {
                Text("Recent Purchases", style = MaterialTheme.typography.titleMedium)
                state.recentPurchases.forEach { purchase ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPurchase(purchase.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = purchase.storeName.ifBlank { "Grocery Trip" },
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = "${formatEpochMillisDate(purchase.purchasedAtEpochMillis)} • ${purchase.lineItems.size} items",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MoneyText(Money(purchase.totalMinor, purchase.currencyCode ?: state.activeHousehold?.currencyCode ?: "IDR"))
                        }
                    }
                }
            }
        }
    }

    if (showSwitcher) {
        ModalBottomSheet(onDismissRequest = { showSwitcher = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Your Homes", style = MaterialTheme.typography.titleLarge)
                state.households.forEach { home ->
                    val isSelected = home.id == state.activeHousehold?.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.onIntent(HomeIntent.SwitchHousehold(home.id))
                                showSwitcher = false
                            }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(home.name, style = MaterialTheme.typography.bodyLarge)
                            Text(home.currencyCode, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isSelected) {
                            Icon(Icons.Filled.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                HorizontalDivider()
                TextButton(
                    onClick = {
                        viewModel.onIntent(HomeIntent.ClearError)
                        showSwitcher = false
                        showCreateDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("  Create New Home")
                }
                TextButton(
                    onClick = {
                        viewModel.onIntent(HomeIntent.ClearError)
                        showSwitcher = false
                        showJoinDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Join with Invite Code")
                }
            }
        }
    }

    if (showCreateDialog && pendingInvite == null) {
        var newName by remember { mutableStateOf("") }
        var newCurrency by remember { mutableStateOf(CurrencySpec.IDR.code) }
        AlertDialog(
            onDismissRequest = {
                if (!state.isBusy) {
                    viewModel.onIntent(HomeIntent.ClearError)
                    showCreateDialog = false
                }
            },
            title = { Text("Create New Home") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Home name") },
                        singleLine = true,
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CurrencySpec.supported.forEach { spec ->
                            FilterChip(
                                selected = newCurrency == spec.code,
                                onClick = { newCurrency = spec.code },
                                label = { Text(spec.code) },
                                enabled = !state.isBusy,
                            )
                        }
                    }
                    state.errorMessage?.let { msg ->
                        Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(HomeIntent.CreateHousehold(newName, newCurrency)) },
                    enabled = !state.isBusy,
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text("Create")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(HomeIntent.ClearError)
                        showCreateDialog = false
                    },
                    enabled = !state.isBusy,
                ) { Text("Cancel") }
            },
        )
    }

    if (showJoinDialog && pendingInvite == null) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                if (!state.isBusy) {
                    viewModel.onIntent(HomeIntent.ClearError)
                    showJoinDialog = false
                }
            },
            title = { Text("Join a Home") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(32) },
                        label = { Text("6-character invite code") },
                        singleLine = true,
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.errorMessage?.let { msg ->
                        Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(HomeIntent.JoinByCode(code)) },
                    enabled = !state.isBusy,
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text("Join")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(HomeIntent.ClearError)
                        showJoinDialog = false
                    },
                    enabled = !state.isBusy,
                ) { Text("Cancel") }
            },
        )
    }

    pendingInvite?.let { invite ->
        AlertDialog(
            onDismissRequest = {
                if (!state.isBusy) {
                    viewModel.onIntent(HomeIntent.ClearError)
                    DeepLinkHandler.consume()
                }
            },
            title = { Text("Join invited home?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Use invite code ${invite.code} to join this home?")
                    state.errorMessage?.let { msg ->
                        Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(HomeIntent.JoinByCode(invite.code)) },
                    enabled = !state.isBusy,
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text("Join")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(HomeIntent.ClearError)
                        DeepLinkHandler.consume()
                    },
                    enabled = !state.isBusy,
                ) { Text("Not now") }
            },
        )
    }

    discardMealId?.let { id ->
        AlertDialog(
            onDismissRequest = { if (!state.isBusy) discardMealId = null },
            title = { Text("Discard leftover?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mark this prepared meal as discarded.")
                    state.errorMessage?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.onIntent(HomeIntent.DiscardLeftover(PreparedMealId(id))) },
                    enabled = !state.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Discard") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(HomeIntent.ClearError)
                        discardMealId = null
                    },
                    enabled = !state.isBusy,
                ) { Text("Cancel") }
            },
        )
    }
}
