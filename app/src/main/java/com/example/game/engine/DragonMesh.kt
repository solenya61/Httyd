package com.example.game.engine

/**
 * Sleek, streamlined aerodynamic rider dragon (not blocky!).
 * Forward direction is -Z, up is +Y, right is +X.
 */
class DragonRig {
  lateinit var bodyMesh: ColorMesh
    private set
  lateinit var wingLeftMesh: ColorMesh
    private set
  lateinit var wingRightMesh: ColorMesh
    private set
  lateinit var tailMidMesh: ColorMesh
    private set
  lateinit var tailTipMesh: ColorMesh
    private set

  fun buildAll() {
    bodyMesh = buildBodyAndRider()
    wingLeftMesh = buildWing(sign = -1f)
    wingRightMesh = buildWing(sign = 1f)
    tailMidMesh = buildTailMid()
    tailTipMesh = buildTailTip()
  }

  private fun buildBodyAndRider(): ColorMesh {
    val mb = MeshBuilder(12000)
    // Obsidian-indigo glossy scale palette catching warm sunset & teal rim lights
    val bodyR = 0.11f; val bodyG = 0.13f; val bodyB = 0.18f
    val bellyR = 0.18f; val bellyG = 0.21f; val bellyB = 0.27f
    val ridgeR = 0.28f; val ridgeG = 0.88f; val ridgeB = 0.96f // subtle glowing dorsal spine

    // Streamlined fuselage loft (z from +2.4 hip to -3.6 snout)
    val stations = arrayOf(
      // z, halfW, halfH, yOffset
      floatArrayOf(2.5f, 0.42f, 0.38f, 0.05f),
      floatArrayOf(1.2f, 0.72f, 0.58f, 0.02f),
      floatArrayOf(-0.2f, 0.92f, 0.72f, 0.0f),
      floatArrayOf(-1.5f, 0.74f, 0.62f, 0.08f),
      floatArrayOf(-2.4f, 0.42f, 0.38f, 0.22f),
      floatArrayOf(-3.1f, 0.48f, 0.40f, 0.32f),
      floatArrayOf(-3.8f, 0.58f, 0.34f, 0.30f),
      floatArrayOf(-4.5f, 0.30f, 0.20f, 0.22f),
    )

    for (i in 0 until stations.size - 1) {
      val a = stations[i]
      val b = stations[i + 1]
      val az = a[0]; val aw = a[1]; val ah = a[2]; val ay = a[3]
      val bz = b[0]; val bw = b[1]; val bh = b[2]; val by = b[3]
      val segs = 8
      for (s in 0 until segs) {
        val p0 = (s.toFloat() / segs) * (2f * kotlin.math.PI.toFloat())
        val p1 = ((s + 1).toFloat() / segs) * (2f * kotlin.math.PI.toFloat())
        val ca0 = kotlin.math.cos(p0); val sa0 = kotlin.math.sin(p0)
        val ca1 = kotlin.math.cos(p1); val sa1 = kotlin.math.sin(p1)
        val isBelly = sa0 < -0.25f && sa1 < -0.25f
        val r = if (isBelly) bellyR else bodyR
        val g = if (isBelly) bellyG else bodyG
        val bl = if (isBelly) bellyB else bodyB
        mb.quadFlat(
          ca0 * aw, ay + sa0 * ah, az,
          ca1 * aw, ay + sa1 * ah, az,
          ca1 * bw, by + sa1 * bh, bz,
          ca0 * bw, by + sa0 * bh, bz,
          r, g, bl,
        )
      }
    }

    // Swept sleek ear/horn fins behind the head
    for (side in listOf(-1f, 1f)) {
      mb.triFlat(
        side * 0.34f, 0.58f, -3.55f,
        side * 0.85f, 0.92f, -2.15f,
        side * 0.22f, 0.42f, -3.05f,
        bodyR * 1.1f, bodyG * 1.1f, bodyB * 1.2f,
      )
      mb.triFlat(
        side * 0.34f, 0.58f, -3.55f,
        side * 0.22f, 0.42f, -3.05f,
        side * 0.85f, 0.92f, -2.15f,
        bodyR * 0.9f, bodyG * 0.95f, bodyB * 1.1f,
      )
      // Secondary lower cheek ear fin
      mb.triFlat(
        side * 0.46f, 0.38f, -3.45f,
        side * 0.96f, 0.44f, -2.55f,
        side * 0.42f, 0.22f, -3.10f,
        bodyR * 1.05f, bodyG * 1.1f, bodyB * 1.2f,
      )
      // Glowing warm-amber / teal eyes catching cinematic shader light
      mb.box(side * 0.36f, 0.42f, -3.95f, 0.16f, 0.12f, 0.24f, 0.98f, 0.84f, 0.38f, 0.48f)
    }

    // Dorsal glowing crest spines down neck and back (alpha 0.52 = emissive pulse)
    for (i in 0 until 6) {
      val sz = -2.4f + i * 0.78f
      val sy = 0.52f + (if (i < 2) 0.18f else 0.08f)
      val sh = 0.42f + (if (i == 2) 0.18f else 0f)
      mb.triFlat(0f, sy, sz - 0.32f, 0.06f, sy + sh, sz + 0.28f, -0.06f, sy, sz + 0.36f, ridgeR, ridgeG, ridgeB, 0.52f)
      mb.triFlat(0f, sy, sz - 0.32f, -0.06f, sy, sz + 0.36f, 0.06f, sy + sh, sz + 0.28f, ridgeR, ridgeG, ridgeB, 0.52f)
    }

    // Tucked aerodynamic legs along belly
    for (side in listOf(-1f, 1f)) {
      mb.box(side * 0.56f, -0.45f, -0.6f, 0.28f, 0.42f, 0.95f, bodyR, bodyG, bodyB)
      mb.box(side * 0.48f, -0.38f, 1.4f, 0.32f, 0.44f, 1.15f, bodyR, bodyG, bodyB)
    }

    // Sleek Rider silhouette leaning forward into the wind with flowing dark-crimson scarf
    mb.box(0f, 0.98f, -0.65f, 0.52f, 0.72f, 0.48f, 0.17f, 0.14f, 0.13f) // leather armor torso
    mb.box(0f, 1.48f, -0.82f, 0.34f, 0.34f, 0.34f, 0.76f, 0.60f, 0.48f) // head
    mb.box(0f, 1.56f, -0.82f, 0.38f, 0.24f, 0.38f, 0.20f, 0.16f, 0.14f) // wind helmet
    // Trailing Nordic scarf accent (high-contrast ember crimson against sunset sky!)
    mb.triFlat(0f, 1.24f, -0.48f, 0.24f, 1.18f, 0.85f, -0.22f, 1.28f, 0.75f, 0.80f, 0.26f, 0.19f)
    mb.triFlat(0f, 1.24f, -0.48f, -0.22f, 1.28f, 0.75f, 0.24f, 1.18f, 0.85f, 0.72f, 0.22f, 0.16f)

    // Subtle saddle strap
    mb.box(0f, 0.62f, -0.58f, 1.05f, 0.24f, 0.78f, 0.36f, 0.22f, 0.14f)

    return mb.build()
  }

  private fun buildWing(sign: Float): ColorMesh {
    val mb = MeshBuilder(6000)
    // Wing root at local (0, 0, 0); extends outward along sign * +X
    val sparR = 0.14f; val sparG = 0.16f; val sparB = 0.22f
    val memR = 0.09f; val memG = 0.11f; val memB = 0.16f
    val edgeR = 0.19f; val edgeG = 0.24f; val edgeB = 0.34f

    val pRootF = floatArrayOf(0f, 0f, -0.85f)
    val pRootB = floatArrayOf(0f, -0.05f, 1.35f)
    val pElbowF = floatArrayOf(sign * 3.1f, 0.38f, -1.65f)
    val pElbowB = floatArrayOf(sign * 2.8f, 0.08f, 1.75f)
    val pMidTip = floatArrayOf(sign * 5.9f, 0.56f, -0.45f)
    val pOuterTip = floatArrayOf(sign * 7.8f, 0.42f, 0.95f)
    val pScallopA = floatArrayOf(sign * 4.5f, 0.08f, 2.35f)
    val pScallopB = floatArrayOf(sign * 6.0f, 0.14f, 2.25f)

    fun doubleTri(a: FloatArray, b: FloatArray, c: FloatArray, r: Float, g: Float, bl: Float) {
      mb.triFlat(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], r, g, bl)
      mb.triFlat(a[0], a[1], a[2], c[0], c[1], c[2], b[0], b[1], b[2], r * 0.92f, g * 0.94f, bl * 1.05f)
    }

    // Thick aerodynamic leading bone spar
    mb.quadFlat(
      pRootF[0], pRootF[1] + 0.14f, pRootF[2],
      pElbowF[0], pElbowF[1] + 0.11f, pElbowF[2],
      pElbowF[0], pElbowF[1] - 0.10f, pElbowF[2],
      pRootF[0], pRootF[1] - 0.12f, pRootF[2],
      sparR, sparG, sparB,
    )
    mb.quadFlat(
      pElbowF[0], pElbowF[1] + 0.10f, pElbowF[2],
      pMidTip[0], pMidTip[1] + 0.07f, pMidTip[2],
      pMidTip[0], pMidTip[1] - 0.07f, pMidTip[2],
      pElbowF[0], pElbowF[1] - 0.08f, pElbowF[2],
      sparR, sparG, sparB,
    )

    // Broad inner membrane
    doubleTri(pRootF, pElbowF, pRootB, memR, memG, memB)
    doubleTri(pRootB, pElbowF, pElbowB, memR, memG, memB)
    // Mid wing fan
    doubleTri(pElbowF, pMidTip, pElbowB, memR * 1.06f, memG * 1.06f, memB * 1.12f)
    doubleTri(pElbowB, pMidTip, pScallopA, memR * 1.02f, memG * 1.05f, memB * 1.12f)
    // Outer sweeping razor tip
    doubleTri(pMidTip, pOuterTip, pScallopB, edgeR, edgeG, edgeB)
    doubleTri(pScallopA, pMidTip, pScallopB, edgeR * 0.88f, edgeG * 0.90f, edgeB * 0.98f)

    // Small glowing edge accent near wing elbow for readability in night/cave flight
    mb.box(sign * 3.1f, 0.40f, -1.62f, 0.24f, 0.14f, 0.34f, 0.28f, 0.88f, 0.96f, 0.52f)

    return mb.build()
  }

  private fun buildTailMid(): ColorMesh {
    val mb = MeshBuilder(3000)
    val r = 0.11f; val g = 0.13f; val b = 0.18f
    // Extends from local z = 0 to +3.2
    val z0 = 0f; val z1 = 3.2f
    val w0 = 0.42f; val w1 = 0.24f
    val h0 = 0.36f; val h1 = 0.20f
    mb.quadFlat(-w0, h0, z0, w0, h0, z0, w1, h1, z1, -w1, h1, z1, r, g, b)
    mb.quadFlat(w0, -h0, z0, -w0, -h0, z0, -w1, -h1, z1, w1, -h1, z1, r * 1.2f, g * 1.2f, b * 1.25f)
    mb.quadFlat(w0, h0, z0, w0, -h0, z0, w1, -h1, z1, w1, h1, z1, r, g, b)
    mb.quadFlat(-w0, -h0, z0, -w0, h0, z0, -w1, h1, z1, -w1, -h1, z1, r, g, b)
    // Glowing dorsal tail fin ticks
    mb.triFlat(0f, h0, 0.8f, 0.04f, h0 + 0.34f, 1.4f, -0.04f, h0, 1.8f, 0.28f, 0.88f, 0.96f, 0.52f)
    mb.triFlat(0f, h0 * 0.7f, 2.0f, 0.04f, h0 + 0.24f, 2.6f, -0.04f, h0 * 0.65f, 3.0f, 0.28f, 0.88f, 0.96f, 0.52f)
    return mb.build()
  }

  private fun buildTailTip(): ColorMesh {
    val mb = MeshBuilder(3000)
    val r = 0.11f; val g = 0.13f; val b = 0.18f
    // Extends from local z = 0 to +3.0 + flared dual rudder fins!
    val z0 = 0f; val z1 = 2.9f
    val w0 = 0.24f; val w1 = 0.08f
    val h0 = 0.20f; val h1 = 0.07f
    mb.quadFlat(-w0, h0, z0, w0, h0, z0, w1, h1, z1, -w1, h1, z1, r, g, b)
    mb.quadFlat(w0, -h0, z0, -w0, -h0, z0, -w1, -h1, z1, w1, -h1, z1, r, g, b)
    mb.quadFlat(w0, h0, z0, w0, -h0, z0, w1, -h1, z1, w1, h1, z1, r, g, b)
    mb.quadFlat(-w0, -h0, z0, -w0, h0, z0, -w1, h1, z1, -w1, -h1, z1, r, g, b)

    // Wide sweeping rudder fins (asymmetrical flair: sleek obsidian + glowing ember-amber prosthetic fin!)
    mb.triFlat(-0.08f, 0.02f, 1.2f, -1.42f, 0.06f, 3.1f, -0.10f, 0.0f, 3.25f, 0.14f, 0.17f, 0.24f)
    mb.triFlat(-0.08f, 0.02f, 1.2f, -0.10f, 0.0f, 3.25f, -1.42f, 0.06f, 3.1f, 0.12f, 0.15f, 0.22f)
    // Iconic glowing crimson-amber starboard rudder fin
    mb.triFlat(0.08f, 0.02f, 1.2f, 0.10f, 0.0f, 3.25f, 1.48f, 0.08f, 3.1f, 0.92f, 0.36f, 0.24f, 0.72f)
    mb.triFlat(0.08f, 0.02f, 1.2f, 1.48f, 0.08f, 3.1f, 0.10f, 0.0f, 3.25f, 0.86f, 0.30f, 0.20f, 0.72f)
    return mb.build()
  }

  fun uploadAll() {
    bodyMesh.uploadToGpu()
    wingLeftMesh.uploadToGpu()
    wingRightMesh.uploadToGpu()
    tailMidMesh.uploadToGpu()
    tailTipMesh.uploadToGpu()
  }
}
