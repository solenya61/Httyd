package com.example.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure Kotlin real-time procedural audio engine for Skarvik.
 * Synthesizes dynamic Nordic wind, ocean surf, cave resonance, wing flaps,
 * plasma breath, footsteps, berry chimes, and discovery fanfares using AudioTrack
 * with zero bundled audio files and zero extra permissions.
 */
class SkarvikAudioEngine {
  companion object {
    private const val TAG = "SkarvikAudio"
    private const val SAMPLE_RATE = 22050
    private const val BUFFER_FRAMES = 512
    private const val MAX_VOICES = 14
    private const val TWO_PI = (2.0 * PI).toFloat()

    private const val VOICE_FLAP = 1
    private const val VOICE_BREATH = 2
    private const val VOICE_TONE = 3
    private const val VOICE_STEP = 4
    private const val VOICE_MOUNT = 5
    private const val VOICE_BUMP = 6
  }

  private class Voice {
    var active = false
    var kind = 0
    var age = 0f
    var duration = 0.5f
    var delay = 0f
    var freqStart = 220f
    var freqEnd = 220f
    var gain = 0.3f
    var phase = 0f
    var filterState = 0f
  }

  @Volatile var enabled = true
    set(value) {
      field = value
      if (!value) clearVoices()
    }

  // Smooth target flight/environment parameters updated from the game loop
  @Volatile private var targetWind = 0.18f
  @Volatile private var targetOcean = 0.25f
  @Volatile private var targetCave = 0f
  @Volatile private var targetDive = 0f
  @Volatile private var targetWalking = false
  @Volatile private var targetFlying = false

  private val running = AtomicBoolean(false)
  private var thread: Thread? = null
  private var audioTrack: AudioTrack? = null

  private val voiceLock = Any()
  private val voices = Array(MAX_VOICES) { Voice() }

  // Deterministic fast LCG noise state (zero GC)
  private var rngState = 0x5EEDBEEF.toInt()
  private var lastBumpMs = 0L

  fun updateEnvironment(
    isFlying: Boolean,
    isMounted: Boolean,
    isWalking: Boolean,
    speedKmh: Int,
    altitudeM: Int,
    diveFactor: Float,
    insideCave: Boolean,
  ) {
    targetFlying = isFlying
    targetWalking = isFlying && !isMounted && isWalking
    targetDive = diveFactor.coerceIn(0f, 1f)
    targetCave = if (insideCave) 1f else 0f

    if (!isFlying) {
      // Serene cinematic breeze on the title screen
      targetWind = 0.24f
      targetOcean = 0.30f
    } else if (!isMounted) {
      // Soft coastal wind + gentle waves while exploring settlements on foot
      targetWind = 0.16f
      targetOcean = (0.42f - (altitudeM / 120f) * 0.25f).coerceIn(0.14f, 0.45f)
    } else {
      val speedNorm = (speedKmh / 240f).coerceIn(0f, 1f)
      val altNorm = (altitudeM / 150f).coerceIn(0f, 1f)
      targetWind = (0.20f + speedNorm * 0.65f + targetDive * 0.35f + altNorm * 0.16f).coerceIn(0.18f, 1f)
      targetOcean = ((1f - altNorm) * 0.48f).coerceIn(0.05f, 0.48f)
    }
  }

  fun playWingFlap() {
    if (!enabled) return
    spawnVoice(VOICE_FLAP, duration = 0.44f, delay = 0f, freqStart = 88f, freqEnd = 38f, gain = 0.44f)
  }

  fun playBreathBlast() {
    if (!enabled) return
    spawnVoice(VOICE_BREATH, duration = 0.92f, delay = 0f, freqStart = 540f, freqEnd = 92f, gain = 0.42f)
    spawnVoice(VOICE_TONE, duration = 0.48f, delay = 0f, freqStart = 122f, freqEnd = 58f, gain = 0.28f)
  }

  fun playMountToggle(mounting: Boolean) {
    if (!enabled) return
    if (mounting) {
      spawnVoice(VOICE_MOUNT, duration = 0.42f, delay = 0f, freqStart = 140f, freqEnd = 380f, gain = 0.28f)
      spawnVoice(VOICE_FLAP, duration = 0.46f, delay = 0.08f, freqStart = 96f, freqEnd = 42f, gain = 0.32f)
    } else {
      spawnVoice(VOICE_MOUNT, duration = 0.34f, delay = 0f, freqStart = 320f, freqEnd = 110f, gain = 0.24f)
    }
  }

  fun playBerryPickup() {
    if (!enabled) return
    // Nordic crystalline D-major pentatonic shimmer
    val notes = floatArrayOf(587.33f, 739.99f, 880.0f, 1174.66f)
    for (i in notes.indices) {
      spawnVoice(VOICE_TONE, duration = 0.55f, delay = i * 0.065f, freqStart = notes[i], freqEnd = notes[i] * 1.008f, gain = 0.14f)
    }
  }

  fun playSpeciesSpotted() {
    if (!enabled) return
    spawnVoice(VOICE_TONE, duration = 0.65f, delay = 0f, freqStart = 659.25f, freqEnd = 659.25f, gain = 0.13f)
    spawnVoice(VOICE_TONE, duration = 0.95f, delay = 0.14f, freqStart = 987.77f, freqEnd = 987.77f, gain = 0.14f)
  }

  fun playDiscoveryFanfare() {
    if (!enabled) return
    // Warm majestic open-fifth Nordic discovery chord (D3 - A3 - D4 - F#4)
    val freqs = floatArrayOf(146.83f, 220.0f, 293.66f, 369.99f)
    val delays = floatArrayOf(0f, 0.08f, 0.18f, 0.30f)
    val gains = floatArrayOf(0.18f, 0.15f, 0.14f, 0.11f)
    for (i in freqs.indices) {
      spawnVoice(VOICE_TONE, duration = 1.65f, delay = delays[i], freqStart = freqs[i], freqEnd = freqs[i], gain = gains[i])
    }
  }

  fun playDialogueTick() {
    if (!enabled) return
    spawnVoice(VOICE_TONE, duration = 0.09f, delay = 0f, freqStart = 420f, freqEnd = 260f, gain = 0.12f)
  }

  fun playBump() {
    if (!enabled) return
    val now = System.currentTimeMillis()
    if (now - lastBumpMs < 380L) return
    lastBumpMs = now
    spawnVoice(VOICE_BUMP, duration = 0.22f, delay = 0f, freqStart = 120f, freqEnd = 48f, gain = 0.26f)
  }

  private fun clearVoices() {
    synchronized(voiceLock) {
      for (v in voices) v.active = false
    }
  }

  private fun spawnVoice(
    kind: Int,
    duration: Float,
    delay: Float,
    freqStart: Float,
    freqEnd: Float,
    gain: Float,
  ) {
    synchronized(voiceLock) {
      val slot = voices.firstOrNull { !it.active } ?: voices.maxByOrNull { it.age / it.duration.coerceAtLeast(0.01f) } ?: return
      slot.active = true
      slot.kind = kind
      slot.age = 0f
      slot.duration = duration
      slot.delay = delay
      slot.freqStart = freqStart
      slot.freqEnd = freqEnd
      slot.gain = gain
      slot.phase = 0f
      slot.filterState = 0f
    }
  }

  fun start() {
    if (running.getAndSet(true)) return
    val worker = Thread({ renderLoop() }, "SkarvikAudioThread").apply {
      isDaemon = true
      priority = Thread.MAX_PRIORITY - 1
    }
    thread = worker
    worker.start()
  }

  fun pause() {
    running.set(false)
    val t = thread
    thread = null
    if (t != null && t !== Thread.currentThread()) {
      try {
        t.join(250L)
      } catch (_: InterruptedException) {
      }
    }
    releaseTrack()
  }

  fun release() {
    pause()
    clearVoices()
  }

  private fun releaseTrack() {
    try {
      audioTrack?.pause()
      audioTrack?.flush()
      audioTrack?.release()
    } catch (_: Throwable) {
    } finally {
      audioTrack = null
    }
  }

  private fun nextNoise(): Float {
    rngState = rngState * 1664525 + 1013904223
    return (rngState ushr 16) / 32768f - 1f
  }

  private fun renderLoop() {
    val minBuf = AudioTrack.getMinBufferSize(
      SAMPLE_RATE,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(BUFFER_FRAMES * 4)

    val track = try {
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        )
        .setBufferSizeInBytes(minBuf)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()
    } catch (t: Throwable) {
      Log.w(TAG, "Unable to create AudioTrack", t)
      running.set(false)
      return
    }

    audioTrack = track
    try {
      track.play()
    } catch (t: Throwable) {
      Log.w(TAG, "AudioTrack.play failed", t)
      releaseTrack()
      running.set(false)
      return
    }

    val pcm = ShortArray(BUFFER_FRAMES)
    val dt = 1f / SAMPLE_RATE

    // Continuous DSP filter states
    var windCur = 0.2f
    var oceanCur = 0.25f
    var caveCur = 0f
    var diveCur = 0f
    var windLp1 = 0f
    var windLp2 = 0f
    var oceanLp = 0f
    var oceanLfoPhase = 0f
    var windLfoPhase = 0f
    var caveHumPhase1 = 0f
    var caveHumPhase2 = 0f
    var stepTimer = 0f

    while (running.get()) {
      if (!enabled) {
        pcm.fill(0)
        try {
          track.write(pcm, 0, pcm.size)
        } catch (_: Throwable) {
          break
        }
        continue
      }

      val masterVol = if (targetFlying) 0.56f else 0.34f
      val smooth = 0.0005f

      synchronized(voiceLock) {
        for (i in 0 until BUFFER_FRAMES) {
          windCur += (targetWind - windCur) * smooth
          oceanCur += (targetOcean - oceanCur) * smooth
          caveCur += (targetCave - caveCur) * 0.0008f
          diveCur += (targetDive - diveCur) * 0.0012f

          // Rhythmic soft footsteps on turf/gravel when walking on foot
          if (targetWalking) {
            stepTimer += dt
            if (stepTimer >= 0.38f) {
              stepTimer = 0f
              val s = voices.firstOrNull { !it.active }
              if (s != null) {
                s.active = true
                s.kind = VOICE_STEP
                s.age = 0f
                s.duration = 0.11f
                s.delay = 0f
                s.freqStart = 110f + (nextNoise() * 22f)
                s.freqEnd = 52f
                s.gain = 0.22f
                s.phase = 0f
                s.filterState = 0f
              }
            }
          } else {
            stepTimer = 0.28f
          }

          val rawN = nextNoise()

          // 1) Dynamic Nordic Wind (two-stage lowpass with gentle gusting LFO)
          windLfoPhase += 0.23f * TWO_PI * dt
          if (windLfoPhase > TWO_PI) windLfoPhase -= TWO_PI
          val gust = 0.78f + 0.22f * sin(windLfoPhase)
          val windCutoff = (0.045f + windCur * 0.18f + diveCur * 0.16f - caveCur * 0.04f).coerceIn(0.025f, 0.38f)
          windLp1 += (rawN - windLp1) * windCutoff
          windLp2 += (windLp1 - windLp2) * (windCutoff * 0.72f)
          val windOut = windLp2 * (0.08f + windCur * 0.32f + diveCur * 0.18f) * gust

          // 2) Rolling Ocean Surf (slow breathing brown-filtered noise)
          oceanLfoPhase += 0.14f * TWO_PI * dt
          if (oceanLfoPhase > TWO_PI) oceanLfoPhase -= TWO_PI
          val waveSwell = 0.55f + 0.45f * sin(oceanLfoPhase)
          oceanLp += (rawN - oceanLp) * 0.024f
          val oceanOut = oceanLp * oceanCur * 0.46f * waveSwell * (1f - caveCur * 0.5f)

          // 3) Subtle mystical crystal cave drone (soft A2 + E3 fifth)
          var caveOut = 0f
          if (caveCur > 0.01f) {
            caveHumPhase1 += 110f * TWO_PI * dt
            caveHumPhase2 += 164.81f * TWO_PI * dt
            if (caveHumPhase1 > TWO_PI) caveHumPhase1 -= TWO_PI
            if (caveHumPhase2 > TWO_PI) caveHumPhase2 -= TWO_PI
            val shimmer = 0.65f + 0.35f * sin(windLfoPhase * 3.1f)
            caveOut = (sin(caveHumPhase1) * 0.045f + sin(caveHumPhase2) * 0.028f) * caveCur * shimmer
          }

          // 4) Active One-Shot Voices
          var voiceOut = 0f
          for (v in voices) {
            if (!v.active) continue
            if (v.delay > 0f) {
              v.delay -= dt
              continue
            }
            v.age += dt
            if (v.age >= v.duration) {
              v.active = false
              continue
            }
            val p = v.age / v.duration
            val freq = v.freqStart + (v.freqEnd - v.freqStart) * p
            v.phase += freq * TWO_PI * dt
            if (v.phase > TWO_PI) v.phase -= TWO_PI

            val sample = when (v.kind) {
              VOICE_FLAP -> {
                // Deep aerodynamic air-push thump + sweeping rush
                val env = sin(p * PI.toFloat()) * (1f - p * 0.45f)
                val rushAlpha = (0.04f + sin(p * PI.toFloat()) * 0.16f).coerceIn(0.03f, 0.25f)
                v.filterState += (rawN - v.filterState) * rushAlpha
                val thump = sin(v.phase) * (1f - p) * 0.55f
                (v.filterState * 1.15f + thump) * env * v.gain
              }

              VOICE_BREATH -> {
                // Plasma crackle + roaring electric descent
                val attack = (p / 0.06f).coerceAtMost(1f)
                val env = attack * (1f - p) * (1f - p * 0.35f)
                v.filterState += (rawN - v.filterState) * (0.35f - p * 0.22f)
                val crack = sin(v.phase) * 0.42f + sin(v.phase * 2.03f) * 0.22f
                (v.filterState * 0.95f + crack) * env * v.gain
              }

              VOICE_TONE -> {
                // Warm bell/chime/chord envelope
                val attack = (p / 0.05f).coerceAtMost(1f)
                val decay = (1f - p) * (1f - p * 0.25f)
                (sin(v.phase) * 0.78f + sin(v.phase * 2f) * 0.18f + sin(v.phase * 3f) * 0.06f) * attack * decay * v.gain
              }

              VOICE_STEP -> {
                val env = (1f - p) * (1f - p)
                v.filterState += (rawN - v.filterState) * 0.18f
                (v.filterState * 0.85f + sin(v.phase) * 0.4f) * env * v.gain
              }

              VOICE_MOUNT -> {
                val env = sin(p * PI.toFloat())
                v.filterState += (rawN - v.filterState) * 0.11f
                (v.filterState * 0.7f + sin(v.phase) * 0.3f) * env * v.gain
              }

              VOICE_BUMP -> {
                val env = (1f - p) * (1f - p)
                v.filterState += (rawN - v.filterState) * 0.12f
                (sin(v.phase) * 0.65f + v.filterState * 0.5f) * env * v.gain
              }

              else -> 0f
            }
            voiceOut += sample
          }

          val mixed = tanh(((windOut + oceanOut + caveOut + voiceOut) * masterVol).toDouble()).toFloat()
          pcm[i] = (mixed * 32000f).toInt().coerceIn(-32767, 32767).toShort()
        }
      }

      try {
        track.write(pcm, 0, pcm.size)
      } catch (_: Throwable) {
        break
      }
    }

    releaseTrack()
  }
}
