package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.game.ActiveOverlay
import com.example.game.AudioCue
import com.example.game.FlightViewModel
import com.example.game.audio.SkarvikAudioEngine
import com.example.game.engine.DragonGLSurfaceView
import com.example.game.engine.DragonRenderer
import com.example.ui.theme.AmberBeacon
import com.example.ui.theme.NordicAbyss
import com.example.ui.theme.NordicMist
import com.example.ui.theme.NordicMistMuted

@Composable
fun SkarvikApp(vm: FlightViewModel = viewModel()) {
  val state by vm.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val audioEngine = remember { SkarvikAudioEngine() }

  val glView = remember {
    val renderer = DragonRenderer(
      context = context.applicationContext,
      onTelemetry = { telemetry ->
        audioEngine.updateEnvironment(
          isFlying = vm.uiState.value.isFlying,
          isMounted = telemetry.isMounted,
          isWalking = telemetry.isWalking,
          speedKmh = telemetry.speedKmh,
          altitudeM = telemetry.altitudeM,
          diveFactor = telemetry.diveFactor,
          insideCave = telemetry.insideCave,
        )
        vm.onTelemetry(telemetry) { cue ->
          when (cue) {
            AudioCue.DISCOVERY -> audioEngine.playDiscoveryFanfare()
            AudioCue.SPECIES -> audioEngine.playSpeciesSpotted()
            AudioCue.BERRY -> audioEngine.playBerryPickup()
          }
        }
      },
      onBump = { audioEngine.playBump() },
    )
    DragonGLSurfaceView(context, renderer)
  }

  // Push Compose UI preferences & state cleanly into the GL renderer & audio engine
  LaunchedEffect(
    state.isFlying,
    state.timeOfDay,
    state.discoveredIds,
    state.spottedSpeciesIds,
    state.invertY,
    state.cameraShake,
    state.soundEnabled,
  ) {
    glView.renderer.isFlying = state.isFlying
    glView.renderer.targetTimeOfDay = state.timeOfDay
    glView.renderer.discoveredIds = state.discoveredIds
    glView.renderer.spottedSpeciesIds = state.spottedSpeciesIds
    glView.renderer.physics.invertY = state.invertY
    glView.renderer.physics.cameraShakeEnabled = state.cameraShake
    audioEngine.enabled = state.soundEnabled
  }

  // Forward Android lifecycle cleanly to GLSurfaceView & procedural audio engine
  DisposableEffect(lifecycleOwner, glView, audioEngine) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          glView.onResume()
          audioEngine.start()
        }
        Lifecycle.Event.ON_PAUSE -> {
          glView.onPause()
          audioEngine.pause()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      audioEngine.release()
    }
  }

  BackHandler(enabled = state.activeOverlay != ActiveOverlay.NONE || state.activeDialogueNpc != null) {
    if (state.activeDialogueNpc != null) vm.closeDialogue() else vm.dismissOverlay()
  }

  val blackoutAlpha by animateFloatAsState(
    targetValue = if (state.blackoutActive) 1f else 0f,
    animationSpec = tween(durationMillis = 135),
    label = "mountBlackout",
  )

  Box(modifier = Modifier.fillMaxSize().background(NordicAbyss)) {
    // Full-bleed live 3D shader-pack world
    AndroidView(
      factory = { glView },
      modifier = Modifier.fillMaxSize(),
    )

    // Subtle atmospheric sun glare, cave vignette & speed lines
    AtmosphericScreenOverlay(state = state)

    // Live Cinematic Title Overlay floating directly over the orbiting dragon
    AnimatedVisibility(
      visible = !state.isFlying,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      TitleOverlay(
        discoveredCount = state.discoveredCount,
        onStartFlight = { vm.startFlight() },
      )
    }

    // Minimalist in-flight / on-foot HUD
    AnimatedVisibility(
      visible = state.isFlying && state.activeOverlay == ActiveOverlay.NONE,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      FlightHud(
        state = state,
        onSteer = { sx, py ->
          glView.renderer.physics.inputSteerX = sx
          glView.renderer.physics.inputPitchY = py
        },
        onTuckChanged = { tuck -> glView.renderer.physics.inputTuck = tuck },
        onFlap = {
          glView.renderer.physics.requestFlap()
          audioEngine.playWingFlap()
        },
        onBreath = {
          if (glView.renderer.physics.breathCooldown <= 0f) {
            audioEngine.playBreathBlast()
          }
          glView.renderer.physics.requestBreath()
        },
        onDismount = {
          if (glView.renderer.physics.canDismountHere()) {
            audioEngine.playMountToggle(mounting = false)
            vm.triggerBlackoutTransition { glView.renderer.physics.requestDismount() }
          } else {
            vm.showLandHint()
          }
        },
        onMount = {
          audioEngine.playMountToggle(mounting = true)
          vm.triggerBlackoutTransition { glView.renderer.physics.requestMount() }
        },
        onTalk = {
          val npc = state.nearbyNpc
          if (npc != null) {
            audioEngine.playDialogueTick()
            vm.openDialogue(npc)
          }
        },
        onAdvanceDialogue = {
          audioEngine.playDialogueTick()
          vm.advanceDialogue()
        },
        onCycleTime = { vm.cycleTimeOfDay() },
        onOpenOverlay = { vm.openOverlay(it) },
        onDismissBanner = { vm.dismissBanner() },
        onFirstSteer = { vm.markSteerUsed() },
      )
    }

    // Weathered Parchment Field Journal Book (Map, Dragon Bestiary Sketches, Regions)
    AnimatedVisibility(
      visible = state.activeOverlay == ActiveOverlay.JOURNAL,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      FieldJournalBookOverlay(
        state = state,
        onSelectTab = { vm.setJournalTab(it) },
        onFlyToLandmark = { lm ->
          glView.renderer.physics.requestTeleport(lm)
          vm.dismissOverlay()
        },
        onClose = { vm.dismissOverlay() },
      )
    }

    // Settings Overlay
    AnimatedVisibility(
      visible = state.activeOverlay == ActiveOverlay.SETTINGS,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      SettingsOverlay(
        state = state,
        onSelectTime = { vm.setTimeOfDay(it) },
        onInvertYChange = { vm.setInvertY(it) },
        onCameraShakeChange = { vm.setCameraShake(it) },
        onSoundEnabledChange = { vm.setSoundEnabled(it) },
        onReturnHome = {
          glView.renderer.physics.resetToHarbor()
          vm.dismissOverlay()
        },
        onResetJourney = {
          vm.resetJourney()
          vm.dismissOverlay()
        },
        onClose = { vm.dismissOverlay() },
      )
    }

    // Instant crisp millisecond blackout curtain for mount/dismount transitions
    if (blackoutAlpha > 0.01f) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = blackoutAlpha)),
      )
    }
  }
}

@Composable
private fun TitleOverlay(
  discoveredCount: Int,
  onStartFlight: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(
          colors = listOf(
            Color(0x66060D16),
            Color.Transparent,
            Color.Transparent,
            Color(0x88060D16),
          ),
        ),
      )
      .statusBarsPadding()
      .navigationBarsPadding()
      .padding(horizontal = 24.dp, vertical = 42.dp),
  ) {
    Column(
      modifier = Modifier.align(Alignment.TopCenter).padding(top = 28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = stringResource(R.string.title_subtitle),
        style = MaterialTheme.typography.labelLarge,
        color = AmberBeacon,
        letterSpacing = 4.sp,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = stringResource(R.string.app_name).uppercase(),
        style = MaterialTheme.typography.displayLarge,
        color = NordicMist,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(10.dp))
      Box(
        modifier = Modifier
          .width(72.dp)
          .height(1.5.dp)
          .background(AmberBeacon.copy(alpha = 0.72f)),
      )
    }

    Column(
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Button(
        onClick = onStartFlight,
        shape = RoundedCornerShape(30.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = AmberBeacon,
          contentColor = NordicAbyss,
        ),
        modifier = Modifier
          .height(56.dp)
          .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(30.dp))
          .testTag("start_flight_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.FlightTakeoff,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = stringResource(
            if (discoveredCount > 0) R.string.action_continue_flight else R.string.action_start_flight
          ),
          style = MaterialTheme.typography.labelLarge,
          modifier = Modifier.padding(end = 6.dp),
        )
      }
      Text(
        text = stringResource(R.string.control_hint),
        style = MaterialTheme.typography.labelMedium,
        color = NordicMistMuted.copy(alpha = 0.85f),
      )
    }
  }
}
