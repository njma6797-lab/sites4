package com.naba.feature.analyzer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.naba.core.i18n.LocalNabaStrings
import com.naba.core.theme.NabaColors
import com.naba.core.ui.*
import com.naba.domain.model.*
import com.naba.domain.repository.AppAnalyzerRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class AnalyzerUiState(
  val installedApps: List<InstalledAppInfo> = emptyList(),
  val selectedReport: ApkAnalysisReport? = null,
  val pastReports: List<ApkAnalysisReport> = emptyList(),
  val licenseTests: List<LicenseTestResult> = emptyList(),
  val isLoading: Boolean = false,
  val includeSystemApps: Boolean = false,
  val searchQuery: String = "",
  val errorMessage: String? = null
)

class AnalyzerViewModel(
  private val repository: AppAnalyzerRepository
) : ViewModel() {

  private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
  private val _selectedReport = MutableStateFlow<ApkAnalysisReport?>(null)
  private val _isLoading = MutableStateFlow(false)
  private val _includeSystem = MutableStateFlow(false)
  private val _searchQuery = MutableStateFlow("")
  private val _error = MutableStateFlow<String?>(null)

  val uiState: StateFlow<AnalyzerUiState> = combine(
    _installedApps,
    _selectedReport,
    repository.observeAnalyzedReports(),
    repository.observeLicenseTests(),
    combine(_isLoading, _includeSystem, _searchQuery, _error) { loading, sys, q, err ->
      listOf(loading, sys, q, err)
    }
  ) { apps, selected, history, tests, extras ->
    @Suppress("UNCHECKED_CAST")
    AnalyzerUiState(
      installedApps = apps,
      selectedReport = selected ?: history.firstOrNull(),
      pastReports = history,
      licenseTests = tests,
      isLoading = extras[0] as Boolean,
      includeSystemApps = extras[1] as Boolean,
      searchQuery = extras[2] as String,
      errorMessage = extras[3] as String?
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AnalyzerUiState())

  init {
    refreshInstalledApps()
  }

  fun refreshInstalledApps() {
    viewModelScope.launch {
      _isLoading.value = true
      _installedApps.value = runCatching {
        repository.getInstalledApps(_includeSystem.value)
      }.getOrDefault(emptyList())
      _isLoading.value = false
    }
  }

  fun toggleIncludeSystem(include: Boolean) {
    _includeSystem.value = include
    refreshInstalledApps()
  }

  fun setSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun selectExistingReport(report: ApkAnalysisReport) {
    _selectedReport.value = report
  }

  fun analyzeInstalled(packageName: String) {
    viewModelScope.launch {
      _isLoading.value = true
      _error.value = null
      repository.analyzeInstalledApp(packageName)
        .onSuccess { _selectedReport.value = it }
        .onFailure { _error.value = it.message }
      _isLoading.value = false
    }
  }

  fun analyzeUri(uri: Uri) {
    viewModelScope.launch {
      _isLoading.value = true
      _error.value = null
      repository.analyzeApkUri(uri.toString())
        .onSuccess { _selectedReport.value = it }
        .onFailure { _error.value = it.message }
      _isLoading.value = false
    }
  }

  fun runBillingSimulation(
    packageName: String,
    productId: String,
    productType: String,
    outcome: BillingSimulationOutcome
  ) {
    viewModelScope.launch {
      repository.simulateBillingPurchase(packageName, productId, productType, outcome)
    }
  }
}

@Composable
fun AnalyzerScreen(
  viewModel: AnalyzerViewModel,
  initialTab: Int = 0
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val strings = LocalNabaStrings.current
  var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }

  val apkPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) viewModel.analyzeUri(uri)
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp)
  ) {
    TabRow(
      selectedTabIndex = selectedTab,
      containerColor = NabaColors.ObsidianCard,
      contentColor = NabaColors.PureWhite
    ) {
      Tab(
        selected = selectedTab == 0,
        onClick = { selectedTab = 0 },
        text = { Text(strings.actionAnalyzer, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("tab_apk_analyzer")
      )
      Tab(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        text = { Text(strings.billingTestLab, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("tab_billing_lab")
      )
    }

    Spacer(modifier = Modifier.height(12.dp))

    if (state.isLoading) {
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth(),
        color = NabaColors.CrimsonGlow
      )
      Spacer(modifier = Modifier.height(8.dp))
    }

    state.errorMessage?.let { err ->
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Text(text = err, color = NabaColors.CrimsonGlow, style = MaterialTheme.typography.bodyMedium)
      }
      Spacer(modifier = Modifier.height(8.dp))
    }

    if (selectedTab == 0) {
      ApkAnalyzerTab(
        state = state,
        onImportApk = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
        onSearchChange = viewModel::setSearchQuery,
        onToggleSystem = viewModel::toggleIncludeSystem,
        onAnalyzeApp = viewModel::analyzeInstalled,
        onSelectReport = viewModel::selectExistingReport
      )
    } else {
      BillingAndLicenseLabTab(
        report = state.selectedReport,
        testHistory = state.licenseTests,
        onRunSimulation = viewModel::runBillingSimulation
      )
    }
  }
}

@Composable
private fun ApkAnalyzerTab(
  state: AnalyzerUiState,
  onImportApk: () -> Unit,
  onSearchChange: (String) -> Unit,
  onToggleSystem: (Boolean) -> Unit,
  onAnalyzeApp: (String) -> Unit,
  onSelectReport: (ApkAnalysisReport) -> Unit
) {
  val strings = LocalNabaStrings.current
  val filteredApps = remember(state.installedApps, state.searchQuery) {
    if (state.searchQuery.isBlank()) state.installedApps
    else state.installedApps.filter {
      it.appName.contains(state.searchQuery, true) ||
        it.packageName.contains(state.searchQuery, true)
    }
  }

  LazyColumn(
    contentPadding = PaddingValues(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        NabaPrimaryButton(
          text = strings.importApk,
          icon = Icons.Filled.FileOpen,
          onClick = onImportApk,
          modifier = Modifier.fillMaxWidth(),
          testTag = "import_apk_button"
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
          value = state.searchQuery,
          onValueChange = onSearchChange,
          label = { Text(strings.selectInstalledApp) },
          leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("analyzer_search_input")
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text("System Apps", style = MaterialTheme.typography.bodyMedium, color = NabaColors.TitaniumSilver)
          Switch(
            checked = state.includeSystemApps,
            onCheckedChange = onToggleSystem
          )
        }
      }
    }

    state.selectedReport?.let { report ->
      item {
        AnalysisReportCard(report = report)
      }
    }

    if (state.pastReports.isNotEmpty()) {
      item {
        NabaSectionHeader(title = "${strings.analyzedApps} (${state.pastReports.size})")
      }
      items(state.pastReports.take(5), key = { it.packageName }) { rep ->
        NabaGlassCard(
          modifier = Modifier.fillMaxWidth(),
          onClick = { onSelectReport(rep) }
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(rep.appName, style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
              Text(rep.packageName, style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
            }
            NabaBadge(
              text = rep.modificationCompatibility.name,
              color = if (rep.modificationCompatibility == CompatibilityLevel.COMPATIBLE) NabaColors.EmeraldOk
              else NabaColors.AmberWarn
            )
          }
        }
      }
    }

    item {
      NabaSectionHeader(title = "${strings.installedApps} (${filteredApps.size})")
    }

    items(filteredApps.take(40), key = { it.packageName }) { app ->
      NabaGlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = { onAnalyzeApp(app.packageName) }
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(app.appName, style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
            Text(
              text = "${app.packageName} • v${app.versionName}",
              style = MaterialTheme.typography.bodySmall,
              color = NabaColors.TitaniumSilver,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          NabaBadge(text = "${(app.apkSizeBytes / 1024)} KB")
        }
      }
    }
  }
}

@Composable
private fun AnalysisReportCard(report: ApkAnalysisReport) {
  val strings = LocalNabaStrings.current
  NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(report.appName, style = MaterialTheme.typography.headlineSmall, color = NabaColors.PureWhite)
        Text(report.packageName, style = MaterialTheme.typography.bodySmall, color = NabaColors.CrimsonGlow)
      }
      NabaBadge(
        text = "v${report.versionName} (${report.versionCode})",
        color = NabaColors.PureWhite
      )
    }

    Spacer(modifier = Modifier.height(10.dp))
    HorizontalDivider(color = NabaColors.BorderSubtle)
    Spacer(modifier = Modifier.height(10.dp))

    ReportRow(strings.architecture, report.architectures.joinToString(", "))
    ReportRow("SDK", "minSdk ${report.minSdk} / targetSdk ${report.targetSdk}")
    ReportRow(strings.resourcesIcons, "${report.resourceCount} entries • Adaptive=${report.hasAdaptiveIcon} • Icons=${report.iconEntries.size}")
    ReportRow(strings.signatureInfo, "v1=${report.signatureInfo.hasV1Signature} • v2/v3=${report.signatureInfo.hasV2OrV3Signature}")
    ReportRow("SHA-256", report.signatureInfo.sha256.take(47) + if (report.signatureInfo.sha256.length > 47) "..." else "")
    ReportRow("Subject", report.signatureInfo.subject)
    ReportRow(
      strings.billingAnalysis,
      if (report.billingReport.hasPlayBilling) {
        "Detected: ${report.billingReport.billingArtifactsFound.joinToString(", ")}"
      } else {
        "Not detected in DEX/Manifest"
      }
    )
    ReportRow(
      strings.licenseAnalysis,
      if (report.billingReport.hasLicenseVerification) {
        "Detected: ${report.billingReport.licenseArtifactsFound.joinToString(", ")}"
      } else {
        "No LVL / Integrity classes detected"
      }
    )

    Spacer(modifier = Modifier.height(8.dp))
    NabaBadge(
      text = "${report.modificationCompatibility.name}: ${report.compatibilityNotes}",
      color = when (report.modificationCompatibility) {
        CompatibilityLevel.COMPATIBLE -> NabaColors.EmeraldOk
        CompatibilityLevel.PARTIAL_SPLIT_APK, CompatibilityLevel.PROTECTED_SIGNATURE -> NabaColors.AmberWarn
        CompatibilityLevel.INCOMPATIBLE -> NabaColors.CrimsonGlow
      }
    )

    if (report.permissions.isNotEmpty()) {
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = "${strings.permissions} (${report.permissions.size}):",
        style = MaterialTheme.typography.titleSmall,
        color = NabaColors.PureWhite
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = report.permissions.take(12).joinToString("\n") { "• $it" },
        style = MaterialTheme.typography.bodySmall,
        color = NabaColors.TitaniumSilver
      )
    }
  }
}

@Composable
private fun ReportRow(label: String, value: String) {
  Column(modifier = Modifier.padding(vertical = 3.dp)) {
    Text(text = label, style = MaterialTheme.typography.labelSmall, color = NabaColors.MutedAsh)
    Text(text = value, style = MaterialTheme.typography.bodyMedium, color = NabaColors.PureWhite)
  }
}

@Composable
private fun BillingAndLicenseLabTab(
  report: ApkAnalysisReport?,
  testHistory: List<LicenseTestResult>,
  onRunSimulation: (String, String, String, BillingSimulationOutcome) -> Unit
) {
  val strings = LocalNabaStrings.current
  var productId by remember { mutableStateOf("pro_monthly_sub") }
  var productType by remember { mutableStateOf("SUBS") }

  LazyColumn(
    contentPadding = PaddingValues(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Gavel, contentDescription = null, tint = NabaColors.EmeraldOk)
          Spacer(modifier = Modifier.width(8.dp))
          Text(strings.testNoticeLegal, style = MaterialTheme.typography.bodyMedium, color = NabaColors.EmeraldOk)
        }
      }
    }

    if (report != null) {
      item {
        val br = report.billingReport
        NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
          Text("${report.appName} — ${strings.billingAnalysis}", style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
          Spacer(modifier = Modifier.height(8.dp))
          ReportRow("Play Billing Detected", if (br.hasPlayBilling) "YES (${br.detectedBillingVersionHint ?: "Standard"})" else "NO")
          ReportRow("Artifacts", br.billingArtifactsFound.ifEmpty { listOf("None") }.joinToString(", "))
          ReportRow("Product Types", br.detectedProductTypes.ifEmpty { listOf("None detected") }.joinToString(", "))
          ReportRow("Subscriptions", if (br.hasSubscriptionIndicators) "Detected (SUBS)" else "Not detected")
          ReportRow("Verification Flow", br.verificationFlowSummary)
          ReportRow("Client-Server Drift", br.clientServerMismatchNotes)
        }
      }

      item {
        NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
          Text("Common Play Billing & License Errors", style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
          Spacer(modifier = Modifier.height(6.dp))
          report.billingReport.commonLicenseErrors.forEach { diag ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(diag.code, style = MaterialTheme.typography.labelSmall, color = NabaColors.CrimsonGlow)
            Text("${diag.title}: ${diag.cause}", style = MaterialTheme.typography.bodyMedium, color = NabaColors.PureWhite)
            Text("Fix: ${diag.resolution}", style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
          }
        }
      }
    }

    item {
      NabaGlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = true) {
        Text(strings.simulatePurchase, style = MaterialTheme.typography.titleMedium, color = NabaColors.PureWhite)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
          value = productId,
          onValueChange = { productId = it },
          label = { Text("Developer Product / SKU ID") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = productType == "INAPP",
            onClick = { productType = "INAPP" },
            label = { Text("INAPP") }
          )
          FilterChip(
            selected = productType == "SUBS",
            onClick = { productType = "SUBS" },
            label = { Text("SUBS") }
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
        val targetPkg = report?.packageName ?: "com.developer.testapp"
        val outcomes = listOf(
          BillingSimulationOutcome.PURCHASED,
          BillingSimulationOutcome.DECLINED,
          BillingSimulationOutcome.CANCELED,
          BillingSimulationOutcome.EXPIRED
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          outcomes.chunked(2).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              row.forEach { outcome ->
                NabaOutlinedButton(
                  text = outcome.name,
                  onClick = { onRunSimulation(targetPkg, productId, productType, outcome) },
                  modifier = Modifier.weight(1f),
                  testTag = "sim_${outcome.name}"
                )
              }
            }
          }
        }
      }
    }

    if (testHistory.isNotEmpty()) {
      item { NabaSectionHeader(title = "Simulated Test Results (QA Only)") }
      items(testHistory, key = { it.id }) { res ->
        NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("${res.productId} (${res.productType})", style = MaterialTheme.typography.titleSmall, color = NabaColors.PureWhite)
            NabaBadge(
              text = "TEST: ${res.outcome.name}",
              color = if (res.outcome == BillingSimulationOutcome.PURCHASED) NabaColors.EmeraldOk else NabaColors.AmberWarn
            )
          }
          Spacer(modifier = Modifier.height(4.dp))
          Text(res.diagnosticMessage, style = MaterialTheme.typography.bodySmall, color = NabaColors.TitaniumSilver)
          Text("Token: ${res.testToken}", style = MaterialTheme.typography.labelSmall, color = NabaColors.MutedAsh)
        }
      }
    }
  }
}
