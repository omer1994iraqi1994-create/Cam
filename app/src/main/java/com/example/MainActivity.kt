package com.example

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.ThemeMode
import com.example.ui.components.AmbientBackdrop
import com.example.ui.navigation.MainTab
import com.example.ui.navigation.Routes
import com.example.ui.screens.*
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.theme.SmartCamProTheme
import com.example.ui.viewmodel.SmartCamViewModel
import java.util.Locale

class MainActivity : FragmentActivity() {

    private lateinit var appContainer: SmartCamAppContainer
    private var viewModelRef: SmartCamViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        appContainer = SmartCamAppContainer(applicationContext)

        setContent {
            val vm: SmartCamViewModel = viewModel(factory = SmartCamViewModel.Factory(appContainer))
            viewModelRef = vm

            val settings by vm.settings.collectAsStateWithLifecycle()
            val userCount by vm.userCount.collectAsStateWithLifecycle()
            val activeUser by vm.activeUser.collectAsStateWithLifecycle()
            val isLocked by vm.isAppLocked.collectAsStateWithLifecycle()
            val authError by vm.authError.collectAsStateWithLifecycle()
            val snackbarMsg by vm.snackbarMessage.collectAsStateWithLifecycle()

            var isFullscreen by remember { mutableStateOf(false) }
            var isLandscape by remember { mutableStateOf(false) }

            val isDark = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            }

            // Apply system bar appearance & immersive fullscreen toggle cleanly
            LaunchedEffect(isDark, isFullscreen) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (isFullscreen) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }

            // Dynamic instant Arabic (RTL) / English (LTR) context wrapper so stringResource updates live!
            val baseContext = LocalContext.current
            val localizedContext = remember(settings.language, baseContext) {
                createLocalizedContext(baseContext, settings.language.code)
            }
            val layoutDir = if (settings.language == AppLanguage.ARABIC) LayoutDirection.Rtl else LayoutDirection.Ltr
            val canUseBiometric = remember { checkBiometricAvailable(this@MainActivity) }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalLayoutDirection provides layoutDir
            ) {
                SmartCamProTheme(themeMode = settings.themeMode) {
                    val snackbarHostState = remember { SnackbarHostState() }
                    LaunchedEffect(snackbarMsg?.id) {
                        snackbarMsg?.let { msg ->
                            snackbarHostState.showSnackbar(
                                message = msg.text,
                                duration = SnackbarDuration.Short
                            )
                            vm.clearMessage()
                        }
                    }

                    when {
                        userCount == null -> {
                            AmbientBackdrop {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = androidx.compose.ui.Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }

                        userCount == 0 || activeUser == null -> {
                            AuthScreen(
                                isFirstRunSetup = userCount == 0,
                                language = settings.language,
                                errorMessage = authError,
                                onToggleLanguage = {
                                    vm.setLanguage(
                                        if (settings.language == AppLanguage.ARABIC) AppLanguage.ENGLISH
                                        else AppLanguage.ARABIC
                                    )
                                },
                                onCreateAdmin = { u, d, p -> vm.createInitialAdmin(u, d, p) },
                                onSignIn = { u, p -> vm.signIn(u, p) },
                                onClearError = { vm.clearAuthError() }
                            )
                        }

                        isLocked -> {
                            PinLockScreen(
                                biometricEnabled = settings.biometricEnabled && canUseBiometric,
                                errorMessage = authError,
                                onSubmitPin = { vm.submitPin(it) },
                                onRequestBiometric = {
                                    launchBiometricPrompt(
                                        isArabic = settings.language == AppLanguage.ARABIC,
                                        onSuccess = { vm.unlockWithBiometricSuccess() }
                                    )
                                },
                                onClearError = { vm.clearAuthError() }
                            )
                        }

                        else -> {
                            SmartCamMainShell(
                                viewModel = vm,
                                snackbarHostState = snackbarHostState,
                                canUseBiometric = canUseBiometric,
                                isFullscreen = isFullscreen,
                                isLandscape = isLandscape,
                                onToggleFullscreen = { isFullscreen = !isFullscreen },
                                onToggleOrientation = {
                                    isLandscape = !isLandscape
                                    requestedOrientation = if (isLandscape) {
                                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                    }
                                },
                                onResetFullscreen = {
                                    if (isFullscreen) isFullscreen = false
                                    if (isLandscape) {
                                        isLandscape = false
                                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModelRef?.onAppBackgrounded()
    }

    override fun onStart() {
        super.onStart()
        viewModelRef?.onAppForegrounded()
    }

    private fun checkBiometricAvailable(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        val result = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun launchBiometricPrompt(isArabic: Boolean, onSuccess: () -> Unit) {
        runCatching {
            val executor = ContextCompat.getMainExecutor(this)
            val prompt = BiometricPrompt(
                this,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onSuccess()
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(if (isArabic) "فتح قفل Smart Cam Pro" else "Unlock Smart Cam Pro")
                .setSubtitle(if (isArabic) "استخدم بصمة الإصبع أو الوجه للمتابعة" else "Authenticate with fingerprint or face")
                .setNegativeButtonText(if (isArabic) "استخدام PIN" else "Use PIN")
                .build()
            prompt.authenticate(info)
        }
    }

    private fun createLocalizedContext(base: Context, langCode: String): Context {
        val locale = Locale(langCode)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}

@Composable
private fun SmartCamMainShell(
    viewModel: SmartCamViewModel,
    snackbarHostState: SnackbarHostState,
    canUseBiometric: Boolean,
    isFullscreen: Boolean,
    isLandscape: Boolean,
    onToggleFullscreen: () -> Unit,
    onToggleOrientation: () -> Unit,
    onResetFullscreen: () -> Unit
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val events by viewModel.events.collectAsStateWithLifecycle()
    val unreadEvents = remember(events) { events.count { !it.isAcknowledged } }
    val glass = LocalSmartCamGlass.current

    val isTopLevel = currentRoute in MainTab.entries.map { it.route }

    AmbientBackdrop {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                contentWindowInsets = if (isFullscreen) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail && isTopLevel && !isFullscreen) {
                        NavigationBar(
                            containerColor = glass.navBarSurface,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        onResetFullscreen()
                                        navController.navigate(tab.route) {
                                            popUpTo(Routes.DASHBOARD) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        if (tab == MainTab.EVENTS && unreadEvents > 0) {
                                            BadgedBox(badge = { Badge { Text(unreadEvents.coerceAtMost(99).toString()) } }) {
                                                Icon(
                                                    if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = stringResource(tab.labelRes)
                                                )
                                            }
                                        } else {
                                            Icon(
                                                if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        }
                                    },
                                    label = { Text(stringResource(tab.labelRes), maxLines = 1) },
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
                    if (useRail && isTopLevel && !isFullscreen) {
                        NavigationRail(
                            containerColor = glass.navBarSurface
                        ) {
                            Spacer(Modifier.height(12.dp))
                            MainTab.entries.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        onResetFullscreen()
                                        navController.navigate(tab.route) {
                                            popUpTo(Routes.DASHBOARD) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = Routes.DASHBOARD,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        enterTransition = {
                            fadeIn(tween(220)) + slideIntoContainer(
                                AnimatedContentTransitionScope.SlideDirection.Start,
                                tween(240)
                            ) { it / 10 }
                        },
                        exitTransition = { fadeOut(tween(180)) },
                        popEnterTransition = { fadeIn(tween(200)) },
                        popExitTransition = { fadeOut(tween(180)) }
                    ) {
                        composable(Routes.DASHBOARD) {
                            DashboardScreen(
                                viewModel = viewModel,
                                onNavigateLive = { navController.navigate(Routes.LIVE) },
                                onNavigateArchive = { navController.navigate(Routes.ARCHIVE) },
                                onNavigateEvents = { navController.navigate(Routes.EVENTS) },
                                onNavigateAddCamera = { tab -> navController.navigate(Routes.addCamera(tab = tab)) },
                                onNavigateBarcodeLink = { navController.navigate(Routes.BARCODE_LINK) },
                                onNavigateCameraControl = { id -> navController.navigate(Routes.cameraControl(id)) },
                                onNavigateRemote = { navController.navigate(Routes.REMOTE_ACCESS) },
                                onNavigateSecurity = { navController.navigate(Routes.SECURITY_USERS) }
                            )
                        }

                        composable(Routes.LIVE) {
                            LiveMonitorScreen(
                                viewModel = viewModel,
                                isFullscreen = isFullscreen,
                                isLandscape = isLandscape,
                                onToggleFullscreen = onToggleFullscreen,
                                onToggleOrientation = onToggleOrientation,
                                onOpenCameraControl = { id ->
                                    onResetFullscreen()
                                    navController.navigate(Routes.cameraControl(id))
                                },
                                onAddCamera = {
                                    onResetFullscreen()
                                    navController.navigate(Routes.addCamera(tab = 2))
                                },
                                onOpenBarcodeLink = {
                                    onResetFullscreen()
                                    navController.navigate(Routes.BARCODE_LINK)
                                }
                            )
                        }

                        composable(Routes.ARCHIVE) {
                            ArchiveScreen(viewModel = viewModel)
                        }

                        composable(Routes.EVENTS) {
                            EventsAiScreen(viewModel = viewModel)
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                viewModel = viewModel,
                                onOpenSecurity = { navController.navigate(Routes.SECURITY_USERS) },
                                onOpenRemote = { navController.navigate(Routes.REMOTE_ACCESS) },
                                onOpenAddCamera = { navController.navigate(Routes.addCamera(tab = 2)) },
                                onOpenBarcodeLink = { navController.navigate(Routes.BARCODE_LINK) }
                            )
                        }

                        composable(
                            route = Routes.ADD_CAMERA_WITH_TAB,
                            arguments = listOf(
                                navArgument("tab") { type = NavType.IntType; defaultValue = 2 },
                                navArgument("editId") { type = NavType.LongType; defaultValue = -1L }
                            )
                        ) { entry ->
                            val tab = entry.arguments?.getInt("tab") ?: 2
                            val editId = entry.arguments?.getLong("editId")?.takeIf { it > 0 }
                            AddCameraScreen(
                                initialTab = tab,
                                editCameraId = editId,
                                viewModel = viewModel,
                                onSaved = { savedId ->
                                    navController.popBackStack()
                                    navController.navigate(Routes.cameraControl(savedId))
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(
                            route = Routes.CAMERA_CONTROL,
                            arguments = listOf(navArgument("cameraId") { type = NavType.LongType })
                        ) { entry ->
                            val camId = entry.arguments?.getLong("cameraId") ?: -1L
                            CameraControlScreen(
                                cameraId = camId,
                                viewModel = viewModel,
                                isFullscreen = isFullscreen,
                                onToggleFullscreen = onToggleFullscreen,
                                onToggleOrientation = onToggleOrientation,
                                onSelectCamera = { nextId ->
                                    navController.navigate(Routes.cameraControl(nextId)) {
                                        popUpTo(Routes.CAMERA_CONTROL) { inclusive = true }
                                    }
                                },
                                onEditCamera = { editId ->
                                    onResetFullscreen()
                                    navController.navigate(Routes.addCamera(tab = 2, editId = editId))
                                },
                                onBack = {
                                    onResetFullscreen()
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable(Routes.REMOTE_ACCESS) {
                            RemoteAccessScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.SECURITY_USERS) {
                            SecurityUsersScreen(
                                viewModel = viewModel,
                                canUseBiometric = canUseBiometric,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.BARCODE_LINK) {
                            BarcodeLinkScreen(
                                viewModel = viewModel,
                                onLinkedSingle = { savedId ->
                                    navController.popBackStack()
                                    navController.navigate(Routes.cameraControl(savedId))
                                },
                                onLinkedMultiple = {
                                    navController.navigate(Routes.LIVE) {
                                        popUpTo(Routes.DASHBOARD) { saveState = true }
                                        launchSingleTop = true
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
