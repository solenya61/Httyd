package com.example.game

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.game.engine.FlightTelemetry
import com.example.game.world.BuffType
import com.example.game.world.FieldCatalog
import com.example.game.world.Landmark
import com.example.game.world.NpcCharacter
import com.example.game.world.SkarvikLandmarks
import com.example.game.world.TimeOfDay
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ActiveOverlay { NONE, JOURNAL, SETTINGS }
enum class JournalTab { MAP, DRAGONS, REGIONS }
enum class AudioCue { DISCOVERY, SPECIES, BERRY }

data class FieldBannerData(
  val eyebrow: String,
  val title: String,
  val body: String,
  val isTeal: Boolean = false,
)

data class FlightUiState(
  val isFlying: Boolean = false,
  val isMounted: Boolean = true,
  val canDismount: Boolean = false,
  val nearDragon: Boolean = true,
  val nearbyNpc: NpcCharacter? = null,
  val activeDialogueNpc: NpcCharacter? = null,
  val dialogueLineIndex: Int = 0,
  val blackoutActive: Boolean = false,
  val activeOverlay: ActiveOverlay = ActiveOverlay.NONE,
  val journalTab: JournalTab = JournalTab.MAP,
  val timeOfDay: TimeOfDay = TimeOfDay.GOLDEN,
  val discoveredIds: Set<String> = emptySet(),
  val spottedSpeciesIds: Set<String> = emptySet(),
  val discoveredBerryIds: Set<String> = emptySet(),
  val activeBanner: FieldBannerData? = null,
  val activeBuff: BuffType? = null,
  val activeBuffSec: Int = 0,
  val invertY: Boolean = false,
  val cameraShake: Boolean = true,
  val soundEnabled: Boolean = true,
  val hasUsedSteer: Boolean = false,
  val speedKmh: Int = 108,
  val altitudeM: Int = 48,
  val headingDeg: Float = 0f,
  val dragonX: Float = 0f,
  val dragonY: Float = 48f,
  val dragonZ: Float = 148f,
  val diveFactor: Float = 0f,
  val breathCooldownRatio: Float = 0f,
  val sunScreenX: Float = 0.7f,
  val sunScreenY: Float = 0.25f,
  val sunVisible: Float = 0.45f,
  val insideCave: Boolean = false,
) {
  val discoveredCount: Int get() = discoveredIds.size
  val totalLandmarks: Int get() = SkarvikLandmarks.ALL.size
  val spottedSpeciesCount: Int get() = spottedSpeciesIds.size
  val totalSpecies: Int get() = FieldCatalog.SPECIES.size
}

class FlightViewModel(application: Application) : AndroidViewModel(application) {
  private val prefs = application.getSharedPreferences("skarvik_prefs", Context.MODE_PRIVATE)
  private val _uiState = MutableStateFlow(loadInitialState())
  val uiState: StateFlow<FlightUiState> = _uiState.asStateFlow()

  private var bannerJob: Job? = null

  private fun loadInitialState(): FlightUiState {
    val savedIds = prefs.getStringSet("discovered_ids", emptySet())?.toSet() ?: emptySet()
    val savedSpecies = prefs.getStringSet("spotted_species", emptySet())?.toSet() ?: emptySet()
    val savedBerries = prefs.getStringSet("discovered_berries", emptySet())?.toSet() ?: emptySet()
    val savedTimeName = prefs.getString("time_of_day", TimeOfDay.GOLDEN.name)
    val time = TimeOfDay.entries.firstOrNull { it.name == savedTimeName } ?: TimeOfDay.GOLDEN
    val invert = prefs.getBoolean("invert_y", false)
    val shake = prefs.getBoolean("camera_shake", true)
    val sound = prefs.getBoolean("sound_enabled", true)
    return FlightUiState(
      timeOfDay = time,
      discoveredIds = savedIds,
      spottedSpeciesIds = savedSpecies,
      discoveredBerryIds = savedBerries,
      invertY = invert,
      cameraShake = shake,
      soundEnabled = sound,
    )
  }

  private fun persist() {
    val s = _uiState.value
    prefs.edit()
      .putStringSet("discovered_ids", s.discoveredIds)
      .putStringSet("spotted_species", s.spottedSpeciesIds)
      .putStringSet("discovered_berries", s.discoveredBerryIds)
      .putString("time_of_day", s.timeOfDay.name)
      .putBoolean("invert_y", s.invertY)
      .putBoolean("camera_shake", s.cameraShake)
      .putBoolean("sound_enabled", s.soundEnabled)
      .apply()
  }

  fun startFlight() {
    _uiState.update { it.copy(isFlying = true, activeOverlay = ActiveOverlay.NONE) }
  }

  fun openOverlay(overlay: ActiveOverlay) {
    _uiState.update { it.copy(activeOverlay = overlay) }
  }

  fun setJournalTab(tab: JournalTab) {
    _uiState.update { it.copy(journalTab = tab) }
  }

  fun dismissOverlay() {
    _uiState.update { it.copy(activeOverlay = ActiveOverlay.NONE) }
  }

  fun markSteerUsed() {
    if (!_uiState.value.hasUsedSteer) {
      _uiState.update { it.copy(hasUsedSteer = true) }
    }
  }

  fun cycleTimeOfDay() {
    _uiState.update { it.copy(timeOfDay = it.timeOfDay.next()) }
    persist()
  }

  fun setTimeOfDay(time: TimeOfDay) {
    _uiState.update { it.copy(timeOfDay = time) }
    persist()
  }

  fun setInvertY(invert: Boolean) {
    _uiState.update { it.copy(invertY = invert) }
    persist()
  }

  fun setCameraShake(enabled: Boolean) {
    _uiState.update { it.copy(cameraShake = enabled) }
    persist()
  }

  fun setSoundEnabled(enabled: Boolean) {
    _uiState.update { it.copy(soundEnabled = enabled) }
    persist()
  }

  fun resetJourney() {
    _uiState.update {
      it.copy(
        discoveredIds = emptySet(),
        spottedSpeciesIds = emptySet(),
        discoveredBerryIds = emptySet(),
        activeBanner = null,
      )
    }
    persist()
  }

  fun dismissBanner() {
    bannerJob?.cancel()
    _uiState.update { it.copy(activeBanner = null) }
  }

  /**
   * Classic instant blackout-fade transition for seamless dismount/mount without needing animations!
   */
  fun triggerBlackoutTransition(action: () -> Unit) {
    viewModelScope.launch {
      _uiState.update { it.copy(blackoutActive = true, activeDialogueNpc = null) }
      delay(150L)
      action()
      delay(140L)
      _uiState.update { it.copy(blackoutActive = false) }
    }
  }

  fun showLandHint() {
    showBanner(
      FieldBannerData(
        eyebrow = "İNİŞ",
        title = "İnmek için bir adaya yaklaş",
        body = "Denizin ortasına inemezsin. Liman, Kızıl Koy, Fener veya herhangi bir kıyı düzlüğünün üzerinde tekrar dene.",
      )
    )
  }

  fun openDialogue(npc: NpcCharacter) {
    _uiState.update { it.copy(activeDialogueNpc = npc, dialogueLineIndex = 0) }
  }

  fun advanceDialogue() {
    _uiState.update { s ->
      val npc = s.activeDialogueNpc ?: return@update s
      if (s.dialogueLineIndex + 1 < npc.lines.size) {
        s.copy(dialogueLineIndex = s.dialogueLineIndex + 1)
      } else {
        s.copy(activeDialogueNpc = null, dialogueLineIndex = 0)
      }
    }
  }

  fun closeDialogue() {
    _uiState.update { it.copy(activeDialogueNpc = null, dialogueLineIndex = 0) }
  }

  fun onTelemetry(t: FlightTelemetry, onCue: ((AudioCue) -> Unit)? = null) {
    var pendingBanner: FieldBannerData? = null
    var pendingCue: AudioCue? = null
    var shouldPersist = false

    _uiState.update { s ->
      var dIds = s.discoveredIds
      var spIds = s.spottedSpeciesIds
      var bIds = s.discoveredBerryIds

      val newLm: Landmark? = t.newlyDiscovered
      if (newLm != null && newLm.id !in dIds) {
        dIds = dIds + newLm.id
        shouldPersist = true
        pendingCue = AudioCue.DISCOVERY
        pendingBanner = FieldBannerData(
          eyebrow = "${newLm.chapterLabel}  ·  YENİ BÖLGE KEŞFEDİLDİ",
          title = newLm.title,
          body = newLm.storyText,
          isTeal = newLm.isCave,
        )
      }

      val newSp = t.newlySpottedSpecies
      if (newSp != null && newSp.id !in spIds) {
        spIds = spIds + newSp.id
        shouldPersist = true
        if (pendingCue == null) pendingCue = AudioCue.SPECIES
        pendingBanner = FieldBannerData(
          eyebrow = "SAHA DEFTERİ  ·  YENİ TÜR GÖZLEMLENDİ",
          title = newSp.name,
          body = "${newSp.regionName} — Sevdiği: ${newSp.favoriteFood}",
          isTeal = true,
        )
      }

      val berry = t.newlyCollectedBerry
      if (berry != null) {
        if (berry.id !in bIds) {
          bIds = bIds + berry.id
          shouldPersist = true
        }
        pendingCue = AudioCue.BERRY
        pendingBanner = FieldBannerData(
          eyebrow = "${berry.regionName.uppercase()}  ·  ${berry.buffType.shortLabel.uppercase()}",
          title = berry.name,
          body = "${berry.buffType.title} aktif! Gökyüzündeki etkisini 25 saniye hissedersin.",
          isTeal = berry.buffType != BuffType.BREATH,
        )
      }

      s.copy(
        isMounted = t.isMounted,
        canDismount = t.canDismount,
        nearDragon = t.nearDragon,
        nearbyNpc = t.nearbyNpc,
        speedKmh = t.speedKmh,
        altitudeM = t.altitudeM,
        headingDeg = t.headingDeg,
        dragonX = t.dragonX,
        dragonY = t.dragonY,
        dragonZ = t.dragonZ,
        diveFactor = t.diveFactor,
        breathCooldownRatio = t.breathCooldownRatio,
        sunScreenX = t.sunScreenX,
        sunScreenY = t.sunScreenY,
        sunVisible = t.sunVisible,
        insideCave = t.insideCave,
        activeBuff = t.activeBuff,
        activeBuffSec = t.activeBuffSec,
        discoveredIds = dIds,
        spottedSpeciesIds = spIds,
        discoveredBerryIds = bIds,
      )
    }

    if (shouldPersist) persist()
    pendingCue?.let { onCue?.invoke(it) }
    val banner = pendingBanner
    if (banner != null) showBanner(banner)
  }

  private fun showBanner(data: FieldBannerData) {
    bannerJob?.cancel()
    _uiState.update { it.copy(activeBanner = data) }
    bannerJob = viewModelScope.launch {
      delay(6500L)
      _uiState.update { cur -> if (cur.activeBanner == data) cur.copy(activeBanner = null) else cur }
    }
  }
}
