package com.naba.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.naba.core.i18n.LocalAppLanguage
import com.naba.core.i18n.LocalNabaStrings
import com.naba.core.theme.NabaColors
import com.naba.core.ui.*
import com.naba.core.util.ShareHelper
import com.naba.domain.model.*
import com.naba.domain.repository.AuthRepository
import com.naba.domain.repository.PatchRepository
import com.naba.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class SettingsUiState(
  val settings: AppSettings = AppSettings(),
  val firebaseStatus: FirebaseModeStatus = FirebaseModeStatus(false, false, null, false),
  val patchPacks: List<PatchPack> = emptyList(),
  val operations: List<OperationLog> = emptyList(),
  val statusMessage: String? = null
)

class SettingsViewModel(
  private val settingsRepository: SettingsRepository,
  private val patchRepository: PatchRepository,
  private val authRepository: AuthRepository
) : ViewModel() {

  private val _status = MutableStateFlow<String?>(null)

  val uiState: StateFlow<SettingsUiState> = combine(
    settingsRepository.observeSettings(),
    authRepository.observeFirebaseStatus(),
    patchRepository.observePatchPacks(),
    settingsRepository.observeOperations(),
    _status
  ) { settings, fb, packs, ops, msg ->
    SettingsUiState(
      settings = settings,
      firebaseStatus = fb,
      patchPacks = packs,
      operations = ops.take(15),
      statusMessage = msg
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

  fun setLanguage(lang: AppLanguage) {
    viewModelScope.launch { settingsRepository.setLanguage(lang) }
  }

  fun setLightingIntensity(intensity: Float) {
    viewModelScope.launch { settingsRepository.setLightingIntensity(intensity) }
  }

  fun setAutoBackup(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setAutoBackup(enabled) }
  }

  fun setBillingTestMode(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setBillingTestMode(enabled) }
  }

  fun togglePatchPack(packId: String) {
    viewModelScope.launch {
      patchRepository.downloadOrTogglePatchPack(packId)
        .onSuccess {
          _status.value = if (it.isInstalled) "Downloaded ${it.nameEn} (v${it.version})" else "Removed ${it.nameEn}"
        }
    }
  }

  fun signInEmail(email: String, password: String) {
    viewModelScope.launch {
      authRepository.signInWithEmail(email, password)
        .onSuccess { _status.value = "Signed in as ${it.email}" }
        .onFailure { _status.value = it.message }
    }
  }

  fun signUpEmail(name: String, email: String, password: String) {
    viewModelScope.launch {
      authRepository.signUpWithEmail(name, email, password)
        .onSuccess { _status.value = "Account created: ${it.email}" }
        .onFailure { _status.value = it.message }
    }
  }

  fun signOut() {
    viewModelScope.launch {
      authRepository.signOut()
      _status.value = "Signed out"
    }
  }
}

@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val strings = LocalNabaStrings.current
  val lang = LocalAppLanguage.current
  val context = LocalContext.current

  var email by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var displayName by remember { mutableStateOf("") }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp),
    contentPadding = PaddingValues(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // Share App Banner Card
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(strings.appName, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
            Text("APK v1.0.0 • Export & Share", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
          }
          NabaPrimaryButton(
            text = strings.shareApp,
            icon = Icons.Filled.Share,
            onClick = { ShareHelper.shareSelfApp(context, strings.shareApp) },
            testTag = "settings_share_app_btn"
          )
        }
      }
    }

    // Language, 3D Lighting & Engine Settings
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(strings.languageLabel, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          FilterChip(
            selected = state.settings.language == AppLanguage.ARABIC,
            onClick = { viewModel.setLanguage(AppLanguage.ARABIC) },
            label = { Text("العربية (RTL)") },
            modifier = Modifier.testTag("lang_ar_chip")
          )
          FilterChip(
            selected = state.settings.language == AppLanguage.ENGLISH,
            onClick = { viewModel.setLanguage(AppLanguage.ENGLISH) },
            label = { Text("English (LTR)") },
            modifier = Modifier.testTag("lang_en_chip")
          )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text("${strings.lighting3DLabel}: ${(state.settings.lightingIntensity * 100).toInt()}%", style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
        Slider(
          value = state.settings.lightingIntensity,
          onValueChange = viewModel::setLightingIntensity,
          valueRange = 0.2f..1.2f,
          colors = SliderDefaults.colors(thumbColor = NabaColors.CrimsonGlow, activeTrackColor = NabaColors.CrimsonCore)
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text(strings.autoBackupLabel, style = MaterialTheme.typography.bodyMedium, color = NabaColors.PureWhite)
          Switch(checked = state.settings.autoBackupBeforePatch, onCheckedChange = viewModel::setAutoBackup)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text(strings.billingTestLab, style = MaterialTheme.typography.bodyMedium, color = NabaColors.PureWhite)
          Switch(checked = state.settings.billingTestModeEnabled, onCheckedChange = viewModel::setBillingTestMode)
        }
      }
    }

    // Downloadable Patch Packs Section (Requested in Settings!)
    item { NabaSectionHeader(title = strings.patchPacksDownload) }
    items(state.patchPacks, key = { it.id }) { pack ->
      val pName = if (lang == AppLanguage.ARABIC) pack.nameAr else pack.nameEn
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = pack.isInstalled) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text(pName, style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
            Text("v${pack.version} • ${pack.patchCount} patches • ${pack.sizeKb} KB", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
          }
          NabaBadge(text = if (pack.isInstalled) "READY" else "GET", color = if (pack.isInstalled) NabaColors.EmeraldOk else NabaColors.CrimsonGlow)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(pack.changelog, style = MaterialTheme.typography.bodySmall, color = NabaColors.MutedAsh)
        Spacer(modifier = Modifier.height(8.dp))
        NabaOutlinedButton(
          text = if (pack.isInstalled) "Installed (Tap to Remove)" else strings.downloadPack,
          icon = if (pack.isInstalled) Icons.Filled.CheckCircle else Icons.Filled.CloudDownload,
          onClick = { viewModel.togglePatchPack(pack.id) },
          modifier = Modifier.fillMaxWidth(),
          testTag = "settings_pack_${pack.id}"
        )
      }
    }

    // Firebase & Auth Section
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(strings.firebaseSection, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
        Spacer(modifier = Modifier.height(6.dp))
        NabaBadge(
          text = if (state.firebaseStatus.isFirebaseConfigured) "FIREBASE ACTIVE" else "LOCAL MODE (NO google-services.json)",
          color = if (state.firebaseStatus.isFirebaseConfigured) NabaColors.EmeraldOk else NabaColors.AmberWarn
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = if (state.firebaseStatus.isFirebaseConfigured) strings.cloudSyncedBanner else strings.localModeBanner,
          style = MaterialTheme.typography.bodySmall,
          color = NabaColors.TitaniumSilver
        )

        state.firebaseStatus.currentUser?.let { user ->
          Spacer(modifier = Modifier.height(8.dp))
          Text("Active: ${user.displayName} (${user.role.name})", style = MaterialTheme.typography.bodyMedium, color = NabaColors.EmeraldOk)
          Spacer(modifier = Modifier.height(8.dp))
          NabaOutlinedButton(text = strings.signOut, icon = Icons.Filled.Logout, onClick = viewModel::signOut, modifier = Modifier.fillMaxWidth())
        }

        if (state.firebaseStatus.isFirebaseConfigured && state.firebaseStatus.currentUser == null) {
          Spacer(modifier = Modifier.height(8.dp))
          OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          Spacer(modifier = Modifier.height(6.dp))
          OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          Spacer(modifier = Modifier.height(6.dp))
          OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
          Spacer(modifier = Modifier.height(8.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NabaPrimaryButton(text = strings.signInEmail, onClick = { viewModel.signInEmail(email, password) }, modifier = Modifier.weight(1f))
            NabaOutlinedButton(text = "Sign Up", onClick = { viewModel.signUpEmail(displayName, email, password) }, modifier = Modifier.weight(1f))
          }
        }
      }
    }

    state.statusMessage?.let { msg ->
      item {
        NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
          Text(msg, style = MaterialTheme.typography.bodyMedium, color = NabaColors.PureWhite)
        }
      }
    }

    // Operation Logs
    item { NabaSectionHeader(title = strings.actionHistory) }
    items(state.operations, key = { it.id }) { op ->
      NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
        Text("[${op.category}] ${op.title}", style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
        Text(op.details, style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
      }
    }
  }
}
