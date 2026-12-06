package com.example

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.UserSettings
import com.example.firebase.authStateFlow
import com.example.firebase.signOutUser
import com.example.model.MouseInputMode
import com.example.qemu.OnlineInstallStage
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassNavigationBar
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.QemuOnlineSetupDialog
import com.example.ui.screens.SettingsDialog
import com.example.ui.screens.StartupBootScreen
import com.example.ui.screens.VmConfigScreen
import com.example.ui.screens.VmDisplayScreen
import com.example.ui.theme.WinDroidTheme
import com.example.viewmodel.WinDroidViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

enum class WinDroidDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    CONFIG("config", R.string.nav_config, Icons.Filled.Tune, Icons.Outlined.Tune),
    DISPLAY("display", R.string.nav_display, Icons.Filled.Computer, Icons.Outlined.Computer),
    DIAGNOSTICS("diagnostics", R.string.nav_diagnostics, Icons.Filled.BugReport, Icons.Outlined.BugReport),
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
        )

        val app = application as WinDroidApplication

        setContent {
            var showBootSplash by rememberSaveable { mutableStateOf(true) }
            val firebaseAuth = remember { runCatching { Firebase.auth }.getOrNull() }
            val authFlow = remember(firebaseAuth) { firebaseAuth?.authStateFlow() }
            val currentUser by (authFlow ?: kotlinx.coroutines.flow.flowOf(null))
                .collectAsStateWithLifecycle(initialValue = firebaseAuth?.currentUser)
            val appSettings by app.preferences.settingsFlow
                .collectAsStateWithLifecycle(initialValue = UserSettings())
            val rootScope = rememberCoroutineScope()

            // If user authenticates with Google, ensure signInSkipped is cleared so Sign Out returns to AuthScreen
            LaunchedEffect(currentUser?.uid) {
                if (currentUser != null && appSettings.signInSkipped) {
                    app.preferences.setSignInSkipped(false)
                }
            }

            AnimatedContent(
                targetState = showBootSplash,
                transitionSpec = {
                    fadeIn(tween(380)) togetherWith fadeOut(tween(300))
                },
                label = "boot_to_app_transition",
            ) { isBooting ->
                val activeUser = currentUser
                if (isBooting) {
                    WinDroidTheme(darkTheme = true) {
                        StartupBootScreen(
                            onBootFinished = { showBootSplash = false },
                        )
                    }
                } else if (activeUser == null && !appSettings.signInSkipped) {
                    WinDroidTheme(darkTheme = true) {
                        AuthScreen(
                            onAuthSuccess = {},
                            onSkipSignIn = {
                                rootScope.launch {
                                    app.preferences.setSignInSkipped(true)
                                }
                            },
                        )
                    }
                } else {
                    val sessionKey = activeUser?.uid ?: "offline_local_guest"
                    key(sessionKey) {
                        WorkstationShell(
                            app = app,
                            sessionKey = sessionKey,
                            userId = activeUser?.uid,
                            userDisplayName = activeUser?.displayName.orEmpty(),
                            userEmail = activeUser?.email.orEmpty(),
                            onRequestSignIn = {
                                rootScope.launch {
                                    app.preferences.setSignInSkipped(false)
                                }
                            },
                            onUpdateSystemBars = { dark ->
                                enableEdgeToEdge(
                                    statusBarStyle = if (dark) {
                                        SystemBarStyle.dark(Color.Transparent.toArgb())
                                    } else {
                                        SystemBarStyle.light(Color.Transparent.toArgb(), Color.Transparent.toArgb())
                                    },
                                    navigationBarStyle = if (dark) {
                                        SystemBarStyle.dark(Color.Transparent.toArgb())
                                    } else {
                                        SystemBarStyle.light(Color.Transparent.toArgb(), Color.Transparent.toArgb())
                                    },
                                )
                            },
                            onUpdateDisplayChrome = { hideSystemBars, forceLandscape ->
                                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                                insetsController.systemBarsBehavior =
                                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                                if (hideSystemBars) {
                                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                                } else {
                                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                                }
                                requestedOrientation = if (forceLandscape) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkstationShell(
    app: WinDroidApplication,
    sessionKey: String,
    userId: String?,
    userDisplayName: String,
    userEmail: String,
    onRequestSignIn: () -> Unit,
    onUpdateSystemBars: (Boolean) -> Unit,
    onUpdateDisplayChrome: (hideSystemBars: Boolean, forceLandscape: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    val viewModel: WinDroidViewModel = viewModel(
        key = sessionKey,
        factory = WinDroidViewModel.factory(
            app = app,
            currentUserId = userId,
            userDisplayName = userDisplayName,
            userEmail = userEmail,
        ),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val framebuffer by viewModel.framebuffer.collectAsStateWithLifecycle()
    val displayResolution by viewModel.displayResolution.collectAsStateWithLifecycle()
    val isDisplayConnected by viewModel.isDisplayConnected.collectAsStateWithLifecycle()

    var currentDestination by rememberSaveable { mutableStateOf(WinDroidDestination.HOME) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showOnlineSetup by rememberSaveable { mutableStateOf(false) }
    var firstRunAutoPromptChecked by rememberSaveable { mutableStateOf(false) }
    var isFullscreenDisplay by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Automatically offer QEMU Online Firmware Setup right after first install
    LaunchedEffect(uiState.settings.firstRunSetupPrompted, uiState.onlineInstallState.stage) {
        if (!firstRunAutoPromptChecked) {
            firstRunAutoPromptChecked = true
            if (!uiState.settings.firstRunSetupPrompted &&
                uiState.onlineInstallState.stage != OnlineInstallStage.COMPLETED
            ) {
                showOnlineSetup = true
            }
        }
    }

    // Android 13+ POST_NOTIFICATIONS runtime permission launcher
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onNotificationPermissionResult(granted)
    }

    val openNotificationSettings = remember(context, app) {
        {
            runCatching {
                context.startActivity(app.notificationManager.buildAppNotificationSettingsIntent())
            }
            Unit
        }
    }

    val requestNotificationAccess = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permissionGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!permissionGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else if (!app.notificationManager.hasNotificationAccess()) {
                openNotificationSettings()
            } else {
                viewModel.refreshNotificationAccess()
            }
        } else {
            openNotificationSettings()
        }
    }

    // Refresh notification access whenever returning from Android System Notification Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshNotificationAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // SAF ISO File Picker (zero broad storage permissions required)
    val isoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importIso(uri)
        }
    }

    // SAF UEFI OVMF Firmware Picker
    val firmwarePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importUefiFirmware(uri)
        }
    }

    LaunchedEffect(uiState.settings.darkMode) {
        onUpdateSystemBars(uiState.settings.darkMode)
    }

    LaunchedEffect(currentDestination, isFullscreenDisplay, uiState.settings.autoLandscapeDisplay) {
        val hideBars = currentDestination == WinDroidDestination.DISPLAY && isFullscreenDisplay
        val forceLand = currentDestination == WinDroidDestination.DISPLAY && uiState.settings.autoLandscapeDisplay
        onUpdateDisplayChrome(hideBars, forceLand)
    }

    DisposableEffect(Unit) {
        onDispose {
            onUpdateDisplayChrome(false, false)
        }
    }

    // Surface banner notices in Snackbar
    LaunchedEffect(uiState.bannerMessage) {
        val msg = uiState.bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    // BackHandler for secondary tabs and fullscreen display
    BackHandler(enabled = isFullscreenDisplay || currentDestination != WinDroidDestination.HOME) {
        if (isFullscreenDisplay) {
            isFullscreenDisplay = false
        } else {
            currentDestination = WinDroidDestination.HOME
        }
    }

    WinDroidTheme(darkTheme = uiState.settings.darkMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 680.dp
            val hideChrome = currentDestination == WinDroidDestination.DISPLAY && isFullscreenDisplay

            // Ambient Liquid Glass refractive backdrop behind transparent Scaffold
            LiquidGlassBackdrop()

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = if (hideChrome) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!isWideScreen && !hideChrome) {
                        LiquidGlassNavigationBar(
                            currentDestination = currentDestination,
                            onSelectDestination = { currentDestination = it },
                        )
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (isWideScreen && !hideChrome) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
                        ) {
                            WinDroidDestination.entries.forEach { dest ->
                                val selected = currentDestination == dest
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentDestination = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes),
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag("nav_rail_${dest.route}"),
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        when (currentDestination) {
                            WinDroidDestination.HOME -> HomeScreen(
                                uiState = uiState,
                                isWideScreen = isWideScreen,
                                onBootPc = {
                                    viewModel.bootVm {
                                        currentDestination = WinDroidDestination.DISPLAY
                                    }
                                },
                                onOpenConfig = { currentDestination = WinDroidDestination.CONFIG },
                                onImportIso = { isoPickerLauncher.launch(arrayOf("*/*")) },
                                onOpenSettings = { showSettings = true },
                                onOpenDisplay = { currentDestination = WinDroidDestination.DISPLAY },
                                onOpenDiagnostics = { currentDestination = WinDroidDestination.DIAGNOSTICS },
                                onOpenOnlineSetup = { showOnlineSetup = true },
                                onRestoreCloudProfile = { viewModel.restoreCloudVmProfile(it) },
                                onRequestSignIn = onRequestSignIn,
                                onRequestNotificationAccess = requestNotificationAccess,
                                onOpenNotificationSettings = openNotificationSettings,
                            )

                            WinDroidDestination.CONFIG -> VmConfigScreen(
                                uiState = uiState,
                                onSaveConfig = { viewModel.saveVmConfiguration(it) },
                                onImportIso = { isoPickerLauncher.launch(arrayOf("*/*")) },
                                onClearIso = { viewModel.clearSelectedIso() },
                                onImportFirmware = { firmwarePickerLauncher.launch(arrayOf("*/*")) },
                                onCreateDisk = { name, sizeGb, format ->
                                    viewModel.createVirtualDisk(name, sizeGb, format)
                                },
                                onSelectDisk = { viewModel.selectVirtualDisk(it) },
                                onDeleteDisk = { viewModel.deleteVirtualDisk(it) },
                            )

                            WinDroidDestination.DISPLAY -> VmDisplayScreen(
                                uiState = uiState,
                                framebuffer = framebuffer,
                                displayResolution = displayResolution,
                                isDisplayConnected = isDisplayConnected,
                                isFullscreen = isFullscreenDisplay,
                                onToggleFullscreen = { isFullscreenDisplay = !isFullscreenDisplay },
                                onStartVm = { viewModel.bootVm() },
                                onPauseVm = { viewModel.pauseVm() },
                                onResumeVm = { viewModel.resumeVm() },
                                onRestartVm = { viewModel.restartVm() },
                                onShutdownVm = { viewModel.shutdownVm() },
                                onForceStopVm = { viewModel.forceStopVm() },
                                onOpenVmSettings = {
                                    isFullscreenDisplay = false
                                    currentDestination = WinDroidDestination.CONFIG
                                },
                                onOpenDiagnostics = {
                                    isFullscreenDisplay = false
                                    currentDestination = WinDroidDestination.DIAGNOSTICS
                                },
                                onSendPcKey = { spec, mods -> viewModel.sendPcKey(spec, mods) },
                                onSendHardwareKey = { spec, down -> viewModel.sendHardwareKey(spec, down) },
                                onMoveCursorRelative = { dx, dy -> viewModel.moveCursorRelative(dx, dy) },
                                onMoveCursorAbsolute = { x, y, press -> viewModel.moveCursorAbsolute(x, y, press) },
                                onMouseClick = { right -> viewModel.sendMouseClick(right) },
                                onToggleDragLock = { viewModel.toggleDragLock() },
                                onMouseScroll = { up -> viewModel.sendMouseScroll(up) },
                                onToggleMouseMode = {
                                    val next = if (uiState.settings.mouseInputMode == MouseInputMode.TOUCHPAD) {
                                        MouseInputMode.DIRECT_TOUCH
                                    } else {
                                        MouseInputMode.TOUCHPAD
                                    }
                                    viewModel.setMouseInputMode(next)
                                },
                                onKeyboardOpacityChange = { viewModel.setKeyboardOpacity(it) },
                                onKeyboardScaleChange = { viewModel.setKeyboardScale(it) },
                            )

                            WinDroidDestination.DIAGNOSTICS -> DiagnosticsScreen(
                                uiState = uiState,
                                onBuildReportText = { viewModel.buildLatestCrashReportText(it) },
                                onCopiedNotice = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                                onRefreshRuntime = { viewModel.refreshHardwareAndRuntime() },
                                onClearLogs = { viewModel.clearQemuLogs() },
                                onClearReports = { viewModel.clearCrashReports() },
                            )
                        }
                    }
                }
            }

            if (showSettings) {
                SettingsDialog(
                    uiState = uiState,
                    onDismiss = { showSettings = false },
                    onDarkModeChange = { viewModel.setDarkMode(it) },
                    onMouseModeChange = { viewModel.setMouseInputMode(it) },
                    onAutoLandscapeChange = { viewModel.setAutoLandscapeDisplay(it) },
                    onKeyboardScaleChange = { viewModel.setKeyboardScale(it) },
                    onKeyboardOpacityChange = { viewModel.setKeyboardOpacity(it) },
                    onImportUefiFirmware = { firmwarePickerLauncher.launch(arrayOf("*/*")) },
                    onOpenOnlineSetup = { showOnlineSetup = true },
                    onSignOut = {
                        scope.launch { app.preferences.setSignInSkipped(false) }
                        signOutUser(
                            credentialManager = credentialManager,
                            scope = scope,
                        )
                    },
                    onRequestSignIn = onRequestSignIn,
                    onRequestNotificationAccess = requestNotificationAccess,
                    onOpenNotificationSettings = openNotificationSettings,
                )
            }

            if (showOnlineSetup) {
                QemuOnlineSetupDialog(
                    installState = uiState.onlineInstallState,
                    assets = uiState.onlineFirmwareAssets,
                    runtimeStatus = uiState.engineState?.runtimeStatus,
                    onStartInstall = { viewModel.startOnlineQemuFirmwareInstall() },
                    onDismiss = {
                        showOnlineSetup = false
                        viewModel.dismissFirstRunSetup()
                    },
                )
            }
        }
    }
}
