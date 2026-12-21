package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.ActiveOverlay
import com.example.game.FlightUiState
import com.example.game.world.BuffType
import com.example.game.world.TimeOfDay
import com.example.ui.theme.AmberBeacon
import com.example.ui.theme.FrostTeal
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.NordicMist
import com.example.ui.theme.NordicMistMuted
import kotlin.math.hypot

@Composable
fun FlightHud(
  state: FlightUiState,
  onSteer: (steerX: Float, pitchY: Float) -> Unit,
  onTuckChanged: (Boolean) -> Unit,
  onFlap: () -> Unit,
  onBreath: () -> Unit,
  onDismount: () -> Unit,
  onMount: () -> Unit,
  onTalk: () -> Unit,
  onAdvanceDialogue: () -> Unit,
  onCycleTime: () -> Unit,
  onOpenOverlay: (ActiveOverlay) -> Unit,
  onDismissBanner: () -> Unit,
  onFirstSteer: () -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize()) {
    // Invisible floating virtual flight joystick covering left 62% of screen
    VirtualFlightStickSurface(
      showHint = !state.hasUsedSteer,
      onSteer = { sx, py ->
        onFirstSteer()
        onSteer(sx, py)
      },
      onRelease = { onSteer(0f, 0f) },
      modifier = Modifier
        .fillMaxWidth(0.62f)
        .fillMaxHeight()
        .align(Alignment.CenterStart),
    )

    // Top Safe HUD Bar: Atmosphere & Settings (Left) | Compass (Center) | Weathered Field Book (Right!)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.statusBars)
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .align(Alignment.TopCenter),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      // Top-Left: Atmosphere quick toggle + Settings
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
          .clip(RoundedCornerShape(24.dp))
          .background(GlassSurface.copy(alpha = 0.62f))
          .border(0.8.dp, GlassBorder.copy(alpha = 0.25f), RoundedCornerShape(24.dp)),
      ) {
        IconButton(
          onClick = onCycleTime,
          modifier = Modifier.testTag("cycle_time_button"),
        ) {
          Icon(
            imageVector = timeIcon(state.timeOfDay),
            contentDescription = stringResource(R.string.action_cycle_time),
            tint = AmberBeacon,
            modifier = Modifier.size(21.dp),
          )
        }
        IconButton(
          onClick = { onOpenOverlay(ActiveOverlay.SETTINGS) },
          modifier = Modifier.testTag("settings_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Settings,
            contentDescription = stringResource(R.string.action_settings),
            tint = NordicMist,
            modifier = Modifier.size(21.dp),
          )
        }
      }

      // Top-Center: Minimal RDR-style compass strip
      RdrCompassStrip(
        state = state,
        modifier = Modifier
          .weight(1f)
          .padding(horizontal = 8.dp),
      )

      // Top-Right: Weathered Nordic Leather Field Journal Book button!
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(52.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(Color(0xFF101E2E))
          .border(1.2.dp, AmberBeacon.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
          .clickable { onOpenOverlay(ActiveOverlay.JOURNAL) }
          .testTag("journal_button"),
      ) {
        Image(
          painter = painterResource(id = R.drawable.ic_old_journal_1797886453254),
          contentDescription = stringResource(R.string.action_journal),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(11.dp)),
        )
        // Subtle tiny discovery progress badge tucked at bottom corner
        Text(
          text = "${state.discoveredCount}/${state.totalLandmarks}",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
          color = NordicMist,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .clip(RoundedCornerShape(topStart = 6.dp))
            .background(Color(0xCC0C1726))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        )
      }
    }

    // Unified discovery banner (region / wild dragon species / sky berry!)
    DiscoveryStoryBanner(
      banner = state.activeBanner,
      onDismiss = onDismissBanner,
      modifier = Modifier
        .align(Alignment.TopCenter)
        .windowInsetsPadding(WindowInsets.statusBars)
        .padding(top = 68.dp),
    )

    // Bottom-Left compact telemetry + active Sky Berry buff chip
    Column(
      modifier = Modifier
        .align(Alignment.BottomStart)
        .navigationBarsPadding()
        .padding(start = 20.dp, bottom = 22.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      val buff = state.activeBuff
      if (buff != null && state.activeBuffSec > 0) {
        val buffColor = if (buff == BuffType.BREATH) AmberBeacon else FrostTeal
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(GlassSurface.copy(alpha = 0.78f))
            .border(1.dp, buffColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
          Icon(Icons.Rounded.Bolt, contentDescription = null, tint = buffColor, modifier = Modifier.size(14.dp))
          Spacer(modifier = Modifier.width(3.dp))
          Text(
            text = "${buff.shortLabel} · ${state.activeBuffSec}s",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = buffColor,
          )
        }
      }
      if (state.isMounted) {
        Row(verticalAlignment = Alignment.Bottom) {
          Text(
            text = "${state.speedKmh}",
            style = MaterialTheme.typography.headlineMedium.copy(
              fontSize = 24.sp,
              color = if (state.diveFactor > 0.45f || state.activeBuff == BuffType.SPEED) AmberBeacon else NordicMist,
            ),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.hud_speed_unit),
            style = MaterialTheme.typography.labelSmall,
            color = NordicMistMuted,
            modifier = Modifier.padding(bottom = 3.dp),
          )
        }
        Text(
          text = "${state.altitudeM} ${stringResource(R.string.hud_alt_unit)}" +
            if (state.insideCave) "  ·  ${stringResource(R.string.cave_label)}" else "",
          style = MaterialTheme.typography.labelMedium,
          color = if (state.insideCave) FrostTeal else NordicMistMuted,
        )
      } else {
        Text(
          text = "Yürüyüş",
          style = MaterialTheme.typography.titleMedium,
          color = AmberBeacon,
        )
        val nearby = state.nearbyNpc
        Text(
          text = if (nearby != null) "${nearby.name} · ${nearby.role}" else "${state.altitudeM} ${stringResource(R.string.hud_alt_unit)}",
          style = MaterialTheme.typography.labelMedium,
          color = NordicMistMuted,
        )
      }
    }

    // Bottom-Right ergonomic controls (Mounted Flight vs On-Foot Exploration)
    Row(
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .navigationBarsPadding()
        .padding(end = 18.dp, bottom = 20.dp),
      verticalAlignment = Alignment.Bottom,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (state.isMounted) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          FlightCircleButton(
            icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
            label = "İn",
            accent = if (state.canDismount) AmberBeacon else NordicMistMuted,
            sizeDp = 52,
            cooldownRatio = 0f,
            testTag = "dismount_button",
            onTap = onDismount,
          )
          FlightCircleButton(
            icon = Icons.Rounded.LocalFireDepartment,
            label = stringResource(R.string.action_breath),
            accent = FrostTeal,
            sizeDp = 54,
            cooldownRatio = state.breathCooldownRatio,
            testTag = "breath_button",
            onTap = onBreath,
          )
        }
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          FlightHoldButton(
            icon = Icons.Rounded.KeyboardDoubleArrowDown,
            label = stringResource(R.string.action_dive),
            accent = AmberBeacon,
            sizeDp = 52,
            testTag = "dive_button",
            onHoldChange = onTuckChanged,
          )
          FlightCircleButton(
            icon = Icons.Rounded.Air,
            label = stringResource(R.string.action_flap),
            accent = AmberBeacon,
            sizeDp = 68,
            cooldownRatio = 0f,
            testTag = "flap_button",
            onTap = onFlap,
          )
        }
      } else {
        if (state.nearbyNpc != null) {
          FlightCircleButton(
            icon = Icons.Rounded.ChatBubbleOutline,
            label = "Konuş",
            accent = FrostTeal,
            sizeDp = 62,
            cooldownRatio = 0f,
            testTag = "talk_npc_button",
            onTap = onTalk,
          )
        }
        FlightCircleButton(
          icon = Icons.Rounded.FlightTakeoff,
          label = if (state.nearDragon) "Bin" else "Çağır",
          accent = AmberBeacon,
          sizeDp = 68,
          cooldownRatio = 0f,
          testTag = "mount_button",
          onTap = onMount,
        )
      }
    }

    // Minimal RDR-style NPC dialogue ribbon when speaking with villagers
    val talkingNpc = state.activeDialogueNpc
    if (talkingNpc != null) {
      val line = talkingNpc.lines.getOrNull(state.dialogueLineIndex) ?: talkingNpc.lines.first()
      val isLast = state.dialogueLineIndex + 1 >= talkingNpc.lines.size
      Column(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(start = 18.dp, end = 18.dp, bottom = 104.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(18.dp))
          .background(GlassSurface.copy(alpha = 0.92f))
          .border(1.dp, AmberBeacon.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
          .clickable { onAdvanceDialogue() }
          .padding(horizontal = 18.dp, vertical = 14.dp)
          .testTag("npc_dialogue_card"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "${talkingNpc.name.uppercase()}  ·  ${talkingNpc.role.uppercase()}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = AmberBeacon,
          )
          Text(
            text = if (isLast) "Kapat" else "Devam ▸",
            style = MaterialTheme.typography.labelSmall,
            color = NordicMistMuted,
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = "\"$line\"",
          style = MaterialTheme.typography.bodyLarge,
          color = NordicMist,
        )
      }
    }
  }
}

@Composable
private fun VirtualFlightStickSurface(
  showHint: Boolean,
  onSteer: (Float, Float) -> Unit,
  onRelease: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  val maxRadiusPx = with(density) { 64.dp.toPx() }
  var active by remember { mutableStateOf(false) }
  var origin by remember { mutableStateOf(Offset.Zero) }
  var thumb by remember { mutableStateOf(Offset.Zero) }

  Box(
    modifier = modifier
      .pointerInput(Unit) {
        detectDragGestures(
          onDragStart = { start ->
            active = true
            origin = start
            thumb = start
          },
          onDragEnd = {
            active = false
            onRelease()
          },
          onDragCancel = {
            active = false
            onRelease()
          },
          onDrag = { change, _ ->
            change.consume()
            val rawX = change.position.x - origin.x
            val rawY = change.position.y - origin.y
            val dist = hypot(rawX, rawY)
            val clampedX = if (dist > maxRadiusPx) rawX / dist * maxRadiusPx else rawX
            val clampedY = if (dist > maxRadiusPx) rawY / dist * maxRadiusPx else rawY
            thumb = Offset(origin.x + clampedX, origin.y + clampedY)
            val steerX = (clampedX / maxRadiusPx).coerceIn(-1f, 1f)
            val pitchY = (-clampedY / maxRadiusPx).coerceIn(-1f, 1f)
            onSteer(steerX, pitchY)
          },
        )
      },
  ) {
    if (active) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
          color = Color.White.copy(alpha = 0.22f),
          radius = maxRadiusPx,
          center = origin,
          style = Stroke(width = 2.4f),
        )
        drawCircle(
          color = AmberBeacon.copy(alpha = 0.14f),
          radius = maxRadiusPx,
          center = origin,
        )
        drawCircle(
          color = AmberBeacon.copy(alpha = 0.85f),
          radius = 22f,
          center = thumb,
        )
      }
    }

    AnimatedVisibility(
      visible = showHint && !active,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.BottomStart)
        .navigationBarsPadding()
        .padding(start = 20.dp, bottom = 92.dp),
    ) {
      Text(
        text = stringResource(R.string.control_hint),
        style = MaterialTheme.typography.labelMedium,
        color = NordicMist.copy(alpha = 0.78f),
        modifier = Modifier
          .clip(RoundedCornerShape(14.dp))
          .background(GlassSurface.copy(alpha = 0.56f))
          .padding(horizontal = 12.dp, vertical = 6.dp),
      )
    }
  }
}

@Composable
private fun FlightCircleButton(
  icon: ImageVector,
  label: String,
  accent: Color,
  sizeDp: Int,
  cooldownRatio: Float,
  testTag: String,
  onTap: () -> Unit,
) {
  var pressed by remember { mutableStateOf(false) }
  val scale by animateFloatAsState(
    targetValue = if (pressed) 0.90f else 1f,
    animationSpec = spring(stiffness = 500f),
    label = "btnScale",
  )

  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .size(sizeDp.dp)
        .scale(scale)
        .clip(CircleShape)
        .background(GlassSurface.copy(alpha = if (pressed) 0.90f else 0.66f))
        .border(1.4.dp, if (cooldownRatio > 0f) GlassBorder else accent.copy(alpha = 0.75f), CircleShape)
        .pointerInput(Unit) {
          detectTapGestures(
            onPress = {
              pressed = true
              onTap()
              tryAwaitRelease()
              pressed = false
            },
          )
        }
        .testTag(testTag),
    ) {
      if (cooldownRatio > 0.01f) {
        Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
          drawArc(
            color = accent.copy(alpha = 0.85f),
            startAngle = -90f,
            sweepAngle = 360f * (1f - cooldownRatio),
            useCenter = false,
            style = Stroke(width = 4f, cap = StrokeCap.Round),
          )
        }
      }
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (cooldownRatio > 0.05f) NordicMistMuted else accent,
        modifier = Modifier.size((sizeDp * 0.44f).dp),
      )
    }
    Spacer(modifier = Modifier.height(3.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = NordicMist.copy(alpha = 0.82f),
    )
  }
}

@Composable
private fun FlightHoldButton(
  icon: ImageVector,
  label: String,
  accent: Color,
  sizeDp: Int,
  testTag: String,
  onHoldChange: (Boolean) -> Unit,
) {
  var held by remember { mutableStateOf(false) }
  val scale by animateFloatAsState(
    targetValue = if (held) 0.90f else 1f,
    animationSpec = spring(stiffness = 500f),
    label = "holdScale",
  )

  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .size(sizeDp.dp)
        .scale(scale)
        .clip(CircleShape)
        .background(if (held) accent.copy(alpha = 0.30f) else GlassSurface.copy(alpha = 0.66f))
        .border(1.4.dp, if (held) accent else GlassBorder.copy(alpha = 0.5f), CircleShape)
        .pointerInput(Unit) {
          detectTapGestures(
            onPress = {
              held = true
              onHoldChange(true)
              tryAwaitRelease()
              held = false
              onHoldChange(false)
            },
          )
        }
        .testTag(testTag),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (held) accent else NordicMist,
        modifier = Modifier.size((sizeDp * 0.44f).dp),
      )
    }
    Spacer(modifier = Modifier.height(3.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = NordicMist.copy(alpha = 0.82f),
    )
  }
}

fun timeIcon(time: TimeOfDay): ImageVector = when (time) {
  TimeOfDay.GOLDEN -> Icons.Rounded.WbTwilight
  TimeOfDay.DAY -> Icons.Rounded.WbSunny
  TimeOfDay.DUSK -> Icons.Rounded.NightlightRound
  TimeOfDay.NIGHT -> Icons.Rounded.DarkMode
}
