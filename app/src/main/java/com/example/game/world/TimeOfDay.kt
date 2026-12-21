package com.example.game.world

import com.example.R
import kotlin.math.sqrt

data class AtmospherePalette(
  val sunDir: FloatArray,
  val skyZenith: FloatArray,
  val skyMid: FloatArray,
  val skyHorizon: FloatArray,
  val sunColor: FloatArray,
  val sunGlowColor: FloatArray,
  val cloudLit: FloatArray,
  val cloudShadow: FloatArray,
  val fogColor: FloatArray,
  val fogDensity: Float,
  val waterDeep: FloatArray,
  val waterShallow: FloatArray,
  val waterFoam: FloatArray,
  val ambientSky: FloatArray,
  val ambientGround: FloatArray,
  val rimColor: FloatArray,
  val starIntensity: Float,
  val sunGlareStrength: Float,
)

enum class TimeOfDay(val labelRes: Int) {
  GOLDEN(R.string.time_golden),
  DAY(R.string.time_day),
  DUSK(R.string.time_dusk),
  NIGHT(R.string.time_night);

  fun next(): TimeOfDay = entries[(ordinal + 1) % entries.size]

  fun palette(): AtmospherePalette = when (this) {
    GOLDEN -> AtmospherePalette(
      sunDir = normalizeVec(0.58f, 0.21f, -0.78f),
      skyZenith = floatArrayOf(0.11f, 0.20f, 0.39f),
      skyMid = floatArrayOf(0.35f, 0.41f, 0.56f),
      skyHorizon = floatArrayOf(0.95f, 0.62f, 0.38f),
      sunColor = floatArrayOf(1.00f, 0.88f, 0.66f),
      sunGlowColor = floatArrayOf(1.00f, 0.58f, 0.29f),
      cloudLit = floatArrayOf(1.00f, 0.82f, 0.63f),
      cloudShadow = floatArrayOf(0.32f, 0.31f, 0.44f),
      fogColor = floatArrayOf(0.84f, 0.58f, 0.43f),
      fogDensity = 0.0020f,
      waterDeep = floatArrayOf(0.05f, 0.14f, 0.23f),
      waterShallow = floatArrayOf(0.10f, 0.34f, 0.36f),
      waterFoam = floatArrayOf(0.96f, 0.86f, 0.76f),
      ambientSky = floatArrayOf(0.34f, 0.39f, 0.58f),
      ambientGround = floatArrayOf(0.24f, 0.19f, 0.22f),
      rimColor = floatArrayOf(1.00f, 0.69f, 0.39f),
      starIntensity = 0.08f,
      sunGlareStrength = 0.55f,
    )
    DAY -> AtmospherePalette(
      sunDir = normalizeVec(0.38f, 0.66f, -0.64f),
      skyZenith = floatArrayOf(0.14f, 0.39f, 0.70f),
      skyMid = floatArrayOf(0.37f, 0.62f, 0.86f),
      skyHorizon = floatArrayOf(0.76f, 0.86f, 0.94f),
      sunColor = floatArrayOf(1.00f, 0.97f, 0.89f),
      sunGlowColor = floatArrayOf(0.98f, 0.91f, 0.76f),
      cloudLit = floatArrayOf(0.99f, 0.99f, 1.00f),
      cloudShadow = floatArrayOf(0.56f, 0.66f, 0.78f),
      fogColor = floatArrayOf(0.72f, 0.82f, 0.91f),
      fogDensity = 0.0017f,
      waterDeep = floatArrayOf(0.04f, 0.19f, 0.32f),
      waterShallow = floatArrayOf(0.11f, 0.45f, 0.48f),
      waterFoam = floatArrayOf(0.93f, 0.97f, 1.00f),
      ambientSky = floatArrayOf(0.46f, 0.58f, 0.76f),
      ambientGround = floatArrayOf(0.26f, 0.31f, 0.30f),
      rimColor = floatArrayOf(0.84f, 0.93f, 1.00f),
      starIntensity = 0.0f,
      sunGlareStrength = 0.32f,
    )
    DUSK -> AtmospherePalette(
      sunDir = normalizeVec(-0.55f, 0.11f, -0.83f),
      skyZenith = floatArrayOf(0.07f, 0.09f, 0.22f),
      skyMid = floatArrayOf(0.26f, 0.19f, 0.37f),
      skyHorizon = floatArrayOf(0.84f, 0.39f, 0.36f),
      sunColor = floatArrayOf(1.00f, 0.62f, 0.42f),
      sunGlowColor = floatArrayOf(0.96f, 0.36f, 0.38f),
      cloudLit = floatArrayOf(0.95f, 0.52f, 0.47f),
      cloudShadow = floatArrayOf(0.19f, 0.17f, 0.31f),
      fogColor = floatArrayOf(0.56f, 0.30f, 0.34f),
      fogDensity = 0.0022f,
      waterDeep = floatArrayOf(0.04f, 0.07f, 0.16f),
      waterShallow = floatArrayOf(0.11f, 0.22f, 0.29f),
      waterFoam = floatArrayOf(0.88f, 0.68f, 0.68f),
      ambientSky = floatArrayOf(0.28f, 0.24f, 0.44f),
      ambientGround = floatArrayOf(0.16f, 0.12f, 0.20f),
      rimColor = floatArrayOf(0.98f, 0.49f, 0.42f),
      starIntensity = 0.55f,
      sunGlareStrength = 0.42f,
    )
    NIGHT -> AtmospherePalette(
      sunDir = normalizeVec(-0.42f, 0.42f, -0.80f),
      skyZenith = floatArrayOf(0.02f, 0.04f, 0.10f),
      skyMid = floatArrayOf(0.05f, 0.11f, 0.20f),
      skyHorizon = floatArrayOf(0.11f, 0.25f, 0.34f),
      sunColor = floatArrayOf(0.72f, 0.87f, 0.98f),
      sunGlowColor = floatArrayOf(0.28f, 0.66f, 0.72f),
      cloudLit = floatArrayOf(0.24f, 0.43f, 0.52f),
      cloudShadow = floatArrayOf(0.06f, 0.09f, 0.16f),
      fogColor = floatArrayOf(0.09f, 0.19f, 0.27f),
      fogDensity = 0.0021f,
      waterDeep = floatArrayOf(0.02f, 0.05f, 0.11f),
      waterShallow = floatArrayOf(0.05f, 0.18f, 0.24f),
      waterFoam = floatArrayOf(0.56f, 0.80f, 0.86f),
      ambientSky = floatArrayOf(0.15f, 0.25f, 0.38f),
      ambientGround = floatArrayOf(0.08f, 0.10f, 0.16f),
      rimColor = floatArrayOf(0.36f, 0.82f, 0.90f),
      starIntensity = 1.0f,
      sunGlareStrength = 0.26f,
    )
  }
}

private fun normalizeVec(x: Float, y: Float, z: Float): FloatArray {
  val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-5f)
  return floatArrayOf(x / len, y / len, z / len)
}

fun lerpAtmosphere(a: AtmospherePalette, b: AtmospherePalette, t: Float): AtmospherePalette {
  val k = t.coerceIn(0f, 1f)
  fun lerpArr(u: FloatArray, v: FloatArray): FloatArray = FloatArray(u.size) { i ->
    u[i] + (v[i] - u[i]) * k
  }
  val sd = lerpArr(a.sunDir, b.sunDir)
  val len = sqrt(sd[0] * sd[0] + sd[1] * sd[1] + sd[2] * sd[2]).coerceAtLeast(1e-5f)
  sd[0] /= len; sd[1] /= len; sd[2] /= len
  return AtmospherePalette(
    sunDir = sd,
    skyZenith = lerpArr(a.skyZenith, b.skyZenith),
    skyMid = lerpArr(a.skyMid, b.skyMid),
    skyHorizon = lerpArr(a.skyHorizon, b.skyHorizon),
    sunColor = lerpArr(a.sunColor, b.sunColor),
    sunGlowColor = lerpArr(a.sunGlowColor, b.sunGlowColor),
    cloudLit = lerpArr(a.cloudLit, b.cloudLit),
    cloudShadow = lerpArr(a.cloudShadow, b.cloudShadow),
    fogColor = lerpArr(a.fogColor, b.fogColor),
    fogDensity = a.fogDensity + (b.fogDensity - a.fogDensity) * k,
    waterDeep = lerpArr(a.waterDeep, b.waterDeep),
    waterShallow = lerpArr(a.waterShallow, b.waterShallow),
    waterFoam = lerpArr(a.waterFoam, b.waterFoam),
    ambientSky = lerpArr(a.ambientSky, b.ambientSky),
    ambientGround = lerpArr(a.ambientGround, b.ambientGround),
    rimColor = lerpArr(a.rimColor, b.rimColor),
    starIntensity = a.starIntensity + (b.starIntensity - a.starIntensity) * k,
    sunGlareStrength = a.sunGlareStrength + (b.sunGlareStrength - a.sunGlareStrength) * k,
  )
}
