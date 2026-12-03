package com.naba.feature.dashboard

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.naba.core.R as CoreR
import com.naba.core.i18n.LocalNabaStrings
import com.naba.core.theme.NabaColors
import com.naba.core.ui.*
import com.naba.core.util.ShareHelper
import com.naba.domain.model.DashboardStats
import com.naba.domain.model.EngineStatus
import com.naba.domain.model.FirebaseModeStatus
import com.naba.domain.repository.AuthRepository
import com.naba.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DashboardUiState(
  val stats: DashboardStats = DashboardStats(),
  val firebaseStatus: FirebaseModeStatus = FirebaseModeStatus(
    isFirebaseConfigured = false,
    isSignedIn = false,
    currentUser = null,
    hasGoogleClientId = false
  )
)

class DashboardViewModel(
  settingsRepository: SettingsRepository,
  authRepository: AuthRepository
) : ViewModel() {
  val uiState: StateFlow<DashboardUiState> = combine(
    settingsRepository.observeDashboardStats(),
    authRepository.observeFirebaseStatus()
  ) { stats, fb ->
    DashboardUiState(stats = stats, firebaseStatus = fb)
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = DashboardUiState()
  )
}

@Composable
fun DashboardScreen(
  viewModel: DashboardViewModel,
  onNavigateToAnalyzer: (Int) -> Unit,
  onNavigateToPatches: (Int) -> Unit,
  onNavigateToStudio: () -> Unit,
  onNavigateToStore: () -> Unit,
  onNavigateToAdmin: () -> Unit,
  onNavigateToSettings: () -> Unit
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val strings = LocalNabaStrings.current
  val context = LocalContext.current

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp),
    contentPadding = PaddingValues(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    // Hero Engine Banner Card
    item {
      NabaGlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentBorder = true
      ) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(144.dp)
            .clip(RoundedCornerShape(14.dp))
        ) {
          Image(
            painter = painterResource(id = CoreR.drawable.img_naba_patch_core_1796329325665),
            contentDescription = strings.appName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
          )
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(
                Brush.verticalGradient(
                  colors = listOf(
                    Color.Transparent,
                    NabaColors.ObsidianVoid.copy(alpha = 0.92f)
                  )
                )
              )
          )
          Column(
            modifier = Modifier
              .align(Alignment.BottomStart)
              .padding(12.dp)
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              NabaBadge(
                text = when (state.stats.engineStatus) {
                  EngineStatus.CLOUD_SYNCED -> "CLOUD SYNCED"
                  EngineStatus.LOCAL_MODE -> "LOCAL ENGINE"
                  else -> state.stats.engineStatus.name
                },
                color = if (state.firebaseStatus.isFirebaseConfigured) NabaColors.EmeraldOk else NabaColors.CrimsonGlow
              )
              NabaBadge(text = "APK v1+v2", color = NabaColors.PureWhite)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = strings.appName,
              style = MaterialTheme.typography.headlineSmall,
              color = NabaColors.PureWhite
            )
          }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = if (state.firebaseStatus.isFirebaseConfigured) strings.cloudSyncedBanner else strings.localModeBanner,
          style = MaterialTheme.typography.bodyMedium,
          color = if (state.firebaseStatus.isFirebaseConfigured) NabaColors.EmeraldOk else NabaColors.TitaniumSilver
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          NabaPrimaryButton(
            text = strings.actionAnalyzer,
            icon = Icons.Filled.Biotech,
            onClick = { onNavigateToAnalyzer(0) },
            modifier = Modifier.weight(1f),
            testTag = "dash_analyze_btn"
          )
          NabaOutlinedButton(
            text = strings.shareApp,
            icon = Icons.Filled.Share,
            onClick = { ShareHelper.shareSelfApp(context, strings.shareApp) },
            modifier = Modifier.weight(1f),
            testTag = "dash_share_app_btn"
          )
        }
      }
    }

    // Telemetry Metrics Grid (2 columns x 3 rows + Engine Status)
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          MetricTile(
            label = strings.installedApps,
            value = state.stats.installedAppsCount.toString(),
            icon = Icons.Filled.Apps,
            modifier = Modifier.weight(1f)
          )
          MetricTile(
            label = strings.analyzedApps,
            value = state.stats.analyzedAppsCount.toString(),
            icon = Icons.Filled.Analytics,
            modifier = Modifier.weight(1f)
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          MetricTile(
            label = strings.availablePatches,
            value = state.stats.availablePatchesCount.toString(),
            icon = Icons.Filled.Extension,
            modifier = Modifier.weight(1f)
          )
          MetricTile(
            label = strings.compatiblePatches,
            value = state.stats.compatiblePatchesCount.toString(),
            icon = Icons.Filled.Verified,
            accent = NabaColors.EmeraldOk,
            modifier = Modifier.weight(1f)
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          MetricTile(
            label = strings.modifiedApps,
            value = state.stats.modifiedAppsCount.toString(),
            icon = Icons.Filled.Build,
            modifier = Modifier.weight(1f)
          )
          MetricTile(
            label = strings.exportedApks,
            value = state.stats.exportedApksCount.toString(),
            icon = Icons.Filled.Inventory2,
            accent = NabaColors.CrimsonGlow,
            modifier = Modifier.weight(1f)
          )
        }
      }
    }

    // Quick Access 8 Buttons
    item {
      NabaSectionHeader(title = strings.quickActions)
      Spacer(modifier = Modifier.height(6.dp))
      val actions = listOf(
        Triple(strings.actionApps, Icons.Filled.Apps) { onNavigateToAnalyzer(0) },
        Triple(strings.actionAnalyzer, Icons.Filled.ManageSearch) { onNavigateToAnalyzer(0) },
        Triple(strings.actionPatchEngine, Icons.Filled.Memory) { onNavigateToPatches(0) },
        Triple(strings.actionIconNameEditor, Icons.Filled.Palette) { onNavigateToStudio() },
        Triple(strings.actionStore, Icons.Filled.Storefront) { onNavigateToStore() },
        Triple(strings.actionBackups, Icons.Filled.Backup) { onNavigateToPatches(2) },
        Triple(strings.actionHistory, Icons.Filled.History) { onNavigateToPatches(3) },
        Triple(strings.actionSettings, Icons.Filled.Tune) { onNavigateToSettings() }
      )
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        actions.chunked(2).forEachIndexed { rIdx, pair ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            pair.forEachIndexed { cIdx, (label, icon, action) ->
              QuickActionCard(
                label = label,
                icon = icon,
                onClick = action,
                modifier = Modifier
                  .weight(1f)
                  .testTag("quick_action_${rIdx}_$cIdx")
              )
            }
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
        NabaOutlinedButton(
          text = strings.ownerPanel,
          icon = Icons.Filled.AdminPanelSettings,
          onClick = onNavigateToAdmin,
          modifier = Modifier.fillMaxWidth(),
          testTag = "quick_action_admin"
        )
      }
    }

    // Recent Operations
    item {
      NabaSectionHeader(title = strings.recentOperations)
    }

    if (state.stats.recentOperations.isEmpty()) {
      item {
        NabaEmptyState(
          icon = Icons.Filled.Terminal,
          title = strings.noDataYet,
          subtitle = strings.actionAnalyzer
        )
      }
    } else {
      items(state.stats.recentOperations, key = { it.id }) { op ->
        NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                imageVector = if (op.isSuccess) Icons.Filled.CheckCircle else Icons.Filled.Error,
                contentDescription = null,
                tint = if (op.isSuccess) NabaColors.EmeraldOk else NabaColors.CrimsonGlow,
                modifier = Modifier.size(20.dp)
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column {
                Text(
                  text = op.title,
                  style = MaterialTheme.typography.titleSmall,
                  color = NabaColors.PureWhite,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Text(
                  text = op.details,
                  style = MaterialTheme.typography.bodySmall,
                  color = NabaColors.TitaniumSilver,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(op.timestamp)),
              style = MaterialTheme.typography.labelSmall,
              color = NabaColors.MutedAsh
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MetricTile(
  label: String,
  value: String,
  icon: ImageVector,
  modifier: Modifier = Modifier,
  accent: Color = NabaColors.CrimsonCore
) {
  NabaGlassCard(modifier = modifier) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = accent,
        modifier = Modifier.size(22.dp)
      )
      Text(
        text = value,
        style = MaterialTheme.typography.headlineMedium,
        color = NabaColors.PureWhite,
        fontWeight = FontWeight.Bold
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = NabaColors.TitaniumSilver,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
private fun QuickActionCard(
  label: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  NabaGlassCard(
    modifier = modifier.heightIn(min = 68.dp),
    onClick = onClick
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Box(
        modifier = Modifier
          .size(36.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(NabaColors.CrimsonCore.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = icon,
          contentDescription = label,
          tint = NabaColors.CrimsonGlow,
          modifier = Modifier.size(20.dp)
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = NabaColors.PureWhite,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}
