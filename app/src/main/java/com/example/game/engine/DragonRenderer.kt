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
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class WildDragonState(
  val species: DragonSpecies,
  var x: Float = 0f,
  var y: Float = 40f,
  var z: Float = 0f,
  var yawDeg: Float = 0f,
  var pitchDeg: Float = 0f,
  var rollDeg: Float = 0f,
  var wingDeg: Float = 0f,
)

private class WildDragonGlbEntry(
  val model: GlbModel,
  val flyClip: Int,
  val idleClip: Int,
  val isTitan: Boolean,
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
  private lateinit var modelProg: ShaderProgram

  private var stoickNpcModel: GlbModel? = null
  private var astridNpcModel: GlbModel? = null
  private var astridIdleClip = 0
  private var vikingHouseModel: GlbModel? = null

  private var nightFuryModel: GlbModel? = null
  private var nfFlyCruiseClip = 0
  private var nfFlyFastClip = 0
  private var nfFlyLeftClip = 0
  private var nfFlyRightClip = 0
  private var nfFlyHoverClip = 0
  private var nfClimbClip = 0
  private var nfClimbLeftClip = 0
  private var nfClimbRightClip = 0
  private var nfDiveClip = 0
  private var nfDiveLeftClip = 0
  private var nfDiveRightClip = 0
  private var nfIdleClip = 0
  private var nfAnimTime = 0f

  private val wildGlbModels = HashMap<String, WildDragonGlbEntry>()
  private val pendingGlbUploads = ConcurrentLinkedQueue<Pair<String, WildDragonGlbEntry>>()
  private val pendingMiscUploads = ConcurrentLinkedQueue<() -> Unit>()
  @Volatile private var loadGeneration = 0
  private var frameCounter = 0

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
    modelProg = ShaderProgram(ShaderLibrary.TEXTURED_MODEL_VERT, ShaderLibrary.TEXTURED_MODEL_FRAG, "TexturedModel")

    texRockId = TextureLoader.loadTileableTexture(context, R.drawable.tex_cliff_rock_1797887414809, 512)
    texMossId = TextureLoader.loadTileableTexture(context, R.drawable.tex_nordic_moss_1797887411137, 512)
    texWoodId = TextureLoader.loadTileableTexture(context, R.drawable.tex_timber_wood_1797887414760, 512)

    val gen = ++loadGeneration
    wildGlbModels.clear()
    pendingGlbUploads.clear()
    pendingMiscUploads.clear()
    astridNpcModel = null
    vikingHouseModel = null
    nfAnimTime = 0f
    frameCounter = 0

    stoickNpcModel = GlbModelLoader.loadFromAssets(
      context = context,
      assetPath = "models/stoick_npc.glb",
      targetSize = 4.4f,
      sizeMode = GlbSizeMode.HEIGHT,
      groundAtZero = true,
      autoAlignForward = false,
    )?.also { it.uploadToGpu() }

    val playerSpec = FieldCatalog.PLAYER_DRAGON
    nightFuryModel = GlbModelLoader.loadFromAssets(
      context = context,
      assetPath = playerSpec.assetPath,
      targetSize = playerSpec.worldSize,
      sizeMode = GlbSizeMode.MAX_HORIZONTAL,
      groundAtZero = false,
      autoAlignForward = true,
      initialClipNames = playerSpec.preferredFlyAnims,
    )?.also { nf ->
      nf.uploadToGpu()
      nfFlyCruiseClip = nf.findAnimation("Toothless_Sky_Flying_50", "F_move01")
      nfFlyFastClip = nf.findAnimation("Toothless_Sky_Flying_100", "Toothless_Sky_Flying_75", "F_move01")
      nfFlyLeftClip = nf.findAnimation("Toothless_Sky_Flying_Left_50", "Toothless_Sky_Flying_Left_0", "Toothless_Sky_Flying_50")
      nfFlyRightClip = nf.findAnimation("Toothless_Sky_Flying_Right_50", "Toothless_Sky_Flying_Right_0", "Toothless_Sky_Flying_50")
      nfFlyHoverClip = nf.findAnimation("Toothless_Sky_Flying_Hover", "Toothless_Sky_Flying_0")
      nfClimbClip = nf.findAnimation("Toothless_Sky_Climb_75", "Toothless_Sky_Climb_50", "Toothless_Sky_Flying_50")
      nfClimbLeftClip = nf.findAnimation("Toothless_Sky_Climb_Left_75", "Toothless_Sky_Climb_Left_50", "Toothless_Sky_Climb_75")
      nfClimbRightClip = nf.findAnimation("Toothless_Sky_Climb_Right_75", "Toothless_Sky_Climb_Right_50", "Toothless_Sky_Climb_75")
      nfDiveClip = nf.findAnimation("Toothless_Sky_Diving", "Toothless_Sky_Flying_100")
      nfDiveLeftClip = nf.findAnimation("Toothless_Sky_Diving_Left", "Toothless_Sky_Diving")
      nfDiveRightClip = nf.findAnimation("Toothless_Sky_Diving_Right", "Toothless_Sky_Diving")
      nfIdleClip = nf.findAnimation("Toothless_Idle_Loop", "idle01")
    }

    startWildDragonLoader(gen)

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

    frameCounter++
    pollOnePendingGlbUpload()

    val animSpeed = if (physics.isMounted) {
      0.78f + (physics.speed / 56f).coerceIn(0f, 0.72f) + physics.flapImpulse * 0.45f
    } else {
      0.92f
    }
    nfAnimTime += dt * animSpeed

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

  private fun startWildDragonLoader(gen: Int) {
    val appCtx = context.applicationContext
    val speciesOrder = FieldCatalog.SPECIES
    Thread({
      // 1. Prioritize Skarvik Harbor NPC (Astrid) & Viking House so the starting village comes alive first
      if (loadGeneration != gen) return@Thread
      GlbModelLoader.loadFromAssets(
        context = appCtx,
        assetPath = "models/astrid_npc.glb",
        targetSize = 3.65f,
        sizeMode = GlbSizeMode.HEIGHT,
        groundAtZero = true,
        autoAlignForward = true,
        initialClipNames = arrayOf("idle01", "normal01"),
      )?.let { astrid ->
        if (loadGeneration == gen) {
          val clip = astrid.findAnimation("idle01", "normal01")
          pendingMiscUploads.offer {
            astrid.uploadToGpu()
            astridIdleClip = clip
            astridNpcModel = astrid
          }
        }
      }

      if (loadGeneration != gen) return@Thread
      GlbModelLoader.loadFromAssets(
        context = appCtx,
        assetPath = "models/viking_house.glb",
        targetSize = 13.0f,
        sizeMode = GlbSizeMode.MAX_HORIZONTAL,
        groundAtZero = true,
        autoAlignForward = false,
      )?.let { house ->
        if (loadGeneration == gen) {
          pendingMiscUploads.offer {
            house.uploadToGpu()
            vikingHouseModel = house
          }
        }
      }

      // 2. Stream all 16 wild animated dragon species progressively
      for (sp in speciesOrder) {
        if (loadGeneration != gen) return@Thread
        val model = GlbModelLoader.loadFromAssets(
          context = appCtx,
          assetPath = sp.assetPath,
          targetSize = sp.worldSize,
          sizeMode = GlbSizeMode.MAX_HORIZONTAL,
          groundAtZero = sp.groundAtZero,
          autoAlignForward = true,
          initialClipNames = if (sp.isWaterTitan) sp.preferredIdleAnims else sp.preferredFlyAnims,
        ) ?: continue
        if (loadGeneration != gen) return@Thread
        val flyClip = model.findAnimation(*sp.preferredFlyAnims)
        val idleClip = model.findAnimation(*sp.preferredIdleAnims)
        pendingGlbUploads.offer(sp.id to WildDragonGlbEntry(model, flyClip, idleClip, sp.isWaterTitan))
      }
    }, "SkarvikGlbLoader").apply {
      isDaemon = true
      priority = Thread.MIN_PRIORITY + 1
      start()
    }
  }

  private fun pollOnePendingGlbUpload() {
    val misc = pendingMiscUploads.poll()
    if (misc != null) {
      misc()
      return
    }
    val next = pendingGlbUploads.poll() ?: return
    val (id, entry) = next
    entry.model.uploadToGpu()
    wildGlbModels[id] = entry
  }

  private fun updateWildDragons() {
    val spawnTick = (totalTime * 20f).toInt()
    for ((idx, wd) in wildDragons.withIndex()) {
      val s = wd.species
      if (s.isWaterTitan) {
        wd.x = s.homeX
        wd.y = s.patrolAlt + sin(totalTime * 0.35f + idx) * 0.9f
        wd.z = s.homeZ
        wd.yawDeg = s.titanYawDeg + sin(totalTime * 0.22f + idx * 1.7f) * 4.5f
        wd.pitchDeg = sin(totalTime * 0.28f + idx) * 1.2f
        wd.rollDeg = 0f
        wd.wingDeg = 0f
        // Faint oceanic aura mist around colossal titans
        if (spawnTick % 12 == (idx % 12)) {
          particles.spawn(
            wd.x + (sin(totalTime * 0.9f + idx) * 18f),
            2.2f,
            wd.z + (cos(totalTime * 0.7f + idx) * 18f),
            0f, 1.4f, 0f,
            2.2f, 520f,
            s.emissiveR, s.emissiveG, s.emissiveB, 0.24f,
          )
        }
      } else {
        val angle = totalTime * s.patrolSpeed + idx * 1.55f
        wd.x = s.homeX + cos(angle) * s.patrolRadius
        wd.z = s.homeZ + sin(angle) * s.patrolRadius * 0.85f
        wd.y = s.patrolAlt + sin(totalTime * 0.55f + idx) * 8.0f
        val tx = -sin(angle) * s.patrolRadius
        val tz = cos(angle) * s.patrolRadius * 0.85f
        wd.yawDeg = atan2(-tx, -tz) * Math3D.RAD_TO_DEG
        wd.pitchDeg = cos(totalTime * 0.55f + idx) * 6.5f
        wd.rollDeg = -18f
        wd.wingDeg = 8f + sin(totalTime * 3.1f + idx * 1.4f) * 18f

        // Subtle glowing wing wisps make distant wild dragons visible in sky haze
        if (spawnTick % 12 == (idx % 12)) {
          particles.spawn(
            wd.x, wd.y, wd.z,
            0f, 0.4f, 0f,
            0.95f, 340f,
            s.emissiveR, s.emissiveG, s.emissiveB, 0.36f,
          )
        }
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

    // Draw the Nordic villagers standing outside their houses with gentle idle breathing
    var borikRenderedWithGlb = false
    var astridRenderedWithGlb = false
    for (i in WorldSettlements.NPCS.indices) {
      val npc = WorldSettlements.NPCS[i]
      val ny = world.sampleRawIslandHeight(npc.x, npc.z).coerceAtLeast(2f)
      if (npc.id == "borik" && stoickNpcModel != null) {
        borikRenderedWithGlb = true
        continue
      }
      if (npc.id == "astrid" && astridNpcModel != null) {
        astridRenderedWithGlb = true
        continue
      }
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

    val needsModelProg = (borikRenderedWithGlb && stoickNpcModel != null) ||
      (astridRenderedWithGlb && astridNpcModel != null) ||
      vikingHouseModel != null
    if (needsModelProg) {
      modelProg.use()
      uploadModelCommonUniforms()
    }

    // Render loaded GLB village chief (Borik / Stoick) with matching shader-pack lighting
    val stoick = stoickNpcModel
    if (borikRenderedWithGlb && stoick != null) {
      val npc = WorldSettlements.NPCS.first { it.id == "borik" }
      val ny = world.sampleRawIslandHeight(npc.x, npc.z).coerceAtLeast(2f)
      stoick.updateAnimation(0, totalTime, loop = true)

      val breathScale = 1f + sin(totalTime * 1.9f) * 0.018f
      val idleSway = sin(totalTime * 1.05f) * 2.5f
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, npc.x, ny, npc.z)
      Matrix.rotateM(modelMatrix, 0, 180f + npc.facingDeg + idleSway, 0f, 1f, 0f)
      Matrix.scaleM(modelMatrix, 0, 1f, breathScale, 1f)
      stoick.draw(modelProg, vpMatrix, modelMatrix)
    }

    // Render animated Astrid GLB NPC at Skarvik Harbor (with distance-aware skinning)
    val astrid = astridNpcModel
    if (astridRenderedWithGlb && astrid != null) {
      val npc = WorldSettlements.NPCS.first { it.id == "astrid" }
      val ny = world.sampleRawIslandHeight(npc.x, npc.z).coerceAtLeast(2f)
      val dx = npc.x - physics.camX; val dz = npc.z - physics.camZ
      val distSq = dx * dx + dz * dz
      if (distSq < 180f * 180f) {
        if (distSq < 70f * 70f || frameCounter % 2 == 0) {
          astrid.updateAnimation(astridIdleClip, totalTime, loop = true)
        }
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, npc.x, ny, npc.z)
        Matrix.rotateM(modelMatrix, 0, 180f + npc.facingDeg, 0f, 1f, 0f)
        astrid.draw(modelProg, vpMatrix, modelMatrix)
      }
    }

    // Render detailed static Viking House GLB at smith_longhouse slot in Skarvik Harbor
    val vHouse = vikingHouseModel
    if (vHouse != null) {
      val house = WorldSettlements.HOUSES.firstOrNull { it.useGlbHouse }
      if (house != null) {
        val hy = world.sampleRawIslandHeight(house.x, house.z).coerceAtLeast(4f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, house.x, hy - 0.35f, house.z)
        Matrix.rotateM(modelMatrix, 0, house.yawDeg, 0f, 1f, 0f)
        vHouse.draw(modelProg, vpMatrix, modelMatrix)
      }
    }
  }

  private fun uploadModelCommonUniforms(fogScale: Float = 1f, rimBoost: Float = 1f, pointBoost: Float = 1f) {
    GLES20.glUniform3f(modelProg.uniform("uCamPos"), physics.camX, physics.camY, physics.camZ)
    GLES20.glUniform3fv(modelProg.uniform("uSunDir"), 1, currentPalette.sunDir, 0)
    GLES20.glUniform3fv(modelProg.uniform("uSunColor"), 1, currentPalette.sunColor, 0)
    GLES20.glUniform3fv(modelProg.uniform("uSunGlowColor"), 1, currentPalette.sunGlowColor, 0)
    GLES20.glUniform3fv(modelProg.uniform("uAmbientSky"), 1, currentPalette.ambientSky, 0)
    GLES20.glUniform3fv(modelProg.uniform("uAmbientGround"), 1, currentPalette.ambientGround, 0)
    GLES20.glUniform3f(
      modelProg.uniform("uRimColor"),
      currentPalette.rimColor[0] * rimBoost,
      currentPalette.rimColor[1] * rimBoost,
      currentPalette.rimColor[2] * rimBoost,
    )
    GLES20.glUniform3fv(modelProg.uniform("uFogColor"), 1, currentPalette.fogColor, 0)
    GLES20.glUniform1f(modelProg.uniform("uFogDensity"), currentPalette.fogDensity * fogScale)
    GLES20.glUniform3f(modelProg.uniform("uPointLightPos"), physics.activeLightX, physics.activeLightY, physics.activeLightZ)
    GLES20.glUniform3f(modelProg.uniform("uPointLightColor"), physics.activeLightR, physics.activeLightG, physics.activeLightB)
    GLES20.glUniform1f(modelProg.uniform("uPointLightIntensity"), physics.activeLightIntensity * pointBoost)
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
    var usingModelProg = false
    var lastFogScale = -1f

    for ((idx, wd) in wildDragons.withIndex()) {
      val s = wd.species
      val dx = wd.x - physics.camX
      val dy = wd.y - physics.camY
      val dz = wd.z - physics.camZ
      val dist = sqrt(dx * dx + dy * dy + dz * dz)

      // Cull non-titans beyond ocean mist; colossal titans loom on the horizon!
      val maxDrawDist = if (s.isWaterTitan) 980f else 520f
      if (dist > maxDrawDist) continue

      val entry = wildGlbModels[s.id]
      if (entry != null) {
        if (!usingModelProg) {
          modelProg.use()
          usingModelProg = true
          lastFogScale = -1f
        }
        val fogScale = if (entry.isTitan) 0.55f else 1.0f
        if (fogScale != lastFogScale) {
          uploadModelCommonUniforms(fogScale = fogScale)
          lastFogScale = fogScale
        }

        // Distance-culled CPU skinning LOD for smooth framerate with 13 rigged dragons
        val shouldSkin = when {
          entry.isTitan && dist < 260f -> true
          entry.isTitan && dist < 520f -> (frameCounter + idx) % 2 == 0
          entry.isTitan -> (frameCounter + idx) % 4 == 0
          dist < 160f -> true
          dist < 340f -> (frameCounter + idx) % 2 == 0
          else -> false
        }
        if (shouldSkin) {
          val clip = if (entry.isTitan) entry.idleClip else entry.flyClip
          val speed = if (entry.isTitan) 0.85f else 1.0f
          entry.model.updateAnimation(clip, totalTime * speed + idx * 0.7f, loop = true)
        }

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, wd.x, wd.y, wd.z)
        Matrix.rotateM(modelMatrix, 0, wd.yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, wd.pitchDeg, 1f, 0f, 0f)
        if (wd.rollDeg != 0f) {
          Matrix.rotateM(modelMatrix, 0, wd.rollDeg, 0f, 0f, 1f)
        }
        entry.model.draw(modelProg, vpMatrix, modelMatrix)
      } else {
        // Lightweight procedural silhouette while the GLB streams in the background
        worldProg.use()
        usingModelProg = false
        uploadWorldCommonUniforms()
        drawDragonInstance(
          x = wd.x, y = wd.y, z = wd.z,
          yawDeg = wd.yawDeg, pitchDeg = wd.pitchDeg, rollDeg = wd.rollDeg,
          wingAngleDeg = wd.wingDeg, wingSweepDeg = 4f,
          tailPhase = totalTime * 3.4f + idx * 1.6f,
          scale = (s.worldSize * 0.14f).coerceIn(0.8f, 3.8f),
          emissiveBoost = 0.75f,
          tintR = (0.45f + s.emissiveR * 0.55f).coerceIn(0f, 1f),
          tintG = (0.45f + s.emissiveG * 0.55f).coerceIn(0f, 1f),
          tintB = (0.45f + s.emissiveB * 0.55f).coerceIn(0f, 1f),
        )
      }
    }
  }

  private fun drawPlayerDragon() {
    val nf = nightFuryModel
    if (nf != null) {
      val clip = when {
        !physics.isMounted -> nfIdleClip
        physics.diveFactor > 0.35f || physics.pitchDeg < -18f -> when {
          physics.rollDeg > 12f -> nfDiveLeftClip
          physics.rollDeg < -12f -> nfDiveRightClip
          else -> nfDiveClip
        }
        physics.pitchDeg > 14f -> when {
          physics.rollDeg > 12f -> nfClimbLeftClip
          physics.rollDeg < -12f -> nfClimbRightClip
          else -> nfClimbClip
        }
        physics.speed < 20f -> nfFlyHoverClip
        physics.rollDeg > 12f -> nfFlyLeftClip
        physics.rollDeg < -12f -> nfFlyRightClip
        physics.speed > 44f -> nfFlyFastClip
        else -> nfFlyCruiseClip
      }
      nf.updateAnimation(clip, nfAnimTime, loop = true)

      modelProg.use()
      val buffGlow = if (physics.activeBuff != null) 0.25f else 0f
      val plasmaRim = 1.0f + physics.emissivePulse * 0.85f + buffGlow
      uploadModelCommonUniforms(fogScale = 0.85f, rimBoost = plasmaRim, pointBoost = 1.25f)

      val groundLift = if (physics.isMounted) 0f else 1.4f
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, physics.posX, physics.posY + groundLift, physics.posZ)
      Matrix.rotateM(modelMatrix, 0, physics.yawDeg, 0f, 1f, 0f)
      if (physics.isMounted) {
        Matrix.rotateM(modelMatrix, 0, physics.pitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, physics.rollDeg, 0f, 0f, 1f)
      }
      nf.draw(modelProg, vpMatrix, modelMatrix)
      return
    }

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
