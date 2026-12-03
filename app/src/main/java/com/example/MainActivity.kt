package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.naba.core.i18n.LocalAppLanguage
import com.naba.core.i18n.LocalNabaStrings
import com.naba.core.i18n.stringsFor
import com.naba.core.theme.NabaColors
import com.naba.core.theme.NabaTheme
import com.naba.core.ui.Naba3DBackground
import com.naba.core.ui.NabaTopBar
import com.naba.core.util.ShareHelper
import com.naba.data.di.NabaContainer
import com.naba.domain.model.AppLanguage
import com.naba.domain.model.AppSettings
import com.naba.feature.admin.AdminScreen
import com.naba.feature.admin.AdminViewModel
import com.naba.feature.analyzer.AnalyzerScreen
import com.naba.feature.analyzer.AnalyzerViewModel
import com.naba.feature.appeditor.AppEditorScreen
import com.naba.feature.appeditor.AppEditorViewModel
import com.naba.feature.dashboard.DashboardScreen
import com.naba.feature.dashboard.DashboardViewModel
import com.naba.feature.patchengine.PatchEngineScreen
import com.naba.feature.patchengine.PatchEngineViewModel
import com.naba.feature.settings.SettingsScreen
import com.naba.feature.settings.SettingsViewModel
import com.naba.feature.store.StoreScreen
import com.naba.feature.store.StoreViewModel
import kotlinx.coroutines.launch

object NabaRoutes {
  const val DASHBOARD = "dashboard"
  const val ANALYZER = "analyzer/{tab}"
  const val PATCHES = "patches/{tab}"
  const val STUDIO = "studio"
  const val STORE = "store"
  const val ADMIN = "admin"
  const val SETTINGS = "settings"

  fun analyzer(tab: Int = 0) = "analyzer/$tab"
  fun patches(tab: Int = 0) = "patches/$tab"
}

private data class NavDestinationItem(
  val baseRoute: String,
  val targetRoute: String,
  val icon: ImageVector,
  val labelSelector: (com.naba.core.i18n.NabaStrings) -> String
)

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val container = (application as NabaApplication).container
    setContent {
      NabaAppRoot(container = container)
    }
  }
}

@Composable
fun NabaAppRoot(container: NabaContainer) {
  val settings by container.settingsRepository.observeSettings()
    .collectAsStateWithLifecycle(initialValue = AppSettings())
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val strings = stringsFor(settings.language)
  val layoutDir = if (settings.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

  val factory = remember(container) {
    object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
        DashboardViewModel::class.java ->
          DashboardViewModel(container.settingsRepository, container.authRepository) as T
        AnalyzerViewModel::class.java ->
          AnalyzerViewModel(container.analyzerRepository) as T
        PatchEngineViewModel::class.java ->
          PatchEngineViewModel(container.patchRepository, container.analyzerRepository) as T
        AppEditorViewModel::class.java ->
          AppEditorViewModel(container.customizerRepository, container.analyzerRepository) as T
        StoreViewModel::class.java ->
          StoreViewModel(container.storeRepository, container.settingsRepository) as T
        AdminViewModel::class.java ->
          AdminViewModel(container.authRepository, container.storeRepository, container.settingsRepository) as T
        SettingsViewModel::class.java ->
          SettingsViewModel(container.settingsRepository, container.patchRepository, container.authRepository) as T
        else -> error("Unknown ViewModel class: ${modelClass.name}")
      }
    }
  }

  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDest = navBackStackEntry?.destination

  val navItems = remember {
    listOf(
      NavDestinationItem(NabaRoutes.DASHBOARD, NabaRoutes.DASHBOARD, Icons.Filled.Dashboard) { it.navDashboard },
      NavDestinationItem("analyzer", NabaRoutes.analyzer(0), Icons.Filled.Biotech) { it.navAnalyzer },
      NavDestinationItem("patches", NabaRoutes.patches(0), Icons.Filled.Memory) { it.navPatches },
      NavDestinationItem(NabaRoutes.STUDIO, NabaRoutes.STUDIO, Icons.Filled.Palette) { it.navStudio },
      NavDestinationItem(NabaRoutes.STORE, NabaRoutes.STORE, Icons.Filled.Storefront) { it.navStore },
      NavDestinationItem(NabaRoutes.ADMIN, NabaRoutes.ADMIN, Icons.Filled.AdminPanelSettings) { it.navAdmin },
      NavDestinationItem(NabaRoutes.SETTINGS, NabaRoutes.SETTINGS, Icons.Filled.Settings) { it.navSettings }
    )
  }

  fun navigateSingleTop(route: String) {
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  NabaTheme {
    CompositionLocalProvider(
      LocalLayoutDirection provides layoutDir,
      LocalAppLanguage provides settings.language,
      LocalNabaStrings provides strings
    ) {
      Naba3DBackground(lightingIntensity = settings.lightingIntensity) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val isExpanded = maxWidth >= 700.dp

          Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
              NabaTopBar(
                title = strings.appName,
                subtitle = strings.storeName,
                onToggleLanguage = {
                  val next = if (settings.language == AppLanguage.ARABIC) AppLanguage.ENGLISH else AppLanguage.ARABIC
                  scope.launch { container.settingsRepository.setLanguage(next) }
                },
                onShareApp = { ShareHelper.shareSelfApp(context, strings.shareApp) }
              )
            },
            bottomBar = {
              if (!isExpanded) {
                NavigationBar(
                  containerColor = NabaColors.ObsidianSurface.copy(alpha = 0.94f),
                  contentColor = NabaColors.PureWhite,
                  windowInsets = WindowInsets.navigationBars
                ) {
                  navItems.take(5).forEach { item ->
                    val selected = currentDest?.hierarchy?.any {
                      it.route?.startsWith(item.baseRoute) == true
                    } == true
                    NavigationBarItem(
                      selected = selected,
                      onClick = { navigateSingleTop(item.targetRoute) },
                      icon = { Icon(item.icon, contentDescription = item.labelSelector(strings)) },
                      label = {
                        Text(
                          item.labelSelector(strings),
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis
                        )
                      },
                      colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NabaColors.PureWhite,
                        selectedTextColor = NabaColors.CrimsonGlow,
                        indicatorColor = NabaColors.CrimsonCore.copy(alpha = 0.28f),
                        unselectedIconColor = NabaColors.TitaniumSilver,
                        unselectedTextColor = NabaColors.MutedAsh
                      ),
                      modifier = Modifier.testTag("nav_${item.baseRoute}")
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
              if (isExpanded) {
                NavigationRail(
                  containerColor = NabaColors.ObsidianSurface.copy(alpha = 0.9f),
                  contentColor = NabaColors.PureWhite
                ) {
                  navItems.forEach { item ->
                    val selected = currentDest?.hierarchy?.any {
                      it.route?.startsWith(item.baseRoute) == true
                    } == true
                    NavigationRailItem(
                      selected = selected,
                      onClick = { navigateSingleTop(item.targetRoute) },
                      icon = { Icon(item.icon, contentDescription = item.labelSelector(strings)) },
                      label = { Text(item.labelSelector(strings), maxLines = 1) },
                      colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = NabaColors.PureWhite,
                        selectedTextColor = NabaColors.CrimsonGlow,
                        indicatorColor = NabaColors.CrimsonCore.copy(alpha = 0.28f),
                        unselectedIconColor = NabaColors.TitaniumSilver,
                        unselectedTextColor = NabaColors.MutedAsh
                      )
                    )
                  }
                }
              }

              Box(modifier = Modifier.weight(1f)) {
                NavHost(
                  navController = navController,
                  startDestination = NabaRoutes.DASHBOARD
                ) {
                  composable(NabaRoutes.DASHBOARD) {
                    val vm: DashboardViewModel = viewModel(factory = factory)
                    DashboardScreen(
                      viewModel = vm,
                      onNavigateToAnalyzer = { tab -> navigateSingleTop(NabaRoutes.analyzer(tab)) },
                      onNavigateToPatches = { tab -> navigateSingleTop(NabaRoutes.patches(tab)) },
                      onNavigateToStudio = { navigateSingleTop(NabaRoutes.STUDIO) },
                      onNavigateToStore = { navigateSingleTop(NabaRoutes.STORE) },
                      onNavigateToAdmin = { navigateSingleTop(NabaRoutes.ADMIN) },
                      onNavigateToSettings = { navigateSingleTop(NabaRoutes.SETTINGS) }
                    )
                  }
                  composable(
                    route = NabaRoutes.ANALYZER,
                    arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                  ) { entry ->
                    val tab = entry.arguments?.getInt("tab") ?: 0
                    val vm: AnalyzerViewModel = viewModel(factory = factory)
                    AnalyzerScreen(viewModel = vm, initialTab = tab)
                  }
                  composable(
                    route = NabaRoutes.PATCHES,
                    arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                  ) { entry ->
                    val tab = entry.arguments?.getInt("tab") ?: 0
                    val vm: PatchEngineViewModel = viewModel(factory = factory)
                    PatchEngineScreen(viewModel = vm, initialTab = tab)
                  }
                  composable(NabaRoutes.STUDIO) {
                    val vm: AppEditorViewModel = viewModel(factory = factory)
                    AppEditorScreen(viewModel = vm)
                  }
                  composable(NabaRoutes.STORE) {
                    val vm: StoreViewModel = viewModel(factory = factory)
                    StoreScreen(viewModel = vm)
                  }
                  composable(NabaRoutes.ADMIN) {
                    val vm: AdminViewModel = viewModel(factory = factory)
                    AdminScreen(viewModel = vm)
                  }
                  composable(NabaRoutes.SETTINGS) {
                    val vm: SettingsViewModel = viewModel(factory = factory)
                    SettingsScreen(viewModel = vm)
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
