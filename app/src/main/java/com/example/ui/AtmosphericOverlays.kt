package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.FieldBannerData
import com.example.game.FlightUiState
import com.example.game.engine.Math3D
import com.example.game.world.SkarvikLandmarks
import com.example.ui.theme.AmberBeacon
import com.example.ui.theme.AmberBeaconGlow
import com.example.ui.theme.FrostTeal
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.NordicMist
import com.example.ui.theme.NordicMistMuted
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Screen-space shader-pack polish: sun glare/bloom halo, gentle volumetric god-ray shafts,
 * cave vignette, and radial speed streaks during high-speed dives.
 */
@Composable
fun AtmosphericScreenOverlay(state: FlightUiState, modifier: Modifier = Modifier) {
  val glareColor = when (state.timeOfDay) {
    com.example.game.world.TimeOfDay.GOLDEN -> AmberBeaconGlow
    com.example.game.world.TimeOfDay.DAY -> Color(0xFFFFF6DF)
    com.example.game.world.TimeOfDay.DUSK -> Color(0xFFFF8668)
    com.example.game.world.TimeOfDay.NIGHT -> FrostTeal
  }

  Canvas(modifier = modifier.fillMaxSize()) {
    val w = size.width
    val h = size.height

    // Soft warm sun-glare wash + delicate god-ray light shafts aligned with projected 3D sun
    if (state.sunVisible > 0.02f && !state.insideCave) {
      val sx = state.sunScreenX * w
      val sy = state.sunScreenY * h
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            glareColor.copy(alpha = 0.28f * state.sunVisible),
            glareColor.copy(alpha = 0.09f * state.sunVisible),
            Color.Transparent,
          ),
          center = Offset(sx, sy),
          radius = w * 0.65f,
        ),
        radius = w * 0.65f,
        center = Offset(sx, sy),
      )

      // Subtle radiating light beams (BSL-inspired god rays)
      for (i in 0 until 3) {
        val beamAngle = (0.35f + i * 0.36f)
        val beamLen = maxOf(w, h) * 0.85f
        val endX = sx + cos(beamAngle) * beamLen
        val endY = sy + sin(beamAngle) * beamLen
        val spread = w * (0.09f + i * 0.02f)
        val perpX = -sin(beamAngle) * spread
        val perpY = cos(beamAngle) * spread
        val rayPath = Path().apply {
          moveTo(sx, sy)
          lineTo(endX + perpX, endY + perpY)
          lineTo(endX - perpX, endY - perpY)
          close()
        }
        drawPath(
          path = rayPath,
          brush = Brush.linearGradient(
            colors = listOf(glareColor.copy(alpha = 0.085f * state.sunVisible), Color.Transparent),
            start = Offset(sx, sy),
            end = Offset(endX, endY),
          ),
        )
      }
    }

    // Soft vignette (deepens gently when sweeping through Fısıltı Mağarası)
    val vignetteAlpha = if (state.insideCave) 0.44f else 0.18f + state.diveFactor * 0.11f
    drawRect(
      brush = Brush.radialGradient(
        colors = listOf(Color.Transparent, Color.Black.copy(alpha = vignetteAlpha)),
        center = Offset(w * 0.5f, h * 0.5f),
        radius = maxOf(w, h) * 0.72f,
      ),
    )

    // Delicate radial speed streaks along screen edges during fast dives
    if (state.isFlying && state.diveFactor > 0.30f) {
      val intensity = ((state.diveFactor - 0.30f) / 0.70f).coerceIn(0f, 1f)
      val cx = w * 0.5f
      val cy = h * 0.5f
      val count = 16
      for (i in 0 until count) {
        val angle = (i.toFloat() / count) * 2f * PI.toFloat() + (state.headingDeg * 0.015f)
        val rInner = maxOf(w, h) * (0.41f - 0.05f * (i % 3))
        val rOuter = maxOf(w, h) * 0.68f
        drawLine(
          color = Color.White.copy(alpha = 0.20f * intensity),
          start = Offset(cx + cos(angle) * rInner, cy + sin(angle) * rInner),
          end = Offset(cx + cos(angle) * rOuter, cy + sin(angle) * rOuter),
          strokeWidth = 1.9f,
        )
      }
    }
  }
}

@Composable
fun RdrCompassStrip(state: FlightUiState, modifier: Modifier = Modifier) {
  val north = stringResource(R.string.compass_north)
  val east = stringResource(R.string.compass_east)
  val south = stringResource(R.string.compass_south)
  val west = stringResource(R.string.compass_west)
  val fovHalf = 68f

  Box(
    modifier = modifier
      .widthIn(max = 280.dp)
      .height(34.dp)
      .clip(RoundedCornerShape(17.dp))
      .background(GlassSurface.copy(alpha = 0.62f))
      .border(0.8.dp, GlassBorder.copy(alpha = 0.25f), RoundedCornerShape(17.dp)),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
      val w = size.width
      val cy = size.height * 0.5f

      drawLine(
        color = AmberBeacon.copy(alpha = 0.85f),
        start = Offset(w * 0.5f, 2f),
        end = Offset(w * 0.5f, 9f),
        strokeWidth = 2.2f,
      )

      for (deg in 0 until 360 step 15) {
        val diff = Math3D.wrapAngleDeg(deg.toFloat() - state.headingDeg)
        if (abs(diff) <= fovHalf) {
          val x = w * 0.5f + (diff / fovHalf) * (w * 0.46f)
          val fade = (1f - abs(diff) / fovHalf).coerceIn(0f, 1f)
          val tickH = if (deg % 45 == 0) 7f else 4f
          drawLine(
            color = NordicMist.copy(alpha = 0.28f * fade),
            start = Offset(x, size.height - tickH - 3f),
            end = Offset(x, size.height - 3f),
            strokeWidth = 1.4f,
          )
        }
      }

      for (lm in SkarvikLandmarks.ALL) {
        val dx = lm.x - state.dragonX
        val dz = lm.z - state.dragonZ
        if (sqrt(dx * dx + dz * dz) < 28f) continue
        val bearingDeg = ((atan2(dx, -dz) * Math3D.RAD_TO_DEG) % 360f + 360f) % 360f
        val diff = Math3D.wrapAngleDeg(bearingDeg - state.headingDeg)
        if (abs(diff) <= fovHalf) {
          val x = w * 0.5f + (diff / fovHalf) * (w * 0.46f)
          val fade = (1f - abs(diff) / fovHalf).coerceIn(0.25f, 1f)
          val discovered = lm.id in state.discoveredIds
          val color = when {
            lm.isCave -> FrostTeal.copy(alpha = if (discovered) 0.55f else 0.95f * fade)
            discovered -> NordicMistMuted.copy(alpha = 0.45f * fade)
            else -> AmberBeacon.copy(alpha = 0.98f * fade)
          }
          val r = if (discovered) 4.0f else 6.0f
          val path = Path().apply {
            moveTo(x, cy - r); lineTo(x + r, cy); lineTo(x, cy + r); lineTo(x - r, cy); close()
          }
          drawPath(path, color = color)
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(modifier = Modifier.fillMaxSize()) {
        val cardinals = listOf(0f to north, 90f to east, 180f to south, 270f to west)
        for ((deg, label) in cardinals) {
          val diff = Math3D.wrapAngleDeg(deg - state.headingDeg)
          if (abs(diff) <= fovHalf - 6f) {
            val bias = (diff / fovHalf).coerceIn(-1f, 1f)
            val alpha = (1f - abs(diff) / fovHalf).coerceIn(0.15f, 1f)
            Text(
              text = label,
              style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
              ),
              color = if (deg == 0f) AmberBeaconGlow.copy(alpha = alpha) else NordicMist.copy(alpha = alpha * 0.85f),
              modifier = Modifier.align(androidx.compose.ui.BiasAlignment(bias * 0.92f, 0f)),
            )
          }
        }
      }
    }
  }
}

@Composable
fun DiscoveryStoryBanner(
  banner: FieldBannerData?,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = banner != null,
    enter = fadeIn() + slideInVertically { -it / 3 },
    exit = fadeOut() + slideOutVertically { -it / 3 },
    modifier = modifier,
  ) {
    if (banner != null) {
      val accent = if (banner.isTeal) FrostTeal else AmberBeacon
      Column(
        modifier = Modifier
          .widthIn(max = 360.dp)
          .fillMaxWidth(0.86f)
          .clip(RoundedCornerShape(18.dp))
          .background(GlassSurface.copy(alpha = 0.88f))
          .border(1.dp, accent.copy(alpha = 0.50f), RoundedCornerShape(18.dp))
          .clickable { onDismiss() }
          .padding(horizontal = 20.dp, vertical = 14.dp)
          .testTag("discovery_story_banner"),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = banner.eyebrow,
          style = MaterialTheme.typography.labelSmall,
          color = accent,
          letterSpacing = 1.4.sp,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = banner.title,
          style = MaterialTheme.typography.titleLarge,
          color = NordicMist,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
          modifier = Modifier
            .width(48.dp)
            .height(1.dp)
            .background(accent.copy(alpha = 0.65f)),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = banner.body,
          style = MaterialTheme.typography.bodyMedium,
          color = NordicMistMuted,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}
