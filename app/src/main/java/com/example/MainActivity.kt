package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Http
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.ActiveToolScreen
import com.example.ui.KlyvoViewModel
import com.example.ui.PackagesScreen
import com.example.ui.SettingsAndDataScreen
import com.example.ui.ToolsHubScreen
import com.example.ui.WebUiScreen
import com.example.ui.theme.KlyvopkgTheme

private data class NavDest(
    val route: String,
    val labelKey: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val enabled: Boolean
)

class MainActivity : ComponentActivity() {
    private val _incomingIntent = MutableStateFlow<Intent?>(null)
    private val incomingIntent: StateFlow<Intent?> = _incomingIntent.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        _incomingIntent.value = intent
        setContent {
            val vm: KlyvoViewModel = viewModel()
            val themeMode by vm.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by vm.dynamicColor.collectAsStateWithLifecycle()
            KlyvopkgTheme(themeMode = themeMode, dynamicColor = dynamicColor) {
                KlyvoMainShell(
                    vm = vm,
                    incomingIntentFlow = incomingIntent,
                    onConsumeIncomingIntent = { _incomingIntent.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        _incomingIntent.value = intent
    }
}

@Composable
fun KlyvoMainShell(
    vm: KlyvoViewModel = viewModel(),
    incomingIntentFlow: StateFlow<Intent?>? = null,
    onConsumeIncomingIntent: () -> Unit = {}
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val toastMsg by vm.toastMessage.collectAsStateWithLifecycle()
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    val langs by vm.i18n.availableLanguages.collectAsStateWithLifecycle()
    val isRtl = remember(langCode, langs) { langs.firstOrNull { it.code == langCode }?.isRtl == true }
    var activeTool by remember { mutableStateOf(ActiveToolScreen.HUB) }
    val pendingIntent by (incomingIntentFlow?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<Intent?>(null) })

    LaunchedEffect(pendingIntent) {
        val incoming = pendingIntent ?: return@LaunchedEffect
        if (incoming.action == KlyvoViewModel.ACTION_LAUNCH_CONTAINER_APP) {
            vm.handleIncomingShortcutIntent(incoming)
            navController.navigate("packages") {
                launchSingleTop = true
            }
        }
        onConsumeIncomingIntent()
    }

    LaunchedEffect(toastMsg) {
        val m = toastMsg ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(m)
        vm.clearMessage()
    }

    val hasAnyTool = BuildConfig.FEATURE_FILE_MANAGER || BuildConfig.FEATURE_SFTP_FTP ||
        BuildConfig.FEATURE_HARDWARE || BuildConfig.FEATURE_BENCHMARK || BuildConfig.FEATURE_BROWSER

    val destinations = remember(langCode) {
        listOf(
            NavDest(
                route = "packages",
                labelKey = "nav_packages",
                selectedIcon = Icons.Filled.FolderZip,
                unselectedIcon = Icons.Outlined.FolderZip,
                enabled = BuildConfig.FEATURE_INSTALLER || BuildConfig.FEATURE_APP_MANAGER
            ),
            NavDest(
                route = "webui",
                labelKey = "nav_webui",
                selectedIcon = Icons.Filled.Http,
                unselectedIcon = Icons.Outlined.Http,
                enabled = BuildConfig.FEATURE_WEB_SERVER
            ),
            NavDest(
                route = "tools",
                labelKey = "nav_tools",
                selectedIcon = Icons.Filled.Build,
                unselectedIcon = Icons.Outlined.Build,
                enabled = hasAnyTool
            ),
            NavDest(
                route = "settings",
                labelKey = "nav_settings",
                selectedIcon = Icons.Filled.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                enabled = true
            )
        ).filter { it.enabled }
    }

    val startRoute = destinations.firstOrNull()?.route ?: "settings"
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: startRoute

    CompositionLocalProvider(
        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        Column {
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            NavigationBar(
                                windowInsets = WindowInsets.navigationBars,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                tonalElevation = 0.dp
                            ) {
                                destinations.forEach { d ->
                                    val selected = currentRoute == d.route
                                    val label = vm.t(d.labelKey)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            if (d.route == "tools" && selected) {
                                                activeTool = ActiveToolScreen.HUB
                                            }
                                            navController.navigate(d.route) {
                                                popUpTo(startRoute) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) d.selectedIcon else d.unselectedIcon,
                                                contentDescription = label
                                            )
                                        },
                                        label = { Text(label, maxLines = 1) },
                                        modifier = Modifier.testTag("nav_${d.route}")
                                    )
                                }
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
                    if (useRail) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                            destinations.forEach { d ->
                                val selected = currentRoute == d.route
                                val label = vm.t(d.labelKey)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        if (d.route == "tools" && selected) {
                                            activeTool = ActiveToolScreen.HUB
                                        }
                                        navController.navigate(d.route) {
                                            popUpTo(startRoute) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) d.selectedIcon else d.unselectedIcon,
                                            contentDescription = label
                                        )
                                    },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.testTag("rail_${d.route}")
                                )
                            }
                        }
                        VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    Box(
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = startRoute,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 960.dp)
                                .padding(top = 8.dp)
                        ) {
                            composable("packages") {
                                PackagesScreen(vm)
                            }
                            composable("webui") {
                                WebUiScreen(
                                    vm = vm,
                                    onInspectInboxPackage = { file ->
                                        vm.inspectLocalFile(file) {
                                            navController.navigate("packages") { launchSingleTop = true }
                                        }
                                    }
                                )
                            }
                            composable("tools") {
                                ToolsHubScreen(
                                    vm = vm,
                                    activeTool = activeTool,
                                    onSelectTool = { activeTool = it },
                                    onInspectPackageFile = { file ->
                                        vm.inspectLocalFile(file) {
                                            activeTool = ActiveToolScreen.HUB
                                            navController.navigate("packages") { launchSingleTop = true }
                                        }
                                    },
                                    onJumpToPackages = {
                                        activeTool = ActiveToolScreen.HUB
                                        navController.navigate("packages") { launchSingleTop = true }
                                    }
                                )
                            }
                            composable("settings") {
                                SettingsAndDataScreen(vm)
                            }
                        }
                    }
                }
            }
        }
    }
}
