package com.naba.feature.admin

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.naba.core.i18n.LocalNabaStrings
import com.naba.core.theme.NabaColors
import com.naba.core.ui.*
import com.naba.domain.model.*
import com.naba.domain.repository.AuthRepository
import com.naba.domain.repository.SettingsRepository
import com.naba.domain.repository.StoreRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

data class AdminUiState(
  val isOwner: Boolean = false,
  val currentUser: StoreUser? = null,
  val apps: List<StoreAppItem> = emptyList(),
  val users: List<StoreUser> = emptyList(),
  val activeSections: Set<StoreCategory> = StoreCategory.entries.toSet(),
  val statusMessage: String? = null
)

class AdminViewModel(
  private val authRepository: AuthRepository,
  private val storeRepository: StoreRepository,
  private val settingsRepository: SettingsRepository
) : ViewModel() {

  private val _status = MutableStateFlow<String?>(null)

  val uiState: StateFlow<AdminUiState> = combine(
    authRepository.observeFirebaseStatus(),
    storeRepository.observeStoreApps(),
    authRepository.observeUsers(),
    settingsRepository.observeSettings(),
    _status
  ) { fb, apps, users, settings, msg ->
    AdminUiState(
      isOwner = fb.currentUser?.role == UserRole.OWNER,
      currentUser = fb.currentUser,
      apps = apps,
      users = users,
      activeSections = settings.activeStoreSections,
      statusMessage = msg
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AdminUiState())

  fun unlockOwner(pin: String) {
    viewModelScope.launch {
      authRepository.unlockOwnerLocalSession(pin)
        .onSuccess { _status.value = "Owner session unlocked" }
        .onFailure { _status.value = it.message }
    }
  }

  fun publishNewApp(
    name: String,
    pkg: String,
    developer: String,
    versionName: String,
    category: StoreCategory,
    description: String,
    changelog: String,
    apkUri: String?,
    iconUri: String?,
    screenshotUris: List<String>
  ) {
    viewModelScope.launch {
      val item = StoreAppItem(
        id = "app_${UUID.randomUUID().toString().take(8)}",
        name = name.ifBlank { "Untitled App" },
        packageName = pkg.ifBlank { "com.naba.store.app" },
        developerName = developer.ifBlank { "NABA Owner" },
        versionName = versionName.ifBlank { "1.0.0" },
        versionCode = 1L,
        sizeBytes = 0L,
        category = category,
        isCustomized = category == StoreCategory.CUSTOMIZED,
        description = description.ifBlank { "Published via NABA Owner Admin Panel." },
        changelog = changelog.ifBlank { "Initial Store release." },
        downloadCount = 0,
        rating = 5.0f,
        apkLocalPath = null,
        iconPath = null,
        screenshotPaths = emptyList()
      )
      storeRepository.publishApp(item, apkUri, iconUri, screenshotUris)
        .onSuccess { _status.value = "Published ${it.name} to NABA STORE" }
        .onFailure { _status.value = it.message }
    }
  }

  fun pushUpdate(app: StoreAppItem) {
    viewModelScope.launch {
      val nextCode = app.versionCode + 1
      val nextVer = "${nextCode}.0.0"
      storeRepository.updateApp(
        app.copy(
          hasUpdateAvailable = true,
          latestRemoteVersion = nextVer,
          changelog = "${app.changelog}\n• Update v$nextVer published by Owner"
        )
      ).onSuccess { _status.value = "Pushed update v$nextVer for ${app.name}" }
    }
  }

  fun deleteApp(appId: String) {
    viewModelScope.launch {
      storeRepository.deleteApp(appId)
      _status.value = "Deleted app from catalog"
    }
  }

  fun toggleUserRole(user: StoreUser) {
    viewModelScope.launch {
      val next = if (user.role == UserRole.OWNER) UserRole.USER else UserRole.OWNER
      authRepository.updateUserRole(user.uid, next)
    }
  }

  fun toggleSection(category: StoreCategory, enabled: Boolean) {
    viewModelScope.launch {
      settingsRepository.toggleStoreSection(category, enabled)
    }
  }
}

@Composable
fun AdminScreen(viewModel: AdminViewModel) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val strings = LocalNabaStrings.current

  if (!state.isOwner) {
    var pin by remember { mutableStateOf("") }
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(16.dp),
      verticalArrangement = Arrangement.Center
    ) {
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = NabaColors.CrimsonGlow, modifier = Modifier.size(44.dp))
        Spacer(modifier = Modifier.height(10.dp))
        Text(strings.ownerLockedTitle, style = MaterialTheme.typography.headlineSmall, color = NabaColors.PureWhite)
        Spacer(modifier = Modifier.height(6.dp))
        Text(strings.ownerLockedDesc, style = MaterialTheme.typography.bodyMedium, color = NabaColors.TitaniumSilver)
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = pin,
          onValueChange = { pin = it },
          label = { Text("Owner PIN (min 4 chars, e.g. 2026)") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("owner_pin_input")
        )
        state.statusMessage?.let {
          Spacer(modifier = Modifier.height(6.dp))
          Text(it, style = MaterialTheme.typography.bodySmall, color = NabaColors.CrimsonGlow)
        }
        Spacer(modifier = Modifier.height(12.dp))
        NabaPrimaryButton(
          text = strings.unlockOwnerMode,
          icon = Icons.Filled.LockOpen,
          onClick = { viewModel.unlockOwner(pin) },
          modifier = Modifier.fillMaxWidth(),
          testTag = "unlock_owner_btn"
        )
      }
    }
    return
  }

  var tab by remember { mutableIntStateOf(0) }
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp)
  ) {
    ScrollableTabRow(
      selectedTabIndex = tab,
      containerColor = NabaColors.ObsidianCard,
      contentColor = NabaColors.PureWhite
    ) {
      Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(strings.publishApp) })
      Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Catalog (${state.apps.size})") })
      Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Users (${state.users.size})") })
      Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Sections") })
    }

    Spacer(modifier = Modifier.height(10.dp))

    state.statusMessage?.let { msg ->
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Text(msg, style = MaterialTheme.typography.bodyMedium, color = NabaColors.EmeraldOk)
      }
      Spacer(modifier = Modifier.height(8.dp))
    }

    when (tab) {
      0 -> PublishAppTab(onPublish = viewModel::publishNewApp)
      1 -> ManageCatalogTab(apps = state.apps, onPushUpdate = viewModel::pushUpdate, onDelete = viewModel::deleteApp)
      2 -> UsersAndDownloadsTab(users = state.users, apps = state.apps, onToggleRole = viewModel::toggleUserRole)
      3 -> StoreSectionsTab(active = state.activeSections, onToggle = viewModel::toggleSection)
    }
  }
}

@Composable
private fun PublishAppTab(
  onPublish: (String, String, String, String, StoreCategory, String, String, String?, String?, List<String>) -> Unit
) {
  val strings = LocalNabaStrings.current
  var name by remember { mutableStateOf("") }
  var pkg by remember { mutableStateOf("com.naba.store.customapp") }
  var dev by remember { mutableStateOf("NABA Studio") }
  var version by remember { mutableStateOf("1.0.0") }
  var desc by remember { mutableStateOf("") }
  var changelog by remember { mutableStateOf("") }
  var category by remember { mutableStateOf(StoreCategory.APPS) }
  var apkUri by remember { mutableStateOf<Uri?>(null) }
  var iconUri by remember { mutableStateOf<Uri?>(null) }
  var screenUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

  val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { apkUri = it }
  val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { iconUri = it }
  val screensPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { screenUris = it }

  LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("App Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text(strings.packageName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = dev, onValueChange = { dev = it }, label = { Text("Developer") }, singleLine = true, modifier = Modifier.weight(1f))
          OutlinedTextField(value = version, onValueChange = { version = it }, label = { Text(strings.versionLabel) }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(StoreCategory.APPS, StoreCategory.GAMES, StoreCategory.CUSTOMIZED).forEach { cat ->
            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat.name) })
          }
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(value = changelog, onValueChange = { changelog = it }, label = { Text("Changelog") }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          NabaOutlinedButton(
            text = if (apkUri == null) "Pick APK" else "APK Selected",
            icon = Icons.Filled.FileOpen,
            onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
            modifier = Modifier.weight(1f)
          )
          NabaOutlinedButton(
            text = if (iconUri == null) "Pick Icon" else "Icon Ready",
            icon = Icons.Filled.Image,
            onClick = { iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.weight(1f)
          )
        }
        Spacer(modifier = Modifier.height(8.dp))
        NabaOutlinedButton(
          text = "Screenshots (${screenUris.size})",
          icon = Icons.Filled.PhotoLibrary,
          onClick = { screensPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
          modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))
        NabaPrimaryButton(
          text = strings.publishApp,
          icon = Icons.Filled.Publish,
          onClick = {
            onPublish(
              name, pkg, dev, version, category, desc, changelog,
              apkUri?.toString(), iconUri?.toString(), screenUris.map { it.toString() }
            )
            name = ""
            desc = ""
          },
          modifier = Modifier.fillMaxWidth(),
          testTag = "admin_publish_btn"
        )
      }
    }
  }
}

@Composable
private fun ManageCatalogTab(
  apps: List<StoreAppItem>,
  onPushUpdate: (StoreAppItem) -> Unit,
  onDelete: (String) -> Unit
) {
  LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    items(apps, key = { it.id }) { app ->
      NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
        Text("${app.name} (v${app.versionName})", style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
        Text("${app.packageName} • ${app.downloadCount} downloads", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          NabaOutlinedButton(text = "Push Update", icon = Icons.Filled.Upgrade, onClick = { onPushUpdate(app) }, modifier = Modifier.weight(1f))
          NabaOutlinedButton(text = "Delete", icon = Icons.Filled.Delete, onClick = { onDelete(app.id) }, modifier = Modifier.weight(1f))
        }
      }
    }
  }
}

@Composable
private fun UsersAndDownloadsTab(
  users: List<StoreUser>,
  apps: List<StoreAppItem>,
  onToggleRole: (StoreUser) -> Unit
) {
  val totalDownloads = apps.sumOf { it.downloadCount }
  LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Text("Total Store Downloads: $totalDownloads", style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
      }
    }
    items(users, key = { it.uid }) { user ->
      NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text(user.displayName, style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
            Text(user.email, style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
          }
          NabaOutlinedButton(text = user.role.name, onClick = { onToggleRole(user) })
        }
      }
    }
  }
}

@Composable
private fun StoreSectionsTab(
  active: Set<StoreCategory>,
  onToggle: (StoreCategory, Boolean) -> Unit
) {
  LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    items(StoreCategory.entries) { cat ->
      NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text(cat.name, style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
          Switch(checked = cat in active, onCheckedChange = { onToggle(cat, it) })
        }
      }
    }
  }
}
