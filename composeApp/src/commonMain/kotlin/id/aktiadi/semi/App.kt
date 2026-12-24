package id.aktiadi.semi

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import id.aktiadi.semi.core.data.firebase.firebaseModule
import id.aktiadi.semi.core.domain.domainModule
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import id.aktiadi.semi.core.ui.theme.SemiTheme
import id.aktiadi.semi.feature.household.HomeRoute
import id.aktiadi.semi.feature.household.HomeScreen
import id.aktiadi.semi.feature.household.householdModule
import id.aktiadi.semi.feature.inventory.FridgeRoute
import id.aktiadi.semi.feature.inventory.FridgeScreen
import id.aktiadi.semi.feature.inventory.inventoryModule
import id.aktiadi.semi.feature.recipes.RecipesRoute
import id.aktiadi.semi.feature.recipes.RecipesScreen
import id.aktiadi.semi.feature.recipes.recipesModule
import id.aktiadi.semi.feature.shopping.ShoppingRoute
import id.aktiadi.semi.feature.shopping.ShoppingScreen
import id.aktiadi.semi.feature.shopping.shoppingModule
import org.koin.core.module.Module

fun semiKoinModules(): List<Module> = listOf(
    domainModule,
    firebaseModule,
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
    TopLevelTab(FridgeRoute, "Fridge", Icons.Filled.Menu),
    TopLevelTab(RecipesRoute, "Recipes", Icons.AutoMirrored.Filled.List),
    TopLevelTab(ShoppingRoute, "Shopping", Icons.Filled.ShoppingCart),
)

@Composable
fun SemiApp() {
    SemiTheme {
        val navController = rememberNavController()
        val pendingInvite by DeepLinkHandler.pendingInvite.collectAsStateWithLifecycle()

        // Navigate to Home so HomeScreen / invite-redemption flow can read and consume the code.
        LaunchedEffect(pendingInvite) {
            if (pendingInvite != null) {
                navController.navigate(HomeRoute) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                }
            }
        }

        Scaffold(
            bottomBar = {
                val backStackEntry by navController.currentBackStackEntryAsState()
                val destination = backStackEntry?.destination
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
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                modifier = Modifier.padding(innerPadding),
            ) {
                composable<HomeRoute> { HomeScreen() }
                composable<FridgeRoute> { FridgeScreen() }
                composable<RecipesRoute> { RecipesScreen() }
                composable<ShoppingRoute> { ShoppingScreen() }
            }
        }
    }
}
