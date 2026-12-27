package id.aktiadi.semi.feature.recipes

import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.CalculateRecipeMatchUseCase
import id.aktiadi.semi.core.domain.CanonicalIngredientRepository
import id.aktiadi.semi.core.domain.ComputeRecipeNutritionUseCase
import id.aktiadi.semi.core.domain.CookRecipeInput
import id.aktiadi.semi.core.domain.CookRecipeResult
import id.aktiadi.semi.core.domain.CreateIngredientInput
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InMemorySessionManager
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.NoOpCanonicalIngredientRepository
import id.aktiadi.semi.core.domain.NoOpInventoryRepository
import id.aktiadi.semi.core.domain.NoOpPreparedMealRepository
import id.aktiadi.semi.core.domain.NoOpPurchaseRepository
import id.aktiadi.semi.core.domain.PreparedMealRepository
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.RecipeMatchBucket
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.ShoppingListPlannerUseCase
import id.aktiadi.semi.core.domain.ShoppingListRepository
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.Ingredient
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.IngredientId
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.FoodCategory
import id.aktiadi.semi.core.model.NutritionMetrics
import id.aktiadi.semi.core.model.PreparedMeal
import id.aktiadi.semi.core.model.PreparedMealId
import id.aktiadi.semi.core.model.Recipe
import id.aktiadi.semi.core.model.RecipeGroup
import id.aktiadi.semi.core.model.RecipeGroupId
import id.aktiadi.semi.core.model.RecipeId
import id.aktiadi.semi.core.model.RecipeIngredient
import id.aktiadi.semi.core.model.RecipeScope
import id.aktiadi.semi.core.model.ShoppingItemId
import id.aktiadi.semi.core.model.ShoppingListConfig
import id.aktiadi.semi.core.model.ShoppingListItem
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.Store
import id.aktiadi.semi.core.model.StoreId
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RecipesViewModelsTest {
    private val testDispatcher = StandardTestDispatcher()
    private val today = LocalDate(2026, 12, 25)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeHouseholdRepo(role: MemberRole = MemberRole.OWNER) : HouseholdRepository {
        val homes = MutableStateFlow(listOf(Household(HouseholdId("h1"), "Kitchen", "JPY", memberIds = listOf("u1"))))
        val members = MutableStateFlow(listOf(HouseholdMember(UserId("u1"), "Chef", role)))
        override fun observeHouseholds(userId: UserId): Flow<List<Household>> = homes
        override fun observeMembers(householdId: HouseholdId): Flow<List<HouseholdMember>> = members
        override fun observeInvites(householdId: HouseholdId): Flow<List<HouseholdInvite>> = MutableStateFlow(emptyList())
        override suspend fun createHousehold(name: String, currencyCode: String, budgetCycleStartDay: Int, monthlyGroceryBudgetMinor: Long?) =
            AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun updateHouseholdSettings(householdId: HouseholdId, name: String, currencyCode: String, budgetCycleStartDay: Int, monthlyGroceryBudgetMinor: Long?) =
            AppResult.Success(Unit)
        override suspend fun createInvite(householdId: HouseholdId, role: MemberRole) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun revokeInvite(householdId: HouseholdId, inviteCode: String) = AppResult.Success(Unit)
        override suspend fun redeemInviteByCode(inviteCode: String) = AppResult.Failure(AppError.Unknown("unused"))
        override suspend fun removeMember(householdId: HouseholdId, memberUserId: UserId) = AppResult.Success(Unit)
        override suspend fun leaveHousehold(householdId: HouseholdId) = AppResult.Success(Unit)
        override suspend fun transferOwnership(householdId: HouseholdId, newOwnerId: UserId) = AppResult.Success(Unit)
        override suspend fun deleteHousehold(householdId: HouseholdId) = AppResult.Success(Unit)
    }

    private class FakeRecipeRepo : RecipeRepository {
        val recipesFlow = MutableStateFlow<List<Recipe>>(emptyList())
        val globalRecipesFlow = MutableStateFlow<List<Recipe>>(emptyList())
        val groupsFlow = MutableStateFlow<List<RecipeGroup>>(emptyList())
        var lastUpserted: Recipe? = null
        var lastGlobalUpserted: Recipe? = null
        var lastGlobalGroupId: RecipeGroupId? = null
        var lastDeletedId: RecipeId? = null
        var lastDeletedGlobalId: RecipeId? = null
        var lastPublishedRecipeId: RecipeId? = null

        override fun observeRecipes(householdId: HouseholdId): Flow<List<Recipe>> = recipesFlow
        override fun observeRecipe(householdId: HouseholdId, recipeId: RecipeId): Flow<Recipe?> =
            recipesFlow.map { list -> list.firstOrNull { it.id == recipeId } }
        override suspend fun upsertRecipe(householdId: HouseholdId, recipe: Recipe): AppResult<Recipe> {
            val saved = if (recipe.id.value.isBlank()) recipe.copy(id = RecipeId("r-${recipesFlow.value.size + 1}")) else recipe
            lastUpserted = saved
            recipesFlow.value = recipesFlow.value.filterNot { it.id == saved.id } + saved
            return AppResult.Success(saved)
        }
        override suspend fun deleteRecipe(householdId: HouseholdId, recipeId: RecipeId): AppResult<Unit> {
            lastDeletedId = recipeId
            recipesFlow.value = recipesFlow.value.filterNot { it.id == recipeId }
            return AppResult.Success(Unit)
        }

        override fun observeGlobalRecipes(): Flow<List<Recipe>> = globalRecipesFlow
        override fun observeRecipeGroups(): Flow<List<RecipeGroup>> = groupsFlow
        override fun observeGlobalRecipe(recipeId: RecipeId): Flow<Recipe?> =
            globalRecipesFlow.map { list -> list.firstOrNull { it.id == recipeId } }
        override fun observeGroupVariants(groupId: RecipeGroupId): Flow<List<Recipe>> =
            globalRecipesFlow.map { list -> list.filter { it.groupId == groupId } }
        override suspend fun upsertGlobalRecipe(
            recipe: Recipe,
            targetGroupId: RecipeGroupId?,
            newGroupTitle: String?,
            newGroupAliases: List<String>,
        ): AppResult<Recipe> {
            val gid = targetGroupId ?: RecipeGroupId("g-${groupsFlow.value.size + 1}")
            if (targetGroupId == null) {
                val grp = RecipeGroup(
                    id = gid,
                    canonicalTitle = newGroupTitle ?: recipe.title,
                    aliases = newGroupAliases,
                    createdBy = UserId("u1"),
                )
                groupsFlow.value = groupsFlow.value + grp
            }
            val saved = (if (recipe.id.value.isBlank()) recipe.copy(id = RecipeId("gr-${globalRecipesFlow.value.size + 1}")) else recipe)
                .copy(scope = RecipeScope.GLOBAL, groupId = gid, createdBy = UserId("u1"))
            lastGlobalUpserted = saved
            lastGlobalGroupId = gid
            globalRecipesFlow.value = globalRecipesFlow.value.filterNot { it.id == saved.id } + saved
            return AppResult.Success(saved)
        }
        override suspend fun deleteGlobalRecipe(recipeId: RecipeId): AppResult<Unit> {
            lastDeletedGlobalId = recipeId
            globalRecipesFlow.value = globalRecipesFlow.value.filterNot { it.id == recipeId }
            return AppResult.Success(Unit)
        }
        override suspend fun publishHouseholdRecipeToGlobal(
            householdId: HouseholdId,
            recipeId: RecipeId,
            targetGroupId: RecipeGroupId?,
            newGroupTitle: String?,
            variantLabel: String?,
            canonicalMapping: Map<IngredientId, Pair<CanonicalIngredientId, IngredientForm>>,
        ): AppResult<Recipe> {
            val local = recipesFlow.value.firstOrNull { it.id == recipeId }
                ?: return AppResult.Failure(AppError.NotFound("Recipe not found"))
            lastPublishedRecipeId = recipeId
            val mapped = local.copy(
                id = RecipeId("gr-pub-${globalRecipesFlow.value.size + 1}"),
                scope = RecipeScope.GLOBAL,
                groupId = targetGroupId ?: RecipeGroupId("g-pub-1"),
                variantLabel = variantLabel,
                createdBy = UserId("u1"),
                ingredients = local.ingredients.map { ri ->
                    val link = canonicalMapping[ri.ingredientId]
                    if (link != null) ri.copy(canonicalIngredientId = link.first, form = link.second) else ri
                },
            )
            globalRecipesFlow.value = globalRecipesFlow.value + mapped
            return AppResult.Success(mapped)
        }
    }

    private class FakeInventoryRepo : InventoryRepository by NoOpInventoryRepository {
        val ingredientsFlow = MutableStateFlow<List<Ingredient>>(emptyList())
        var lastCooked: CookRecipeInput? = null
        override fun observeIngredients(householdId: HouseholdId): Flow<List<Ingredient>> = ingredientsFlow
        override suspend fun createIngredient(householdId: HouseholdId, input: CreateIngredientInput): AppResult<Ingredient> {
            val ing = Ingredient(
                id = IngredientId("ing-new"),
                name = input.name,
                defaultZone = input.defaultZone,
                trackingMode = input.trackingMode,
                baseUnit = input.baseUnit,
            )
            ingredientsFlow.value = ingredientsFlow.value + ing
            return AppResult.Success(ing)
        }
        override suspend fun cookRecipe(householdId: HouseholdId, input: CookRecipeInput): AppResult<CookRecipeResult> {
            lastCooked = input
            return AppResult.Success(
                CookRecipeResult(
                    cookedServings = input.servings,
                    totalCostMinor = 600L,
                    costPerServingMinor = 600L / input.servings.coerceAtLeast(1),
                    nutritionPerServing = NutritionMetrics(kcal = 320.0, sodiumMg = 400.0),
                    reconciledIngredientNames = listOf("Milk"),
                ),
            )
        }
    }

    private class FakePreparedMealRepo : PreparedMealRepository {
        val mealsFlow = MutableStateFlow<List<PreparedMeal>>(emptyList())
        var lastSaved: PreparedMeal? = null
        var lastEaten: Pair<PreparedMealId, Int>? = null
        var lastDiscarded: PreparedMealId? = null
        override fun observeAvailableMeals(householdId: HouseholdId): Flow<List<PreparedMeal>> = mealsFlow
        override suspend fun saveLeftover(householdId: HouseholdId, meal: PreparedMeal): AppResult<PreparedMeal> {
            val saved = meal.copy(id = PreparedMealId("pm-1"))
            lastSaved = saved
            mealsFlow.value = mealsFlow.value + saved
            return AppResult.Success(saved)
        }
        override suspend fun markEaten(householdId: HouseholdId, mealId: PreparedMealId, servings: Int): AppResult<Unit> {
            lastEaten = mealId to servings
            return AppResult.Success(Unit)
        }
        override suspend fun discard(householdId: HouseholdId, mealId: PreparedMealId): AppResult<Unit> {
            lastDiscarded = mealId
            return AppResult.Success(Unit)
        }
    }

    private class FakeAnalytics : AnalyticsTracker {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        override fun logEvent(name: String, params: Map<String, Any>) {
            events.add(name to params)
        }
        override fun logScreenView(screenName: String) = Unit
        override fun setUserId(userId: String?) = Unit
        override fun setUserProperty(name: String, value: String?) = Unit
    }

    private class FakeErrors : ErrorReporter {
        override fun setUserId(userId: String?) = Unit
        override fun setCustomKey(key: String, value: String) = Unit
        override fun log(message: String) = Unit
        override fun recordNonFatal(throwable: Throwable, context: Map<String, String>) = Unit
    }

    private class FakeShoppingListRepo : ShoppingListRepository {
        val configFlow = MutableStateFlow(ShoppingListConfig())
        val itemsFlow = MutableStateFlow<List<ShoppingListItem>>(emptyList())
        var failGetItems: AppError? = null
        override fun observeConfig(householdId: HouseholdId): Flow<ShoppingListConfig> = configFlow
        override fun observeItems(householdId: HouseholdId): Flow<List<ShoppingListItem>> = itemsFlow
        override suspend fun getConfigOnce(householdId: HouseholdId) = AppResult.Success(configFlow.value)
        override suspend fun getItemsOnce(householdId: HouseholdId): AppResult<List<ShoppingListItem>> {
            failGetItems?.let { return AppResult.Failure(it) }
            return AppResult.Success(itemsFlow.value)
        }
        override suspend fun updateConfig(householdId: HouseholdId, config: ShoppingListConfig) = AppResult.Success(Unit)
        override suspend fun upsertItem(householdId: HouseholdId, item: ShoppingListItem) = AppResult.Success(item)
        override suspend fun upsertItems(householdId: HouseholdId, items: List<ShoppingListItem>): AppResult<Unit> {
            val saved = items.mapIndexed { idx, it -> if (it.id.value.isBlank()) it.copy(id = ShoppingItemId("si-$idx")) else it }
            itemsFlow.value = saved
            return AppResult.Success(Unit)
        }
        override suspend fun toggleChecked(householdId: HouseholdId, itemId: ShoppingItemId, checked: Boolean) = AppResult.Success(Unit)
        override suspend fun uncheckItems(householdId: HouseholdId, itemIds: List<ShoppingItemId>) = AppResult.Success(Unit)
        override suspend fun updatePriority(householdId: HouseholdId, itemId: ShoppingItemId, priority: id.aktiadi.semi.core.model.ShoppingPriority) = AppResult.Success(Unit)
        override suspend fun deleteItem(householdId: HouseholdId, itemId: ShoppingItemId) = AppResult.Success(Unit)
        override suspend fun deleteItems(householdId: HouseholdId, itemIds: List<ShoppingItemId>) = AppResult.Success(Unit)
    }

    @Test
    fun recipesViewModelMatchesAndFiltersByBucketAndSearch() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val egg = Ingredient(IngredientId("egg"), "Egg", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.PIECE, cachedTotalQty = 4.0)
        inventory.ingredientsFlow.value = listOf(egg)

        val recipes = FakeRecipeRepo()
        recipes.recipesFlow.value = listOf(
            Recipe(RecipeId("r1"), "Scrambled Eggs", 2, ingredients = listOf(RecipeIngredient(egg.id, 2.0, UnitType.PIECE))),
            Recipe(RecipeId("r2"), "Big Omelette", 4, ingredients = listOf(RecipeIngredient(egg.id, 8.0, UnitType.PIECE))),
        )

        val vm = RecipesViewModel(session, FakeHouseholdRepo(), recipes, inventory, todayProvider = { today })
        advanceUntilIdle()

        assertEquals(1, vm.state.value.readyCount)
        assertEquals(1, vm.state.value.almostReadyCount)
        assertEquals(RecipeId("r1"), vm.state.value.visibleMatches.first().recipe.id)

        vm.onIntent(RecipesIntent.SelectBucket(RecipeMatchBucket.ALMOST_READY))
        assertEquals(listOf(RecipeId("r2")), vm.state.value.visibleMatches.map { it.recipe.id })

        vm.onIntent(RecipesIntent.SelectBucket(RecipeMatchBucket.ALMOST_READY))
        vm.onIntent(RecipesIntent.SearchChanged("scrambled"))
        assertEquals(listOf(RecipeId("r1")), vm.state.value.visibleMatches.map { it.recipe.id })
    }

    @Test
    fun recipeEditorCreatesInlineIngredientAndSavesRecipeWithoutPii() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val recipes = FakeRecipeRepo()
        val analytics = FakeAnalytics()

        val vm = RecipeEditorViewModel(session, FakeHouseholdRepo(), recipes, inventory, analytics)
        advanceUntilIdle()

        vm.onIntent(RecipeEditorIntent.CreateIngredientInline("Tofu", StorageZone.FRIDGE, UnitType.GRAM, TrackingMode.EXACT))
        advanceUntilIdle()
        assertTrue(inventory.ingredientsFlow.value.any { it.name == "Tofu" })

        vm.onIntent(RecipeEditorIntent.SetGlobal(false))
        vm.onIntent(RecipeEditorIntent.TitleChanged("Miso Tofu Soup"))
        vm.onIntent(RecipeEditorIntent.ServingsChanged("3"))
        vm.onIntent(RecipeEditorIntent.PrepMinutesChanged("10"))
        vm.onIntent(RecipeEditorIntent.CookMinutesChanged("15"))
        vm.onIntent(
            RecipeEditorIntent.AddIngredient(
                RecipeIngredient(IngredientId("ing-new"), 200.0, UnitType.GRAM, ingredientName = "Tofu"),
            ),
        )
        vm.onIntent(RecipeEditorIntent.AddStep("Boil water"))
        vm.onIntent(RecipeEditorIntent.AddStep("Simmer tofu"))
        vm.onIntent(RecipeEditorIntent.MoveStep(1, -1))
        vm.onIntent(RecipeEditorIntent.Save)
        advanceUntilIdle()

        val saved = assertNotNull(recipes.lastUpserted)
        assertEquals("Miso Tofu Soup", saved.title)
        assertEquals(3, saved.servings)
        assertEquals(listOf("Simmer tofu", "Boil water"), saved.steps)
        assertTrue(analytics.events.any { it.first == "recipe_saved" })
        assertTrue(analytics.events.none { (_, p) -> p.values.any { it.toString().contains("Miso") || it.toString().contains("Tofu") } })
    }

    @Test
    fun recipeDetailScalesServingsAndDeletes() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val milk = Ingredient(
            id = IngredientId("milk"),
            name = "Milk",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.MILLILITER,
            cachedTotalQty = 400.0,
            bestKnownStoreId = StoreId("s1"),
            bestKnownUnitPriceMinor = 200L,
            usualPackQty = 1.0,
            usualPackUnit = UnitType.LITER,
        )
        inventory.ingredientsFlow.value = listOf(milk)
        val recipes = FakeRecipeRepo()
        recipes.recipesFlow.value = listOf(
            Recipe(RecipeId("r1"), "Hot Milk", 2, ingredients = listOf(RecipeIngredient(milk.id, 300.0, UnitType.MILLILITER, ingredientName = "Milk"))),
        )
        val fakePurchases = object : PurchaseRepository by NoOpPurchaseRepository {
            override fun observeStores(householdId: HouseholdId) =
                MutableStateFlow(listOf(Store(StoreId("s1"), "Gyomu Super")))
        }
        val analytics = FakeAnalytics()
        val shoppingRepo = FakeShoppingListRepo()

        val vm = RecipeDetailViewModel(
            session, FakeHouseholdRepo(), recipes, inventory, fakePurchases,
            analyticsTracker = analytics, shoppingListRepository = shoppingRepo, todayProvider = { today },
        )
        vm.onIntent(RecipeDetailIntent.Load(RecipeId("r1")))
        advanceUntilIdle()

        assertEquals(RecipeMatchBucket.READY_TO_COOK, vm.state.value.matchResult?.bucket)

        vm.onIntent(RecipeDetailIntent.SetPreviewServings(4))
        assertEquals(RecipeMatchBucket.ALMOST_READY, vm.state.value.matchResult?.bucket)
        assertEquals(200.0, vm.state.value.deficitEstimates.first().missingBaseQty, absoluteTolerance = 1e-9)
        assertEquals("Gyomu Super", vm.state.value.deficitEstimates.first().suggestedStoreName)

        vm.onIntent(RecipeDetailIntent.AddMissingToShopping)
        advanceUntilIdle()
        assertEquals(1, shoppingRepo.itemsFlow.value.size)
        assertEquals("Milk", shoppingRepo.itemsFlow.value.first().label)
        assertTrue(analytics.events.any { it.first == "recipe_missing_added_to_shopping" })

        vm.onIntent(RecipeDetailIntent.DeleteRecipe)
        advanceUntilIdle()
        assertEquals(RecipeId("r1"), recipes.lastDeletedId)
        assertTrue(analytics.events.any { it.first == "recipe_deleted" })
    }

    @Test
    fun recipeEditorResetsEditingStateOnHouseholdSwitch() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val households = FakeHouseholdRepo().apply {
            homes.value = listOf(
                Household(HouseholdId("h1"), "Home A", "JPY", memberIds = listOf("u1")),
                Household(HouseholdId("h2"), "Home B", "JPY", memberIds = listOf("u1")),
            )
        }
        val recipes = FakeRecipeRepo().apply {
            recipesFlow.value = listOf(
                Recipe(
                    id = RecipeId("r1"),
                    title = "Old Recipe",
                    servings = 6,
                    source = id.aktiadi.semi.core.model.RecipeSource.AI,
                    prepMinutes = 20,
                    cookMinutes = 30,
                    ingredients = listOf(RecipeIngredient(IngredientId("i1"), 100.0, UnitType.GRAM, ingredientName = "Rice")),
                ),
            )
        }

        val vm = RecipeEditorViewModel(session, households, recipes, FakeInventoryRepo())
        vm.onIntent(RecipeEditorIntent.Init(RecipeId("r1"), isGlobal = false))
        advanceUntilIdle()
        assertEquals(RecipeId("r1"), vm.state.value.editingRecipeId)
        assertEquals(id.aktiadi.semi.core.model.RecipeSource.AI, vm.state.value.recipeSource)

        session.setActiveHousehold(HouseholdId("h2"))
        advanceUntilIdle()
        assertEquals(null, vm.state.value.editingRecipeId)
        assertEquals(true, vm.state.value.isGlobal)
        assertEquals(false, vm.state.value.isScopeLocked)
        assertEquals(null, vm.state.value.selectedGroupId)
        assertEquals("", vm.state.value.variantLabel)
        assertEquals("", vm.state.value.title)
        assertEquals("2", vm.state.value.servingsText)
        assertEquals("", vm.state.value.prepMinutesText)
        assertEquals(id.aktiadi.semi.core.model.RecipeSource.USER, vm.state.value.recipeSource)
    }

    @Test
    fun recipesModuleResolvesAllViewModelsViaKoin() = runTest(testDispatcher) {
        val koinApp = koinApplication {
            modules(
                module {
                    single<SessionManager> { InMemorySessionManager(UserId("u1"), HouseholdId("h1")) }
                    single<HouseholdRepository> { FakeHouseholdRepo() }
                    single<RecipeRepository> { FakeRecipeRepo() }
                    single<InventoryRepository> { FakeInventoryRepo() }
                    single<PurchaseRepository> { NoOpPurchaseRepository }
                    single<PreparedMealRepository> { NoOpPreparedMealRepository }
                    single<ShoppingListRepository> { FakeShoppingListRepo() }
                    single<CanonicalIngredientRepository> { NoOpCanonicalIngredientRepository }
                    factory { CalculateRecipeMatchUseCase() }
                    factory { ComputeRecipeNutritionUseCase() }
                    factory { ShoppingListPlannerUseCase() }
                    single<AnalyticsTracker> { FakeAnalytics() }
                    single<ErrorReporter> { FakeErrors() }
                },
                recipesModule,
            )
        }
        try {
            assertNotNull(koinApp.koin.get<RecipesViewModel>())
            assertNotNull(koinApp.koin.get<RecipeDetailViewModel>())
            assertNotNull(koinApp.koin.get<RecipeEditorViewModel>())
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun cookThisSavesLeftoverAndRecipesViewModelMarksEatenOrDiscarded() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val milk = Ingredient(IngredientId("milk"), "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER, cachedTotalQty = 500.0)
        inventory.ingredientsFlow.value = listOf(milk)
        val recipes = FakeRecipeRepo()
        recipes.recipesFlow.value = listOf(
            Recipe(RecipeId("r1"), "Cream Soup", 2, ingredients = listOf(RecipeIngredient(milk.id, 300.0, UnitType.MILLILITER))),
        )
        val meals = FakePreparedMealRepo()
        val analytics = FakeAnalytics()

        val detailVm = RecipeDetailViewModel(
            session, FakeHouseholdRepo(), recipes, inventory, NoOpPurchaseRepository,
            analyticsTracker = analytics, preparedMealRepository = meals, todayProvider = { today },
        )
        detailVm.onIntent(RecipeDetailIntent.Load(RecipeId("r1")))
        advanceUntilIdle()

        detailVm.onIntent(RecipeDetailIntent.CookRecipe(servings = 2, includedOptionalIds = emptySet()))
        advanceUntilIdle()
        assertNotNull(inventory.lastCooked)
        assertNotNull(detailVm.state.value.lastCookResult)
        assertTrue(analytics.events.any { it.first == "recipe_cooked" })

        detailVm.onIntent(
            RecipeDetailIntent.SaveLeftover(
                title = "Cream Soup",
                foodCategory = FoodCategory.SOUP_STEW,
                zone = StorageZone.FRIDGE,
                servings = 1,
                recommendedEatByText = "2026-12-28",
                costPerServingMinor = 300L,
                nutritionPerServing = NutritionMetrics(kcal = 320.0),
            ),
        )
        advanceUntilIdle()
        assertEquals(PreparedMealId("pm-1"), meals.lastSaved?.id)
        assertEquals(null, detailVm.state.value.lastCookResult)
        assertTrue(analytics.events.any { it.first == "leftover_saved" })

        val listVm = RecipesViewModel(
            session, FakeHouseholdRepo(), recipes, inventory,
            preparedMealRepository = meals, analyticsTracker = analytics, todayProvider = { today },
        )
        advanceUntilIdle()
        assertEquals(1, listVm.state.value.leftoverCount)

        listVm.onIntent(RecipesIntent.EatOneLeftover(PreparedMealId("pm-1")))
        advanceUntilIdle()
        assertEquals(PreparedMealId("pm-1") to 1, meals.lastEaten)

        listVm.onIntent(RecipesIntent.DiscardLeftover(PreparedMealId("pm-1")))
        advanceUntilIdle()
        assertEquals(PreparedMealId("pm-1"), meals.lastDiscarded)
    }

    @Test
    fun recipeDetailAndEditorCoverValidationAndErrorPaths() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo().apply {
            ingredientsFlow.value = listOf(
                Ingredient(IngredientId("milk"), "Milk", StorageZone.FRIDGE, TrackingMode.EXACT, UnitType.MILLILITER, cachedTotalQty = 100.0),
            )
        }
        val recipes = FakeRecipeRepo().apply {
            recipesFlow.value = listOf(
                Recipe(RecipeId("r1"), "Latte", 1, ingredients = listOf(RecipeIngredient(IngredientId("milk"), 300.0, UnitType.MILLILITER, ingredientName = "Milk"))),
            )
        }
        val shoppingRepo = FakeShoppingListRepo().apply {
            failGetItems = AppError.OfflineRequired("Offline")
        }
        val detailVm = RecipeDetailViewModel(
            session, FakeHouseholdRepo(), recipes, inventory, NoOpPurchaseRepository,
            shoppingListRepository = shoppingRepo, todayProvider = { today },
        )
        detailVm.onIntent(RecipeDetailIntent.Load(RecipeId("r1")))
        advanceUntilIdle()

        // AddMissingToShopping surfaces getItemsOnce failure cleanly
        detailVm.onIntent(RecipeDetailIntent.AddMissingToShopping)
        advanceUntilIdle()
        assertNotNull(detailVm.state.value.errorMessage)
        detailVm.onIntent(RecipeDetailIntent.ClearError)

        // SaveLeftover validation errors: bad date, blank title, PANTRY zone
        detailVm.onIntent(RecipeDetailIntent.SaveLeftover("Latte", FoodCategory.GENERAL, StorageZone.FRIDGE, 1, "bad-date", 0L, null))
        assertNotNull(detailVm.state.value.errorMessage)
        detailVm.onIntent(RecipeDetailIntent.ClearError)
        detailVm.onIntent(RecipeDetailIntent.SaveLeftover("", FoodCategory.GENERAL, StorageZone.FRIDGE, 1, "2026-12-27", 0L, null))
        assertNotNull(detailVm.state.value.errorMessage)
        detailVm.onIntent(RecipeDetailIntent.ClearError)
        detailVm.onIntent(RecipeDetailIntent.SaveLeftover("Latte", FoodCategory.GENERAL, StorageZone.PANTRY, 1, "2026-12-27", 0L, null))
        assertNotNull(detailVm.state.value.errorMessage)

        // RecipeEditor validation errors + RemoveIngredient + RemoveStep
        val editorVm = RecipeEditorViewModel(session, FakeHouseholdRepo(), recipes, inventory)
        advanceUntilIdle()
        editorVm.onIntent(RecipeEditorIntent.Save)
        assertNotNull(editorVm.state.value.errorMessage)
        editorVm.onIntent(RecipeEditorIntent.ClearError)
        editorVm.onIntent(RecipeEditorIntent.TitleChanged("Toast"))
        editorVm.onIntent(RecipeEditorIntent.ServingsChanged("0"))
        editorVm.onIntent(RecipeEditorIntent.Save)
        assertNotNull(editorVm.state.value.errorMessage)
        editorVm.onIntent(RecipeEditorIntent.ClearError)
        editorVm.onIntent(RecipeEditorIntent.ServingsChanged("2"))
        editorVm.onIntent(RecipeEditorIntent.Save) // no ingredients
        assertNotNull(editorVm.state.value.errorMessage)

        editorVm.onIntent(RecipeEditorIntent.AddIngredient(RecipeIngredient(IngredientId("milk"), 100.0, UnitType.MILLILITER)))
        editorVm.onIntent(RecipeEditorIntent.RemoveIngredient(0))
        assertTrue(editorVm.state.value.recipeIngredients.isEmpty())
        editorVm.onIntent(RecipeEditorIntent.AddStep("Warm milk"))
        editorVm.onIntent(RecipeEditorIntent.RemoveStep(0))
        assertTrue(editorVm.state.value.steps.isEmpty())
        editorVm.onIntent(RecipeEditorIntent.ClearError)
        assertEquals(null, editorVm.state.value.errorMessage)
    }

    @Test
    fun recipesViewModelGroupsDishVariantsFiltersScopeAndSearchesAliases() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val inventory = FakeInventoryRepo()
        val eggCid = CanonicalIngredientId("egg__fresh_whole")
        val garlicCid = CanonicalIngredientId("garlic__fresh_whole")
        val egg = Ingredient(
            id = IngredientId("telur"),
            name = "Telur",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.PIECE,
            cachedTotalQty = 4.0,
            canonicalIngredientId = eggCid,
            form = IngredientForm.FRESH_WHOLE,
        )
        inventory.ingredientsFlow.value = listOf(egg)

        val grp = RecipeGroup(RecipeGroupId("g-nasgor"), canonicalTitle = "Fried Rice", aliases = listOf("Nasi Goreng", "チャーハン"))
        val recipes = FakeRecipeRepo().apply {
            groupsFlow.value = listOf(grp)
            globalRecipesFlow.value = listOf(
                Recipe(
                    id = RecipeId("gr-1"),
                    title = "Simple Fried Rice",
                    servings = 2,
                    scope = RecipeScope.GLOBAL,
                    groupId = grp.id,
                    variantLabel = "Quick Egg",
                    createdBy = UserId("u2"),
                    ingredients = listOf(
                        RecipeIngredient(IngredientId("ext-1"), 2.0, UnitType.PIECE, ingredientName = "Egg", canonicalIngredientId = eggCid, form = IngredientForm.FRESH_WHOLE),
                    ),
                ),
                Recipe(
                    id = RecipeId("gr-2"),
                    title = "Garlic Fried Rice",
                    servings = 2,
                    scope = RecipeScope.GLOBAL,
                    groupId = grp.id,
                    variantLabel = "Extra Garlic",
                    createdBy = UserId("u1"),
                    ingredients = listOf(
                        RecipeIngredient(IngredientId("ext-1"), 2.0, UnitType.PIECE, ingredientName = "Egg", canonicalIngredientId = eggCid, form = IngredientForm.FRESH_WHOLE),
                        RecipeIngredient(IngredientId("ext-2"), 3.0, UnitType.PIECE, ingredientName = "Garlic", canonicalIngredientId = garlicCid, form = IngredientForm.FRESH_WHOLE),
                    ),
                ),
            )
            recipesFlow.value = listOf(
                Recipe(
                    id = RecipeId("pr-1"),
                    title = "Secret Home Broth",
                    servings = 2,
                    scope = RecipeScope.HOUSEHOLD,
                    ingredients = listOf(RecipeIngredient(egg.id, 1.0, UnitType.PIECE, ingredientName = "Telur")),
                ),
            )
        }

        val vm = RecipesViewModel(session, FakeHouseholdRepo(), recipes, inventory, todayProvider = { today })
        advanceUntilIdle()

        assertEquals(2, vm.state.value.groupedDishes.size)
        val friedRiceGroup = vm.state.value.groupedDishes.first { it.group?.id == grp.id }
        assertEquals(2, friedRiceGroup.variants.size)
        assertEquals(RecipeId("gr-1"), friedRiceGroup.bestMatch.recipe.id)

        vm.onIntent(RecipesIntent.SelectScope(RecipeScopeFilter.PRIVATE))
        assertEquals(listOf("Secret Home Broth"), vm.state.value.visibleDishes.map { it.dishTitle })

        vm.onIntent(RecipesIntent.SelectScope(RecipeScopeFilter.GLOBAL))
        assertEquals(listOf("Fried Rice"), vm.state.value.visibleDishes.map { it.dishTitle })

        vm.onIntent(RecipesIntent.SearchChanged("nasi goreng"))
        assertEquals(listOf("Fried Rice"), vm.state.value.visibleDishes.map { it.dishTitle })

        vm.onIntent(RecipesIntent.SearchChanged("チャーハン"))
        assertEquals(listOf("Fried Rice"), vm.state.value.visibleDishes.map { it.dishTitle })
    }

    @Test
    fun recipeDetailEnforcesAuthorOnlyModifyForGlobalAndPublishesPrivateRecipe() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val eggCid = CanonicalIngredientId("egg__fresh_whole")
        val egg = Ingredient(
            id = IngredientId("telur"),
            name = "Telur",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.PIECE,
            cachedTotalQty = 4.0,
            canonicalIngredientId = eggCid,
            form = IngredientForm.FRESH_WHOLE,
        )
        val inventory = FakeInventoryRepo().apply { ingredientsFlow.value = listOf(egg) }
        val recipes = FakeRecipeRepo().apply {
            globalRecipesFlow.value = listOf(
                Recipe(
                    id = RecipeId("gr-other"),
                    title = "Other Author Recipe",
                    servings = 2,
                    scope = RecipeScope.GLOBAL,
                    groupId = RecipeGroupId("g1"),
                    createdBy = UserId("u2"),
                    ingredients = listOf(RecipeIngredient(IngredientId("x"), 1.0, UnitType.PIECE, ingredientName = "Egg", canonicalIngredientId = eggCid, form = IngredientForm.FRESH_WHOLE)),
                ),
                Recipe(
                    id = RecipeId("gr-mine"),
                    title = "My Global Recipe",
                    servings = 2,
                    scope = RecipeScope.GLOBAL,
                    groupId = RecipeGroupId("g1"),
                    createdBy = UserId("u1"),
                    ingredients = listOf(RecipeIngredient(IngredientId("x"), 1.0, UnitType.PIECE, ingredientName = "Egg", canonicalIngredientId = eggCid, form = IngredientForm.FRESH_WHOLE)),
                ),
            )
            recipesFlow.value = listOf(
                Recipe(
                    id = RecipeId("pr-1"),
                    title = "Private Omelette",
                    servings = 1,
                    scope = RecipeScope.HOUSEHOLD,
                    ingredients = listOf(RecipeIngredient(egg.id, 2.0, UnitType.PIECE, ingredientName = "Telur")),
                ),
            )
        }
        val analytics = FakeAnalytics()
        val vm = RecipeDetailViewModel(
            session, FakeHouseholdRepo(), recipes, inventory, NoOpPurchaseRepository,
            analyticsTracker = analytics, todayProvider = { today },
        )

        // Non-author cannot modify global recipe, but still sees variants
        vm.onIntent(RecipeDetailIntent.Load(RecipeId("gr-other"), isGlobal = true))
        advanceUntilIdle()
        assertEquals(false, vm.state.value.canModifyRecipe)
        assertEquals(2, vm.state.value.groupVariants.size)
        vm.onIntent(RecipeDetailIntent.DeleteRecipe)
        advanceUntilIdle()
        assertEquals(null, recipes.lastDeletedGlobalId)

        // Author can modify and delete global recipe; switching clears stale state
        vm.onIntent(RecipeDetailIntent.Load(RecipeId("gr-mine"), isGlobal = true))
        advanceUntilIdle()
        assertEquals(true, vm.state.value.canModifyRecipe)
        assertEquals(null, vm.state.value.errorMessage)
        assertEquals(null, vm.state.value.lastCookResult)
        vm.onIntent(RecipeDetailIntent.DeleteRecipe)
        advanceUntilIdle()
        assertEquals(RecipeId("gr-mine"), recipes.lastDeletedGlobalId)

        // Household member can publish private recipe to global
        vm.onIntent(RecipeDetailIntent.Load(RecipeId("pr-1"), isGlobal = false))
        advanceUntilIdle()
        assertEquals(true, vm.state.value.canModifyRecipe)
        vm.onIntent(RecipeDetailIntent.PublishToGlobal(variantLabel = "Home Style"))
        advanceUntilIdle()
        assertEquals(RecipeId("pr-1"), recipes.lastPublishedRecipeId)
        assertTrue(analytics.events.any { it.first == "recipe_published_global" })
        assertTrue(recipes.globalRecipesFlow.value.any { it.variantLabel == "Home Style" && it.ingredients.first().canonicalIngredientId == eggCid })
    }

    @Test
    fun recipeEditorSuggestsSimilarDishesAndSavesGlobalVariant() = runTest(testDispatcher) {
        val session = InMemorySessionManager(UserId("u1"), HouseholdId("h1"))
        val eggCid = CanonicalIngredientId("egg__fresh_whole")
        val egg = Ingredient(
            id = IngredientId("telur"),
            name = "Telur",
            defaultZone = StorageZone.FRIDGE,
            trackingMode = TrackingMode.EXACT,
            baseUnit = UnitType.PIECE,
            cachedTotalQty = 4.0,
            canonicalIngredientId = eggCid,
            form = IngredientForm.FRESH_WHOLE,
        )
        val inventory = FakeInventoryRepo().apply { ingredientsFlow.value = listOf(egg) }
        val existingGroup = RecipeGroup(RecipeGroupId("g-omelette"), canonicalTitle = "Omelette", aliases = listOf("Tamagoyaki"))
        val recipes = FakeRecipeRepo().apply {
            groupsFlow.value = listOf(existingGroup)
            globalRecipesFlow.value = listOf(
                Recipe(
                    id = RecipeId("gr-o1"),
                    title = "Classic Omelette",
                    servings = 2,
                    scope = RecipeScope.GLOBAL,
                    groupId = existingGroup.id,
                    createdBy = UserId("u2"),
                    ingredients = listOf(RecipeIngredient(IngredientId("x"), 2.0, UnitType.PIECE, ingredientName = "Egg", canonicalIngredientId = eggCid, form = IngredientForm.FRESH_WHOLE)),
                ),
            )
        }
        val analytics = FakeAnalytics()
        val vm = RecipeEditorViewModel(session, FakeHouseholdRepo(), recipes, inventory, analytics)
        advanceUntilIdle()

        assertTrue(vm.state.value.isGlobal)
        vm.onIntent(RecipeEditorIntent.TitleChanged("Cheese Omelette"))
        vm.onIntent(
            RecipeEditorIntent.AddIngredient(
                RecipeIngredient(IngredientId("telur"), 2.0, UnitType.PIECE, ingredientName = "Egg", canonicalIngredientId = eggCid, form = IngredientForm.FRESH_WHOLE),
            ),
        )
        assertTrue(vm.state.value.similarDishCandidates.any { it.group.id == existingGroup.id })

        vm.onIntent(RecipeEditorIntent.SelectGroup(existingGroup.id))
        vm.onIntent(RecipeEditorIntent.VariantLabelChanged("Cheesy"))
        vm.onIntent(RecipeEditorIntent.Save)
        advanceUntilIdle()

        val saved = assertNotNull(recipes.lastGlobalUpserted)
        assertEquals(RecipeScope.GLOBAL, saved.scope)
        assertEquals(existingGroup.id, saved.groupId)
        assertEquals("Cheesy", saved.variantLabel)
        assertEquals(IngredientId(""), saved.ingredients.first().ingredientId)
        assertEquals(existingGroup.id, recipes.lastGlobalGroupId)
        assertTrue(analytics.events.any { it.first == "recipe_saved" && it.second["scope"] == "GLOBAL" })
    }
}
