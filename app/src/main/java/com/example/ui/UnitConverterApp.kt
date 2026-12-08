package com.example.ui

import android.net.Uri
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.ConversionRepository
import com.example.data.NetworkMonitor
import com.example.data.local.AppDatabase
import com.example.data.local.ConversionRecordEntity
import com.example.domain.ConversionCategory
import com.example.domain.ConversionEngine
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ConverterScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

object AppRoutes {
    const val HOME = "home"
    const val HISTORY = "history"
    const val CONVERTER_PATTERN = "converter/{categoryId}?value={value}&from={from}&to={to}"

    fun converterRoute(
        category: ConversionCategory,
        value: String? = null,
        from: String? = null,
        to: String? = null
    ): String {
        val params = buildList {
            if (!value.isNullOrBlank()) add("value=${Uri.encode(value)}")
            if (!from.isNullOrBlank()) add("from=${Uri.encode(from)}")
            if (!to.isNullOrBlank()) add("to=${Uri.encode(to)}")
        }
        val query = if (params.isEmpty()) "" else "?${params.joinToString("&")}"
        return "converter/${category.routeId}$query"
    }
}

@Composable
fun UnitConverterRoot(
    auth: FirebaseAuth = Firebase.auth
) {
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedConverterApp(
                currentUserId = user.uid,
                userDisplayName = user.displayName ?: user.email
            )
        }
    }
}

@Composable
private fun AuthenticatedConverterApp(
    currentUserId: String,
    userDisplayName: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: ConverterViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val firestore = FirebaseFirestore.getInstance(databaseId)
                val dao = AppDatabase.getInstance(app).conversionRecordDao()
                val repository = ConversionRepository(dao = dao, db = firestore)
                val networkMonitor = NetworkMonitor(app)
                ConverterViewModel(
                    repository = repository,
                    networkMonitor = networkMonitor,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val records by viewModel.records.collectAsStateWithLifecycle()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val lastSyncAtMs by viewModel.lastSyncAtMs.collectAsStateWithLifecycle()
    val syncState by viewModel.syncBannerState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showTopLevelNav = currentRoute == AppRoutes.HOME || currentRoute == AppRoutes.HISTORY

    val navigateToTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openRecordInConverter: (ConversionRecordEntity) -> Unit = { record ->
        val category = ConversionCategory.fromStorageName(record.category)
        val formattedInput = ConversionEngine.formatConvertedValue(record.inputValue, 4)
        navController.navigate(
            AppRoutes.converterRoute(
                category = category,
                value = formattedInput,
                from = record.fromUnit,
                to = record.toUnit
            )
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showTopLevelNav && !useNavigationRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentRoute == AppRoutes.HOME,
                            onClick = { navigateToTopLevel(AppRoutes.HOME) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == AppRoutes.HOME) {
                                        Icons.Filled.SwapHoriz
                                    } else {
                                        Icons.Outlined.SwapHoriz
                                    },
                                    contentDescription = stringResource(R.string.nav_converters)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_converters)) },
                            modifier = Modifier.testTag("nav_home_tab")
                        )
                        NavigationBarItem(
                            selected = currentRoute == AppRoutes.HISTORY,
                            onClick = { navigateToTopLevel(AppRoutes.HISTORY) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (pendingSyncCount > 0) {
                                            Badge { Text(pendingSyncCount.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (currentRoute == AppRoutes.HISTORY) {
                                            Icons.Filled.History
                                        } else {
                                            Icons.Outlined.History
                                        },
                                        contentDescription = stringResource(R.string.nav_history)
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.nav_history)) },
                            modifier = Modifier.testTag("nav_history_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useNavigationRail) {
                    NavigationRail {
                        NavigationRailItem(
                            selected = currentRoute == AppRoutes.HOME,
                            onClick = { navigateToTopLevel(AppRoutes.HOME) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == AppRoutes.HOME) {
                                        Icons.Filled.SwapHoriz
                                    } else {
                                        Icons.Outlined.SwapHoriz
                                    },
                                    contentDescription = stringResource(R.string.nav_converters)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_converters)) },
                            modifier = Modifier.testTag("rail_home_tab")
                        )
                        NavigationRailItem(
                            selected = currentRoute == AppRoutes.HISTORY,
                            onClick = { navigateToTopLevel(AppRoutes.HISTORY) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (pendingSyncCount > 0) {
                                            Badge { Text(pendingSyncCount.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (currentRoute == AppRoutes.HISTORY) {
                                            Icons.Filled.History
                                        } else {
                                            Icons.Outlined.History
                                        },
                                        contentDescription = stringResource(R.string.nav_history)
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.nav_history)) },
                            modifier = Modifier.testTag("rail_history_tab")
                        )
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppRoutes.HOME,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(route = AppRoutes.HOME) {
                        HomeScreen(
                            records = records,
                            syncState = syncState,
                            userDisplayName = userDisplayName,
                            onSelectCategory = { category ->
                                navController.navigate(AppRoutes.converterRoute(category))
                            },
                            onOpenRecord = openRecordInConverter,
                            onViewAllHistory = { navigateToTopLevel(AppRoutes.HISTORY) },
                            onToggleStar = viewModel::toggleStarred,
                            onUpdateNote = viewModel::updateNote,
                            onDeleteRecord = viewModel::deleteConversion,
                            onSyncNow = viewModel::syncNow,
                            onDismissSyncError = viewModel::dismissSyncError,
                            onSignOut = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            }
                        )
                    }

                    composable(
                        route = AppRoutes.CONVERTER_PATTERN,
                        arguments = listOf(
                            navArgument("categoryId") { type = NavType.StringType },
                            navArgument("value") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("from") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("to") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { backStackEntry ->
                        val categoryId = backStackEntry.arguments?.getString("categoryId")
                        val category = ConversionCategory.fromRouteId(categoryId)
                        val initialValue = backStackEntry.arguments?.getString("value")
                        val initialFrom = backStackEntry.arguments?.getString("from")
                        val initialTo = backStackEntry.arguments?.getString("to")

                        val categoryRecords = remember(records, category) {
                            records.filter { it.category == category.name }
                        }

                        ConverterScreen(
                            category = category,
                            initialValue = initialValue,
                            initialFromUnit = initialFrom,
                            initialToUnit = initialTo,
                            categoryRecords = categoryRecords,
                            syncState = syncState,
                            onNavigateBack = { navController.popBackStack() },
                            onSaveConversion = viewModel::saveConversion,
                            onToggleStar = viewModel::toggleStarred,
                            onUpdateNote = viewModel::updateNote,
                            onDeleteRecord = viewModel::deleteConversion,
                            onSyncNow = viewModel::syncNow
                        )
                    }

                    composable(route = AppRoutes.HISTORY) {
                        HistoryScreen(
                            records = records,
                            pendingSyncCount = pendingSyncCount,
                            isOnline = isOnline,
                            lastSyncAtMs = lastSyncAtMs,
                            syncState = syncState,
                            onOpenRecord = openRecordInConverter,
                            onToggleStar = viewModel::toggleStarred,
                            onUpdateNote = viewModel::updateNote,
                            onDeleteRecord = viewModel::deleteConversion,
                            onSyncNow = viewModel::syncNow
                        )
                    }
                }
            }
        }
    }
}
