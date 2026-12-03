package com.naba.feature.appeditor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.naba.core.i18n.LocalNabaStrings
import com.naba.core.theme.NabaColors
import com.naba.core.ui.*
import com.naba.core.util.ShareHelper
import com.naba.domain.model.BuildApkResult
import com.naba.domain.model.CustomizationRequest
import com.naba.domain.model.InstalledAppInfo
import com.naba.domain.repository.ApkCustomizerRepository
import com.naba.domain.repository.AppAnalyzerRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

data class AppEditorUiState(
  val installedApps: List<InstalledAppInfo> = emptyList(),
  val selectedApp: InstalledAppInfo? = null,
  val importedApkPath: String? = null,
  val importedApkName: String? = null,
  val newAppName: String = "NABA GAMING",
  val selectedIconUri: String? = null,
  val exportedApks: List<BuildApkResult> = emptyList(),
  val latestResult: BuildApkResult? = null,
  val isBuilding: Boolean = false,
  val errorMessage: String? = null
)

class AppEditorViewModel(
  private val customizerRepository: ApkCustomizerRepository,
  private val analyzerRepository: AppAnalyzerRepository
) : ViewModel() {

  private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
  private val _selectedApp = MutableStateFlow<InstalledAppInfo?>(null)
  private val _importedPath = MutableStateFlow<String?>(null)
  private val _importedName = MutableStateFlow<String?>(null)
  private val _newAppName = MutableStateFlow("NABA GAMING")
  private val _selectedIconUri = MutableStateFlow<String?>(null)
  private val _latestResult = MutableStateFlow<BuildApkResult?>(null)
  private val _isBuilding = MutableStateFlow(false)
  private val _error = MutableStateFlow<String?>(null)

  val uiState: StateFlow<AppEditorUiState> = combine(
    _installedApps,
    _selectedApp,
    _newAppName,
    _selectedIconUri,
    customizerRepository.observeExportedApks()
  ) { apps, selected, newName, iconUri, exports ->
    AppEditorUiState(
      installedApps = apps,
      selectedApp = selected ?: apps.firstOrNull(),
      newAppName = newName,
      selectedIconUri = iconUri,
      exportedApks = exports
    )
  }.combine(
    combine(_importedPath, _importedName, _latestResult, _isBuilding, _error) { p, n, r, b, e ->
      listOf(p, n, r, b, e)
    }
  ) { base, extra ->
    base.copy(
      importedApkPath = extra[0] as String?,
      importedApkName = extra[1] as String?,
      latestResult = extra[2] as BuildApkResult?,
      isBuilding = extra[3] as Boolean,
      errorMessage = extra[4] as String?
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppEditorUiState())

  init {
    viewModelScope.launch {
      _installedApps.value = runCatching {
        analyzerRepository.getInstalledApps(false)
      }.getOrDefault(emptyList())
    }
  }

  fun selectInstalledApp(app: InstalledAppInfo) {
    _selectedApp.value = app
    _importedPath.value = null
    _importedName.value = null
    _newAppName.value = "${app.appName} NABA"
  }

  fun importApkUri(uri: Uri) {
    viewModelScope.launch {
      _isBuilding.value = true
      _error.value = null
      analyzerRepository.analyzeApkUri(uri.toString())
        .onSuccess { report ->
          _importedPath.value = report.sourcePath
          _importedName.value = report.appName
          _newAppName.value = "${report.appName} NABA"
        }
        .onFailure { _error.value = it.message }
      _isBuilding.value = false
    }
  }

  fun setNewAppName(name: String) {
    _newAppName.value = name
  }

  fun setIconUri(uri: Uri?) {
    _selectedIconUri.value = uri?.toString()
  }

  fun buildCustomizedApk() {
    val state = uiState.value
    val srcPath = state.importedApkPath ?: state.selectedApp?.sourceApkPath ?: return
    val srcPkg = state.selectedApp?.packageName ?: "com.naba.custom"
    val origName = state.importedApkName ?: state.selectedApp?.appName ?: "App"

    viewModelScope.launch {
      _isBuilding.value = true
      _error.value = null
      customizerRepository.buildCustomizedApk(
        CustomizationRequest(
          sourcePackageName = srcPkg,
          sourceApkPath = srcPath,
          originalAppName = origName,
          newAppName = state.newAppName.ifBlank { origName },
          newIconUri = state.selectedIconUri,
          createBackupFirst = true
        )
      ).onSuccess {
        _latestResult.value = it
      }.onFailure {
        _error.value = it.message
      }
      _isBuilding.value = false
    }
  }
}

@Composable
fun AppEditorScreen(viewModel: AppEditorViewModel) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val strings = LocalNabaStrings.current
  val context = LocalContext.current
  var showConfirmDialog by remember { mutableStateOf(false) }
  var pendingSaveFile by remember { mutableStateOf<File?>(null) }

  val photoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri -> viewModel.setIconUri(uri) }

  val apkImporter = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri -> if (uri != null) viewModel.importApkUri(uri) }

  val apkSaver = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
  ) { destUri ->
    val src = pendingSaveFile
    if (destUri != null && src != null && src.exists()) {
      runCatching {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
          src.inputStream().use { input -> input.copyTo(out) }
        }
      }
    }
    pendingSaveFile = null
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp),
    contentPadding = PaddingValues(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Text(strings.appCustomizationStudio, style = MaterialTheme.typography.headlineSmall, color = NabaColors.PureWhite)
        Spacer(modifier = Modifier.height(6.dp))
        Text(strings.signatureConflictWarning, style = MaterialTheme.typography.bodySmall, color = NabaColors.AmberWarn)
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          NabaOutlinedButton(
            text = strings.importApk,
            icon = Icons.Filled.FileOpen,
            onClick = { apkImporter.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
            modifier = Modifier.weight(1f),
            testTag = "studio_import_apk"
          )
          NabaPrimaryButton(
            text = strings.pickImageGallery,
            icon = Icons.Filled.Image,
            onClick = {
              photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier.weight(1f),
            testTag = "studio_pick_icon"
          )
        }
      }
    }

    // Live Launcher Preview Card
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(strings.previewTitle, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
        Spacer(modifier = Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
          // Launcher Icon Preview (Adaptive Squircle)
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
              modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(NabaColors.ObsidianElevated)
                .border(1.5.dp, NabaColors.CrimsonGlow, RoundedCornerShape(18.dp)),
              contentAlignment = Alignment.Center
            ) {
              if (state.selectedIconUri != null) {
                AsyncImage(
                  model = state.selectedIconUri,
                  contentDescription = state.newAppName,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize()
                )
              } else {
                Icon(
                  imageVector = Icons.Filled.SportsEsports,
                  contentDescription = state.newAppName,
                  tint = NabaColors.CrimsonGlow,
                  modifier = Modifier.size(36.dp)
                )
              }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = state.newAppName.ifBlank { "App" },
              style = MaterialTheme.typography.labelLarge,
              color = NabaColors.PureWhite,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val sourceLabel = state.importedApkName ?: state.selectedApp?.appName ?: "Select App"
            Text("Source: $sourceLabel", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
            Text("Densities: mdpi(48) • hdpi(72) • xhdpi(96) • xxhdpi(144) • xxxhdpi(192)", style = MaterialTheme.typography.labelSmall, color = NabaColors.MutedAsh)
            OutlinedTextField(
              value = state.newAppName,
              onValueChange = viewModel::setNewAppName,
              label = { Text(strings.newAppName) },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_new_name_input")
            )
          }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (state.isBuilding) {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = NabaColors.CrimsonGlow)
          Spacer(modifier = Modifier.height(8.dp))
        }
        NabaPrimaryButton(
          text = strings.buildExportApk,
          icon = Icons.Filled.BuildCircle,
          enabled = !state.isBuilding && (state.importedApkPath != null || state.selectedApp != null),
          onClick = { showConfirmDialog = true },
          modifier = Modifier.fillMaxWidth(),
          testTag = "studio_build_apk_btn"
        )
      }
    }

    state.errorMessage?.let { err ->
      item {
        NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
          Text(err, style = MaterialTheme.typography.bodyMedium, color = NabaColors.CrimsonGlow)
        }
      }
    }

    state.latestResult?.let { res ->
      item {
        ExportedApkCard(
          result = res,
          onShare = { res.outputApkPath?.let { ShareHelper.shareApkFile(context, File(it), res.appName) } },
          onSave = {
            res.outputApkPath?.let { path ->
              pendingSaveFile = File(path)
              apkSaver.launch("${res.appName.replace(' ', '_')}.apk")
            }
          },
          onOpen = { res.outputApkPath?.let { ShareHelper.openApkFile(context, File(it)) } }
        )
      }
    }

    item {
      NabaSectionHeader(title = "${strings.selectInstalledApp} (${state.installedApps.size})")
    }

    items(state.installedApps.take(25), key = { it.packageName }) { app ->
      val selected = state.selectedApp?.packageName == app.packageName && state.importedApkPath == null
      NabaGlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentBorder = selected,
        onClick = { viewModel.selectInstalledApp(app) }
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(app.appName, style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
            Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
          }
          if (app.isSplitApk) {
            NabaBadge(text = "SPLIT", color = NabaColors.AmberWarn)
          } else {
            NabaBadge(text = "STANDALONE", color = NabaColors.EmeraldOk)
          }
        }
      }
    }

    if (state.exportedApks.isNotEmpty()) {
      item { NabaSectionHeader(title = "${strings.exportedApks} (${state.exportedApks.size})") }
      items(state.exportedApks, key = { it.outputApkPath ?: it.appName }) { res ->
        ExportedApkCard(
          result = res,
          onShare = { res.outputApkPath?.let { ShareHelper.shareApkFile(context, File(it), res.appName) } },
          onSave = {
            res.outputApkPath?.let { path ->
              pendingSaveFile = File(path)
              apkSaver.launch("${res.appName.replace(' ', '_')}.apk")
            }
          },
          onOpen = { res.outputApkPath?.let { ShareHelper.openApkFile(context, File(it)) } }
        )
      }
    }
  }

  if (showConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showConfirmDialog = false },
      title = { Text(strings.confirmBuildTitle) },
      text = { Text(strings.confirmBuildBody) },
      confirmButton = {
        TextButton(onClick = {
          showConfirmDialog = false
          viewModel.buildCustomizedApk()
        }) {
          Text(strings.confirm, color = NabaColors.CrimsonGlow)
        }
      },
      dismissButton = {
        TextButton(onClick = { showConfirmDialog = false }) {
          Text(strings.cancel)
        }
      }
    )
  }
}

@Composable
private fun ExportedApkCard(
  result: BuildApkResult,
  onShare: () -> Unit,
  onSave: () -> Unit,
  onOpen: () -> Unit
) {
  val strings = LocalNabaStrings.current
  NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = result.signatureVerified) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(result.appName, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
        Text("${result.packageName} • ${result.fileSizeBytes / 1024} KB", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
      }
      NabaBadge(
        text = if (result.signatureVerified) "SIGNED v1+v2" else "ARCHIVED",
        color = if (result.signatureVerified) NabaColors.EmeraldOk else NabaColors.AmberWarn
      )
    }
    Spacer(modifier = Modifier.height(4.dp))
    Text(result.message, style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
    Text("SHA-256: ${result.signatureSha256.take(36)}...", style = MaterialTheme.typography.labelSmall, color = NabaColors.MutedAsh)
    Spacer(modifier = Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      NabaPrimaryButton(
        text = strings.shareApk,
        icon = Icons.Filled.Share,
        onClick = onShare,
        modifier = Modifier.weight(1f)
      )
      NabaOutlinedButton(
        text = strings.saveApk,
        icon = Icons.Filled.SaveAlt,
        onClick = onSave,
        modifier = Modifier.weight(1f)
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    NabaOutlinedButton(
      text = "Install / Open APK",
      icon = Icons.Filled.InstallMobile,
      onClick = onOpen,
      modifier = Modifier.fillMaxWidth()
    )
  }
}
