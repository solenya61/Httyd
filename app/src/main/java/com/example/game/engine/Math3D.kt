package com.example.game.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

object Math3D {
  const val DEG_TO_RAD = (PI / 180.0).toFloat()
  const val RAD_TO_DEG = (180.0 / PI).toFloat()

  fun clamp(v: Float, minV: Float, maxV: Float): Float =
    if (v < minV) minV else if (v > maxV) maxV else v

  fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

  fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = clamp((x - edge0) / (edge1 - edge0), 0f, 1f)
    return t * t * (3f - 2f * t)
  }

  fun damp(current: Float, target: Float, lambda: Float, dt: Float): Float =
    lerp(current, target, 1f - kotlin.math.exp(-lambda * dt))

  fun wrapAngleDeg(deg: Float): Float {
    var a = deg % 360f
    if (a > 180f) a -= 360f
    if (a < -180f) a += 360f
    return a
  }

  fun hash2(ix: Int, iz: Int): Float {
    var n = ix * 374761393 + iz * 668265263
    n = (n xor (n shr 13)) * 1274126177
    n = n xor (n shr 16)
    return ((n and 0x7FFFFFFF).toFloat() / 2147483647f)
  }

  fun valueNoise2(x: Float, z: Float): Float {
    val ix = floor(x).toInt()
    val iz = floor(z).toInt()
    val fx = x - ix
    val fz = z - iz
    val u = fx * fx * (3f - 2f * fx)
    val v = fz * fz * (3f - 2f * fz)
    val a = hash2(ix, iz)
    val b = hash2(ix + 1, iz)
    val c = hash2(ix, iz + 1)
    val d = hash2(ix + 1, iz + 1)
    return lerp(lerp(a, b, u), lerp(c, d, u), v)
  }

  fun fbm2(x: Float, z: Float, octaves: Int = 4): Float {
    var value = 0f
    var amp = 0.5f
    var freq = 1f
    var norm = 0f
    for (i in 0 until octaves) {
      value += valueNoise2(x * freq, z * freq) * amp
      norm += amp
      freq *= 2.03f
      amp *= 0.48f
    }
    return value / norm.coerceAtLeast(1e-5f)
  }

  fun ridged2(x: Float, z: Float, octaves: Int = 3): Float {
    var value = 0f
    var amp = 0.5f
    var freq = 1f
    var norm = 0f
    for (i in 0 until octaves) {
      val n = valueNoise2(x * freq, z * freq) * 2f - 1f
      val r = 1f - kotlin.math.abs(n)
      value += r * r * amp
      norm += amp
      freq *= 2.1f
      amp *= 0.5f
    }
    return value / norm.coerceAtLeast(1e-5f)
  }

  fun normalize(x: Float, y: Float, z: Float, out: FloatArray, offset: Int = 0) {
    val len = sqrt(x * x + y * y + z * z)
    if (len > 1e-6f) {
      out[offset] = x / len
      out[offset + 1] = y / len
      out[offset + 2] = z / len
    } else {
      out[offset] = 0f
      out[offset + 1] = 1f
      out[offset + 2] = 0f
    }
  }

  fun cross(
    ax: Float, ay: Float, az: Float,
    bx: Float, by: Float, bz: Float,
    out: FloatArray,
    offset: Int = 0,
  ) {
    out[offset] = ay * bz - az * by
    out[offset + 1] = az * bx - ax * bz
    out[offset + 2] = ax * by - ay * bx
  }

  fun dot(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float): Float =
    ax * bx + ay * by + az * bz

  fun forwardFromYawPitch(yawDeg: Float, pitchDeg: Float, out: FloatArray) {
    val yaw = yawDeg * DEG_TO_RAD
    val pitch = pitchDeg * DEG_TO_RAD
    val cp = cos(pitch)
    out[0] = -sin(yaw) * cp
    out[1] = sin(pitch)
    out[2] = -cos(yaw) * cp
  }
}
