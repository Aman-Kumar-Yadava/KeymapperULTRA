package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.MainViewModel
import com.example.ui.screens.AddGamesScreen
import com.example.ui.screens.GamesHomeScreen
import com.example.ui.screens.ProfilesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SetupPermissionsScreen
import com.example.ui.screens.editor.KeymapEditorScreen
import com.example.ui.theme.KeyForgeTheme
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfIndigoPrimary
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfNavySurface
import com.example.ui.theme.KfTextPrimary
import com.example.ui.theme.KfTextSecondary

private object Routes {
    const val SETUP = "setup"
    const val HOME = "home"
    const val ADD_GAMES = "add_games"
    const val EDITOR = "editor"
    const val PROFILES = "profiles"
    const val SETTINGS = "settings"
    const val DEVICES = "devices"
}

private data class NavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val primaryTabs = listOf(
    NavTab(Routes.HOME, "Games", Icons.Rounded.SportsEsports, Icons.Outlined.SportsEsports, "nav_games"),
    NavTab(Routes.PROFILES, "Profiles", Icons.Rounded.Layers, Icons.Outlined.Layers, "nav_profiles"),
    NavTab(Routes.SETTINGS, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val container = (application as KeyForgeApp).container
        setContent {
            KeyForgeTheme {
                val vm: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(
                        repository = container.repository,
                        settingsStore = container.settingsStore,
                        privilegeManager = container.privilegeManager,
                        inputBridge = container.inputBridge,
                        deviceRegistry = container.deviceRegistry
                    )
                )
                KeyForgeRoot(vm = vm)
            }
        }
    }
}

@Composable
private fun KeyForgeRoot(vm: MainViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val preferences by vm.preferences.collectAsStateWithLifecycle()
    val status by vm.systemStatus.collectAsStateWithLifecycle()
    val diagnostics by vm.bridgeDiagnostics.collectAsStateWithLifecycle()
    val games by vm.games.collectAsStateWithLifecycle()
    val profiles by vm.allProfiles.collectAsStateWithLifecycle()
    val installedApps by vm.installedApps.collectAsStateWithLifecycle()
    val appsLoading by vm.appsLoading.collectAsStateWithLifecycle()
    val editorState by vm.editorState.collectAsStateWithLifecycle()
    val isProbing by vm.isProbingEngine.collectAsStateWithLifecycle()
    val overlayRunning by vm.overlayRunning.collectAsStateWithLifecycle()
    val bannerMessage by vm.statusBannerMessage.collectAsStateWithLifecycle()
    val inputDevices by vm.inputDevices.collectAsStateWithLifecycle()

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearBannerMessage()
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.SETUP
    val showChrome = currentRoute in setOf(Routes.HOME, Routes.PROFILES, Routes.SETTINGS)

    val startDestination = if (preferences.setupCompleted) Routes.HOME else Routes.SETUP

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = KfMidnight,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showChrome && !useNavRail) {
                    NavigationBar(
                        containerColor = KfNavySurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        primaryTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = KfCyanAccent,
                                    selectedTextColor = KfCyanAccent,
                                    indicatorColor = KfIndigoPrimary.copy(alpha = 0.28f),
                                    unselectedIconColor = KfTextSecondary,
                                    unselectedTextColor = KfTextSecondary
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showChrome && useNavRail) {
                    NavigationRail(
                        containerColor = KfNavySurface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        primaryTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = KfCyanAccent,
                                    selectedTextColor = KfCyanAccent,
                                    indicatorColor = KfIndigoPrimary.copy(alpha = 0.28f),
                                    unselectedIconColor = KfTextSecondary,
                                    unselectedTextColor = KfTextSecondary
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = startDestination,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(Routes.SETUP) {
                        SetupPermissionsScreen(
                            status = status,
                            isProbing = isProbing,
                            onRefresh = { probeRoot -> vm.refreshSystemStatus(probeRoot) },
                            onRequestShizuku = { vm.requestShizukuPermission() },
                            onLaunchShizuku = { vm.launchShizukuApp() },
                            onOpenOverlaySettings = {
                                context.startActivity(vm.privilegeManager.openOverlayPermissionSettings())
                            },
                            onContinueReady = {
                                vm.completeSetup(useLayoutMode = false)
                                val next = if (games.isEmpty()) Routes.ADD_GAMES else Routes.HOME
                                navController.navigate(next) {
                                    popUpTo(Routes.SETUP) { inclusive = true }
                                }
                            },
                            onContinueLayoutMode = {
                                vm.completeSetup(useLayoutMode = true)
                                val next = if (games.isEmpty()) Routes.ADD_GAMES else Routes.HOME
                                navController.navigate(next) {
                                    popUpTo(Routes.SETUP) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable(Routes.HOME) {
                        GamesHomeScreen(
                            games = games,
                            systemStatus = status,
                            overlayRunning = overlayRunning,
                            getAppIcon = { pkg -> vm.getAppIcon(pkg) },
                            onOpenSetup = { navController.navigate(Routes.SETUP) },
                            onAddGameClick = { navController.navigate(Routes.ADD_GAMES) },
                            onLaunchGame = { game -> vm.launchGame(context, game) },
                            onEditKeymap = { game ->
                                vm.loadEditorForGame(game) {
                                    navController.navigate(Routes.EDITOR)
                                }
                            },
                            onRemoveGame = { game -> vm.removeGame(game.packageName) },
                            onStopOverlay = { vm.stopOverlayService(context) }
                        )
                    }

                    composable(Routes.ADD_GAMES) {
                        AddGamesScreen(
                            installedApps = installedApps,
                            addedPackages = remember(games) { games.map { it.packageName }.toSet() },
                            isLoading = appsLoading,
                            onLoadApps = { vm.loadInstalledApps() },
                            onAddGame = { app -> vm.addGame(app) },
                            onBack = {
                                if (!navController.popBackStack()) {
                                    navController.navigate(Routes.HOME)
                                }
                            }
                        )
                    }

                    composable(Routes.EDITOR) {
                        KeymapEditorScreen(
                            state = editorState,
                            onSelectNode = vm::selectNode,
                            onOpenNodeSettings = vm::openNodeSettings,
                            onCloseNodeSettings = vm::closeNodeSettings,
                            onMoveNode = vm::moveNode,
                            onMoveSwipeEnd = vm::moveSwipeEnd,
                            onMoveMacroStepPoint = vm::moveMacroStepPoint,
                            onResizeNode = vm::resizeNode,
                            onUpdateNode = vm::updateNode,
                            onDeleteNode = vm::deleteNode,
                            onOpenAddDialog = { vm.toggleAddComponentDialog(true) },
                            onCloseAddDialog = { vm.toggleAddComponentDialog(false) },
                            onAddTemplate = vm::addBattlegroundTemplate,
                            onLongPressEmptyCanvas = vm::addEmptyNodeAt,
                            onBindCapturedHotkey = vm::bindCapturedHotkey,
                            onDismissAutoCapture = vm::dismissAutoCapture,
                            onToggleTestMode = vm::toggleEditorTestMode,
                            onKeyTestTriggered = vm::onEditorKeyTestTriggered,
                            onSave = { vm.saveEditorChanges() },
                            onShare = {
                                vm.exportEditorProfileJson { title, json ->
                                    vm.shareJsonIntent(context, title, json)
                                }
                            },
                            onImportJson = { json ->
                                vm.importProfileJson(json, editorState.gamePackageName)
                            },
                            onExit = { navController.popBackStack() },
                            diagnostics = diagnostics
                        )
                    }

                    composable(Routes.PROFILES) {
                        ProfilesScreen(
                            games = games,
                            profiles = profiles,
                            onActivateProfile = vm::activateProfile,
                            onEditProfile = { profile, label ->
                                vm.loadEditorForProfile(profile.id, label) {
                                    navController.navigate(Routes.EDITOR)
                                }
                            },
                            onShareProfile = { profile ->
                                vm.exportProfileJsonById(profile) { title, json ->
                                    vm.shareJsonIntent(context, title, json)
                                }
                            },
                            onDeleteProfile = vm::deleteProfile,
                            onApplyTemplate = vm::applyTemplateToGame,
                            onImportJson = { json, pkg -> vm.importProfileJson(json, pkg) }
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            preferences = preferences,
                            status = status,
                            diagnostics = diagnostics,
                            onOpenSetupWizard = { navController.navigate(Routes.SETUP) },
                            onOpenDevicesScreen = { navController.navigate(Routes.DEVICES) },
                            onRefreshStatus = { vm.refreshSystemStatus(probeRoot = false) },
                            onSetEnginePreference = vm::setEnginePreference,
                            onSetDefaultOpacity = vm::setDefaultOpacity,
                            onSetBubbleSize = vm::setBubbleSize,
                            onSetAutoStartOverlay = vm::setAutoStartOverlay,
                            onSetHaptics = vm::setHaptics,
                            onSetShowRipples = vm::setShowRipples,
                            onSetHighPolling = vm::setHighPolling,
                            onSetHidePointerInViewMode = vm::setHideMousePointerInViewMode,
                            onSetMouseModeToggleHotkey = vm::setMouseModeToggleHotkey,
                            onSetEnableEvdevCapture = vm::setEnableEvdevCapture,
                            onSetCustomCursorEnabled = vm::setCustomCursorEnabled,
                            onSetCustomCursorStyle = vm::setCustomCursorStyle,
                            onSetCustomCursorSize = vm::setCustomCursorSize,
                            onSetCustomCursorColor = vm::setCustomCursorColor,
                            onSetPreventDuplicateCursors = vm::setPreventDuplicateCursors,
                            onSetCustomCursorSpeed = vm::setCustomCursorSpeed,
                            onSetCustomCursorStartPosition = vm::setCustomCursorStartPosition
                        )
                    }

                    composable(Routes.DEVICES) {
                        com.example.ui.screens.DevicesDiagnosticsScreen(
                            devices = inputDevices,
                            preferences = preferences,
                            status = status,
                            diagnostics = diagnostics,
                            onRefreshDevices = vm::refreshInputDevices,
                            onSelectPreferredKeyboard = vm::setPreferredKeyboard,
                            onSelectPreferredMouse = vm::setPreferredMouse,
                            onReleaseAllPointers = vm::safeReleaseAllPointers,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
