package com.naba.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naba.core.i18n.LocalAppLanguage
import com.naba.core.i18n.LocalNabaStrings
import com.naba.core.theme.NabaColors
import com.naba.domain.model.AppLanguage

@Composable
fun NabaGlassCard(
  modifier: Modifier = Modifier,
  accentBorder: Boolean = false,
  onClick: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit
) {
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (pressed && onClick != null) 0.985f else 1f,
    animationSpec = spring(),
    label = "card_scale"
  )

  val borderBrush = if (accentBorder) {
    Brush.linearGradient(
      colors = listOf(
        NabaColors.CrimsonGlow.copy(alpha = 0.75f),
        NabaColors.BorderSubtle,
        NabaColors.CrimsonCore.copy(alpha = 0.4f)
      )
    )
  } else {
    Brush.linearGradient(
      colors = listOf(
        NabaColors.PureWhite.copy(alpha = 0.14f),
        NabaColors.BorderSubtle.copy(alpha = 0.7f),
        NabaColors.CrimsonCore.copy(alpha = 0.16f)
      )
    )
  }

  Surface(
    modifier = modifier
      .scale(scale)
      .clip(RoundedCornerShape(18.dp))
      .then(
        if (onClick != null) {
          Modifier.clickable(
            interactionSource = interactionSource,
            indication = ripple(color = NabaColors.CrimsonGlow),
            onClick = onClick
          )
        } else Modifier
      ),
    shape = RoundedCornerShape(18.dp),
    color = NabaColors.ObsidianCard.copy(alpha = 0.86f),
    border = BorderStroke(1.dp, borderBrush),
    tonalElevation = 4.dp
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      content = content
    )
  }
}

@Composable
fun NabaPrimaryButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  enabled: Boolean = true,
  testTag: String = "naba_primary_button"
) {
  Button(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier
      .minimumInteractiveComponentSize()
      .heightIn(min = 48.dp)
      .testTag(testTag),
    shape = RoundedCornerShape(14.dp),
    colors = ButtonDefaults.buttonColors(
      containerColor = NabaColors.CrimsonCore,
      contentColor = NabaColors.PureWhite,
      disabledContainerColor = NabaColors.ObsidianElevated,
      disabledContentColor = NabaColors.MutedAsh
    ),
    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
  ) {
    if (icon != null) {
      Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(8.dp))
    }
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
fun NabaOutlinedButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  enabled: Boolean = true,
  testTag: String = "naba_outlined_button"
) {
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier
      .minimumInteractiveComponentSize()
      .heightIn(min = 48.dp)
      .testTag(testTag),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, NabaColors.CrimsonCore.copy(alpha = 0.65f)),
    colors = ButtonDefaults.outlinedButtonColors(
      contentColor = NabaColors.PureWhite
    ),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
  ) {
    if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = NabaColors.CrimsonGlow,
        modifier = Modifier.size(18.dp)
      )
      Spacer(modifier = Modifier.width(8.dp))
    }
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
fun NabaTopBar(
  title: String,
  subtitle: String? = null,
  onToggleLanguage: () -> Unit,
  onShareApp: () -> Unit
) {
  val strings = LocalNabaStrings.current
  val language = LocalAppLanguage.current

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(NabaColors.CrimsonGlow)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.headlineSmall,
          color = NabaColors.PureWhite,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = NabaColors.TitaniumSilver,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Surface(
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(12.dp))
          .clickable(onClick = onToggleLanguage)
          .testTag("language_toggle_button"),
        color = NabaColors.ObsidianElevated,
        border = BorderStroke(1.dp, NabaColors.BorderSubtle)
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(
            imageVector = Icons.Filled.Language,
            contentDescription = strings.languageLabel,
            tint = NabaColors.CrimsonGlow,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = if (language == AppLanguage.ARABIC) "AR" else "EN",
            style = MaterialTheme.typography.labelSmall,
            color = NabaColors.PureWhite,
            fontWeight = FontWeight.Bold
          )
        }
      }

      IconButton(
        onClick = onShareApp,
        modifier = Modifier
          .size(48.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(NabaColors.CrimsonCore.copy(alpha = 0.16f))
          .border(1.dp, NabaColors.CrimsonCore.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
          .testTag("top_share_app_button")
      ) {
        Icon(
          imageVector = Icons.Filled.Share,
          contentDescription = strings.shareApp,
          tint = NabaColors.PureWhite
        )
      }
    }
  }
}

@Composable
fun NabaBadge(
  text: String,
  color: Color = NabaColors.CrimsonCore
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = color.copy(alpha = 0.18f),
    border = BorderStroke(1.dp, color.copy(alpha = 0.55f))
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = NabaColors.PureWhite,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
fun NabaSectionHeader(
  title: String,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      color = NabaColors.PureWhite
    )
    if (actionLabel != null && onAction != null) {
      TextButton(onClick = onAction) {
        Text(
          text = actionLabel,
          style = MaterialTheme.typography.labelLarge,
          color = NabaColors.CrimsonGlow
        )
      }
    }
  }
}

@Composable
fun NabaEmptyState(
  icon: ImageVector,
  title: String,
  subtitle: String
) {
  NabaGlassCard(modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 18.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = NabaColors.CrimsonGlow,
        modifier = Modifier.size(40.dp)
      )
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = NabaColors.PureWhite
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = NabaColors.TitaniumSilver
      )
    }
  }
}
