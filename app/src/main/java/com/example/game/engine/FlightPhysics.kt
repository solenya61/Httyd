package com.example.game.engine

import com.example.game.world.BuffType
import com.example.game.world.FieldCatalog
import com.example.game.world.Landmark
import com.example.game.world.NpcCharacter
import com.example.game.world.SkarvikLandmarks
import com.example.game.world.SkyBerry
import com.example.game.world.WorldSettlements
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class BreathBolt(
  var x: Float,
  var y: Float,
  var z: Float,
  var vx: Float,
  var vy: Float,
  var vz: Float,
  var life: Float,
  var maxLife: Float,
)

class FlightPhysics(private val world: ArchipelagoWorld) {
  // Mount state
  @Volatile var isMounted = true

  // Dragon world state
  var posX = 0f
  var posY = 48f
  var posZ = 148f
  var yawDeg = 0f
  var pitchDeg = -4f
  var rollDeg = 0f
  var speed = 34f

  // On-foot rider world state (active when !isMounted)
  var playerX = -24f
  var playerY = 28f
  var playerZ = 48f
  var playerYawDeg = 0f
  var walkBobPhase = 0f
  var isWalking = false

  // Animation states
  var wingAngleDeg = 8f
  var wingSweepDeg = 0f
  var flapPhase = 0f
  var flapImpulse = 0f
  var tailWavePhase = 0f
  var emissivePulse = 0f
  var skimIntensity = 0f
  var shakeIntensity = 0f
  var diveFactor = 0f
  var breathCooldown = 0f
  var camRollDeg = 0f

  // Active Sky Berry Buff state
  var activeBuff: BuffType? = null
  var activeBuffTimer = 0f
  val berryRespawnTimers = FloatArray(FieldCatalog.BERRIES.size)

  // Camera spring state
  var camX = 0f
  var camY = 54f
  var camZ = 166f
  var camLookX = 0f
  var camLookY = 48f
  var camLookZ = 128f
  var currentFov = 58f
  private val slopeNormal = FloatArray(3)

  // Active controls
  @Volatile var inputSteerX = 0f
  @Volatile var inputPitchY = 0f
  @Volatile var inputTuck = false
  @Volatile var invertY = false
  @Volatile var cameraShakeEnabled = true

  @Volatile private var pendingFlap = false
  @Volatile private var pendingBreath = false
  @Volatile private var pendingTeleport: Landmark? = null
  @Volatile private var pendingDismount = false
  @Volatile private var pendingMount = false

  val activeBolts = ArrayList<BreathBolt>()
  val forwardVec = FloatArray(3)
  var activeLightX = 0f
  var activeLightY = 20f
  var activeLightZ = 0f
  var activeLightR = 1.0f
  var activeLightG = 0.65f
  var activeLightB = 0.28f
  var activeLightIntensity = 0f

  private var titleOrbitTime = 0f

  fun requestFlap() { pendingFlap = true }
  fun requestBreath() { pendingBreath = true }
  fun requestTeleport(landmark: Landmark) { pendingTeleport = landmark }
  fun requestDismount() { pendingDismount = true }
  fun requestMount() { pendingMount = true }

  fun activePosX(): Float = if (isMounted) posX else playerX
  fun activePosY(): Float = if (isMounted) posY else playerY
  fun activePosZ(): Float = if (isMounted) posZ else playerZ
  fun activeHeadingDeg(): Float {
    val yaw = if (isMounted) yawDeg else playerYawDeg
    return ((360f - yaw) % 360f + 360f) % 360f
  }

  /**
   * Finds safe nearby land beneath dragon so dismount works smoothly anywhere near islands/settlements.
   */
  fun canDismountHere(): Boolean {
    if (!isMounted) return false
    val groundY = world.sampleRawIslandHeight(posX, posZ)
    return groundY > 2.2f
  }

  fun findNearbyNpc(): NpcCharacter? {
    if (isMounted) return null
    for (npc in WorldSettlements.NPCS) {
      val dx = playerX - npc.x
      val dz = playerZ - npc.z
      if (dx * dx + dz * dz < 11.5f * 11.5f) return npc
    }
    return null
  }

  fun isNearDragon(): Boolean {
    val dx = playerX - posX
    val dz = playerZ - posZ
    return dx * dx + dz * dz < 22f * 22f
  }

  fun resetToHarbor() {
    isMounted = true
    posX = 0f; posY = 48f; posZ = 148f
    yawDeg = 0f; pitchDeg = -4f; rollDeg = 0f
    speed = 34f
    camX = 0f; camY = 54f; camZ = 166f
    camRollDeg = 0f
    activeBolts.clear()
  }

  private fun performInstantDismount() {
    val groundY = world.sampleRawIslandHeight(posX, posZ).coerceAtLeast(2.5f)
    posY = groundY + 1.15f
    pitchDeg = 0f
    rollDeg = 0f
    speed = 0f
    diveFactor = 0f
    wingAngleDeg = -8f
    wingSweepDeg = 12f
    inputTuck = false

    val yawRad = yawDeg * Math3D.DEG_TO_RAD
    val sideX = -cos(yawRad)
    val sideZ = sin(yawRad)
    playerX = posX + sideX * 4.4f
    playerZ = posZ + sideZ * 4.4f
    playerY = world.sampleRawIslandHeight(playerX, playerZ).coerceAtLeast(1.6f)
    playerYawDeg = yawDeg
    isMounted = false

    // Snap camera instantly behind rider while screen is dark!
    Math3D.forwardFromYawPitch(playerYawDeg, 0f, forwardVec)
    camX = playerX - forwardVec[0] * 10.5f
    camY = playerY + 4.8f
    camZ = playerZ - forwardVec[2] * 10.5f
    camLookX = playerX + forwardVec[0] * 6f
    camLookY = playerY + 2.4f
    camLookZ = playerZ + forwardVec[2] * 6f
    camRollDeg = 0f
    currentFov = 58f
  }

  private fun performInstantMount() {
    val groundY = world.sampleRawIslandHeight(posX, posZ).coerceAtLeast(2f)
    isMounted = true
    posY = (groundY + 14f).coerceAtLeast(16f)
    yawDeg = playerYawDeg
    pitchDeg = 7f
    rollDeg = 0f
    speed = 32f
    flapImpulse = 1f
    emissivePulse = 0.85f
    inputTuck = false

    Math3D.forwardFromYawPitch(yawDeg, pitchDeg, forwardVec)
    camX = posX - forwardVec[0] * 16.5f
    camY = posY + 4.6f
    camZ = posZ - forwardVec[2] * 16.5f
    camLookX = posX + forwardVec[0] * 24f
    camLookY = posY + 1.2f
    camLookZ = posZ + forwardVec[2] * 24f
    camRollDeg = 0f
    currentFov = 58f
  }

  fun update(
    dtRaw: Float,
    isFlying: Boolean,
    onBumpDust: (Float, Float, Float) -> Unit,
    onSpray: (Float, Float, Float, Float) -> Unit,
  ) {
    val dt = dtRaw.coerceIn(0.001f, 0.05f)

    if (pendingDismount) {
      pendingDismount = false
      if (isMounted) performInstantDismount()
    }
    if (pendingMount) {
      pendingMount = false
      if (!isMounted) performInstantMount()
    }

    val tp = pendingTeleport
    if (tp != null) {
      pendingTeleport = null
      isMounted = true
      posX = tp.approachX
      posY = tp.approachY
      posZ = tp.approachZ
      yawDeg = tp.approachYawDeg
      pitchDeg = -3f
      rollDeg = 0f
      speed = 38f
      Math3D.forwardFromYawPitch(yawDeg, pitchDeg, forwardVec)
      camX = posX - forwardVec[0] * 18f
      camY = posY - forwardVec[1] * 14f + 5.5f
      camZ = posZ - forwardVec[2] * 18f
      emissivePulse = 0.9f
    }

    if (!isFlying) {
      isMounted = true
      updateTitleOrbit(dt)
      return
    }

    if (!isMounted) {
      updateOnFoot(dt)
      return
    }

    val glideMult = if (activeBuff == BuffType.GLIDE) 1.32f else 1f
    val speedMult = if (activeBuff == BuffType.SPEED) 1.24f else 1f
    val breathRate = if (activeBuff == BuffType.BREATH) 2.2f else 1.0f

    if (activeBuffTimer > 0f) {
      activeBuffTimer = (activeBuffTimer - dt).coerceAtLeast(0f)
      if (activeBuffTimer <= 0f) activeBuff = null
    }
    for (i in berryRespawnTimers.indices) {
      if (berryRespawnTimers[i] > 0f) berryRespawnTimers[i] = (berryRespawnTimers[i] - dt).coerceAtLeast(0f)
    }

    if (pendingFlap) {
      pendingFlap = false
      flapImpulse = 1f
      speed = (speed + 8.5f * glideMult).coerceAtMost(66f * speedMult)
      pitchDeg = (pitchDeg + 4.0f * glideMult).coerceAtMost(58f)
      emissivePulse = (emissivePulse + 0.65f).coerceAtMost(1.2f)
      shakeIntensity = (shakeIntensity + 0.25f).coerceAtMost(0.8f)
    }

    if (breathCooldown > 0f) breathCooldown = (breathCooldown - dt * breathRate).coerceAtLeast(0f)
    if (pendingBreath) {
      pendingBreath = false
      if (breathCooldown <= 0f) {
        breathCooldown = 1.15f
        Math3D.forwardFromYawPitch(yawDeg, pitchDeg, forwardVec)
        val bSpeed = speed + 86f
        activeBolts.add(
          BreathBolt(
            x = posX + forwardVec[0] * 4.5f,
            y = posY + forwardVec[1] * 4.5f + 0.2f,
            z = posZ + forwardVec[2] * 4.5f,
            vx = forwardVec[0] * bSpeed,
            vy = forwardVec[1] * bSpeed,
            vz = forwardVec[2] * bSpeed,
            life = 2.1f,
            maxLife = 2.1f,
          )
        )
        emissivePulse = 1.35f
        shakeIntensity = (shakeIntensity + 0.42f).coerceAtMost(1.0f)
      }
    }

    val steer = Math3D.clamp(inputSteerX, -1f, 1f)
    val rawPitch = if (invertY) -inputPitchY else inputPitchY
    val pitchInput = Math3D.clamp(rawPitch, -1f, 1f)

    val turnRate = 58f * (0.68f + 0.32f * Math3D.clamp(speed / 50f, 0.5f, 1.3f))
    yawDeg = Math3D.wrapAngleDeg(yawDeg - steer * turnRate * dt)
    rollDeg = Math3D.damp(rollDeg, Math3D.clamp(-steer * 48f, -52f, 52f), 6.2f, dt)

    val targetPitch = if (inputTuck) {
      Math3D.clamp(pitchInput * 36f - 24f, -58f, 38f)
    } else {
      Math3D.clamp(pitchInput * 46f, -55f, 52f)
    }
    pitchDeg = Math3D.damp(pitchDeg, targetPitch, 4.6f, dt)

    val sinPitch = sin(pitchDeg * Math3D.DEG_TO_RAD)
    val gravityAccel = -sinPitch * 32f
    val tuckBoost = if (inputTuck) 11.5f else 0f
    val targetCruise = (if (inputTuck) 55f else 32f) * speedMult
    val drag = (targetCruise - speed) * 0.55f
    speed = (speed + (gravityAccel + tuckBoost + drag) * dt).coerceIn(19f, 76f * speedMult)

    diveFactor = Math3D.damp(
      diveFactor,
      Math3D.clamp((speed - 36f) / 34f, 0f, 1f) + if (inputTuck) 0.25f else 0f,
      4.5f,
      dt,
    ).coerceIn(0f, 1f)

    Math3D.forwardFromYawPitch(yawDeg, pitchDeg, forwardVec)
    posX += forwardVec[0] * speed * dt
    posY += forwardVec[1] * speed * dt
    posZ += forwardVec[2] * speed * dt

    val distFromCenter = sqrt(posX * posX + (posZ + 90f) * (posZ + 90f))
    if (distFromCenter > ArchipelagoWorld.BOUNDARY_RADIUS) {
      val toCenterYaw = (atan2(-(0f - posX), -(-90f - posZ)) * Math3D.RAD_TO_DEG)
      val diff = Math3D.wrapAngleDeg(toCenterYaw - yawDeg)
      yawDeg = Math3D.wrapAngleDeg(yawDeg + diff * dt * 1.4f)
    }

    if (posY > 195f) {
      posY = 195f
      pitchDeg = Math3D.damp(pitchDeg, -6f, 4f, dt)
    }

    val minOceanY = 3.2f
    if (posY < 9.5f) {
      skimIntensity = Math3D.smoothstep(9.5f, 3.5f, posY)
      onSpray(posX, 0.8f, posZ, skimIntensity)
      if (posY < minOceanY) {
        posY = minOceanY
        pitchDeg = pitchDeg.coerceAtLeast(3.5f)
        speed = (speed + 12f * dt).coerceAtMost(66f)
      }
    } else {
      skimIntensity = Math3D.damp(skimIntensity, 0f, 5f, dt)
    }

    val floorY = world.sampleFloorHeight(posX, posZ)
    val terrainClear = floorY + 5.6f
    if (posY < terrainClear) {
      world.sampleSlopeNormal(posX, posZ, slopeNormal)
      val pen = terrainClear - posY
      posX += slopeNormal[0] * pen * 0.72f
      posZ += slopeNormal[2] * pen * 0.72f
      posY = Math3D.damp(posY, terrainClear + 1.8f, 10f, dt)
      if (pitchDeg < 9f) pitchDeg = Math3D.damp(pitchDeg, 10f, 7f, dt)
      shakeIntensity = (shakeIntensity + 0.14f).coerceAtMost(0.55f)
      onBumpDust(posX, posY - 1.5f, posZ)
    }

    if (posZ in ArchipelagoWorld.CAVE_Z_NORTH..ArchipelagoWorld.CAVE_Z_SOUTH) {
      val dx = posX - ArchipelagoWorld.CAVE_X
      if (abs(dx) < ArchipelagoWorld.CAVE_HALF_WIDTH + 2f && posY < ArchipelagoWorld.CAVE_ROOF_HEIGHT + 2f) {
        val safeWall = ArchipelagoWorld.CAVE_HALF_WIDTH - 4.2f
        if (dx > safeWall) {
          posX = ArchipelagoWorld.CAVE_X + safeWall
          yawDeg = Math3D.damp(yawDeg, yawDeg + 12f, 3f, dt)
          onBumpDust(posX + 2f, posY, posZ)
        } else if (dx < -safeWall) {
          posX = ArchipelagoWorld.CAVE_X - safeWall
          yawDeg = Math3D.damp(yawDeg, yawDeg - 12f, 3f, dt)
          onBumpDust(posX - 2f, posY, posZ)
        }
        val safeRoof = ArchipelagoWorld.CAVE_ROOF_HEIGHT - 4.5f
        if (posY > safeRoof) {
          posY = safeRoof
          pitchDeg = pitchDeg.coerceAtMost(-2f)
        }
      }
    }

    for (p in world.pillars) {
      if (posY < p.topY + 2f) {
        val dx = posX - p.x; val dz = posZ - p.z
        val distSq = dx * dx + dz * dz
        val rFrac = Math3D.clamp(posY / p.topY.coerceAtLeast(1f), 0f, 1f)
        val safeR = Math3D.lerp(p.radiusBottom, p.radiusTop, rFrac) + 4.4f
        if (distSq < safeR * safeR && distSq > 1e-4f) {
          val dist = sqrt(distSq)
          posX = p.x + (dx / dist) * safeR
          posZ = p.z + (dz / dist) * safeR
          shakeIntensity = (shakeIntensity + 0.22f).coerceAtMost(0.7f)
          onBumpDust(posX, posY, posZ)
        }
      }
    }

    updateDragonAnimation(dt)
    updateBolts(dt)
    updateDynamicPointLight()
    updateFollowCamera(dt)
  }

  private fun updateOnFoot(dt: Float) {
    // Gentle resting breathing animation for parked dragon
    flapPhase += dt * 1.15f
    tailWavePhase += dt * 0.9f
    wingAngleDeg = -8f + sin(flapPhase) * 3.5f
    wingSweepDeg = 12f
    emissivePulse = Math3D.damp(emissivePulse, 0.2f, 2f, dt)
    shakeIntensity = 0f

    val steer = Math3D.clamp(inputSteerX, -1f, 1f)
    val moveFwd = Math3D.clamp(inputPitchY, -1f, 1f)

    // Smooth walking turn & stride across island slopes
    playerYawDeg = Math3D.wrapAngleDeg(playerYawDeg - steer * 115f * dt)
    val moveSpeed = moveFwd * 15f
    isWalking = abs(moveFwd) > 0.08f
    if (isWalking) {
      walkBobPhase += dt * (8.5f + abs(moveFwd) * 3.5f)
    }

    Math3D.forwardFromYawPitch(playerYawDeg, 0f, forwardVec)
    val nextX = playerX + forwardVec[0] * moveSpeed * dt
    val nextZ = playerZ + forwardVec[2] * moveSpeed * dt
    val nextH = world.sampleRawIslandHeight(nextX, nextZ)
    // Keep rider safely out of deep sea water
    if (nextH > 1.2f) {
      playerX = nextX
      playerZ = nextZ
      playerY = Math3D.damp(playerY, nextH, 12f, dt)
    }

    // Softly keep player out of thick house centers/pillars
    for (p in world.pillars) {
      val dx = playerX - p.x; val dz = playerZ - p.z
      val safeR = p.radiusBottom + 2f
      val dSq = dx * dx + dz * dz
      if (dSq < safeR * safeR && dSq > 1e-4f) {
        val d = sqrt(dSq)
        playerX = p.x + (dx / d) * safeR
        playerZ = p.z + (dz / d) * safeR
      }
    }

    updateBolts(dt)
    updateDynamicPointLight()

    // Third-person relaxed RDR-style over-the-shoulder walking camera
    val camBack = 10.5f
    val targetCamX = playerX - forwardVec[0] * camBack
    val targetCamZ = playerZ - forwardVec[2] * camBack
    val camFloor = world.sampleRawIslandHeight(targetCamX, targetCamZ).coerceAtLeast(1f)
    val targetCamY = (playerY + 4.8f).coerceAtLeast(camFloor + 2.4f)
    camX = Math3D.damp(camX, targetCamX, 7.5f, dt)
    camY = Math3D.damp(camY, targetCamY, 6.5f, dt)
    camZ = Math3D.damp(camZ, targetCamZ, 7.5f, dt)
    camLookX = Math3D.damp(camLookX, playerX + forwardVec[0] * 6f, 10f, dt)
    camLookY = Math3D.damp(camLookY, playerY + 2.5f, 10f, dt)
    camLookZ = Math3D.damp(camLookZ, playerZ + forwardVec[2] * 6f, 10f, dt)
    camRollDeg = Math3D.damp(camRollDeg, 0f, 6f, dt)
    currentFov = Math3D.damp(currentFov, 56f, 5f, dt)
  }

  private fun updateTitleOrbit(dt: Float) {
    titleOrbitTime += dt
    val angle = titleOrbitTime * 0.14f
    val cx = -18f; val cz = -34f
    posX = cx + cos(angle) * 112f
    posZ = cz + sin(angle) * 118f
    posY = 46f + sin(titleOrbitTime * 0.42f) * 9f
    val tx = -sin(angle) * 112f; val tz = cos(angle) * 118f
    yawDeg = atan2(-tx, -tz) * Math3D.RAD_TO_DEG
    pitchDeg = cos(titleOrbitTime * 0.42f) * 6f
    rollDeg = -22f
    speed = 32f
    diveFactor = 0.15f

    updateDragonAnimation(dt)
    updateDynamicPointLight()

    Math3D.forwardFromYawPitch(yawDeg, pitchDeg, forwardVec)
    camX = Math3D.damp(camX, posX - forwardVec[0] * 17f + cos(angle) * 5.5f, 4f, dt)
    camY = Math3D.damp(camY, posY + 4.8f, 4f, dt)
    camZ = Math3D.damp(camZ, posZ - forwardVec[2] * 17f + sin(angle) * 5.5f, 4f, dt)
    camLookX = Math3D.damp(camLookX, posX + forwardVec[0] * 24f, 5f, dt)
    camLookY = Math3D.damp(camLookY, posY + 1.2f, 5f, dt)
    camLookZ = Math3D.damp(camLookZ, posZ + forwardVec[2] * 24f, 5f, dt)
    currentFov = Math3D.damp(currentFov, 58f, 3f, dt)
  }

  private fun updateDragonAnimation(dt: Float) {
    flapImpulse = (flapImpulse - dt * 1.9f).coerceAtLeast(0f)
    emissivePulse = (emissivePulse - dt * 1.4f).coerceAtLeast(0f)
    shakeIntensity = (shakeIntensity - dt * 2.2f).coerceAtLeast(0f)

    val climbing = Math3D.clamp(pitchDeg / 25f, 0f, 1f)
    val flapFreq = 2.6f + climbing * 1.4f + flapImpulse * 2.8f
    flapPhase += dt * flapFreq
    tailWavePhase += dt * (2.8f + speed * 0.08f)

    val flapAmp = if (inputTuck) 6f else (12f + climbing * 14f + flapImpulse * 26f)
    val glideBase = if (inputTuck) -14f else 6f
    wingAngleDeg = Math3D.damp(wingAngleDeg, glideBase + sin(flapPhase) * flapAmp, 12f, dt)
    wingSweepDeg = Math3D.damp(wingSweepDeg, if (inputTuck) 26f else diveFactor * 20f, 6f, dt)
  }

  private fun updateBolts(dt: Float) {
    val iter = activeBolts.iterator()
    while (iter.hasNext()) {
      val b = iter.next()
      b.x += b.vx * dt; b.y += b.vy * dt; b.z += b.vz * dt; b.life -= dt
      if (b.life <= 0f || b.y < 0.2f) iter.remove()
    }
  }

  private fun updateDynamicPointLight() {
    if (activeBolts.isNotEmpty()) {
      val lead = activeBolts.last()
      activeLightX = lead.x; activeLightY = lead.y; activeLightZ = lead.z
      activeLightR = 0.42f; activeLightG = 0.88f; activeLightB = 1.0f
      activeLightIntensity = 3.2f * (lead.life / lead.maxLife)
      return
    }
    if (world.isInsideCaveTunnel(activePosX(), activePosY(), activePosZ())) {
      activeLightX = activePosX(); activeLightY = activePosY() + 1.5f; activeLightZ = activePosZ() - 6f
      activeLightR = 0.35f; activeLightG = 0.90f; activeLightB = 0.96f
      activeLightIntensity = 1.9f
      return
    }
    val dx = activePosX() - world.lanternPos[0]; val dz = activePosZ() - world.lanternPos[2]
    if (dx * dx + dz * dz < 140f * 140f) {
      activeLightX = world.lanternPos[0]; activeLightY = world.lanternPos[1]; activeLightZ = world.lanternPos[2]
      activeLightR = 1.0f; activeLightG = 0.72f; activeLightB = 0.30f
      activeLightIntensity = 2.8f
      return
    }
    activeLightIntensity = 0f
  }

  private fun updateFollowCamera(dt: Float) {
    Math3D.forwardFromYawPitch(yawDeg, pitchDeg, forwardVec)
    val yawRad = yawDeg * Math3D.DEG_TO_RAD
    val rightX = cos(yawRad); val rightZ = -sin(yawRad)
    val lateralSwing = -rollDeg * 0.08f
    val backDist = 15.8f + diveFactor * 2.8f - flapImpulse * 1.1f
    val heightOffset = 4.6f - pitchDeg * 0.04f + flapImpulse * 0.45f

    var shakeX = 0f; var shakeY = 0f
    if (cameraShakeEnabled && (shakeIntensity > 0.02f || diveFactor > 0.45f)) {
      val s = shakeIntensity * 0.45f + (diveFactor - 0.45f).coerceAtLeast(0f) * 0.14f
      shakeX = sin(tailWavePhase * 7.3f) * s
      shakeY = cos(tailWavePhase * 6.1f) * s
    }

    camX = Math3D.damp(camX, posX - forwardVec[0] * backDist + rightX * lateralSwing + shakeX, 6.4f, dt)
    camY = Math3D.damp(camY, (posY - forwardVec[1] * (backDist * 0.65f) + heightOffset + shakeY).coerceAtLeast(2.6f), 5.8f, dt)
    camZ = Math3D.damp(camZ, posZ - forwardVec[2] * backDist + rightZ * lateralSwing, 6.4f, dt)

    camLookX = Math3D.damp(camLookX, posX + forwardVec[0] * 26f, 11f, dt)
    camLookY = Math3D.damp(camLookY, posY + forwardVec[1] * 20f + 1.0f, 11f, dt)
    camLookZ = Math3D.damp(camLookZ, posZ + forwardVec[2] * 26f, 11f, dt)

    currentFov = Math3D.damp(currentFov, 58f + diveFactor * 16f + flapImpulse * 3.5f, 4.5f, dt)
    camRollDeg = Math3D.damp(camRollDeg, rollDeg * 0.19f, 5.2f, dt)
  }

  fun checkBerryPickup(): SkyBerry? {
    val px = activePosX(); val py = activePosY(); val pz = activePosZ()
    for (i in FieldCatalog.BERRIES.indices) {
      if (berryRespawnTimers[i] > 0f) continue
      val b = FieldCatalog.BERRIES[i]
      val dx = px - b.x; val dy = py - b.y; val dz = pz - b.z
      if (dx * dx + dy * dy + dz * dz < 14f * 14f) {
        berryRespawnTimers[i] = 48f
        activeBuff = b.buffType
        activeBuffTimer = 25f
        emissivePulse = 1.45f
        if (b.buffType == BuffType.SPEED && isMounted) speed = (speed + 12f).coerceAtMost(84f)
        return b
      }
    }
    return null
  }

  fun findClosestUndiscoveredLandmark(discovered: Set<String>): Landmark? {
    val px = activePosX(); val py = activePosY(); val pz = activePosZ()
    for (lm in SkarvikLandmarks.ALL) {
      if (lm.id in discovered) continue
      val dx = px - lm.x; val dy = py - lm.y; val dz = pz - lm.z
      if (dx * dx + dy * dy + dz * dz <= lm.discoveryRadius * lm.discoveryRadius) return lm
    }
    return null
  }
}
