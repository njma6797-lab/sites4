package com.naba.core.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.naba.core.theme.NabaColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class StarNode(val x: Float, val y: Float, val zOffset: Float, val crimson: Boolean)

/**
 * Interactive 3D animated backdrop featuring:
 * 1) Real perspective-projected scrolling cyber horizon grid
 * 2) Rotating 3D wireframe octahedron-cube hybrid core with depth-attenuated edges
 * 3) Volumetric crimson & white radial light sweeps
 * 4) 3D Z-depth drifting light particles
 */
@Composable
fun Naba3DBackground(
  modifier: Modifier = Modifier,
  lightingIntensity: Float = 0.85f,
  content: @Composable BoxScope.() -> Unit
) {
  val clampedIntensity = lightingIntensity.coerceIn(0.15f, 1.2f)
  val infinite = rememberInfiniteTransition(label = "naba_3d_bg")

  val rotationPhase by infinite.animateFloat(
    initialValue = 0f,
    targetValue = (2.0 * PI).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 18000, easing = LinearEasing),
      repeatMode = RepeatMode.Restart
    ),
    label = "rot_phase"
  )

  val gridScroll by infinite.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 3600, easing = LinearEasing),
      repeatMode = RepeatMode.Restart
    ),
    label = "grid_scroll"
  )

  val lightSweep by infinite.animateFloat(
    initialValue = 0f,
    targetValue = (2.0 * PI).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 11000, easing = LinearEasing),
      repeatMode = RepeatMode.Restart
    ),
    label = "light_sweep"
  )

  val stars = remember {
    List(42) { idx ->
      val angle = idx * 2.39996f
      val rad = 0.35f + (idx % 9) * 0.14f
      StarNode(
        x = cos(angle) * rad,
        y = sin(angle) * rad * 0.85f,
        zOffset = (idx % 12) / 12f,
        crimson = idx % 3 == 0
      )
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(NabaColors.ObsidianVoid)
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      if (w <= 0f || h <= 0f) return@Canvas

      // 1. Volumetric Dynamic Lighting Blooms & Cones
      val light1X = w * (0.25f + 0.25f * cos(lightSweep))
      val light1Y = h * (0.16f + 0.08f * sin(lightSweep * 0.7f))
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            NabaColors.CrimsonCore.copy(alpha = 0.28f * clampedIntensity),
            NabaColors.CrimsonMuted.copy(alpha = 0.10f * clampedIntensity),
            Color.Transparent
          ),
          center = Offset(light1X, light1Y),
          radius = w * 0.75f
        ),
        center = Offset(light1X, light1Y),
        radius = w * 0.75f
      )

      val light2X = w * (0.78f - 0.22f * sin(lightSweep * 0.85f))
      val light2Y = h * (0.78f + 0.06f * cos(lightSweep))
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            NabaColors.CrimsonGlow.copy(alpha = 0.18f * clampedIntensity),
            NabaColors.PureWhite.copy(alpha = 0.04f * clampedIntensity),
            Color.Transparent
          ),
          center = Offset(light2X, light2Y),
          radius = w * 0.65f
        ),
        center = Offset(light2X, light2Y),
        radius = w * 0.65f
      )

      // Diagonal Laser Beam Sweep
      val beamOrigin = Offset(w * (0.5f + 0.45f * sin(lightSweep)), -h * 0.05f)
      val beamPath = Path().apply {
        moveTo(beamOrigin.x, beamOrigin.y)
        lineTo(beamOrigin.x - w * 0.35f, h * 0.68f)
        lineTo(beamOrigin.x + w * 0.12f, h * 0.68f)
        close()
      }
      drawPath(
        path = beamPath,
        brush = Brush.verticalGradient(
          colors = listOf(
            NabaColors.CrimsonGlow.copy(alpha = 0.11f * clampedIntensity),
            Color.Transparent
          )
        )
      )

      // 2. 3D Perspective Cyber Floor Grid
      draw3DPerspectiveGrid(w, h, gridScroll, clampedIntensity)

      // 3. 3D Z-Depth Particles
      stars.forEach { star ->
        val z = ((star.zOffset + gridScroll * 0.5f) % 1f).let { 0.15f + (1f - it) * 2.2f }
        val px = w * 0.5f + (star.x / z) * w * 0.55f
        val py = h * 0.44f + (star.y / z) * h * 0.45f
        if (px in 0f..w && py in 0f..h) {
          val alpha = ((1f - z / 2.4f).coerceIn(0.05f, 0.8f)) * clampedIntensity
          val radius = (2.8f / z).coerceIn(1f, 4.5f)
          drawCircle(
            color = if (star.crimson) NabaColors.CrimsonGlow.copy(alpha = alpha)
            else NabaColors.PureWhite.copy(alpha = alpha * 0.7f),
            radius = radius,
            center = Offset(px, py)
          )
        }
      }

      // 4. Rotating 3D Wireframe Polyhedron Core (top-right / center-upper focal geometry)
      drawRotating3DCore(
        center = Offset(w * 0.78f, h * 0.22f),
        scale = minOf(w, h) * 0.22f,
        rx = rotationPhase * 0.6f,
        ry = rotationPhase,
        rz = rotationPhase * 0.35f,
        intensity = clampedIntensity
      )
    }

    content()
  }
}

private fun DrawScope.draw3DPerspectiveGrid(
  w: Float,
  h: Float,
  scroll: Float,
  intensity: Float
) {
  val horizonY = h * 0.56f
  val floorHeight = h - horizonY
  val centerX = w * 0.5f

  // Horizon laser line
  drawLine(
    brush = Brush.horizontalGradient(
      colors = listOf(
        Color.Transparent,
        NabaColors.CrimsonCore.copy(alpha = 0.55f * intensity),
        NabaColors.PureWhite.copy(alpha = 0.35f * intensity),
        NabaColors.CrimsonCore.copy(alpha = 0.55f * intensity),
        Color.Transparent
      )
    ),
    start = Offset(0f, horizonY),
    end = Offset(w, horizonY),
    strokeWidth = 2f
  )

  // Perspective radial meridians
  val cols = 12
  for (i in -cols..cols) {
    val worldX = i * 0.24f
    val bottomX = centerX + worldX * w * 1.15f
    val topX = centerX + worldX * w * 0.08f
    val distFactor = 1f - (kotlin.math.abs(i).toFloat() / cols).coerceIn(0f, 0.85f)
    drawLine(
      brush = Brush.verticalGradient(
        colors = listOf(
          NabaColors.CrimsonCore.copy(alpha = 0.05f * intensity),
          NabaColors.CrimsonCore.copy(alpha = 0.28f * distFactor * intensity)
        ),
        startY = horizonY,
        endY = h
      ),
      start = Offset(topX, horizonY),
      end = Offset(bottomX, h),
      strokeWidth = 1.4f
    )
  }

  // Perspective horizontal depth rings moving toward viewer
  val rows = 10
  for (r in 0 until rows) {
    val depth = ((r + scroll) / rows).coerceIn(0.02f, 1f)
    val perspective = depth * depth
    val y = horizonY + perspective * floorHeight
    val alpha = perspective * 0.35f * intensity
    drawLine(
      color = NabaColors.CrimsonCore.copy(alpha = alpha),
      start = Offset(0f, y),
      end = Offset(w, y),
      strokeWidth = 1f + perspective * 1.4f
    )
  }
}

private fun DrawScope.drawRotating3DCore(
  center: Offset,
  scale: Float,
  rx: Float,
  ry: Float,
  rz: Float,
  intensity: Float
) {
  // Inner octahedron + outer cube vertices
  val cubeVerts = listOf(
    Vec3(-1f, -1f, -1f), Vec3(1f, -1f, -1f), Vec3(1f, 1f, -1f), Vec3(-1f, 1f, -1f),
    Vec3(-1f, -1f, 1f), Vec3(1f, -1f, 1f), Vec3(1f, 1f, 1f), Vec3(-1f, 1f, 1f)
  )
  val cubeEdges = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 0,
    4 to 5, 5 to 6, 6 to 7, 7 to 4,
    0 to 4, 1 to 5, 2 to 6, 3 to 7
  )
  val octaVerts = listOf(
    Vec3(0f, -1.35f, 0f), Vec3(0f, 1.35f, 0f),
    Vec3(-1.35f, 0f, 0f), Vec3(1.35f, 0f, 0f),
    Vec3(0f, 0f, -1.35f), Vec3(0f, 0f, 1.35f)
  )
  val octaEdges = listOf(
    0 to 2, 0 to 3, 0 to 4, 0 to 5,
    1 to 2, 1 to 3, 1 to 4, 1 to 5,
    2 to 4, 4 to 3, 3 to 5, 5 to 2
  )

  fun rotateAndProject(v: Vec3, factor: Float): Pair<Offset, Float> {
    // Rotate X
    val y1 = v.y * cos(rx) - v.z * sin(rx)
    val z1 = v.y * sin(rx) + v.z * cos(rx)
    // Rotate Y
    val x2 = v.x * cos(ry) + z1 * sin(ry)
    val z2 = -v.x * sin(ry) + z1 * cos(ry)
    // Rotate Z
    val x3 = x2 * cos(rz) - y1 * sin(rz)
    val y3 = x2 * sin(rz) + y1 * cos(rz)

    val camDist = 4.2f
    val persp = camDist / (camDist - z2).coerceAtLeast(1.2f)
    return Offset(
      center.x + x3 * scale * factor * persp,
      center.y + y3 * scale * factor * persp
    ) to z2
  }

  val projectedCube = cubeVerts.map { rotateAndProject(it, 0.72f) }
  cubeEdges.forEach { (a, b) ->
    val (p1, z1) = projectedCube[a]
    val (p2, z2) = projectedCube[b]
    val depthAlpha = (((z1 + z2) * 0.5f + 1.5f) / 3f).coerceIn(0.15f, 0.85f) * intensity
    drawLine(
      color = NabaColors.PureWhite.copy(alpha = depthAlpha * 0.35f),
      start = p1,
      end = p2,
      strokeWidth = 1.6f,
      cap = StrokeCap.Round
    )
  }

  val projectedOcta = octaVerts.map { rotateAndProject(it, 0.92f) }
  octaEdges.forEach { (a, b) ->
    val (p1, z1) = projectedOcta[a]
    val (p2, z2) = projectedOcta[b]
    val depthAlpha = (((z1 + z2) * 0.5f + 1.5f) / 3f).coerceIn(0.2f, 0.95f) * intensity
    drawLine(
      color = NabaColors.CrimsonGlow.copy(alpha = depthAlpha * 0.55f),
      start = p1,
      end = p2,
      strokeWidth = 2.2f,
      cap = StrokeCap.Round
    )
  }

  projectedOcta.forEach { (pt, z) ->
    val nodeAlpha = ((z + 1.5f) / 3f).coerceIn(0.25f, 1f) * intensity
    drawCircle(
      color = NabaColors.PureWhite.copy(alpha = nodeAlpha * 0.65f),
      radius = 3.2f,
      center = pt
    )
  }
}
