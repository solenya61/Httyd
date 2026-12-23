package com.example.game.engine

import com.example.game.world.WorldSettlements
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class PillarCollider(
  val x: Float,
  val z: Float,
  val radiusBottom: Float,
  val radiusTop: Float,
  val topY: Float,
)

data class CloudCluster(
  val x: Float,
  val y: Float,
  val z: Float,
  val scaleX: Float,
  val scaleY: Float,
  val scaleZ: Float,
  val driftSpeed: Float,
)

data class BeaconPoint(
  val x: Float,
  val y: Float,
  val z: Float,
  val r: Float,
  val g: Float,
  val b: Float,
)

class ArchipelagoWorld {
  companion object {
    const val CAVE_X = 18f
    const val CAVE_Z_SOUTH = -128f
    const val CAVE_Z_NORTH = -236f
    const val CAVE_HALF_WIDTH = 20f
    const val CAVE_ROOF_HEIGHT = 27f

    // Expanded open-world archipelago bounds
    const val WORLD_MIN_X = -520f
    const val WORLD_MAX_X = 520f
    const val WORLD_MIN_Z = -540f
    const val WORLD_MAX_Z = 360f
    const val BOUNDARY_RADIUS = 560f
  }

  val pillars = ArrayList<PillarCollider>()
  val cloudClusters = ArrayList<CloudCluster>()
  val caveGlowPoints = ArrayList<BeaconPoint>()
  val campfirePoints = ArrayList<BeaconPoint>()
  val lanternPos = floatArrayOf(-68f, 95f, -246f)

  lateinit var terrainMesh: ColorMesh
    private set
  lateinit var propsMesh: ColorMesh
    private set
  lateinit var cloudMesh: ColorMesh
    private set
  lateinit var npcMeshes: List<ColorMesh>
    private set

  private fun gaussian(x: Float, z: Float, cx: Float, cz: Float, rx: Float, rz: Float): Float {
    val dx = (x - cx) / rx
    val dz = (z - cz) / rz
    return exp(-(dx * dx + dz * dz))
  }

  /**
   * Expanded Nordic island archipelago with flat walkable settlement terraces
   * for Skarvik Limanı, Kızıl Koy, Kadim Gözcü Feneri, and Doğu İskelesi.
   */
  fun sampleRawIslandHeight(x: Float, z: Float): Float {
    val nLow = Math3D.fbm2(x * 0.011f + 3.1f, z * 0.011f + 7.4f, 4)
    val nRidge = Math3D.ridged2(x * 0.018f + 12.7f, z * 0.018f + 4.2f, 3)

    // 1) Skarvik Harbor crescent bay
    val harborWest = gaussian(x, z, -36f, 40f, 42f, 36f) * (34f + nLow * 16f)
    val harborEast = gaussian(x, z, 42f, 48f, 36f, 30f) * (27f + nLow * 14f)
    val harborRidge = gaussian(x, z, 4f, 88f, 30f, 20f) * (12f + nLow * 5f)

    // 2) Twin Arch anchorage islets (west)
    val archIsletA = gaussian(x, z, -172f, -44f, 26f, 28f) * (26f + nRidge * 18f)
    val archIsletB = gaussian(x, z, -96f, -38f, 22f, 22f) * (22f + nLow * 14f)
    val archIsletC = gaussian(x, z, -152f, -110f, 24f, 24f) * (25f + nLow * 15f)
    val archIsletD = gaussian(x, z, -86f, -110f, 20f, 22f) * (19f + nLow * 12f)

    // 3) Fısıltı Mağarası flanking peaks
    val caveWestFlank = gaussian(x, z, -16f, -182f, 34f, 50f) * (66f + nRidge * 28f)
    val caveEastFlank = gaussian(x, z, 54f, -182f, 36f, 50f) * (62f + nRidge * 26f)

    // 4) Kadim Gözcü Feneri (expanded terrace for keeper house & Torvald)
    val beaconPeak = gaussian(x, z, -74f, -240f, 56f, 52f) * (72f + nRidge * 20f)
    val beaconShoulder = gaussian(x, z, -134f, -220f, 38f, 34f) * (38f + nLow * 18f)

    // 5) NEW: Kızıl Koy (west-southwest flat hunter settlement island)
    val redCove = gaussian(x, z, -214f, 122f, 62f, 52f) * (30f + nLow * 14f)
    val redCoveRidge = gaussian(x, z, -252f, 102f, 36f, 34f) * (46f + nRidge * 20f)

    // 6) NEW: Doğu İskelesi (east-southeast harbor cove & watch lodge)
    val eastDock = gaussian(x, z, 214f, 114f, 58f, 48f) * (26f + nLow * 14f)
    val eastOutcrop = gaussian(x, z, 266f, 94f, 34f, 36f) * (44f + nRidge * 18f)

    // 7) NEW: Kuzeybuz Fiyordu (grand glacier-capped outer northern fjord peaks!)
    val fjordWest = gaussian(x, z, -260f, -385f, 88f, 68f) * (96f + nRidge * 44f)
    val fjordNorth = gaussian(x, z, 48f, -430f, 125f, 68f) * (102f + nRidge * 46f)
    val fjordEast = gaussian(x, z, 320f, -280f, 92f, 86f) * (88f + nRidge * 42f)

    // 8) Distant horizon scenic islands wrapping the expanded archipelago
    val distWest = gaussian(x, z, -380f, -120f, 78f, 110f) * (84f + nRidge * 40f)
    val distEast = gaussian(x, z, 395f, -40f, 74f, 105f) * (78f + nRidge * 36f)
    val distSouth = gaussian(x, z, 30f, 275f, 95f, 48f) * (42f + nLow * 22f)
    val distSW = gaussian(x, z, -340f, 235f, 66f, 56f) * (54f + nLow * 26f)

    var base = max(
      max(max(harborWest, harborEast), max(harborRidge, max(archIsletA, archIsletB))),
      max(
        max(max(archIsletC, archIsletD), max(caveWestFlank, caveEastFlank)),
        max(max(beaconPeak, beaconShoulder), max(redCove, redCoveRidge))
      )
    )
    base = max(base, max(max(eastDock, eastOutcrop), max(fjordWest, fjordNorth)))
    base = max(base, max(max(fjordEast, distWest), max(distEast, max(distSouth, distSW))))

    // Flatten walkable settlement terraces smoothly so houses & NPCs sit flush!
    val dSmith = sqrt((x + 30f) * (x + 30f) + (z - 38f) * (z - 38f))
    if (dSmith < 26f) base = Math3D.lerp(28f + 6.5f, base, Math3D.smoothstep(15f, 26f, dSmith))

    val dHunter = sqrt((x + 212f) * (x + 212f) + (z - 120f) * (z - 120f))
    if (dHunter < 28f) base = Math3D.lerp(22f + 6.5f, base, Math3D.smoothstep(16f, 28f, dHunter))

    val dBeacon = sqrt((x + 74f) * (x + 74f) + (z + 236f) * (z + 236f))
    if (dBeacon < 28f) base = Math3D.lerp(66f + 6.5f, base, Math3D.smoothstep(18f, 28f, dBeacon))

    val dEast = sqrt((x - 212f) * (x - 212f) + (z - 114f) * (z - 114f))
    if (dEast < 26f) base = Math3D.lerp(18f + 6.5f, base, Math3D.smoothstep(15f, 26f, dEast))

    return base - 6.5f
  }

  fun sampleFloorHeight(x: Float, z: Float): Float {
    val h = sampleRawIslandHeight(x, z)
    val inCaveZ = z in (CAVE_Z_NORTH - 12f)..(CAVE_Z_SOUTH + 12f)
    val distX = abs(x - CAVE_X)
    if (inCaveZ && distX < CAVE_HALF_WIDTH + 6f) {
      val carve = 1f - Math3D.smoothstep(CAVE_HALF_WIDTH - 4f, CAVE_HALF_WIDTH + 6f, distX)
      return Math3D.lerp(h, -7f, carve)
    }
    return h
  }

  fun isInsideCaveTunnel(x: Float, y: Float, z: Float): Boolean =
    z in CAVE_Z_NORTH..CAVE_Z_SOUTH &&
      abs(x - CAVE_X) < CAVE_HALF_WIDTH + 4f &&
      y < CAVE_ROOF_HEIGHT + 8f

  fun sampleSlopeNormal(x: Float, z: Float, out: FloatArray) {
    val e = 2.5f
    val hL = sampleFloorHeight(x - e, z)
    val hR = sampleFloorHeight(x + e, z)
    val hD = sampleFloorHeight(x, z - e)
    val hU = sampleFloorHeight(x, z + e)
    Math3D.normalize(hL - hR, e * 2f, hD - hU, out)
  }

  fun buildAll() {
    pillars.clear()
    caveGlowPoints.clear()
    campfirePoints.clear()
    cloudClusters.clear()

    val terrainBuilder = MeshBuilder(260000)
    buildTerrainMesh(terrainBuilder)
    terrainMesh = terrainBuilder.build()

    val propsBuilder = MeshBuilder(160000)
    buildTwinSeaArches(propsBuilder)
    buildWhisperCaveTunnel(propsBuilder)
    buildSpearCanyonPillars(propsBuilder)
    buildHarborVillageAndDocks(propsBuilder)
    buildSettlementHouses(propsBuilder)
    buildLighthouseBeacon(propsBuilder)
    buildPineForests(propsBuilder)
    propsMesh = propsBuilder.build()

    val cloudBuilder = MeshBuilder(40000)
    buildCloudMeshes(cloudBuilder)
    cloudMesh = cloudBuilder.build()

    npcMeshes = WorldSettlements.NPCS.map { buildNpcMesh(it.cloakR, it.cloakG, it.cloakB) }

    campfirePoints.add(BeaconPoint(0f, 18f, 44f, 1.0f, 0.62f, 0.25f))
    campfirePoints.add(BeaconPoint(-126f, 42f, -74f, 1.0f, 0.68f, 0.30f))
    campfirePoints.add(BeaconPoint(18f, 4f, -120f, 0.36f, 0.90f, 0.96f))
    campfirePoints.add(BeaconPoint(152f, 48f, -56f, 1.0f, 0.64f, 0.28f))
    campfirePoints.add(BeaconPoint(-68f, 96f, -246f, 1.0f, 0.78f, 0.35f))
    // Subtle cozy hearth smoke above new settlement houses
    campfirePoints.add(BeaconPoint(-216f, 32f, 116f, 1.0f, 0.72f, 0.42f))
    campfirePoints.add(BeaconPoint(212f, 28f, 112f, 1.0f, 0.72f, 0.42f))
  }

  private fun colorForTerrain(x: Float, y: Float, z: Float, ny: Float): FloatArray {
    val noise = Math3D.valueNoise2(x * 0.09f, z * 0.09f)
    val cliffR = 0.22f + noise * 0.08f
    val cliffG = 0.25f + noise * 0.07f
    val cliffB = 0.30f + noise * 0.08f
    val grassR = 0.23f + noise * 0.08f
    val grassG = 0.36f + noise * 0.09f
    val grassB = 0.19f + noise * 0.05f
    val sandR = 0.44f + noise * 0.06f
    val sandG = 0.39f + noise * 0.06f
    val sandB = 0.31f + noise * 0.05f

    val slopeGrass = Math3D.smoothstep(0.56f, 0.82f, ny)
    var r = Math3D.lerp(cliffR, grassR, slopeGrass)
    var g = Math3D.lerp(cliffG, grassG, slopeGrass)
    var b = Math3D.lerp(cliffB, grassB, slopeGrass)

    val shoreAmt = 1f - Math3D.smoothstep(1.2f, 6.2f, y)
    r = Math3D.lerp(r, sandR, shoreAmt * 0.75f)
    g = Math3D.lerp(g, sandG, shoreAmt * 0.75f)
    b = Math3D.lerp(b, sandB, shoreAmt * 0.75f)

    val snowAmt = Math3D.smoothstep(54f, 68f, y + (noise - 0.5f) * 8f) * Math3D.smoothstep(0.45f, 0.75f, ny)
    r = Math3D.lerp(r, 0.88f, snowAmt)
    g = Math3D.lerp(g, 0.91f, snowAmt)
    b = Math3D.lerp(b, 0.96f, snowAmt)

    return floatArrayOf(r, g, b)
  }

  private fun buildTerrainMesh(mb: MeshBuilder) {
    val grid = 128
    val stepX = (WORLD_MAX_X - WORLD_MIN_X) / grid
    val stepZ = (WORLD_MAX_Z - WORLD_MIN_Z) / grid

    val hGrid = Array(grid + 1) { FloatArray(grid + 1) }
    val nGridX = Array(grid + 1) { FloatArray(grid + 1) }
    val nGridY = Array(grid + 1) { FloatArray(grid + 1) }
    val nGridZ = Array(grid + 1) { FloatArray(grid + 1) }

    for (gz in 0..grid) {
      val z = WORLD_MIN_Z + gz * stepZ
      for (gx in 0..grid) {
        val x = WORLD_MIN_X + gx * stepX
        hGrid[gz][gx] = sampleFloorHeight(x, z)
      }
    }

    for (gz in 0..grid) {
      for (gx in 0..grid) {
        val hL = hGrid[gz][max(0, gx - 1)]
        val hR = hGrid[gz][kotlin.math.min(grid, gx + 1)]
        val hD = hGrid[max(0, gz - 1)][gx]
        val hU = hGrid[kotlin.math.min(grid, gz + 1)][gx]
        val nx = (hL - hR)
        val ny = stepX * 2f
        val nz = (hD - hU)
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nGridX[gz][gx] = nx / len
        nGridY[gz][gx] = ny / len
        nGridZ[gz][gx] = nz / len
      }
    }

    for (gz in 0 until grid) {
      val z0 = WORLD_MIN_Z + gz * stepZ
      val z1 = z0 + stepZ
      for (gx in 0 until grid) {
        val h00 = hGrid[gz][gx]
        val h10 = hGrid[gz][gx + 1]
        val h01 = hGrid[gz + 1][gx]
        val h11 = hGrid[gz + 1][gx + 1]
        if (h00 < -4.5f && h10 < -4.5f && h01 < -4.5f && h11 < -4.5f) continue

        val x0 = WORLD_MIN_X + gx * stepX
        val x1 = x0 + stepX
        val c00 = colorForTerrain(x0, h00, z0, nGridY[gz][gx])
        val c10 = colorForTerrain(x1, h10, z0, nGridY[gz][gx + 1])
        val c01 = colorForTerrain(x0, h01, z1, nGridY[gz + 1][gx])
        val c11 = colorForTerrain(x1, h11, z1, nGridY[gz + 1][gx + 1])

        mb.vertex(x0, h00, z0, nGridX[gz][gx], nGridY[gz][gx], nGridZ[gz][gx], c00[0], c00[1], c00[2])
        mb.vertex(x0, h01, z1, nGridX[gz + 1][gx], nGridY[gz + 1][gx], nGridZ[gz + 1][gx], c01[0], c01[1], c01[2])
        mb.vertex(x1, h11, z1, nGridX[gz + 1][gx + 1], nGridY[gz + 1][gx + 1], nGridZ[gz + 1][gx + 1], c11[0], c11[1], c11[2])

        mb.vertex(x0, h00, z0, nGridX[gz][gx], nGridY[gz][gx], nGridZ[gz][gx], c00[0], c00[1], c00[2])
        mb.vertex(x1, h11, z1, nGridX[gz + 1][gx + 1], nGridY[gz + 1][gx + 1], nGridZ[gz + 1][gx + 1], c11[0], c11[1], c11[2])
        mb.vertex(x1, h10, z0, nGridX[gz][gx + 1], nGridY[gz][gx + 1], nGridZ[gz][gx + 1], c10[0], c10[1], c10[2])
      }
    }
  }

  private fun buildSingleStoneArch(
    mb: MeshBuilder,
    centerX: Float, centerZ: Float,
    yawDeg: Float,
    spanHalf: Float,
    archHeight: Float,
    tubeRadius: Float,
  ) {
    val yaw = yawDeg * Math3D.DEG_TO_RAD
    val cosY = cos(yaw); val sinY = sin(yaw)
    val arcSteps = 22
    val ringSteps = 10
    val rings = Array(arcSteps + 1) { Array(ringSteps) { FloatArray(3) } }
    for (i in 0..arcSteps) {
      val t = i.toFloat() / arcSteps
      val theta = t * PI.toFloat()
      val localX = -cos(theta) * spanHalf
      val y = sin(theta) * archHeight - 4f
      val taper = 1.35f - 0.50f * sin(theta)
      val rad = tubeRadius * taper
      val tx = sin(theta); val ty = cos(theta)
      val tLen = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-4f)
      val n1x = -ty / tLen; val n1y = tx / tLen
      for (j in 0 until ringSteps) {
        val phi = (j.toFloat() / ringSteps) * 2f * PI.toFloat()
        val rockNoise = 1f + sin(phi * 3f + i * 0.9f) * 0.14f + cos(phi * 5f - i * 0.6f) * 0.08f
        val r = rad * rockNoise
        val ox = cos(phi) * n1x * r
        val oy = cos(phi) * n1y * r
        val oz = sin(phi) * r * 1.15f
        val lx = localX + ox
        val wx = centerX + lx * cosY - oz * sinY
        val wz = centerZ + lx * sinY + oz * cosY
        rings[i][j][0] = wx
        rings[i][j][1] = y + oy
        rings[i][j][2] = wz
      }
    }

    for (i in 0 until arcSteps) {
      val tMid = (i + 0.5f) / arcSteps
      for (j in 0 until ringSteps) {
        val jNext = (j + 1) % ringSteps
        val p00 = rings[i][j]; val p10 = rings[i + 1][j]
        val p11 = rings[i + 1][jNext]; val p01 = rings[i][jNext]
        val midY = (p00[1] + p10[1] + p11[1] + p01[1]) * 0.25f
        val mossy = Math3D.smoothstep(archHeight * 0.58f, archHeight * 0.92f, midY)
        val cR = Math3D.lerp(0.24f, 0.23f, mossy)
        val cG = Math3D.lerp(0.27f, 0.39f, mossy)
        val cB = Math3D.lerp(0.32f, 0.21f, mossy)
        val stripe = 0.92f + 0.12f * sin(tMid * 18f + j * 1.3f)
        mb.quadFlat(p00[0], p00[1], p00[2], p10[0], p10[1], p10[2], p11[0], p11[1], p11[2], p01[0], p01[1], p01[2], cR * stripe, cG * stripe, cB * stripe)
      }
    }
    pillars.add(PillarCollider(centerX - spanHalf * cosY, centerZ - spanHalf * sinY, tubeRadius * 1.4f, tubeRadius * 1.0f, archHeight * 0.65f))
    pillars.add(PillarCollider(centerX + spanHalf * cosY, centerZ + spanHalf * sinY, tubeRadius * 1.4f, tubeRadius * 1.0f, archHeight * 0.65f))
  }

  private fun buildTwinSeaArches(mb: MeshBuilder) {
    buildSingleStoneArch(mb, -134f, -40f, 14f, 36f, 46f, 7.5f)
    buildSingleStoneArch(mb, -118f, -108f, -18f, 34f, 42f, 7.2f)
  }

  private fun buildWhisperCaveTunnel(mb: MeshBuilder) {
    val zSteps = 14
    val ringSteps = 16
    val outer = Array(zSteps + 1) { Array(ringSteps + 1) { FloatArray(3) } }
    val inner = Array(zSteps + 1) { Array(ringSteps + 1) { FloatArray(3) } }

    for (i in 0..zSteps) {
      val t = i.toFloat() / zSteps
      val z = Math3D.lerp(CAVE_Z_SOUTH, CAVE_Z_NORTH, t)
      val archPeak = sin(t * PI.toFloat())
      val widthMod = 1f + (1f - archPeak) * 0.22f
      val heightMod = 1f + (1f - archPeak) * 0.14f
      val outerThickness = 15f + archPeak * 28f

      for (j in 0..ringSteps) {
        val phi = (j.toFloat() / ringSteps) * PI.toFloat()
        val rock = 1f + sin(phi * 5f + i * 1.1f) * 0.08f
        val inRx = CAVE_HALF_WIDTH * widthMod * rock
        val inRy = CAVE_ROOF_HEIGHT * heightMod * rock
        inner[i][j][0] = CAVE_X - cos(phi) * inRx
        inner[i][j][1] = sin(phi) * inRy - 3f
        inner[i][j][2] = z

        val outRx = inRx + outerThickness * (0.72f + 0.35f * sin(phi))
        val outRy = inRy + outerThickness * (0.45f + 0.85f * sin(phi))
        outer[i][j][0] = CAVE_X - cos(phi) * outRx
        outer[i][j][1] = sin(phi) * outRy - 6f
        outer[i][j][2] = z
      }
    }

    for (i in 0 until zSteps) {
      for (j in 0 until ringSteps) {
        val a = inner[i][j]; val b = inner[i][j + 1]
        val c = inner[i + 1][j + 1]; val d = inner[i + 1][j]
        val shade = 0.17f + 0.05f * sin(i * 1.4f + j * 0.9f)
        mb.quadFlat(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2], shade * 0.88f, shade * 1.02f, shade * 1.24f)

        val oa = outer[i][j]; val ob = outer[i][j + 1]
        val oc = outer[i + 1][j + 1]; val od = outer[i + 1][j]
        val avgY = (oa[1] + ob[1] + oc[1] + od[1]) * 0.25f
        val topGrass = Math3D.smoothstep(34f, 52f, avgY)
        val snow = Math3D.smoothstep(60f, 74f, avgY)
        var r = Math3D.lerp(0.24f, 0.22f, topGrass)
        var g = Math3D.lerp(0.26f, 0.36f, topGrass)
        var bl = Math3D.lerp(0.31f, 0.20f, topGrass)
        r = Math3D.lerp(r, 0.87f, snow); g = Math3D.lerp(g, 0.90f, snow); bl = Math3D.lerp(bl, 0.95f, snow)
        mb.quadFlat(oa[0], oa[1], oa[2], od[0], od[1], od[2], oc[0], oc[1], oc[2], ob[0], ob[1], ob[2], r, g, bl)
      }
    }

    for (j in 0 until ringSteps) {
      val sA = inner[0][j]; val sB = inner[0][j + 1]; val sC = outer[0][j + 1]; val sD = outer[0][j]
      mb.quadFlat(sA[0], sA[1], sA[2], sD[0], sD[1], sD[2], sC[0], sC[1], sC[2], sB[0], sB[1], sB[2], 0.23f, 0.26f, 0.31f)
      val nA = inner[zSteps][j]; val nB = inner[zSteps][j + 1]; val nC = outer[zSteps][j + 1]; val nD = outer[zSteps][j]
      mb.quadFlat(nA[0], nA[1], nA[2], nB[0], nB[1], nB[2], nC[0], nC[1], nC[2], nD[0], nD[1], nD[2], 0.23f, 0.26f, 0.31f)
    }

    for (i in 1 until zSteps step 2) {
      val t = i.toFloat() / zSteps
      val z = Math3D.lerp(CAVE_Z_SOUTH, CAVE_Z_NORTH, t)
      val side = if ((i / 2) % 2 == 0) -1f else 1f
      val cx = CAVE_X + side * (CAVE_HALF_WIDTH - 2.2f)
      val cy = 9f + (i % 3) * 2.5f
      val isTeal = (i % 4 == 1)
      val cr = if (isTeal) 0.30f else 1.00f
      val cg = if (isTeal) 0.90f else 0.68f
      val cb = if (isTeal) 0.96f else 0.26f
      mb.coneOrTaperedCylinder(cx, cy - 1f, z, 1.4f, 0.1f, 5.2f, 5, cr, cg, cb, 0.55f, cr, cg, cb)
      mb.coneOrTaperedCylinder(cx - side * 1.1f, cy - 0.5f, z + 1.2f, 0.9f, 0.1f, 3.8f, 5, cr, cg, cb, 0.55f, cr, cg, cb)
      caveGlowPoints.add(BeaconPoint(cx - side * 1.4f, cy + 2f, z, cr, cg, cb))
    }

    for (zMouth in listOf(CAVE_Z_SOUTH + 3f, CAVE_Z_NORTH - 3f)) {
      for (side in listOf(-1f, 1f)) {
        val bx = CAVE_X + side * (CAVE_HALF_WIDTH + 3f)
        mb.coneOrTaperedCylinder(bx, -2f, zMouth, 2.2f, 1.2f, 10f, 6, 0.24f, 0.26f, 0.30f)
        mb.box(bx, 9f, zMouth, 1.8f, 1.8f, 1.8f, 1.0f, 0.66f, 0.22f, 0.5f)
        caveGlowPoints.add(BeaconPoint(bx, 11f, zMouth, 1.0f, 0.66f, 0.25f))
        val rx = CAVE_X + side * (CAVE_HALF_WIDTH - 3f)
        mb.coneOrTaperedCylinder(rx, 15f, zMouth, 1.5f, 0.15f, 7.5f, 5, 0.30f, 0.90f, 0.96f, 0.45f, 0.42f, 0.96f, 1.0f)
        caveGlowPoints.add(BeaconPoint(rx, 20f, zMouth, 0.30f, 0.90f, 0.96f))
      }
    }
  }

  private fun buildSpearCanyonPillars(mb: MeshBuilder) {
    data class Spire(val x: Float, val z: Float, val rBot: Float, val rTop: Float, val h: Float)
    val spires = listOf(
      Spire(128f, -18f, 11f, 4.2f, 68f),
      Spire(174f, -24f, 13f, 5.2f, 84f),
      Spire(138f, -58f, 9.5f, 3.4f, 96f),
      Spire(180f, -66f, 12f, 4.8f, 74f),
      Spire(118f, -92f, 10f, 4.0f, 62f),
      Spire(162f, -104f, 14f, 5.5f, 110f),
      Spire(202f, -44f, 11f, 4.5f, 56f),
      Spire(142f, -138f, 10f, 3.6f, 78f),
      Spire(192f, -112f, 9.5f, 3.8f, 64f),
    )
    for ((idx, s) in spires.withIndex()) {
      mb.coneOrTaperedCylinder(s.x, -5f, s.z, s.rBot, s.rTop, s.h, 7, 0.20f, 0.23f, 0.28f, rTopColor = 0.26f, gTopColor = 0.39f, bTopColor = 0.24f, jitterSeed = idx * 1.9f, jitterAmt = 0.16f)
      pillars.add(PillarCollider(s.x, s.z, s.rBot * 0.92f, s.rTop, s.h - 4f))
    }
  }

  private fun buildSettlementHouses(mb: MeshBuilder) {
    // Rich Nordic longhouses & cottages with stone plinths, glowing windows, wooden porches, & chimneys!
    for (house in WorldSettlements.HOUSES) {
      if (house.useGlbHouse) continue
      val hy = sampleRawIslandHeight(house.x, house.z).coerceAtLeast(4f)
      val w = house.width
      val d = house.depth
      val h = house.height
      // Stone foundation plinth
      mb.box(house.x, hy + 0.5f, house.z, w + 1.4f, 2.2f, d + 1.4f, 0.34f, 0.35f, 0.38f)
      // Timber walls
      mb.box(house.x, hy + 1.5f + h * 0.5f, house.z, w, h, d, 0.38f, 0.26f, 0.18f)
      // Pitched Nordic turf-timber roof
      mb.coneOrTaperedCylinder(house.x, hy + 1.4f + h, house.z, max(w, d) * 0.72f, 0.6f, 4.4f, 4, 0.21f, 0.28f, 0.23f, rTopColor = 0.25f, gTopColor = 0.38f, bTopColor = 0.24f, jitterSeed = house.yawDeg * 0.04f)
      // Chimney
      mb.box(house.x + w * 0.26f, hy + 1.5f + h + 2.8f, house.z - d * 0.18f, 1.3f, 3.8f, 1.3f, 0.32f, 0.33f, 0.36f)
      // Warm glowing hearth windows (front & sides)
      mb.box(house.x - w * 0.24f, hy + 3.6f, house.z + d * 0.51f, 1.6f, 1.4f, 0.25f, 1.0f, 0.74f, 0.30f, 0.45f)
      mb.box(house.x + w * 0.24f, hy + 3.6f, house.z + d * 0.51f, 1.6f, 1.4f, 0.25f, 1.0f, 0.74f, 0.30f, 0.45f)
      // Wooden door & porch
      mb.box(house.x, hy + 2.9f, house.z + d * 0.51f, 1.8f, 2.8f, 0.32f, 0.24f, 0.16f, 0.11f)
      if (house.hasPorch) {
        mb.box(house.x, hy + 1.2f, house.z + d * 0.5f + 1.5f, w * 0.55f, 0.5f, 2.8f, 0.32f, 0.22f, 0.15f)
        // Porch lantern post
        mb.box(house.x + w * 0.25f, hy + 3.2f, house.z + d * 0.5f + 2.4f, 0.35f, 3.6f, 0.35f, 0.24f, 0.16f, 0.11f)
        mb.box(house.x + w * 0.25f, hy + 4.9f, house.z + d * 0.5f + 2.4f, 0.7f, 0.9f, 0.7f, 1.0f, 0.76f, 0.34f, 0.45f)
      }
      // Cozy outdoor campfire nearby
      caveGlowPoints.add(BeaconPoint(house.x, hy + 5.2f, house.z + d * 0.5f + 3f, 1.0f, 0.70f, 0.30f))
    }
  }

  private fun buildHarborVillageAndDocks(mb: MeshBuilder) {
    val hutLocations = listOf(
      Triple(32f, 42f, -20f),
      Triple(40f, 50f, 10f),
    )
    for ((hx, hz, yaw) in hutLocations) {
      val hy = sampleRawIslandHeight(hx, hz)
      if (hy < 2f) continue
      mb.box(hx, hy + 2.2f, hz, 6.2f, 4.4f, 5.2f, 0.35f, 0.24f, 0.18f)
      mb.coneOrTaperedCylinder(hx, hy + 4.4f, hz, 5.0f, 0.5f, 3.6f, 4, 0.20f, 0.26f, 0.22f, rTopColor = 0.24f, gTopColor = 0.35f, bTopColor = 0.24f, jitterSeed = yaw * 0.05f)
      mb.box(hx, hy + 2.3f, hz + 2.7f, 1.4f, 1.3f, 0.3f, 1.0f, 0.72f, 0.30f, 0.55f)
    }
    mb.box(-8f, 1.8f, 22f, 16f, 0.8f, 4.6f, 0.34f, 0.25f, 0.18f)
    mb.box(2f, 1.8f, 18f, 4.4f, 0.8f, 10f, 0.34f, 0.25f, 0.18f)
    mb.box(2f, 4.0f, 14f, 0.9f, 1.2f, 0.9f, 1.0f, 0.74f, 0.32f, 0.5f)
    caveGlowPoints.add(BeaconPoint(2f, 4.5f, 14f, 1.0f, 0.68f, 0.28f))
    mb.coneOrTaperedCylinder(-12f, 0.3f, 16f, 2.2f, 3.1f, 1.8f, 6, 0.38f, 0.26f, 0.18f)
    mb.box(-12f, 5.5f, 16f, 0.5f, 9f, 0.5f, 0.36f, 0.26f, 0.19f)
    mb.box(-12f, 6.2f, 16f, 5.2f, 4.2f, 0.4f, 0.78f, 0.32f, 0.24f)
  }

  private fun buildLighthouseBeacon(mb: MeshBuilder) {
    val lx = -68f; val lz = -246f
    val baseY = sampleRawIslandHeight(lx, lz).coerceAtLeast(62f)
    mb.coneOrTaperedCylinder(lx, baseY - 2f, lz, 9.5f, 7.2f, 14f, 8, 0.30f, 0.32f, 0.35f)
    mb.coneOrTaperedCylinder(lx, baseY + 12f, lz, 6.8f, 4.8f, 16f, 8, 0.72f, 0.70f, 0.66f, rTopColor = 0.80f, gTopColor = 0.76f, bTopColor = 0.70f)
    mb.coneOrTaperedCylinder(lx, baseY + 28f, lz, 4.2f, 4.2f, 5.5f, 8, 1.0f, 0.78f, 0.34f, 0.45f, 1.0f, 0.88f, 0.52f)
    mb.coneOrTaperedCylinder(lx, baseY + 33.5f, lz, 5.6f, 0.4f, 6.5f, 8, 0.18f, 0.21f, 0.27f)
    lanternPos[0] = lx; lanternPos[1] = baseY + 31f; lanternPos[2] = lz
    pillars.add(PillarCollider(lx, lz, 9f, 5.5f, baseY + 38f))
  }

  private fun buildPineForests(mb: MeshBuilder) {
    for (i in 0 until 210) {
      val rx = Math3D.hash2(i, 11) * 760f - 380f
      val rz = Math3D.hash2(i, 37) * 680f - 440f
      if (abs(rx - CAVE_X) < 30f && rz in (CAVE_Z_NORTH - 10f)..(CAVE_Z_SOUTH + 10f)) continue
      // Keep settlement clearings unobstructed for walking & landing
      if (sqrt((rx + 30f) * (rx + 30f) + (rz - 38f) * (rz - 38f)) < 22f) continue
      if (sqrt((rx + 212f) * (rx + 212f) + (rz - 120f) * (rz - 120f)) < 24f) continue
      if (sqrt((rx - 212f) * (rx - 212f) + (rz - 114f) * (rz - 114f)) < 22f) continue
      if (sqrt((rx + 74f) * (rx + 74f) + (rz + 236f) * (rz + 236f)) < 24f) continue
      val ry = sampleRawIslandHeight(rx, rz)
      if (ry < 7f || ry > 56f) continue
      val s = 0.85f + Math3D.hash2(i, 73) * 0.9f
      mb.coneOrTaperedCylinder(rx, ry - 0.5f, rz, 0.65f * s, 0.35f * s, 3.2f * s, 5, 0.28f, 0.20f, 0.15f)
      mb.coneOrTaperedCylinder(rx, ry + 2.2f * s, rz, 3.2f * s, 0.3f * s, 5.4f * s, 6, 0.14f, 0.28f, 0.21f, rTopColor = 0.20f, gTopColor = 0.36f, bTopColor = 0.26f)
      mb.coneOrTaperedCylinder(rx, ry + 5.6f * s, rz, 2.3f * s, 0.15f * s, 4.6f * s, 6, 0.16f, 0.31f, 0.23f, rTopColor = 0.24f, gTopColor = 0.40f, bTopColor = 0.28f)
    }
  }

  private fun buildNpcMesh(cloakR: Float, cloakG: Float, cloakB: Float): ColorMesh {
    val mb = MeshBuilder(2000)
    // Boots/legs
    mb.box(-0.28f, 0.65f, 0f, 0.36f, 1.3f, 0.38f, 0.18f, 0.15f, 0.13f)
    mb.box(0.28f, 0.65f, 0f, 0.36f, 1.3f, 0.38f, 0.18f, 0.15f, 0.13f)
    // Nordic tunic & cloak
    mb.box(0f, 2.0f, 0f, 1.05f, 1.55f, 0.68f, cloakR, cloakG, cloakB)
    // Head
    mb.box(0f, 3.18f, 0f, 0.68f, 0.68f, 0.64f, 0.84f, 0.67f, 0.54f)
    // Fur hood / cap
    mb.box(0f, 3.45f, -0.04f, 0.78f, 0.38f, 0.76f, 0.26f, 0.22f, 0.20f)
    // Warm held lantern so NPCs stand out clearly even at dusk & night!
    mb.box(0.75f, 2.25f, 0.45f, 0.34f, 0.44f, 0.34f, 1.0f, 0.80f, 0.36f, 0.45f)
    return mb.build()
  }

  private fun buildCloudMeshes(mb: MeshBuilder) {
    mb.box(0f, 0f, 0f, 18f, 4.6f, 12f, 0.96f, 0.95f, 0.98f, 0.92f)
    mb.box(-5.5f, 1.8f, 1.4f, 11f, 3.8f, 9f, 1.0f, 0.98f, 0.99f, 0.92f)
    mb.box(6.0f, 1.2f, -1.6f, 10f, 3.4f, 8.5f, 0.98f, 0.96f, 0.99f, 0.92f)
    mb.box(1.0f, -1.6f, 0.5f, 13f, 2.8f, 9f, 0.80f, 0.84f, 0.92f, 0.92f)

    for (i in 0 until 32) {
      val angle = (i.toFloat() / 32f) * 2f * PI.toFloat()
      val dist = 120f + Math3D.hash2(i, 5) * 420f
      val cx = cos(angle) * dist
      val cz = -90f + sin(angle) * dist
      val cy = 96f + Math3D.hash2(i, 19) * 74f
      val sc = 1.6f + Math3D.hash2(i, 29) * 2.5f
      cloudClusters.add(CloudCluster(cx, cy, cz, sc * 1.4f, sc * 0.72f, sc * 1.1f, 2.0f + Math3D.hash2(i, 41) * 3.0f))
    }
  }
}
