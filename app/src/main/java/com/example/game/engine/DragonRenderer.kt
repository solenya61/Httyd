package com.example.game.engine

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.R
import com.example.game.world.AtmospherePalette
import com.example.game.world.BuffType
import com.example.game.world.DragonSpecies
import com.example.game.world.FieldCatalog
import com.example.game.world.Landmark
import com.example.game.world.NpcCharacter
import com.example.game.world.SkyBerry
import com.example.game.world.TimeOfDay
import com.example.game.world.WorldSettlements
import com.example.game.world.lerpAtmosphere
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class WildDragonState(
  val species: DragonSpecies,
  var x: Float = 0f,
  var y: Float = 40f,
  var z: Float = 0f,
  var yawDeg: Float = 0f,
  var pitchDeg: Float = 0f,
  var wingDeg: Float = 0f,
)

data class FlightTelemetry(
  val isMounted: Boolean,
  val isWalking: Boolean,
  val canDismount: Boolean,
  val nearDragon: Boolean,
  val nearbyNpc: NpcCharacter?,
  val speedKmh: Int,
  val altitudeM: Int,
  val headingDeg: Float,
  val dragonX: Float,
  val dragonY: Float,
  val dragonZ: Float,
  val diveFactor: Float,
  val breathCooldownRatio: Float,
  val sunScreenX: Float,
  val sunScreenY: Float,
  val sunVisible: Float,
  val insideCave: Boolean,
  val activeBuff: BuffType?,
  val activeBuffSec: Int,
  val newlyDiscovered: Landmark?,
  val newlySpottedSpecies: DragonSpecies?,
  val newlyCollectedBerry: SkyBerry?,
)

class DragonRenderer(
  private val context: Context,
  private val onTelemetry: (FlightTelemetry) -> Unit,
  private val onBump: (() -> Unit)? = null,
) : GLSurfaceView.Renderer {

  private val world = ArchipelagoWorld()
  private val dragonRig = DragonRig()
  private val particles = ParticleSystem(480)
  val physics = FlightPhysics(world)

  private lateinit var skyDome: SimpleMesh
  private lateinit var oceanGrid: SimpleMesh
  private lateinit var berryOrbMesh: ColorMesh
  private lateinit var riderFootMesh: ColorMesh

  private lateinit var skyProg: ShaderProgram
  private lateinit var worldProg: ShaderProgram
  private lateinit var waterProg: ShaderProgram
  private lateinit var particleProg: ShaderProgram

  private var texRockId = 0
  private var texMossId = 0
  private var texWoodId = 0

  // Matrices
  private val projMatrix = FloatArray(16)
  private val viewMatrix = FloatArray(16)
  private val vpMatrix = FloatArray(16)
  private val vpNoTrans = FloatArray(16)
  private val modelMatrix = FloatArray(16)
  private val wingLeftMat = FloatArray(16)
  private val wingRightMat = FloatArray(16)
  private val tailMidMat = FloatArray(16)
  private val tailTipMat = FloatArray(16)
  private val identityMatrix = FloatArray(16)
  private val sunClip = FloatArray(4)
  private val sunOut = FloatArray(4)
  private val camRight = FloatArray(3)
  private val camUp = FloatArray(3)
  private val camFwd = FloatArray(3)

  private val wildDragons: List<WildDragonState> = FieldCatalog.SPECIES.map { WildDragonState(it) }
  private var pendingSpottedSpecies: DragonSpecies? = null
  private var pendingCollectedBerry: SkyBerry? = null

  // State shared from Compose / ViewModel
  @Volatile var isFlying = false
  @Volatile var targetTimeOfDay: TimeOfDay = TimeOfDay.GOLDEN
  @Volatile var discoveredIds: Set<String> = emptySet()
  @Volatile var spottedSpeciesIds: Set<String> = emptySet()

  private var currentPalette: AtmospherePalette = TimeOfDay.GOLDEN.palette()
  private var lastFrameNs = 0L
  private var totalTime = 0f
  private var telemetryTimer = 0f
  private var viewWidth = 1
  private var viewHeight = 1

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    GLES20.glDepthFunc(GLES20.GL_LEQUAL)
    GLES20.glDisable(GLES20.GL_CULL_FACE)
    GLES20.glClearColor(0.08f, 0.14f, 0.24f, 1f)

    Matrix.setIdentityM(identityMatrix, 0)

    skyProg = ShaderProgram(ShaderLibrary.SKY_VERT, ShaderLibrary.SKY_FRAG, "Sky")
    worldProg = ShaderProgram(ShaderLibrary.WORLD_VERT, ShaderLibrary.WORLD_FRAG, "World")
    waterProg = ShaderProgram(ShaderLibrary.WATER_VERT, ShaderLibrary.WATER_FRAG, "Water")
    particleProg = ShaderProgram(ShaderLibrary.PARTICLE_VERT, ShaderLibrary.PARTICLE_FRAG, "Particle")

    texRockId = TextureLoader.loadTileableTexture(context, R.drawable.tex_cliff_rock_1797887414809, 512)
    texMossId = TextureLoader.loadTileableTexture(context, R.drawable.tex_nordic_moss_1797887411137, 512)
    texWoodId = TextureLoader.loadTileableTexture(context, R.drawable.tex_timber_wood_1797887414760, 512)

    skyDome = SkyAndOceanMeshes.buildSkyDome().also { it.uploadToGpu() }
    oceanGrid = SkyAndOceanMeshes.buildOceanGrid(gridSize = 72, halfExtent = 1150f).also { it.uploadToGpu() }

    world.buildAll()
    world.terrainMesh.uploadToGpu()
    world.propsMesh.uploadToGpu()
    world.cloudMesh.uploadToGpu()
    world.npcMeshes.forEach { it.uploadToGpu() }

    dragonRig.buildAll()
    dragonRig.uploadAll()

    // Faceted luminous sky-berry orb
    val mb = MeshBuilder(1200)
    mb.coneOrTaperedCylinder(0f, -1.6f, 0f, 0.2f, 1.8f, 1.6f, 6, 1f, 1f, 1f, 0.45f)
    mb.coneOrTaperedCylinder(0f, 0f, 0f, 1.8f, 0.2f, 1.6f, 6, 1f, 1f, 1f, 0.45f)
    berryOrbMesh = mb.build().also { it.uploadToGpu() }

    // Stylized on-foot Viking rider mesh with flowing crimson scarf
    val rm = MeshBuilder(2000)
    rm.box(-0.26f, 0.65f, 0f, 0.34f, 1.3f, 0.36f, 0.16f, 0.14f, 0.13f)
    rm.box(0.26f, 0.65f, 0f, 0.34f, 1.3f, 0.36f, 0.16f, 0.14f, 0.13f)
    rm.box(0f, 1.98f, 0f, 1.0f, 1.52f, 0.64f, 0.21f, 0.18f, 0.17f) // leather tunic
    rm.box(0f, 3.12f, 0f, 0.66f, 0.66f, 0.62f, 0.80f, 0.64f, 0.50f) // head
    rm.box(0f, 3.42f, -0.02f, 0.74f, 0.36f, 0.72f, 0.18f, 0.16f, 0.15f) // helm/hair
    // Distinct crimson scarf waving behind neck
    rm.triFlat(0f, 2.68f, 0.28f, 0.34f, 2.15f, 1.25f, -0.32f, 2.28f, 1.15f, 0.88f, 0.26f, 0.19f)
    rm.triFlat(0f, 2.68f, 0.28f, -0.32f, 2.28f, 1.15f, 0.34f, 2.15f, 1.25f, 0.78f, 0.22f, 0.16f)
    riderFootMesh = rm.build().also { it.uploadToGpu() }

    currentPalette = targetTimeOfDay.palette()
    lastFrameNs = System.nanoTime()
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    viewWidth = width.coerceAtLeast(1)
    viewHeight = height.coerceAtLeast(1)
    GLES20.glViewport(0, 0, viewWidth, viewHeight)
  }

  override fun onDrawFrame(gl: GL10?) {
    val now = System.nanoTime()
    val dt = if (lastFrameNs == 0L) 0.016f else ((now - lastFrameNs) * 1e-9f).coerceIn(0.001f, 0.05f)
    lastFrameNs = now
    totalTime += dt

    currentPalette = lerpAtmosphere(currentPalette, targetTimeOfDay.palette(), (dt * 2.2f).coerceIn(0f, 1f))

    physics.update(
      dtRaw = dt,
      isFlying = isFlying,
      onBumpDust = { x, y, z ->
        particles.spawnDustPuff(x, y, z)
        onBump?.invoke()
      },
      onSpray = { x, y, z, inten -> particles.spawnSpray(x, y, z, inten) },
    )
    updateWildDragons()
    if (isFlying) {
      checkFieldDiscoveries()
    }
    particles.update(dt, world, physics, discoveredIds)

    val aspect = viewWidth.toFloat() / viewHeight.toFloat()
    val effectiveFov = if (aspect < 0.78f) physics.currentFov + 10f else physics.currentFov
    Matrix.perspectiveM(projMatrix, 0, effectiveFov, aspect, 0.6f, 1450f)

    // Subtle cinematic horizon roll when banking through arches & canyon spires!
    Math3D.normalize(
      physics.camLookX - physics.camX,
      physics.camLookY - physics.camY,
      physics.camLookZ - physics.camZ,
      camFwd,
    )
    Math3D.cross(camFwd[0], camFwd[1], camFwd[2], 0f, 1f, 0f, camRight)
    Math3D.normalize(camRight[0], camRight[1], camRight[2], camRight)
    Math3D.cross(camRight[0], camRight[1], camRight[2], camFwd[0], camFwd[1], camFwd[2], camUp)

    val rollRad = if (isFlying) physics.camRollDeg * Math3D.DEG_TO_RAD else 0f
    val cr = cos(rollRad); val sr = sin(rollRad)
    val upX = camUp[0] * cr + camRight[0] * sr
    val upY = camUp[1] * cr + camRight[1] * sr
    val upZ = camUp[2] * cr + camRight[2] * sr

    Matrix.setLookAtM(
      viewMatrix, 0,
      physics.camX, physics.camY, physics.camZ,
      physics.camLookX, physics.camLookY, physics.camLookZ,
      upX, upY, upZ,
    )
    Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

    System.arraycopy(viewMatrix, 0, modelMatrix, 0, 16)
    modelMatrix[12] = 0f; modelMatrix[13] = 0f; modelMatrix[14] = 0f
    Matrix.multiplyMM(vpNoTrans, 0, projMatrix, 0, modelMatrix, 0)

    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

    drawSkyDome()
    drawWorldAndClouds()
    drawNpcsAndOnFootRider()
    drawSkyBerries()
    drawWildDragons()
    drawPlayerDragon()
    drawOcean()
    drawParticles()

    telemetryTimer += dt
    if (telemetryTimer >= 0.066f) {
      telemetryTimer = 0f
      emitTelemetry()
    }
  }

  private fun updateWildDragons() {
    for ((idx, wd) in wildDragons.withIndex()) {
      val s = wd.species
      val angle = totalTime * s.patrolSpeed + idx * 2.1f
      wd.x = s.homeX + cos(angle) * s.patrolRadius
      wd.z = s.homeZ + sin(angle) * s.patrolRadius * 0.85f
      wd.y = s.patrolAlt + sin(totalTime * 0.55f + idx) * 9.5f
      val tx = -sin(angle) * s.patrolRadius
      val tz = cos(angle) * s.patrolRadius * 0.85f
      wd.yawDeg = atan2(-tx, -tz) * Math3D.RAD_TO_DEG
      wd.pitchDeg = cos(totalTime * 0.55f + idx) * 7f
      wd.wingDeg = 8f + sin(totalTime * 3.1f + idx * 1.4f) * 18f

      // Subtle glowing wing wisps make distant wild dragons visible in sky haze
      if ((totalTime * 20f).toInt() % 3 == idx) {
        particles.spawn(
          wd.x, wd.y, wd.z,
          0f, 0.4f, 0f,
          0.95f, 340f,
          s.emissiveR, s.emissiveG, s.emissiveB, 0.42f,
        )
      }
    }
  }

  private fun checkFieldDiscoveries() {
    // Check Sky Berry pickup
    val picked = physics.checkBerryPickup()
    if (picked != null) {
      pendingCollectedBerry = picked
      particles.spawnBerryBurst(picked.x, picked.y, picked.z, picked.colorR, picked.colorG, picked.colorB)
    }

    // Check wild dragon sighting (when player flies close enough to observe!)
    if (pendingSpottedSpecies == null) {
      for (wd in wildDragons) {
        if (wd.species.id in spottedSpeciesIds) continue
        val dx = physics.posX - wd.x
        val dy = physics.posY - wd.y
        val dz = physics.posZ - wd.z
        val r = wd.species.spotRadius
        if (dx * dx + dy * dy + dz * dz < r * r) {
          pendingSpottedSpecies = wd.species
          break
        }
      }
    }
  }

  private fun drawSkyDome() {
    GLES20.glDepthMask(false)
    skyProg.use()
    GLES20.glUniformMatrix4fv(skyProg.uniform("uVPNoTrans"), 1, false, vpNoTrans, 0)
    GLES20.glUniform1f(skyProg.uniform("uTime"), totalTime)
    GLES20.glUniform3fv(skyProg.uniform("uSunDir"), 1, currentPalette.sunDir, 0)
    GLES20.glUniform3fv(skyProg.uniform("uSkyZenith"), 1, currentPalette.skyZenith, 0)
    GLES20.glUniform3fv(skyProg.uniform("uSkyMid"), 1, currentPalette.skyMid, 0)
    GLES20.glUniform3fv(skyProg.uniform("uSkyHorizon"), 1, currentPalette.skyHorizon, 0)
    GLES20.glUniform3fv(skyProg.uniform("uSunColor"), 1, currentPalette.sunColor, 0)
    GLES20.glUniform3fv(skyProg.uniform("uSunGlowColor"), 1, currentPalette.sunGlowColor, 0)
    GLES20.glUniform3fv(skyProg.uniform("uCloudLit"), 1, currentPalette.cloudLit, 0)
    GLES20.glUniform3fv(skyProg.uniform("uCloudShadow"), 1, currentPalette.cloudShadow, 0)
    GLES20.glUniform1f(skyProg.uniform("uStarIntensity"), currentPalette.starIntensity)
    skyDome.draw(skyProg.attrib("aPos"))
    GLES20.glDepthMask(true)
  }

  private fun uploadWorldCommonUniforms() {
    GLES20.glUniformMatrix4fv(worldProg.uniform("uMVP"), 1, false, vpMatrix, 0)
    GLES20.glUniform1f(worldProg.uniform("uTime"), totalTime)
    GLES20.glUniform3f(worldProg.uniform("uCamPos"), physics.camX, physics.camY, physics.camZ)
    GLES20.glUniform3fv(worldProg.uniform("uSunDir"), 1, currentPalette.sunDir, 0)
    GLES20.glUniform3fv(worldProg.uniform("uSunColor"), 1, currentPalette.sunColor, 0)
    GLES20.glUniform3fv(worldProg.uniform("uSunGlowColor"), 1, currentPalette.sunGlowColor, 0)
    GLES20.glUniform3fv(worldProg.uniform("uAmbientSky"), 1, currentPalette.ambientSky, 0)
    GLES20.glUniform3fv(worldProg.uniform("uAmbientGround"), 1, currentPalette.ambientGround, 0)
    GLES20.glUniform3fv(worldProg.uniform("uRimColor"), 1, currentPalette.rimColor, 0)
    GLES20.glUniform3fv(worldProg.uniform("uFogColor"), 1, currentPalette.fogColor, 0)
    GLES20.glUniform1f(worldProg.uniform("uFogDensity"), currentPalette.fogDensity)
    GLES20.glUniform3f(worldProg.uniform("uPointLightPos"), physics.activeLightX, physics.activeLightY, physics.activeLightZ)
    GLES20.glUniform3f(worldProg.uniform("uPointLightColor"), physics.activeLightR, physics.activeLightG, physics.activeLightB)
    GLES20.glUniform1f(worldProg.uniform("uPointLightIntensity"), physics.activeLightIntensity)
    GLES20.glUniform3f(worldProg.uniform("uColorTint"), 1f, 1f, 1f)
    GLES20.glUniform1f(worldProg.uniform("uDetailMode"), 0f)

    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texRockId)
    GLES20.glUniform1i(worldProg.uniform("uTexRock"), 0)

    GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texMossId)
    GLES20.glUniform1i(worldProg.uniform("uTexMoss"), 1)

    GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texWoodId)
    GLES20.glUniform1i(worldProg.uniform("uTexWood"), 2)
  }

  private fun drawWorldAndClouds() {
    worldProg.use()
    uploadWorldCommonUniforms()
    val aPos = worldProg.attrib("aPos")
    val aNormal = worldProg.attrib("aNormal")
    val aColor = worldProg.attrib("aColor")
    val uModel = worldProg.uniform("uModel")
    val uEmissive = worldProg.uniform("uEmissiveBoost")
    val uDetailMode = worldProg.uniform("uDetailMode")
    val texturesReady = texRockId != 0 && texMossId != 0 && texWoodId != 0

    GLES20.glUniformMatrix4fv(uModel, 1, false, identityMatrix, 0)
    GLES20.glUniform1f(uEmissive, 0f)
    GLES20.glUniform1f(uDetailMode, if (texturesReady) 1.0f else 0.0f)
    world.terrainMesh.draw(aPos, aNormal, aColor)

    GLES20.glUniform1f(uDetailMode, if (texturesReady) 2.0f else 0.0f)
    world.propsMesh.draw(aPos, aNormal, aColor)

    GLES20.glUniform1f(uDetailMode, 0.0f)
    for (c in world.cloudClusters) {
      val cx = ((c.x + totalTime * c.driftSpeed + 640f) % 1280f) - 640f
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, cx, c.y, c.z)
      Matrix.scaleM(modelMatrix, 0, c.scaleX, c.scaleY, c.scaleZ)
      GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
      world.cloudMesh.draw(aPos, aNormal, aColor)
    }
  }

  private fun drawNpcsAndOnFootRider() {
    worldProg.use()
    uploadWorldCommonUniforms()
    val aPos = worldProg.attrib("aPos")
    val aNormal = worldProg.attrib("aNormal")
    val aColor = worldProg.attrib("aColor")
    val uModel = worldProg.uniform("uModel")
    val uEmissive = worldProg.uniform("uEmissiveBoost")
    GLES20.glUniform1f(uEmissive, 0.7f)

    // Draw the 3 Nordic villagers standing outside their houses with gentle idle breathing
    for (i in WorldSettlements.NPCS.indices) {
      val npc = WorldSettlements.NPCS[i]
      val ny = world.sampleRawIslandHeight(npc.x, npc.z).coerceAtLeast(2f)
      val idleBob = sin(totalTime * 1.9f + i * 1.4f) * 0.08f
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, npc.x, ny + idleBob, npc.z)
      Matrix.rotateM(modelMatrix, 0, npc.facingDeg, 0f, 1f, 0f)
      GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
      world.npcMeshes[i].draw(aPos, aNormal, aColor)
    }

    // Draw on-foot Viking rider when dismounted!
    if (!physics.isMounted && isFlying) {
      val bob = if (physics.isWalking) kotlin.math.abs(sin(physics.walkBobPhase)) * 0.28f else sin(totalTime * 2.1f) * 0.06f
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, physics.playerX, physics.playerY + bob, physics.playerZ)
      Matrix.rotateM(modelMatrix, 0, physics.playerYawDeg, 0f, 1f, 0f)
      GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
      riderFootMesh.draw(aPos, aNormal, aColor)
    }
  }

  private fun drawSkyBerries() {
    worldProg.use()
    uploadWorldCommonUniforms()
    val aPos = worldProg.attrib("aPos")
    val aNormal = worldProg.attrib("aNormal")
    val aColor = worldProg.attrib("aColor")
    val uModel = worldProg.uniform("uModel")
    val uEmissive = worldProg.uniform("uEmissiveBoost")
    val uTint = worldProg.uniform("uColorTint")

    GLES20.glUniform1f(uEmissive, 1.55f)
    for (i in FieldCatalog.BERRIES.indices) {
      if (physics.berryRespawnTimers[i] > 0f) continue
      val b = FieldCatalog.BERRIES[i]
      val bob = sin(totalTime * 2.6f + i * 1.3f) * 1.3f
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, b.x, b.y + bob, b.z)
      Matrix.rotateM(modelMatrix, 0, totalTime * 55f + i * 40f, 0f, 1f, 0f)
      GLES20.glUniform3f(uTint, b.colorR, b.colorG, b.colorB)
      GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
      berryOrbMesh.draw(aPos, aNormal, aColor)
    }
    GLES20.glUniform3f(uTint, 1f, 1f, 1f)
  }

  private fun drawDragonInstance(
    x: Float, y: Float, z: Float,
    yawDeg: Float, pitchDeg: Float, rollDeg: Float,
    wingAngleDeg: Float, wingSweepDeg: Float,
    tailPhase: Float,
    scale: Float,
    emissiveBoost: Float,
    tintR: Float, tintG: Float, tintB: Float,
  ) {
    val aPos = worldProg.attrib("aPos")
    val aNormal = worldProg.attrib("aNormal")
    val aColor = worldProg.attrib("aColor")
    val uModel = worldProg.uniform("uModel")
    val uEmissive = worldProg.uniform("uEmissiveBoost")
    val uTint = worldProg.uniform("uColorTint")

    GLES20.glUniform1f(uEmissive, emissiveBoost)
    GLES20.glUniform3f(uTint, tintR, tintG, tintB)

    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.translateM(modelMatrix, 0, x, y, z)
    Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
    Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
    Matrix.rotateM(modelMatrix, 0, rollDeg, 0f, 0f, 1f)
    Matrix.scaleM(modelMatrix, 0, scale, scale, scale)
    GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
    dragonRig.bodyMesh.draw(aPos, aNormal, aColor)

    Matrix.translateM(wingLeftMat, 0, modelMatrix, 0, -0.78f, 0.14f, -0.82f)
    Matrix.rotateM(wingLeftMat, 0, wingSweepDeg, 0f, 1f, 0f)
    Matrix.rotateM(wingLeftMat, 0, -wingAngleDeg, 0f, 0f, 1f)
    GLES20.glUniformMatrix4fv(uModel, 1, false, wingLeftMat, 0)
    dragonRig.wingLeftMesh.draw(aPos, aNormal, aColor)

    Matrix.translateM(wingRightMat, 0, modelMatrix, 0, 0.78f, 0.14f, -0.82f)
    Matrix.rotateM(wingRightMat, 0, -wingSweepDeg, 0f, 1f, 0f)
    Matrix.rotateM(wingRightMat, 0, wingAngleDeg, 0f, 0f, 1f)
    GLES20.glUniformMatrix4fv(uModel, 1, false, wingRightMat, 0)
    dragonRig.wingRightMesh.draw(aPos, aNormal, aColor)

    val wave1 = sin(tailPhase) * 7.5f
    val sway1 = -rollDeg * 0.14f
    Matrix.translateM(tailMidMat, 0, modelMatrix, 0, 0f, 0.04f, 2.35f)
    Matrix.rotateM(tailMidMat, 0, sway1, 0f, 1f, 0f)
    Matrix.rotateM(tailMidMat, 0, wave1, 1f, 0f, 0f)
    GLES20.glUniformMatrix4fv(uModel, 1, false, tailMidMat, 0)
    dragonRig.tailMidMesh.draw(aPos, aNormal, aColor)

    val wave2 = sin(tailPhase - 1.15f) * 10.5f
    Matrix.translateM(tailTipMat, 0, tailMidMat, 0, 0f, 0f, 3.05f)
    Matrix.rotateM(tailTipMat, 0, sway1 * 0.7f, 0f, 1f, 0f)
    Matrix.rotateM(tailTipMat, 0, wave2, 1f, 0f, 0f)
    GLES20.glUniformMatrix4fv(uModel, 1, false, tailTipMat, 0)
    dragonRig.tailTipMesh.draw(aPos, aNormal, aColor)
  }

  private fun drawWildDragons() {
    worldProg.use()
    uploadWorldCommonUniforms()
    for ((idx, wd) in wildDragons.withIndex()) {
      val s = wd.species
      drawDragonInstance(
        x = wd.x, y = wd.y, z = wd.z,
        yawDeg = wd.yawDeg, pitchDeg = wd.pitchDeg, rollDeg = -24f,
        wingAngleDeg = wd.wingDeg, wingSweepDeg = 4f,
        tailPhase = totalTime * 3.4f + idx * 1.6f,
        scale = s.scale,
        emissiveBoost = 0.85f,
        tintR = s.tintR, tintG = s.tintG, tintB = s.tintB,
      )
    }
  }

  private fun drawPlayerDragon() {
    worldProg.use()
    uploadWorldCommonUniforms()
    val buffGlow = if (physics.activeBuff != null) 0.45f else 0f
    drawDragonInstance(
      x = physics.posX, y = physics.posY, z = physics.posZ,
      yawDeg = physics.yawDeg, pitchDeg = physics.pitchDeg, rollDeg = physics.rollDeg,
      wingAngleDeg = physics.wingAngleDeg, wingSweepDeg = physics.wingSweepDeg,
      tailPhase = physics.tailWavePhase,
      scale = 1.0f,
      emissiveBoost = 0.60f + physics.emissivePulse * 1.4f + buffGlow,
      tintR = 1f, tintG = 1f, tintB = 1f,
    )
  }

  private fun drawOcean() {
    waterProg.use()
    GLES20.glUniformMatrix4fv(waterProg.uniform("uMVP"), 1, false, vpMatrix, 0)
    GLES20.glUniform1f(waterProg.uniform("uTime"), totalTime)
    val snapX = kotlin.math.floor(physics.camX / 8f) * 8f
    val snapZ = kotlin.math.floor(physics.camZ / 8f) * 8f
    GLES20.glUniform3f(waterProg.uniform("uCamCenter"), snapX, 0f, snapZ)
    GLES20.glUniform3f(waterProg.uniform("uCamPos"), physics.camX, physics.camY, physics.camZ)
    GLES20.glUniform3fv(waterProg.uniform("uSunDir"), 1, currentPalette.sunDir, 0)
    GLES20.glUniform3fv(waterProg.uniform("uSunColor"), 1, currentPalette.sunColor, 0)
    GLES20.glUniform3fv(waterProg.uniform("uSunGlowColor"), 1, currentPalette.sunGlowColor, 0)
    GLES20.glUniform3fv(waterProg.uniform("uSkyHorizon"), 1, currentPalette.skyHorizon, 0)
    GLES20.glUniform3fv(waterProg.uniform("uSkyZenith"), 1, currentPalette.skyZenith, 0)
    GLES20.glUniform3fv(waterProg.uniform("uWaterDeep"), 1, currentPalette.waterDeep, 0)
    GLES20.glUniform3fv(waterProg.uniform("uWaterShallow"), 1, currentPalette.waterShallow, 0)
    GLES20.glUniform3fv(waterProg.uniform("uWaterFoam"), 1, currentPalette.waterFoam, 0)
    GLES20.glUniform3fv(waterProg.uniform("uFogColor"), 1, currentPalette.fogColor, 0)
    GLES20.glUniform1f(waterProg.uniform("uFogDensity"), currentPalette.fogDensity)
    GLES20.glUniform3f(waterProg.uniform("uPointLightPos"), physics.activeLightX, physics.activeLightY, physics.activeLightZ)
    GLES20.glUniform3f(waterProg.uniform("uPointLightColor"), physics.activeLightR, physics.activeLightG, physics.activeLightB)
    GLES20.glUniform1f(waterProg.uniform("uPointLightIntensity"), physics.activeLightIntensity)
    oceanGrid.draw(waterProg.attrib("aGridPos"))
  }

  private fun drawParticles() {
    GLES20.glEnable(GLES20.GL_BLEND)
    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
    GLES20.glDepthMask(false)
    particleProg.use()
    GLES20.glUniformMatrix4fv(particleProg.uniform("uVP"), 1, false, vpMatrix, 0)
    particles.draw(
      particleProg.attrib("aPos"),
      particleProg.attrib("aSize"),
      particleProg.attrib("aColor"),
    )
    GLES20.glDepthMask(true)
    GLES20.glDisable(GLES20.GL_BLEND)
  }

  private fun emitTelemetry() {
    sunClip[0] = currentPalette.sunDir[0] * 100f
    sunClip[1] = currentPalette.sunDir[1] * 100f
    sunClip[2] = currentPalette.sunDir[2] * 100f
    sunClip[3] = 1f
    Matrix.multiplyMV(sunOut, 0, vpNoTrans, 0, sunClip, 0)
    var sx = 0.5f; var sy = 0.2f; var sVis = 0f
    if (sunOut[3] > 0.01f) {
      val ndcX = sunOut[0] / sunOut[3]
      val ndcY = sunOut[1] / sunOut[3]
      sx = ndcX * 0.5f + 0.5f
      sy = 0.5f - ndcY * 0.5f
      if (sx in -0.35f..1.35f && sy in -0.35f..1.35f) {
        val edge = (1f - kotlin.math.hypot(ndcX, ndcY) * 0.55f).coerceIn(0f, 1f)
        sVis = edge * currentPalette.sunGlareStrength
      }
    }

    val heading = physics.activeHeadingDeg()
    val newly = if (isFlying) physics.findClosestUndiscoveredLandmark(discoveredIds) else null
    val spotted = pendingSpottedSpecies; pendingSpottedSpecies = null
    val collected = pendingCollectedBerry; pendingCollectedBerry = null

    onTelemetry(
      FlightTelemetry(
        isMounted = physics.isMounted,
        isWalking = physics.isWalking,
        canDismount = physics.canDismountHere(),
        nearDragon = physics.isNearDragon(),
        nearbyNpc = if (isFlying) physics.findNearbyNpc() else null,
        speedKmh = if (physics.isMounted) (physics.speed * 3.2f).toInt() else (if (physics.isWalking) 18 else 0),
        altitudeM = physics.activePosY().toInt().coerceAtLeast(1),
        headingDeg = heading,
        dragonX = physics.activePosX(),
        dragonY = physics.activePosY(),
        dragonZ = physics.activePosZ(),
        diveFactor = if (physics.isMounted) physics.diveFactor else 0f,
        breathCooldownRatio = (physics.breathCooldown / 1.15f).coerceIn(0f, 1f),
        sunScreenX = sx,
        sunScreenY = sy,
        sunVisible = sVis,
        insideCave = world.isInsideCaveTunnel(physics.activePosX(), physics.activePosY(), physics.activePosZ()),
        activeBuff = physics.activeBuff,
        activeBuffSec = physics.activeBuffTimer.toInt(),
        newlyDiscovered = newly,
        newlySpottedSpecies = spotted,
        newlyCollectedBerry = collected,
      )
    )
  }
}
