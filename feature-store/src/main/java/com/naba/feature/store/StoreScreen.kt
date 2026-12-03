package com.naba.feature.store

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.naba.core.R as CoreR
import com.naba.core.i18n.LocalNabaStrings
import com.naba.core.theme.NabaColors
import com.naba.core.ui.*
import com.naba.core.util.ShareHelper
import com.naba.domain.model.StoreCategory
import com.naba.domain.model.StoreAppItem
import com.naba.domain.repository.SettingsRepository
import com.naba.domain.repository.StoreRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

enum class StoreSubPage {
  HOME,
  GAMES,
  APPS,
  CUSTOMIZED,
  TOP_DOWNLOADS,
  LATEST,
  SEARCH,
  DOWNLOADS,
  UPDATES
}

data class StoreUiState(
  val allApps: List<StoreAppItem> = emptyList(),
  val downloadedApps: List<StoreAppItem> = emptyList(),
  val updateApps: List<StoreAppItem> = emptyList(),
  val activeSections: Set<StoreCategory> = StoreCategory.entries.toSet(),
  val activeSubPage: StoreSubPage = StoreSubPage.HOME,
  val searchQuery: String = "",
  val selectedApp: StoreAppItem? = null,
  val isBusy: Boolean = false,
  val statusMessage: String? = null
)

class StoreViewModel(
  private val storeRepository: StoreRepository,
  settingsRepository: SettingsRepository
) : ViewModel() {

  private val _subPage = MutableStateFlow(StoreSubPage.HOME)
  private val _searchQuery = MutableStateFlow("")
  private val _selectedApp = MutableStateFlow<StoreAppItem?>(null)
  private val _isBusy = MutableStateFlow(false)
  private val _status = MutableStateFlow<String?>(null)

  val uiState: StateFlow<StoreUiState> = combine(
    storeRepository.observeStoreApps(),
    storeRepository.observeDownloadedApps(),
    storeRepository.observeUpdateApps(),
    settingsRepository.observeSettings(),
    combine(_subPage, _searchQuery, _selectedApp, _isBusy, _status) { sp, q, sel, b, st ->
      listOf(sp, q, sel, b, st)
    }
  ) { all, dl, upd, settings, extra ->
    val currentSel = extra[2] as StoreAppItem?
    val refreshedSel = currentSel?.let { cur -> all.firstOrNull { it.id == cur.id } ?: cur }
    StoreUiState(
      allApps = all,
      downloadedApps = dl,
      updateApps = upd,
      activeSections = settings.activeStoreSections,
      activeSubPage = extra[0] as StoreSubPage,
      searchQuery = extra[1] as String,
      selectedApp = refreshedSel,
      isBusy = extra[3] as Boolean,
      statusMessage = extra[4] as String?
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StoreUiState())

  fun selectSubPage(page: StoreSubPage) {
    _subPage.value = page
    _selectedApp.value = null
  }

  fun setSearchQuery(q: String) {
    _searchQuery.value = q
    if (q.isNotBlank()) _subPage.value = StoreSubPage.SEARCH
  }

  fun openAppDetails(app: StoreAppItem) {
    _selectedApp.value = app
  }

  fun closeAppDetails() {
    _selectedApp.value = null
  }

  fun downloadApp(appId: String) {
    viewModelScope.launch {
      _isBusy.value = true
      storeRepository.downloadStoreApp(appId)
        .onSuccess { _status.value = "Downloaded ${it.name} APK" }
        .onFailure { _status.value = it.message }
      _isBusy.value = false
    }
  }

  fun applyUpdate(appId: String) {
    viewModelScope.launch {
      _isBusy.value = true
      storeRepository.applyStoreUpdate(appId)
        .onSuccess { _status.value = "Updated ${it.name} to v${it.versionName}" }
        .onFailure { _status.value = it.message }
      _isBusy.value = false
    }
  }

  fun syncCloud() {
    viewModelScope.launch {
      _isBusy.value = true
      storeRepository.syncWithCloudIfAvailable()
        .onSuccess { _status.value = "Synced $it apps from Firebase" }
        .onFailure { _status.value = it.message }
      _isBusy.value = false
    }
  }
}

@Composable
fun StoreScreen(viewModel: StoreViewModel) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val strings = LocalNabaStrings.current
  val context = LocalContext.current

  val selected = state.selectedApp
  if (selected != null) {
    StoreAppDetailsScreen(
      app = selected,
      isBusy = state.isBusy,
      onBack = viewModel::closeAppDetails,
      onDownload = { viewModel.downloadApp(selected.id) },
      onUpdate = { viewModel.applyUpdate(selected.id) },
      onShareApk = {
        selected.apkLocalPath?.let { ShareHelper.shareApkFile(context, File(it), selected.name) }
      },
      onInstallApk = {
        selected.apkLocalPath?.let { ShareHelper.openApkFile(context, File(it)) }
      }
    )
    return
  }

  val displayedApps = remember(state.allApps, state.downloadedApps, state.updateApps, state.activeSubPage, state.searchQuery) {
    when (state.activeSubPage) {
      StoreSubPage.HOME -> state.allApps
      StoreSubPage.GAMES -> state.allApps.filter { it.category == StoreCategory.GAMES }
      StoreSubPage.APPS -> state.allApps.filter { it.category == StoreCategory.APPS }
      StoreSubPage.CUSTOMIZED -> state.allApps.filter { it.isCustomized || it.category == StoreCategory.CUSTOMIZED }
      StoreSubPage.TOP_DOWNLOADS -> state.allApps.sortedByDescending { it.downloadCount }
      StoreSubPage.LATEST -> state.allApps.sortedByDescending { it.updatedAt }
      StoreSubPage.SEARCH -> state.allApps.filter {
        it.name.contains(state.searchQuery, true) ||
          it.packageName.contains(state.searchQuery, true) ||
          it.description.contains(state.searchQuery, true)
      }
      StoreSubPage.DOWNLOADS -> state.downloadedApps
      StoreSubPage.UPDATES -> state.updateApps
    }
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp),
    contentPadding = PaddingValues(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // Store Hero Banner
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(136.dp)
            .clip(RoundedCornerShape(14.dp))
        ) {
          Image(
            painter = painterResource(id = CoreR.drawable.img_naba_store_hero_1796329300020),
            contentDescription = strings.storeName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
          )
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(
                Brush.verticalGradient(
                  listOf(Color.Transparent, NabaColors.ObsidianVoid.copy(alpha = 0.92f))
                )
              )
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.BottomStart)
              .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column {
              Text(strings.storeName, style = MaterialTheme.typography.headlineSmall, color = NabaColors.PureWhite)
              Text("${state.allApps.size} Verified Packages", style = MaterialTheme.typography.bodySmall, color = NabaColors.CrimsonGlow)
            }
            IconButton(onClick = viewModel::syncCloud) {
              Icon(Icons.Filled.CloudSync, contentDescription = "Sync", tint = NabaColors.PureWhite)
            }
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
          value = state.searchQuery,
          onValueChange = viewModel::setSearchQuery,
          label = { Text(strings.storeSearch) },
          leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("store_search_input")
        )
      }
    }

    // All 9 Category / Section Pills + App Details = 10 Store Pages
    item {
      val pages = listOf(
        StoreSubPage.HOME to strings.storeHome,
        StoreSubPage.GAMES to strings.storeGames,
        StoreSubPage.APPS to strings.storeApps,
        StoreSubPage.CUSTOMIZED to strings.storeCustomized,
        StoreSubPage.TOP_DOWNLOADS to strings.storeTopDownloads,
        StoreSubPage.LATEST to strings.storeLatest,
        StoreSubPage.DOWNLOADS to "${strings.storeDownloads} (${state.downloadedApps.size})",
        StoreSubPage.UPDATES to "${strings.storeUpdates} (${state.updateApps.size})"
      )
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(pages) { (page, label) ->
          FilterChip(
            selected = state.activeSubPage == page,
            onClick = { viewModel.selectSubPage(page) },
            label = { Text(label) }
          )
        }
      }
    }

    state.statusMessage?.let { msg ->
      item {
        NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
          Text(msg, style = MaterialTheme.typography.bodyMedium, color = NabaColors.EmeraldOk)
        }
      }
    }

    if (state.isBusy) {
      item {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = NabaColors.CrimsonGlow)
      }
    }

    if (displayedApps.isEmpty()) {
      item {
        NabaEmptyState(
          icon = Icons.Filled.Storefront,
          title = strings.noDataYet,
          subtitle = strings.storeName
        )
      }
    } else {
      items(displayedApps, key = { it.id }) { app ->
        StoreAppCard(
          app = app,
          onClick = { viewModel.openAppDetails(app) },
          onDownload = { viewModel.downloadApp(app.id) }
        )
      }
    }
  }
}

@Composable
private fun StoreAppCard(
  app: StoreAppItem,
  onClick: () -> Unit,
  onDownload: () -> Unit
) {
  NabaGlassCard(
    modifier = Modifier.fillMaxWidth(),
    accentBorder = app.isCustomized,
    onClick = onClick
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Box(
        modifier = Modifier
          .size(56.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(NabaColors.ObsidianElevated),
        contentAlignment = Alignment.Center
      ) {
        if (app.iconPath != null && File(app.iconPath!!).exists()) {
          AsyncImage(
            model = File(app.iconPath!!),
            contentDescription = app.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
          )
        } else {
          Icon(
            imageVector = if (app.category == StoreCategory.GAMES) Icons.Filled.SportsEsports else Icons.Filled.Android,
            contentDescription = app.name,
            tint = NabaColors.CrimsonGlow,
            modifier = Modifier.size(30.dp)
          )
        }
      }

      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(app.name, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
          if (app.isCustomized) NabaBadge(text = "CUSTOM", color = NabaColors.CrimsonGlow)
        }
        Text("${app.developerName} • v${app.versionName} • ${app.sizeBytes / (1024 * 1024).coerceAtLeast(1)} MB", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
        Text("${app.downloadCount} downloads • ★ ${app.rating}", style = MaterialTheme.typography.labelSmall, color = NabaColors.MutedAsh)
      }

      IconButton(
        onClick = onDownload,
        modifier = Modifier.size(48.dp)
      ) {
        Icon(
          imageVector = if (app.isDownloaded) Icons.Filled.DownloadDone else Icons.Filled.Download,
          contentDescription = "Download",
          tint = if (app.isDownloaded) NabaColors.EmeraldOk else NabaColors.CrimsonGlow
        )
      }
    }
  }
}

@Composable
private fun StoreAppDetailsScreen(
  app: StoreAppItem,
  isBusy: Boolean,
  onBack: () -> Unit,
  onDownload: () -> Unit,
  onUpdate: () -> Unit,
  onShareApk: () -> Unit,
  onInstallApk: () -> Unit
) {
  val strings = LocalNabaStrings.current
  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp),
    contentPadding = PaddingValues(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NabaColors.PureWhite)
        }
        Text(app.name, style = MaterialTheme.typography.headlineSmall, color = NabaColors.PureWhite)
      }
    }

    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
          Box(
            modifier = Modifier
              .size(72.dp)
              .clip(RoundedCornerShape(16.dp))
              .background(NabaColors.ObsidianElevated),
            contentAlignment = Alignment.Center
          ) {
            if (app.iconPath != null && File(app.iconPath!!).exists()) {
              AsyncImage(model = File(app.iconPath!!), contentDescription = app.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
              Icon(Icons.Filled.Apps, contentDescription = app.name, tint = NabaColors.CrimsonGlow, modifier = Modifier.size(38.dp))
            }
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(app.name, style = MaterialTheme.typography.headlineSmall, color = NabaColors.PureWhite)
            Text(app.developerName, style = MaterialTheme.typography.bodyMedium, color = NabaColors.CrimsonGlow)
            Text("${app.packageName} • v${app.versionName} (${app.sizeBytes / 1024} KB)", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
          }
        }
        Spacer(modifier = Modifier.height(14.dp))
        if (isBusy) {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = NabaColors.CrimsonGlow)
          Spacer(modifier = Modifier.height(8.dp))
        }
        NabaPrimaryButton(
          text = if (app.isDownloaded) "Re-Download APK" else "Download APK",
          icon = Icons.Filled.Download,
          onClick = onDownload,
          modifier = Modifier.fillMaxWidth(),
          testTag = "store_detail_download_btn"
        )
        if (app.hasUpdateAvailable) {
          Spacer(modifier = Modifier.height(8.dp))
          NabaOutlinedButton(
            text = "Update to v${app.latestRemoteVersion ?: "Latest"}",
            icon = Icons.Filled.SystemUpdate,
            onClick = onUpdate,
            modifier = Modifier.fillMaxWidth()
          )
        }
        if (app.isDownloaded && app.apkLocalPath != null) {
          Spacer(modifier = Modifier.height(8.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NabaOutlinedButton(
              text = strings.shareApk,
              icon = Icons.Filled.Share,
              onClick = onShareApk,
              modifier = Modifier.weight(1f)
            )
            NabaOutlinedButton(
              text = "Install / Open",
              icon = Icons.Filled.InstallMobile,
              onClick = onInstallApk,
              modifier = Modifier.weight(1f)
            )
          }
        }
      }
    }

    if (app.screenshotPaths.isNotEmpty()) {
      item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          items(app.screenshotPaths) { path ->
            AsyncImage(
              model = File(path),
              contentDescription = app.name,
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .width(180.dp)
                .height(300.dp)
                .clip(RoundedCornerShape(16.dp))
            )
          }
        }
      }
    }

    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
        Text("Description", style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
        Spacer(modifier = Modifier.height(4.dp))
        Text(app.description, style = MaterialTheme.typography.bodyMedium, color = NabaColors.TitaniumSilver)
        Spacer(modifier = Modifier.height(12.dp))
        Text("Changelog", style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
        Spacer(modifier = Modifier.height(4.dp))
        Text(app.changelog.ifBlank { "Initial release." }, style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
      }
    }
  }
}
