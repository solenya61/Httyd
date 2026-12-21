package com.example.game.engine

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.random.Random

/**
 * Zero-GC pooled particle renderer for campfire embers/smoke, cave fireflies,
 * sea spray, wind streaks, and glowing plasma breath bolts.
 * Vertex layout: pos(3) + size(1) + color(4) = 8 floats.
 */
class ParticleSystem(private val maxParticles: Int = 420) {
  private val px = FloatArray(maxParticles)
  private val py = FloatArray(maxParticles)
  private val pz = FloatArray(maxParticles)
  private val vx = FloatArray(maxParticles)
  private val vy = FloatArray(maxParticles)
  private val vz = FloatArray(maxParticles)
  private val life = FloatArray(maxParticles)
  private val maxLife = FloatArray(maxParticles)
  private val size = FloatArray(maxParticles)
  private val r = FloatArray(maxParticles)
  private val g = FloatArray(maxParticles)
  private val b = FloatArray(maxParticles)
  private val a = FloatArray(maxParticles)

  private var cursor = 0
  private val packed = FloatArray(maxParticles * 8)
  private val buffer: FloatBuffer = ByteBuffer.allocateDirect(packed.size * 4)
    .order(ByteOrder.nativeOrder())
    .asFloatBuffer()
  private val rng = Random(42)
  private var ambientTimer = 0f

  fun spawn(
    x: Float, y: Float, z: Float,
    velX: Float, velY: Float, velZ: Float,
    lifeSec: Float,
    pointSize: Float,
    cr: Float, cg: Float, cb: Float, ca: Float,
  ) {
    val i = cursor
    cursor = (cursor + 1) % maxParticles
    px[i] = x; py[i] = y; pz[i] = z
    vx[i] = velX; vy[i] = velY; vz[i] = velZ
    life[i] = lifeSec; maxLife[i] = lifeSec.coerceAtLeast(0.05f)
    size[i] = pointSize
    r[i] = cr; g[i] = cg; b[i] = cb; a[i] = ca
  }

  fun spawnSpray(x: Float, y: Float, z: Float, intensity: Float) {
    if (rng.nextFloat() > 0.72f * intensity + 0.15f) return
    val spreadX = (rng.nextFloat() - 0.5f) * 6.5f
    val spreadZ = (rng.nextFloat() - 0.5f) * 6.5f
    spawn(
      x + spreadX, y + 0.4f, z + spreadZ,
      spreadX * 1.4f, 4.5f + rng.nextFloat() * 5.0f, spreadZ * 1.4f,
      0.85f + rng.nextFloat() * 0.4f,
      460f + intensity * 380f,
      0.86f, 0.96f, 1.0f, 0.55f * intensity + 0.15f,
    )
  }

  fun spawnDustPuff(x: Float, y: Float, z: Float) {
    for (k in 0 until 4) {
      spawn(
        x + (rng.nextFloat() - 0.5f) * 3f,
        y + (rng.nextFloat() - 0.5f) * 2f,
        z + (rng.nextFloat() - 0.5f) * 3f,
        (rng.nextFloat() - 0.5f) * 6f,
        1.5f + rng.nextFloat() * 3f,
        (rng.nextFloat() - 0.5f) * 6f,
        0.7f,
        520f,
        0.84f, 0.76f, 0.66f, 0.55f,
      )
    }
  }

  fun spawnBerryBurst(x: Float, y: Float, z: Float, cr: Float, cg: Float, cb: Float) {
    for (k in 0 until 18) {
      spawn(
        x + (rng.nextFloat() - 0.5f) * 2f,
        y + (rng.nextFloat() - 0.5f) * 2f,
        z + (rng.nextFloat() - 0.5f) * 2f,
        (rng.nextFloat() - 0.5f) * 18f,
        (rng.nextFloat() - 0.5f) * 12f + 4f,
        (rng.nextFloat() - 0.5f) * 18f,
        1.1f + rng.nextFloat() * 0.45f,
        780f,
        cr, cg, cb, 0.95f,
      )
    }
  }

  fun update(dt: Float, world: ArchipelagoWorld, physics: FlightPhysics, discoveredIds: Set<String>) {
    ambientTimer += dt
    if (ambientTimer > 0.08f) {
      ambientTimer = 0f
      // Warm campfire ember & rising golden beacon wisps on undiscovered landmarks
      for (i in world.campfirePoints.indices) {
        val bp = world.campfirePoints[i]
        val lm = com.example.game.world.SkarvikLandmarks.ALL.getOrNull(i)
        val isDiscovered = lm != null && lm.id in discoveredIds
        if (!isDiscovered || rng.nextFloat() < 0.35f) {
          spawn(
            bp.x + (rng.nextFloat() - 0.5f) * 5.5f,
            bp.y + rng.nextFloat() * 2f,
            bp.z + (rng.nextFloat() - 0.5f) * 5.5f,
            (rng.nextFloat() - 0.5f) * 2.2f + 1.4f,
            9.5f + rng.nextFloat() * 5.5f,
            (rng.nextFloat() - 0.5f) * 2.2f,
            if (isDiscovered) 2.6f else 4.2f,
            if (isDiscovered) 420f else 840f,
            bp.r, bp.g, bp.b,
            if (isDiscovered) 0.38f else 0.78f,
          )
        }
      }
      // Subtle glowing cave crystal fireflies
      if (world.caveGlowPoints.isNotEmpty()) {
        val cg = world.caveGlowPoints[rng.nextInt(world.caveGlowPoints.size)]
        spawn(
          cg.x + (rng.nextFloat() - 0.5f) * 6f,
          cg.y + (rng.nextFloat() - 0.5f) * 5f,
          cg.z + (rng.nextFloat() - 0.5f) * 6f,
          (rng.nextFloat() - 0.5f) * 1.4f,
          0.6f + rng.nextFloat() * 1.6f,
          (rng.nextFloat() - 0.5f) * 1.4f,
          2.2f,
          460f,
          cg.r, cg.g, cg.b, 0.72f,
        )
      }
      // Lighthouse golden halo spark
      spawn(
        world.lanternPos[0] + (rng.nextFloat() - 0.5f) * 3f,
        world.lanternPos[1] + (rng.nextFloat() - 0.5f) * 2f,
        world.lanternPos[2] + (rng.nextFloat() - 0.5f) * 3f,
        (rng.nextFloat() - 0.5f) * 2f,
        3.5f + rng.nextFloat() * 3f,
        (rng.nextFloat() - 0.5f) * 2f,
        1.8f,
        980f,
        1.0f, 0.80f, 0.36f, 0.72f,
      )
      // Shimmering aura motes around active sky berries
      for (i in com.example.game.world.FieldCatalog.BERRIES.indices) {
        if (physics.berryRespawnTimers[i] > 0f) continue
        val berry = com.example.game.world.FieldCatalog.BERRIES[i]
        spawn(
          berry.x + (rng.nextFloat() - 0.5f) * 4.5f,
          berry.y + (rng.nextFloat() - 0.5f) * 3.5f,
          berry.z + (rng.nextFloat() - 0.5f) * 4.5f,
          (rng.nextFloat() - 0.5f) * 1.6f,
          2.2f + rng.nextFloat() * 2.2f,
          (rng.nextFloat() - 0.5f) * 1.6f,
          1.6f,
          560f,
          berry.colorR, berry.colorG, berry.colorB, 0.85f,
        )
      }
    }

    // Active dragon plasma breath glowing core + ember trail
    for (bolt in physics.activeBolts) {
      spawn(
        bolt.x + (rng.nextFloat() - 0.5f) * 1.1f,
        bolt.y + (rng.nextFloat() - 0.5f) * 1.1f,
        bolt.z + (rng.nextFloat() - 0.5f) * 1.1f,
        (rng.nextFloat() - 0.5f) * 3.5f,
        (rng.nextFloat() - 0.5f) * 3.5f,
        (rng.nextFloat() - 0.5f) * 3.5f,
        0.48f,
        1250f,
        0.46f, 0.90f, 1.0f, 0.95f,
      )
      spawn(
        bolt.x,
        bolt.y,
        bolt.z,
        (rng.nextFloat() - 0.5f) * 5f,
        (rng.nextFloat() - 0.5f) * 5f,
        (rng.nextFloat() - 0.5f) * 5f,
        0.32f,
        780f,
        1.0f, 0.85f, 0.52f, 0.90f,
      )
    }

    // High-speed wingtip air streaks during fast dives
    if (physics.diveFactor > 0.38f && rng.nextFloat() < 0.75f) {
      val yawRad = physics.yawDeg * Math3D.DEG_TO_RAD
      val rx = kotlin.math.cos(yawRad)
      val rz = -kotlin.math.sin(yawRad)
      val side = if (rng.nextBoolean()) 1f else -1f
      spawn(
        physics.posX + rx * side * 6.5f,
        physics.posY + (rng.nextFloat() - 0.5f) * 1.2f,
        physics.posZ + rz * side * 6.5f,
        -physics.forwardVec[0] * 14f,
        -physics.forwardVec[1] * 14f,
        -physics.forwardVec[2] * 14f,
        0.42f,
        240f,
        0.95f, 0.98f, 1.0f, 0.45f * physics.diveFactor,
      )
    }

    for (i in 0 until maxParticles) {
      if (life[i] > 0f) {
        life[i] -= dt
        px[i] += vx[i] * dt
        py[i] += vy[i] * dt
        pz[i] += vz[i] * dt
      }
    }
  }

  fun draw(aPos: Int, aSize: Int, aColor: Int) {
    var count = 0
    for (i in 0 until maxParticles) {
      val l = life[i]
      if (l <= 0f) continue
      val t = (l / maxLife[i]).coerceIn(0f, 1f)
      val o = count * 8
      packed[o] = px[i]
      packed[o + 1] = py[i]
      packed[o + 2] = pz[i]
      packed[o + 3] = size[i] * (0.65f + 0.55f * (1f - t))
      packed[o + 4] = r[i]
      packed[o + 5] = g[i]
      packed[o + 6] = b[i]
      packed[o + 7] = a[i] * t
      count++
    }
    if (count == 0) return

    buffer.position(0)
    buffer.put(packed, 0, count * 8)
    buffer.position(0)

    GLES20.glEnableVertexAttribArray(aPos)
    GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 32, buffer)
    buffer.position(3)
    GLES20.glEnableVertexAttribArray(aSize)
    GLES20.glVertexAttribPointer(aSize, 1, GLES20.GL_FLOAT, false, 32, buffer)
    buffer.position(4)
    GLES20.glEnableVertexAttribArray(aColor)
    GLES20.glVertexAttribPointer(aColor, 4, GLES20.GL_FLOAT, false, 32, buffer)

    GLES20.glDrawArrays(GLES20.GL_POINTS, 0, count)
  }
}
