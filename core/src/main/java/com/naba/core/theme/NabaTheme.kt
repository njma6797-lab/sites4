package com.naba.core.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naba.core.R

object NabaColors {
  val ObsidianVoid = Color(0xFF050507)
  val ObsidianSurface = Color(0xFF0C0C10)
  val ObsidianCard = Color(0xFF13131A)
  val ObsidianElevated = Color(0xFF1C1C25)
  val CrimsonCore = Color(0xFFE50914)
  val CrimsonGlow = Color(0xFFFF2E3B)
  val CrimsonMuted = Color(0xFF7D0B12)
  val PureWhite = Color(0xFFF8F8FA)
  val TitaniumSilver = Color(0xFFB5B8C4)
  val MutedAsh = Color(0xFF6E7180)
  val BorderSubtle = Color(0xFF282834)
  val EmeraldOk = Color(0xFF10B981)
  val AmberWarn = Color(0xFFF59E0B)
}

private val NabaDarkColorScheme = darkColorScheme(
  primary = NabaColors.CrimsonCore,
  onPrimary = NabaColors.PureWhite,
  primaryContainer = NabaColors.CrimsonMuted,
  onPrimaryContainer = NabaColors.PureWhite,
  secondary = NabaColors.PureWhite,
  onSecondary = NabaColors.ObsidianVoid,
  secondaryContainer = NabaColors.ObsidianElevated,
  onSecondaryContainer = NabaColors.PureWhite,
  tertiary = NabaColors.CrimsonGlow,
  onTertiary = NabaColors.ObsidianVoid,
  background = NabaColors.ObsidianVoid,
  onBackground = NabaColors.PureWhite,
  surface = NabaColors.ObsidianSurface,
  onSurface = NabaColors.PureWhite,
  surfaceVariant = NabaColors.ObsidianCard,
  onSurfaceVariant = NabaColors.TitaniumSilver,
  outline = NabaColors.BorderSubtle,
  outlineVariant = Color(0xFF1F1F29),
  error = NabaColors.CrimsonGlow,
  onError = NabaColors.PureWhite
)

val SpaceGroteskFamily = FontFamily(
  Font(R.font.space_grotesk, FontWeight.Normal),
  Font(R.font.space_grotesk, FontWeight.SemiBold),
  Font(R.font.space_grotesk, FontWeight.Bold)
)

val CairoFamily = FontFamily(
  Font(R.font.cairo, FontWeight.Normal),
  Font(R.font.cairo, FontWeight.Medium),
  Font(R.font.cairo, FontWeight.Bold)
)

val JetBrainsMonoFamily = FontFamily(
  Font(R.font.jetbrains_mono, FontWeight.Normal),
  Font(R.font.jetbrains_mono, FontWeight.Medium)
)

val NabaTypography = Typography(
  displaySmall = TextStyle(
    fontFamily = SpaceGroteskFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 30.sp,
    lineHeight = 36.sp,
    letterSpacing = (-0.5).sp
  ),
  headlineMedium = TextStyle(
    fontFamily = CairoFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 22.sp,
    lineHeight = 28.sp
  ),
  headlineSmall = TextStyle(
    fontFamily = CairoFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 18.sp,
    lineHeight = 24.sp
  ),
  titleMedium = TextStyle(
    fontFamily = CairoFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 16.sp,
    lineHeight = 22.sp
  ),
  titleSmall = TextStyle(
    fontFamily = CairoFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 14.sp,
    lineHeight = 20.sp
  ),
  bodyLarge = TextStyle(
    fontFamily = CairoFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 15.sp,
    lineHeight = 22.sp
  ),
  bodyMedium = TextStyle(
    fontFamily = CairoFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 13.sp,
    lineHeight = 19.sp
  ),
  bodySmall = TextStyle(
    fontFamily = JetBrainsMonoFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 11.sp,
    lineHeight = 16.sp
  ),
  labelLarge = TextStyle(
    fontFamily = CairoFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 13.sp,
    lineHeight = 18.sp
  ),
  labelSmall = TextStyle(
    fontFamily = JetBrainsMonoFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 10.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.6.sp
  )
)

val NabaShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NabaTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = NabaDarkColorScheme,
    typography = NabaTypography,
    shapes = NabaShapes,
    content = content
  )
}
