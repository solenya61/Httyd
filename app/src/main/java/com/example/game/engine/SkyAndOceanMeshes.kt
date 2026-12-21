package com.example.game.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object SkyAndOceanMeshes {
  fun buildSkyDome(radius: Float = 1f, latBands: Int = 18, lonBands: Int = 28): SimpleMesh {
    val floats = FloatArray(latBands * lonBands * 6 * 3)
    var idx = 0
    for (lat in 0 until latBands) {
      val t0 = (lat.toFloat() / latBands) * PI.toFloat()
      val t1 = ((lat + 1).toFloat() / latBands) * PI.toFloat()
      val y0 = cos(t0) * radius; val r0 = sin(t0) * radius
      val y1 = cos(t1) * radius; val r1 = sin(t1) * radius
      for (lon in 0 until lonBands) {
        val p0 = (lon.toFloat() / lonBands) * 2f * PI.toFloat()
        val p1 = ((lon + 1).toFloat() / lonBands) * 2f * PI.toFloat()
        val x00 = r0 * cos(p0); val z00 = r0 * sin(p0)
        val x01 = r0 * cos(p1); val z01 = r0 * sin(p1)
        val x10 = r1 * cos(p0); val z10 = r1 * sin(p0)
        val x11 = r1 * cos(p1); val z11 = r1 * sin(p1)
        floats[idx++] = x00; floats[idx++] = y0; floats[idx++] = z00
        floats[idx++] = x10; floats[idx++] = y1; floats[idx++] = z10
        floats[idx++] = x11; floats[idx++] = y1; floats[idx++] = z11
        floats[idx++] = x00; floats[idx++] = y0; floats[idx++] = z00
        floats[idx++] = x11; floats[idx++] = y1; floats[idx++] = z11
        floats[idx++] = x01; floats[idx++] = y0; floats[idx++] = z01
      }
    }
    val buf = ByteBuffer.allocateDirect(floats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    buf.put(floats)
    buf.position(0)
    return SimpleMesh(buf, floats.size / 3, 3)
  }

  /**
   * Builds a world-following ocean XZ grid with higher density near the center
   * and expansive horizon reach so water seamlessly meets the sky fog.
   */
  fun buildOceanGrid(gridSize: Int = 72, halfExtent: Float = 760f): SimpleMesh {
    val floats = FloatArray(gridSize * gridSize * 6 * 2)
    var idx = 0
    fun warp(u: Float): Float {
      // Non-linear radial spacing: fine waves close to dragon, smooth reach to horizon
      val s = u * 2f - 1f
      val absS = kotlin.math.abs(s)
      return (if (s < 0f) -1f else 1f) * (absS * absS * 0.65f + absS * 0.35f) * halfExtent
    }
    for (gz in 0 until gridSize) {
      val z0 = warp(gz.toFloat() / gridSize)
      val z1 = warp((gz + 1).toFloat() / gridSize)
      for (gx in 0 until gridSize) {
        val x0 = warp(gx.toFloat() / gridSize)
        val x1 = warp((gx + 1).toFloat() / gridSize)
        floats[idx++] = x0; floats[idx++] = z0
        floats[idx++] = x0; floats[idx++] = z1
        floats[idx++] = x1; floats[idx++] = z1
        floats[idx++] = x0; floats[idx++] = z0
        floats[idx++] = x1; floats[idx++] = z1
        floats[idx++] = x1; floats[idx++] = z0
      }
    }
    val buf = ByteBuffer.allocateDirect(floats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    buf.put(floats)
    buf.position(0)
    return SimpleMesh(buf, floats.size / 2, 2)
  }
}
