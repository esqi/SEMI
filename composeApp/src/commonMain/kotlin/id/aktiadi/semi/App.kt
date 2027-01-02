package id.aktiadi.semi

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import id.aktiadi.semi.core.data.firebase.firebaseModule
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.AuthState
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.ShoppingListRepository
import id.aktiadi.semi.core.domain.WatchSnapshotStore
import id.aktiadi.semi.core.domain.WidgetSnapshotStore
import id.aktiadi.semi.core.domain.domainModule
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.PurchaseId
import id.aktiadi.semi.core.model.RecipeGroupId
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.WatchSyncSelector
import id.aktiadi.semi.core.model.WatchSyncSnapshot
import id.aktiadi.semi.core.model.WidgetStockSelector
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import id.aktiadi.semi.core.model.todayLocalDate
import id.aktiadi.semi.core.ui.components.AppLockOverlay
import id.aktiadi.semi.core.ui.components.CoachMarkHost
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.components.SemiIcons
import id.aktiadi.semi.core.ui.platform.AppLockController
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import id.aktiadi.semi.core.ui.platform.ThemeController
import id.aktiadi.semi.core.ui.platform.ThemePreferences
import id.aktiadi.semi.core.ui.platform.WatchSyncBridge
import id.aktiadi.semi.core.ui.platform.WidgetStockBridge
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import id.aktiadi.semi.core.ui.theme.SemiTheme
import id.aktiadi.semi.feature.household.AuthScreen
import id.aktiadi.semi.feature.household.HomeRoute
import id.aktiadi.semi.feature.household.HomeScreen
import id.aktiadi.semi.feature.household.ManageHomeRoute
import id.aktiadi.semi.feature.household.ManageHomeScreen
import id.aktiadi.semi.feature.household.OnboardingScreen
import id.aktiadi.semi.feature.household.householdModule
import id.aktiadi.semi.feature.inventory.FridgeRoute
import id.aktiadi.semi.feature.inventory.FridgeScreen
import id.aktiadi.semi.feature.inventory.IngredientDetailRoute
import id.aktiadi.semi.feature.inventory.IngredientDetailScreen
import id.aktiadi.semi.feature.inventory.inventoryModule
import id.aktiadi.semi.feature.recipes.RecipeDetailRoute
import id.aktiadi.semi.feature.recipes.RecipeDetailScreen
import id.aktiadi.semi.feature.recipes.RecipeEditorRoute
import id.aktiadi.semi.feature.recipes.RecipeEditorScreen
import id.aktiadi.semi.feature.recipes.RecipesRoute
import id.aktiadi.semi.feature.recipes.RecipesScreen
import id.aktiadi.semi.feature.recipes.recipesModule
import id.aktiadi.semi.feature.shopping.LogPurchaseRoute
import id.aktiadi.semi.feature.shopping.LogPurchaseScreen
import id.aktiadi.semi.feature.shopping.PurchaseDetailRoute
import id.aktiadi.semi.feature.shopping.PurchaseDetailScreen
import id.aktiadi.semi.feature.shopping.ShoppingRoute
import id.aktiadi.semi.feature.shopping.ShoppingScreen
import id.aktiadi.semi.feature.shopping.shoppingModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.core.module.Module
import org.koin.dsl.module

private val widgetModule = module {
    single<WidgetSnapshotStore> { WidgetStockBridge }
    single<WatchSnapshotStore> { WatchSyncBridge }
}

fun semiKoinModules(): List<Module> = listOf(
    domainModule,
    firebaseModule,
    widgetModule,
    householdModule,
    inventoryModule,
    recipesModule,
    shoppingModule,
)

private data class TopLevelTab<T : Any>(
    val route: T,
    val label: String,
    val icon: ImageVector,
)

private val topLevelTabs = listOf(
    TopLevelTab(HomeRoute, "Home", Icons.Filled.Home),
    TopLevelTab(FridgeRoute, "Fridge", SemiIcons.Fridge),
    TopLevelTab(RecipesRoute, "Recipes", SemiIcons.Recipes),
    TopLevelTab(ShoppingRoute, "Shopping", Icons.Filled.ShoppingCart),
)

@OptIn(ExperimentalTime::class)
@Composable
fun SemiApp() {
    val themeMode by ThemeController.themeMode.collectAsStateWithLifecycle()
    val darkTheme = themeMode.resolveDarkTheme(isSystemInDarkTheme())
    LaunchedEffect(themeMode) {
        ThemePreferences.applyPlatformStyle(themeMode)
    }
    SemiTheme(darkTheme = darkTheme) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            val sessionManager: SessionManager = koinInject()
            val authRepository: AuthRepository = koinInject()
            val householdRepository: HouseholdRepository = koinInject()
            val analyticsTracker: AnalyticsTracker = koinInject()
            val widgetSnapshotStore: WidgetSnapshotStore = koinInject()
            val watchSnapshotStore: WatchSnapshotStore = koinInject()
            val scope = rememberCoroutineScope()
            val authState by sessionManager.authState.collectAsStateWithLifecycle()
            val appLockState by AppLockController.state.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current

            LaunchedEffect(authState) {
                if (authState is AuthState.Unauthenticated) {
                    widgetSnapshotStore.clearOnSignOut()
                    watchSnapshotStore.clearOnSignOut()
                    AppLockController.resetOnSignOut()
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> AppLockController.onAppStopped()
                        Lifecycle.Event.ON_START -> AppLockController.onAppStarted()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            var holdAuthForAutofill by remember { mutableStateOf(false) }
            val showAuth = authState == AuthState.Unauthenticated ||
                (authState is AuthState.Authenticated && holdAuthForAutofill)
            if (showAuth) {
                if (authState == AuthState.Unauthenticated) {
                    LaunchedEffect(Unit) { analyticsTracker.logScreenView("auth") }
                }
                // Keep a single AuthScreen call site so the same ViewModel and fields stay mounted
                // across Firebase's early authStateChanged until LocalAutofillManager.commit() completes.
                AuthScreen(onEmailAuthInFlightChanged = { holdAuthForAutofill = it })
            } else {
                when (val current = authState) {
                    AuthState.Loading, AuthState.Unauthenticated -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is AuthState.Authenticated -> {
                    val focusManager = LocalFocusManager.current
                    val keyboardController = LocalSoftwareKeyboardController.current
                    var hasUnlockedOnce by remember(current.userId) { mutableStateOf(!appLockState.isLocked) }
                    LaunchedEffect(appLockState.isLocked, current.userId) {
                        if (appLockState.isLocked) {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                        } else if (!hasUnlockedOnce) {
                            hasUnlockedOnce = true
                        }
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (hasUnlockedOnce) {
                            // Keep navigation and in-progress ViewModel drafts mounted across relocks.
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (appLockState.isLocked) {
                                            Modifier
                                                .clearAndSetSemantics {}
                                                .focusProperties { canFocus = false }
                                        } else {
                                            Modifier
                                        },
                                    ),
                            ) {
                                val activeHouseholdId by sessionManager.activeHouseholdId.collectAsStateWithLifecycle()
                                val pendingHouseholdId by sessionManager.pendingHouseholdId.collectAsStateWithLifecycle()
                                var households by remember(current.userId) {
                                    mutableStateOf<List<Household>?>(null)
                                }
                                var householdsError by remember(current.userId) {
                                    mutableStateOf<String?>(null)
                                }
                                var householdsRetryKey by remember(current.userId) {
                                    mutableIntStateOf(0)
                                }
                                LaunchedEffect(current.userId, householdsRetryKey) {
                                    householdsError = null
                                    householdRepository.observeHouseholdsResult(current.userId)
                                        .collect { res ->
                                            when (res) {
                                                is AppResult.Success -> {
                                                    households = res.data
                                                    householdsError = null
                                                }
                                                is AppResult.Failure -> {
                                                    householdsError = res.error.message
                                                }
                                            }
                                        }
                                }

                                val currentHouseholds = households
                                LaunchedEffect(currentHouseholds, activeHouseholdId, pendingHouseholdId) {
                                    when {
                                        currentHouseholds == null -> Unit
                                        currentHouseholds.isEmpty() -> {
                                            if (activeHouseholdId != null) {
                                                sessionManager.setActiveHousehold(null)
                                            }
                                        }
                                        else -> {
                                            val currentIds = currentHouseholds.map { it.id }.toSet()
                                            val currentActiveId = activeHouseholdId
                                            if (currentActiveId != null && currentActiveId in currentIds) {
                                                sessionManager.acknowledgeHouseholdSeen(currentActiveId)
                                            } else if (currentActiveId == null || currentActiveId != pendingHouseholdId) {
                                                sessionManager.setActiveHousehold(currentHouseholds.first().id)
                                            }
                                        }
                                    }
                                }

                                when {
                                    currentHouseholds == null && householdsError != null -> {
                                        var isSigningOut by remember { mutableStateOf(false) }
                                        Column(
                                            modifier = Modifier.fillMaxSize().padding(24.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            ErrorBanner(householdsError ?: "Could not load your homes.")
                                            Button(
                                                enabled = !isSigningOut,
                                                onClick = { householdsRetryKey++ },
                                            ) {
                                                Text("Retry")
                                            }
                                            OutlinedButton(
                                                enabled = !isSigningOut,
                                                onClick = {
                                                    isSigningOut = true
                                                    scope.launch {
                                                        try {
                                                            val _ = authRepository.signOut()
                                                            DeepLinkHandler.consume()
                                                            sessionManager.clearSession()
                                                            AppLockController.resetOnSignOut()
                                                        } finally {
                                                            isSigningOut = false
                                                        }
                                                    }
                                                },
                                            ) {
                                                Text("Sign Out")
                                            }
                                        }
                                    }
                                    currentHouseholds == null -> {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator()
                                        }
                                    }
                                    currentHouseholds.isEmpty() -> {
                                        LaunchedEffect(Unit) {
                                            widgetSnapshotStore.saveSnapshot(null)
                                            watchSnapshotStore.saveSnapshot(
                                                WatchSyncSnapshot(
                                                    signedIn = true,
                                                    householdId = "",
                                                    householdName = "",
                                                    canEdit = false,
                                                    updatedAtEpochMillis = Clock.System.now().toEpochMilliseconds(),
                                                ),
                                            )
                                            analyticsTracker.logScreenView("onboarding")
                                        }
                                        OnboardingScreen()
                                    }
                                    else -> {
                                        CoachMarkHost(
                                            onStepDismissed = { id ->
                                                analyticsTracker.logEvent("ftue_step_seen", mapOf("step" to id.key))
                                            },
                                            onTourSkipped = {
                                                analyticsTracker.logEvent("ftue_tour_skipped")
                                            },
                                        ) {
                                            AuthenticatedHomeShell(analyticsTracker)
                                        }
                                    }
                                }
                            }
                        }

                        if (appLockState.isLocked) {
                            // Full-screen non-dismissable Dialog sits above sheets/dialogs and blocks Back and taps.
                            AppLockOverlay(
                                onSignOut = {
                                    scope.launch {
                                        // Unconditional reset acts as an anti-lockout escape hatch even if signOut() fails offline.
                                        val _ = authRepository.signOut()
                                        DeepLinkHandler.consume()
                                        sessionManager.clearSession()
                                        AppLockController.resetOnSignOut()
                                    }
                                },
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
@Composable
private fun AuthenticatedHomeShell(analyticsTracker: AnalyticsTracker) {
    val navController = rememberNavController()
    val pendingInvite by DeepLinkHandler.pendingInvite.collectAsStateWithLifecycle()
    val sessionManager: SessionManager = koinInject()
    val householdRepository: HouseholdRepository = koinInject()
    val inventoryRepository: InventoryRepository = koinInject()
    val shoppingListRepository: ShoppingListRepository = koinInject()
    val purchaseRepository: PurchaseRepository = koinInject()
    val widgetSnapshotStore: WidgetSnapshotStore = koinInject()
    val watchSnapshotStore: WatchSnapshotStore = koinInject()

    LaunchedEffect(Unit) {
        combine(
            sessionManager.currentUserId,
            sessionManager.activeHouseholdId,
            widgetSnapshotStore.pinnedVersion,
        ) { uid, hid, _ -> uid to hid }
            .flatMapLatest { (uid, hid) ->
                if (uid == null || hid == null) {
                    flowOf(null)
                } else {
                    val homesFlow = householdRepository.observeHouseholds(uid)
                        .map<_, List<id.aktiadi.semi.core.model.Household>?> { it }
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(null)
                        }
                    val membersFlow = householdRepository.observeMembers(hid)
                        .map<_, List<id.aktiadi.semi.core.model.HouseholdMember>?> { it }
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(null)
                        }
                    val ingredientsFlow = inventoryRepository.observeIngredients(hid)
                        .map<_, List<id.aktiadi.semi.core.model.Ingredient>?> { it }
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(null)
                        }
                    val shoppingFlow = shoppingListRepository.observeItems(hid)
                        .map<_, List<id.aktiadi.semi.core.model.ShoppingListItem>?> { it }
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(null)
                        }
                    val storesFlow = purchaseRepository.observeStores(hid)
                        .map<_, List<id.aktiadi.semi.core.model.Store>?> { it }
                        .catch { e ->
                            if (e is CancellationException) throw e
                            emit(null)
                        }
                    combine(homesFlow, membersFlow, ingredientsFlow, shoppingFlow, storesFlow) { homes, members, ingredients, shopping, stores ->
                        if (homes == null || members == null || ingredients == null) return@combine null
                        val active = homes.firstOrNull { it.id == hid } ?: return@combine null
                        val role = members.firstOrNull { it.userId == uid }?.role
                        val canEdit = role == MemberRole.OWNER || role == MemberRole.MEMBER
                        val pinnedIds = widgetSnapshotStore.getPinnedIds(active.id)
                        val today = todayLocalDate()
                        val widgetItems = WidgetStockSelector.selectItems(ingredients, pinnedIds, today)
                        val prevWidget = widgetSnapshotStore.loadSnapshot()
                        val widgetSnapshot = WidgetStockSnapshot(
                            householdId = active.id.value,
                            householdName = active.name,
                            canEdit = canEdit,
                            items = widgetItems,
                            lastAction = prevWidget?.lastAction?.takeIf { it.householdId == active.id.value },
                        )
                        val watchSnapshot = if (shopping != null && stores != null) {
                            WatchSyncSelector.buildSnapshot(
                                household = active,
                                canEdit = canEdit,
                                ingredients = ingredients,
                                pinnedIds = pinnedIds,
                                shoppingItems = shopping,
                                stores = stores,
                                previousSnapshot = watchSnapshotStore.loadSnapshot(),
                                today = today,
                                updatedAtEpochMillis = Clock.System.now().toEpochMilliseconds(),
                            )
                        } else {
                            null
                        }
                        widgetSnapshot to watchSnapshot
                    }
                }
            }
            .collect { pair ->
                if (pair != null) {
                    widgetSnapshotStore.saveSnapshot(pair.first)
                    pair.second?.let { watchSnapshotStore.saveSnapshot(it) }
                }
            }
    }

    LaunchedEffect(pendingInvite) {
        if (pendingInvite != null) {
            navController.navigate(HomeRoute) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
            }
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val screenName = when {
        destination?.hasRoute(HomeRoute::class) == true -> "home"
        destination?.hasRoute(ManageHomeRoute::class) == true -> "manage_home"
        destination?.hasRoute(FridgeRoute::class) == true -> "fridge"
        destination?.hasRoute(IngredientDetailRoute::class) == true -> "ingredient_detail"
        destination?.hasRoute(RecipesRoute::class) == true -> "recipes"
        destination?.hasRoute(RecipeDetailRoute::class) == true -> "recipe_detail"
        destination?.hasRoute(RecipeEditorRoute::class) == true -> "recipe_editor"
        destination?.hasRoute(ShoppingRoute::class) == true -> "shopping"
        destination?.hasRoute(LogPurchaseRoute::class) == true -> "log_purchase"
        destination?.hasRoute(PurchaseDetailRoute::class) == true -> "purchase_detail"
        else -> null
    }
    LaunchedEffect(screenName) {
        screenName?.let { analyticsTracker.logScreenView(it) }
    }
    val showBottomBar = topLevelTabs.any { destination?.hasRoute(it.route::class) == true } || destination == null

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    topLevelTabs.forEach { tab ->
                        val selected = destination?.hasRoute(tab.route::class) == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable<HomeRoute> {
                HomeScreen(
                    onOpenManageHome = { navController.navigate(ManageHomeRoute) },
                    onLogPurchase = { navController.navigate(LogPurchaseRoute(fromShoppingTrip = false)) },
                    onOpenPurchase = { id -> navController.navigate(PurchaseDetailRoute(id.value)) },
                    onOpenFridge = {
                        navController.navigate(FridgeRoute) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenRecipes = {
                        navController.navigate(RecipesRoute) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            composable<ManageHomeRoute> {
                ManageHomeScreen(
                    onBack = { navController.popBackStack<ManageHomeRoute>(inclusive = true) },
                )
            }
            composable<FridgeRoute> {
                FridgeScreen(
                    onOpenIngredient = { id -> navController.navigate(IngredientDetailRoute(id.value)) },
                    onOpenMerge = { sourceId, targetId ->
                        navController.navigate(
                            IngredientDetailRoute(
                                ingredientId = sourceId.value,
                                initialMergeTargetId = targetId.value,
                            ),
                        )
                    },
                )
            }
            composable<IngredientDetailRoute> { entry ->
                val route = entry.toRoute<IngredientDetailRoute>()
                IngredientDetailScreen(
                    ingredientId = IngredientId(route.ingredientId),
                    initialMergeTargetId = route.initialMergeTargetId?.let(::IngredientId),
                    onBack = { navController.popBackStack<IngredientDetailRoute>(inclusive = true) },
                    onMergedInto = { targetId ->
                        navController.navigate(IngredientDetailRoute(targetId.value)) {
                            popUpTo<IngredientDetailRoute> { inclusive = true }
                        }
                    },
                )
            }
            composable<RecipesRoute> {
                RecipesScreen(
                    onCreateRecipe = { navController.navigate(RecipeEditorRoute(null)) },
                    onOpenRecipe = { id, isGlobal -> navController.navigate(RecipeDetailRoute(id.value, isGlobal = isGlobal)) },
                )
            }
            composable<RecipeDetailRoute> { entry ->
                val route = entry.toRoute<RecipeDetailRoute>()
                RecipeDetailScreen(
                    recipeId = RecipeId(route.recipeId),
                    isGlobal = route.isGlobal,
                    onBack = { navController.popBackStack<RecipeDetailRoute>(inclusive = true) },
                    onEdit = { id, isGlobal ->
                        navController.navigate(RecipeEditorRoute(recipeId = id.value, isGlobal = isGlobal))
                    },
                    onForkVariant = { forkId, groupId ->
                        navController.navigate(
                            RecipeEditorRoute(
                                recipeId = null,
                                isGlobal = true,
                                forkFromRecipeId = forkId.value,
                                targetGroupId = groupId?.value,
                            ),
                        )
                    },
                    onOpenRecipe = { id, isGlobal ->
                        navController.navigate(RecipeDetailRoute(id.value, isGlobal = isGlobal)) {
                            popUpTo<RecipeDetailRoute> { inclusive = true }
                        }
                    },
                )
            }
            composable<RecipeEditorRoute> { entry ->
                val route = entry.toRoute<RecipeEditorRoute>()
                RecipeEditorScreen(
                    recipeId = route.recipeId?.let(::RecipeId),
                    initialIsGlobal = route.isGlobal,
                    forkFromRecipeId = route.forkFromRecipeId?.let(::RecipeId),
                    initialTargetGroupId = route.targetGroupId?.let(::RecipeGroupId),
                    onBack = { navController.popBackStack<RecipeEditorRoute>(inclusive = true) },
                    onSaved = { id, isGlobal ->
                        navController.navigate(RecipeDetailRoute(id.value, isGlobal = isGlobal)) {
                            popUpTo<RecipeEditorRoute> { inclusive = true }
                        }
                    },
                )
            }
            composable<ShoppingRoute> {
                ShoppingScreen(
                    onLogPurchase = { navController.navigate(LogPurchaseRoute(fromShoppingTrip = false)) },
                    onCompleteTrip = { navController.navigate(LogPurchaseRoute(fromShoppingTrip = true)) },
                    onOpenPurchase = { id -> navController.navigate(PurchaseDetailRoute(id.value)) },
                )
            }
            composable<LogPurchaseRoute> { entry ->
                val route = entry.toRoute<LogPurchaseRoute>()
                val editId = route.editPurchaseId?.let(::PurchaseId)
                LogPurchaseScreen(
                    fromShoppingTrip = route.fromShoppingTrip,
                    editPurchaseId = editId,
                    onBack = { navController.popBackStack<LogPurchaseRoute>(inclusive = true) },
                    onSaved = { id ->
                        if (editId != null) {
                            navController.popBackStack<LogPurchaseRoute>(inclusive = true)
                        } else {
                            navController.navigate(PurchaseDetailRoute(id.value)) {
                                popUpTo<LogPurchaseRoute> { inclusive = true }
                            }
                        }
                    },
                )
            }
            composable<PurchaseDetailRoute> { entry ->
                val route = entry.toRoute<PurchaseDetailRoute>()
                PurchaseDetailScreen(
                    purchaseId = PurchaseId(route.purchaseId),
                    onBack = { navController.popBackStack<PurchaseDetailRoute>(inclusive = true) },
                    onEdit = { id -> navController.navigate(LogPurchaseRoute(editPurchaseId = id.value)) },
                )
            }
        }
    }
}
