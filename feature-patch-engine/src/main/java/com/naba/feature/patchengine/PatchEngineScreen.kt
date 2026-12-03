package com.naba.feature.patchengine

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
import androidx.compose.ui.text.style.TextOverflow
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
import com.naba.domain.repository.AppAnalyzerRepository
import com.naba.domain.repository.PatchRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

data class PatchEngineUiState(
  val patches: List<PatchDefinition> = emptyList(),
  val patchPacks: List<PatchPack> = emptyList(),
  val analyzedReports: List<ApkAnalysisReport> = emptyList(),
  val selectedReport: ApkAnalysisReport? = null,
  val scanResults: List<PatchCompatibilityResult> = emptyList(),
  val history: List<PatchHistoryItem> = emptyList(),
  val backups: List<BackupEntry> = emptyList(),
  val isWorking: Boolean = false,
  val statusMessage: String? = null
)

class PatchEngineViewModel(
  private val patchRepository: PatchRepository,
  private val analyzerRepository: AppAnalyzerRepository
) : ViewModel() {

  private val _selectedReport = MutableStateFlow<ApkAnalysisReport?>(null)
  private val _scanResults = MutableStateFlow<List<PatchCompatibilityResult>>(emptyList())
  private val _isWorking = MutableStateFlow(false)
  private val _status = MutableStateFlow<String?>(null)

  val uiState: StateFlow<PatchEngineUiState> = combine(
    patchRepository.observePatches(),
    patchRepository.observePatchPacks(),
    analyzerRepository.observeAnalyzedReports(),
    patchRepository.observePatchHistory(),
    patchRepository.observeBackups()
  ) { patches, packs, reports, history, backups ->
    PatchEngineUiState(
      patches = patches,
      patchPacks = packs,
      analyzedReports = reports,
      selectedReport = _selectedReport.value ?: reports.firstOrNull(),
      scanResults = _scanResults.value,
      history = history,
      backups = backups,
      isWorking = _isWorking.value,
      statusMessage = _status.value
    )
  }.combine(combine(_selectedReport, _scanResults, _isWorking, _status) { a, b, c, d -> listOf(a, b, c, d) }) { base, extra ->
    @Suppress("UNCHECKED_CAST")
    base.copy(
      selectedReport = (extra[0] as? ApkAnalysisReport) ?: base.analyzedReports.firstOrNull(),
      scanResults = extra[1] as List<PatchCompatibilityResult>,
      isWorking = extra[2] as Boolean,
      statusMessage = extra[3] as String?
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PatchEngineUiState())

  fun selectReport(report: ApkAnalysisReport) {
    _selectedReport.value = report
    scanReport(report)
  }

  fun scanReport(report: ApkAnalysisReport) {
    viewModelScope.launch {
      _isWorking.value = true
      _scanResults.value = patchRepository.scanCompatiblePatches(report)
      _isWorking.value = false
    }
  }

  fun applyPatch(report: ApkAnalysisReport, patch: PatchDefinition, customValue: String? = null) {
    viewModelScope.launch {
      _isWorking.value = true
      patchRepository.applyAuthorizedPatch(report, patch, customValue)
        .onSuccess { _status.value = it.message }
        .onFailure { _status.value = it.message }
      _isWorking.value = false
    }
  }

  fun createBackup(report: ApkAnalysisReport) {
    viewModelScope.launch {
      _isWorking.value = true
      patchRepository.createBackup(report.packageName, report.appName, report.versionName, report.sourcePath)
        .onSuccess { _status.value = "Backup created: ${it.appName}" }
        .onFailure { _status.value = it.message }
      _isWorking.value = false
    }
  }

  fun restoreBackup(backupId: String) {
    viewModelScope.launch {
      _isWorking.value = true
      patchRepository.restoreBackup(backupId)
        .onSuccess { _status.value = "Restored APK ready at $it" }
        .onFailure { _status.value = it.message }
      _isWorking.value = false
    }
  }

  fun deleteBackup(backupId: String) {
    viewModelScope.launch { patchRepository.deleteBackup(backupId) }
  }

  fun togglePatchPack(packId: String) {
    viewModelScope.launch {
      patchRepository.downloadOrTogglePatchPack(packId)
        .onSuccess { _status.value = if (it.isInstalled) "Installed ${it.nameEn}" else "Uninstalled ${it.nameEn}" }
    }
  }

  fun togglePatchEnabled(patchId: String, enabled: Boolean) {
    viewModelScope.launch { patchRepository.togglePatchEnabled(patchId, enabled) }
  }
}

@Composable
fun PatchEngineScreen(
  viewModel: PatchEngineViewModel,
  initialTab: Int = 0
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val strings = LocalNabaStrings.current
  val lang = LocalAppLanguage.current
  val context = LocalContext.current
  var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
  var pendingPatch by remember { mutableStateOf<PatchDefinition?>(null) }
  var customLabel by remember { mutableStateOf("") }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp)
  ) {
    ScrollableTabRow(
      selectedTabIndex = tab,
      containerColor = NabaColors.ObsidianCard,
      contentColor = NabaColors.PureWhite,
      edgePadding = 4.dp
    ) {
      Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(strings.patchScanner) })
      Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(strings.patchManager) })
      Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(strings.patchBackups) })
      Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text(strings.patchHistory) })
    }

    Spacer(modifier = Modifier.height(10.dp))

    if (state.isWorking) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = NabaColors.CrimsonGlow)
      Spacer(modifier = Modifier.height(8.dp))
    }

    state.statusMessage?.let { msg ->
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Text(msg, style = MaterialTheme.typography.bodyMedium, color = NabaColors.PureWhite)
      }
      Spacer(modifier = Modifier.height(8.dp))
    }

    when (tab) {
      0 -> {
        LazyColumn(
          contentPadding = PaddingValues(bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          if (state.analyzedReports.isEmpty()) {
            item {
              NabaEmptyState(
                icon = Icons.Filled.Biotech,
                title = strings.noDataYet,
                subtitle = strings.actionAnalyzer
              )
            }
          } else {
            item {
              NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(strings.analyzedApps, style = MaterialTheme.typography.titleSmall, color = NabaColors.TitaniumSilver)
                Spacer(modifier = Modifier.height(8.dp))
                state.analyzedReports.take(5).forEach { rep ->
                  val isSel = state.selectedReport?.packageName == rep.packageName
                  FilterChip(
                    selected = isSel,
                    onClick = { viewModel.selectReport(rep) },
                    label = { Text("${rep.appName} (${rep.packageName})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.fillMaxWidth()
                  )
                }
                state.selectedReport?.let { sel ->
                  Spacer(modifier = Modifier.height(8.dp))
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NabaPrimaryButton(
                      text = strings.patchScanner,
                      icon = Icons.Filled.Radar,
                      onClick = { viewModel.scanReport(sel) },
                      modifier = Modifier.weight(1f),
                      testTag = "scan_patches_btn"
                    )
                    NabaOutlinedButton(
                      text = strings.createBackup,
                      icon = Icons.Filled.Backup,
                      onClick = { viewModel.createBackup(sel) },
                      modifier = Modifier.weight(1f),
                      testTag = "create_backup_btn"
                    )
                  }
                }
              }
            }

            val itemsToShow = state.scanResults.ifEmpty {
              state.patches.map {
                PatchCompatibilityResult(
                  patch = it,
                  level = if (it.isDownloaded) CompatibilityLevel.COMPATIBLE else CompatibilityLevel.INCOMPATIBLE,
                  reasonEn = if (it.isDownloaded) "Ready for scan" else "Pack not downloaded",
                  reasonAr = if (it.isDownloaded) "جاهز للفحص" else "الحزمة غير منزلة"
                )
              }
            }

            items(itemsToShow, key = { it.patch.id }) { res ->
              NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
                val title = if (lang == AppLanguage.ARABIC) res.patch.titleAr else res.patch.titleEn
                val desc = if (lang == AppLanguage.ARABIC) res.patch.descriptionAr else res.patch.descriptionEn
                val reason = if (lang == AppLanguage.ARABIC) res.reasonAr else res.reasonEn

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(title, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite, modifier = Modifier.weight(1f))
                  NabaBadge(
                    text = res.level.name,
                    color = if (res.level == CompatibilityLevel.COMPATIBLE) NabaColors.EmeraldOk else NabaColors.AmberWarn
                  )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(desc, style = MaterialTheme.typography.bodyMedium, color = NabaColors.TitaniumSilver)
                Spacer(modifier = Modifier.height(4.dp))
                Text(reason, style = MaterialTheme.typography.bodySmall, color = NabaColors.MutedAsh)
                Spacer(modifier = Modifier.height(8.dp))
                NabaPrimaryButton(
                  text = strings.buildExportApk,
                  icon = Icons.Filled.Build,
                  enabled = res.level != CompatibilityLevel.INCOMPATIBLE && state.selectedReport != null,
                  onClick = {
                    customLabel = state.selectedReport?.appName.orEmpty()
                    pendingPatch = res.patch
                  },
                  modifier = Modifier.fillMaxWidth(),
                  testTag = "apply_patch_${res.patch.id}"
                )
              }
            }
          }
        }
      }

      1 -> {
        LazyColumn(
          contentPadding = PaddingValues(bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          item { NabaSectionHeader(title = strings.patchPacksDownload) }
          items(state.patchPacks, key = { it.id }) { pack ->
            val pName = if (lang == AppLanguage.ARABIC) pack.nameAr else pack.nameEn
            NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = pack.isInstalled) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(pName, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
                  Text("v${pack.version} • ${pack.patchCount} patches • ${pack.sizeKb} KB", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
                }
                NabaBadge(
                  text = if (pack.isInstalled) "INSTALLED" else "AVAILABLE",
                  color = if (pack.isInstalled) NabaColors.EmeraldOk else NabaColors.CrimsonGlow
                )
              }
              Spacer(modifier = Modifier.height(6.dp))
              Text(pack.changelog, style = MaterialTheme.typography.bodyMedium, color = NabaColors.TitaniumSilver)
              Spacer(modifier = Modifier.height(8.dp))
              NabaOutlinedButton(
                text = if (pack.isInstalled) "Remove Pack" else strings.downloadPack,
                icon = if (pack.isInstalled) Icons.Filled.DeleteOutline else Icons.Filled.CloudDownload,
                onClick = { viewModel.togglePatchPack(pack.id) },
                modifier = Modifier.fillMaxWidth(),
                testTag = "pack_toggle_${pack.id}"
              )
            }
          }

          item { NabaSectionHeader(title = strings.patchManager) }
          items(state.patches, key = { it.id }) { patch ->
            val title = if (lang == AppLanguage.ARABIC) patch.titleAr else patch.titleEn
            NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(title, style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
                  Text("${patch.type.name} • v${patch.version}", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
                }
                Switch(
                  checked = patch.isEnabled,
                  onCheckedChange = { viewModel.togglePatchEnabled(patch.id, it) }
                )
              }
            }
          }
        }
      }

      2 -> {
        LazyColumn(
          contentPadding = PaddingValues(bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          if (state.backups.isEmpty()) {
            item { NabaEmptyState(icon = Icons.Filled.Backup, title = strings.noDataYet, subtitle = strings.patchBackups) }
          } else {
            items(state.backups, key = { it.id }) { bk ->
              NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(bk.appName, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
                Text("${bk.packageName} • v${bk.versionName} • ${bk.sizeBytes / 1024} KB", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
                Text("SHA-256: ${bk.originalSha256.take(24)}...", style = MaterialTheme.typography.labelSmall, color = NabaColors.MutedAsh)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  NabaPrimaryButton(
                    text = strings.restoreBackup,
                    icon = Icons.Filled.Restore,
                    onClick = { viewModel.restoreBackup(bk.id) },
                    modifier = Modifier.weight(1f)
                  )
                  NabaOutlinedButton(
                    text = strings.shareApk,
                    icon = Icons.Filled.Share,
                    onClick = { ShareHelper.shareApkFile(context, File(bk.backupFilePath), bk.appName) },
                    modifier = Modifier.weight(1f)
                  )
                }
              }
            }
          }
        }
      }

      3 -> {
        LazyColumn(
          contentPadding = PaddingValues(bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          if (state.history.isEmpty()) {
            item { NabaEmptyState(icon = Icons.Filled.History, title = strings.noDataYet, subtitle = strings.patchHistory) }
          } else {
            items(state.history, key = { it.id }) { h ->
              NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(h.appName, style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
                  NabaBadge(
                    text = if (h.success) "SUCCESS" else "FAILED",
                    color = if (h.success) NabaColors.EmeraldOk else NabaColors.CrimsonGlow
                  )
                }
                Text(h.patchTitle, style = MaterialTheme.typography.bodyMedium, color = NabaColors.CrimsonGlow)
                Text(h.details, style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
                h.outputApkPath?.let { path ->
                  val f = File(path)
                  if (f.exists()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    NabaOutlinedButton(
                      text = strings.shareApk,
                      icon = Icons.Filled.Share,
                      onClick = { ShareHelper.shareApkFile(context, f, h.appName) },
                      modifier = Modifier.fillMaxWidth()
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  pendingPatch?.let { patch ->
    AlertDialog(
      onDismissRequest = { pendingPatch = null },
      title = { Text(strings.confirmBuildTitle) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(strings.confirmBuildBody)
          if (patch.type == PatchType.RENAME_APP || patch.type == PatchType.OWNED_UI_CUSTOMIZATION) {
            OutlinedTextField(
              value = customLabel,
              onValueChange = { customLabel = it },
              label = { Text(strings.newAppName) },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
          }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          val rep = state.selectedReport
          if (rep != null) viewModel.applyPatch(rep, patch, customLabel)
          pendingPatch = null
        }) {
          Text(strings.confirm, color = NabaColors.CrimsonGlow)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingPatch = null }) {
          Text(strings.cancel)
        }
      }
    )
  }
}
