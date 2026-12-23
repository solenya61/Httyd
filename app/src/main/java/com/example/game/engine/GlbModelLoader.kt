package com.example.game.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

enum class GlbSizeMode { HEIGHT, MAX_HORIZONTAL }

/**
 * Zero-dependency glTF 2.0 (.glb) loader & OpenGL ES 2.0 renderer supporting:
 * - Static textured meshes (NPCs, props)
 * - CPU-skinned skeletal animations (arbitrary bone count, SLERP quaternions, zero ES 2.0 uniform limits)
 * - Pose-accurate auto-centering, auto-grounding, and Head-to-Pelvis forward (-Z) alignment
 * - Clip lookup & safe reset on clip switch (prevents stuck bones / T-pose)
 */
class GlbModel(
  val name: String,
  val nodes: List<GlbNode>,
  val rootNodes: IntArray,
  val primitives: List<GlbPrimitive>,
  val textures: List<GlbTexture>,
  val skins: List<GlbSkin>,
  val animations: List<GlbAnimation>,
  val targetSize: Float,
  val sizeMode: GlbSizeMode,
  val groundAtZero: Boolean,
  val autoAlignForward: Boolean,
  val initialClipNames: Array<String>,
) {
  private val worldMats = Array(nodes.size) { FloatArray(16) }
  private val localMat = FloatArray(16)
  private val tmpMat = FloatArray(16)
  private val normMat = FloatArray(16)
  private val drawModelMat = FloatArray(16)
  private val tmpVec = FloatArray(3)
  private val tmpQuat = FloatArray(4)

  private var texturesUploaded = false
  private var lastClipIndex = -1
  private var hasBoundPose = false
  private var autoAlignYawDeg = 0f

  val hasAnimations: Boolean get() = animations.isNotEmpty()
  val hasSkins: Boolean get() = skins.isNotEmpty()

  init {
    val initClip = if (initialClipNames.isNotEmpty()) findAnimation(*initialClipNames) else 0
    if (animations.isNotEmpty()) {
      updateAnimation(initClip, 0.05f, loop = true)
    } else {
      updateWorldMatrices()
    }
    calibrateNormalization()
  }

  /**
   * Computes exact visual bounding box and Head->Pelvis forward alignment
   * from the CURRENT pose (actual skinned animation frame, not raw bind offsets).
   */
  private fun calibrateNormalization() {
    var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
    var minZ = Float.POSITIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY

    for (p in primitives) {
      val verts = p.currentVertices()
      val useNodeMat = p.skinIndex < 0
      val m = worldMats[p.nodeIndex]
      var i = 0
      while (i < verts.size) {
        val px = verts[i]; val py = verts[i + 1]; val pz = verts[i + 2]
        val wx = if (useNodeMat) m[0] * px + m[4] * py + m[8] * pz + m[12] else px
        val wy = if (useNodeMat) m[1] * px + m[5] * py + m[9] * pz + m[13] else py
        val wz = if (useNodeMat) m[2] * px + m[6] * py + m[10] * pz + m[14] else pz
        if (wx < minX) minX = wx; if (wx > maxX) maxX = wx
        if (wy < minY) minY = wy; if (wy > maxY) maxY = wy
        if (wz < minZ) minZ = wz; if (wz > maxZ) maxZ = wz
        i += 8
      }
    }

    // Align model so Head->Pelvis faces straight down -Z (Skarvik forward axis)
    autoAlignYawDeg = 0f
    if (autoAlignForward) {
      val headNode = nodes.indexOfFirst {
        it.name.contains("Head_", ignoreCase = true) ||
          it.name.equals("Head", ignoreCase = true) ||
          it.name.equals("head_jnt", ignoreCase = true)
      }
      val pelvisNode = nodes.indexOfFirst { it.name.contains("Pelvis", ignoreCase = true) }
      if (headNode >= 0 && pelvisNode >= 0) {
        val fx = worldMats[headNode][12] - worldMats[pelvisNode][12]
        val fz = worldMats[headNode][14] - worldMats[pelvisNode][14]
        if (fx * fx + fz * fz > 1e-6f) {
          val curYawDeg = atan2(-fx, -fz) * Math3D.RAD_TO_DEG
          autoAlignYawDeg = -curYawDeg
        }
      }
    }

    val spanX = (maxX - minX).takeIf { it.isFinite() && it > 1e-4f } ?: 1f
    val spanY = (maxY - minY).takeIf { it.isFinite() && it > 1e-4f } ?: 1f
    val spanZ = (maxZ - minZ).takeIf { it.isFinite() && it > 1e-4f } ?: 1f
    val measure = when (sizeMode) {
      GlbSizeMode.HEIGHT -> spanY
      GlbSizeMode.MAX_HORIZONTAL -> max(spanX, spanZ)
    }
    val scale = targetSize / measure
    val offX = -0.5f * (minX + maxX)
    val offY = if (groundAtZero) -minY else -0.5f * (minY + maxY)
    val offZ = -0.5f * (minZ + maxZ)

    Matrix.setIdentityM(normMat, 0)
    Matrix.scaleM(normMat, 0, scale, scale, scale)
    if (autoAlignYawDeg != 0f) {
      Matrix.rotateM(normMat, 0, autoAlignYawDeg, 0f, 1f, 0f)
    }
    Matrix.translateM(normMat, 0, offX, offY, offZ)
    hasBoundPose = true
  }

  fun findAnimation(vararg preferred: String): Int {
    if (animations.isEmpty()) return -1
    for (p in preferred) {
      val exact = animations.indexOfFirst { it.name.equals(p, ignoreCase = true) }
      if (exact >= 0) return exact
    }
    for (p in preferred) {
      val partial = animations.indexOfFirst { it.name.contains(p, ignoreCase = true) }
      if (partial >= 0) return partial
    }
    return 0
  }

  fun animationDuration(clipIndex: Int): Float {
    return animations.getOrNull(clipIndex)?.duration?.coerceAtLeast(0.1f) ?: 1f
  }

  fun uploadToGpu() {
    if (!texturesUploaded) {
      val used = HashSet<Int>()
      for (p in primitives) {
        if (p.texIndex in textures.indices) used.add(p.texIndex)
      }
      for (idx in used) textures[idx].uploadToGpu()
      texturesUploaded = true
    }
    for (p in primitives) p.uploadToGpu()
  }

  fun releaseGpu() {
    for (t in textures) t.releaseGpu()
    for (p in primitives) p.releaseGpu()
    texturesUploaded = false
  }

  /**
   * Advances skeletal animation clip cleanly with quaternion SLERP and refreshes
   * CPU-skinned vertex buffers. Resets unused channels when switching clips.
   */
  fun updateAnimation(clipIndex: Int, timeSec: Float, loop: Boolean = true) {
    if (animations.isEmpty() || clipIndex !in animations.indices) return
    val anim = animations[clipIndex]
    val dur = anim.duration.coerceAtLeast(0.001f)
    val t = if (loop) ((timeSec % dur) + dur) % dur else timeSec.coerceIn(0f, dur)

    if (clipIndex != lastClipIndex) {
      for (n in nodes) n.resetToBind()
      lastClipIndex = clipIndex
    }

    for (ch in anim.channels) {
      val node = nodes.getOrNull(ch.nodeIndex) ?: continue
      when (ch.path) {
        "translation" -> {
          sampleVec3(ch.sampler, t, tmpVec)
          node.animT[0] = tmpVec[0]; node.animT[1] = tmpVec[1]; node.animT[2] = tmpVec[2]
          node.useTrs = true
        }
        "scale" -> {
          sampleVec3(ch.sampler, t, tmpVec)
          node.animS[0] = tmpVec[0]; node.animS[1] = tmpVec[1]; node.animS[2] = tmpVec[2]
          node.useTrs = true
        }
        "rotation" -> {
          sampleQuatSlerp(ch.sampler, t, tmpQuat)
          node.animR[0] = tmpQuat[0]; node.animR[1] = tmpQuat[1]; node.animR[2] = tmpQuat[2]; node.animR[3] = tmpQuat[3]
          node.useTrs = true
        }
      }
    }

    updateWorldMatrices()

    if (skins.isNotEmpty()) {
      for (p in primitives) {
        if (p.skinIndex in skins.indices) {
          p.updateCpuSkin(skins[p.skinIndex], worldMats, uploadToDirect = texturesUploaded)
        }
      }
    }
  }

  private fun updateWorldMatrices() {
    for (rootIdx in rootNodes) updateNodeRecursive(rootIdx, null)
  }

  private fun updateNodeRecursive(idx: Int, parentWorld: FloatArray?) {
    val node = nodes[idx]
    if (node.useTrs) {
      trsToMatrix(node.animT, node.animR, node.animS, localMat)
    } else {
      System.arraycopy(node.bindMatrix, 0, localMat, 0, 16)
    }
    if (parentWorld != null) {
      Matrix.multiplyMM(worldMats[idx], 0, parentWorld, 0, localMat, 0)
    } else {
      System.arraycopy(localMat, 0, worldMats[idx], 0, 16)
    }
    for (childIdx in node.children) updateNodeRecursive(childIdx, worldMats[idx])
  }

  fun draw(prog: ShaderProgram, vpMatrix: FloatArray, modelMatrix: FloatArray) {
    if (!hasBoundPose) return
    val aPos = prog.attrib("aPos")
    val aNormal = prog.attrib("aNormal")
    val aUv = prog.attrib("aUv")
    val uMVP = prog.uniform("uMVP")
    val uModel = prog.uniform("uModel")
    val uTex = prog.uniform("uTex")
    val uHasTex = prog.uniform("uHasTex")
    val uBaseColor = prog.uniform("uBaseColorFactor")
    val uAlphaCutoff = prog.uniform("uAlphaCutoff")

    GLES20.glUniformMatrix4fv(uMVP, 1, false, vpMatrix, 0)
    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    GLES20.glUniform1i(uTex, 0)

    for (p in primitives) {
      if (p.skinIndex >= 0) {
        Matrix.multiplyMM(drawModelMat, 0, modelMatrix, 0, normMat, 0)
      } else {
        Matrix.multiplyMM(tmpMat, 0, normMat, 0, worldMats[p.nodeIndex], 0)
        Matrix.multiplyMM(drawModelMat, 0, modelMatrix, 0, tmpMat, 0)
      }
      GLES20.glUniformMatrix4fv(uModel, 1, false, drawModelMat, 0)

      val tex = if (p.texIndex in textures.indices) textures[p.texIndex] else null
      if (tex != null && tex.glId != 0) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex.glId)
        GLES20.glUniform1f(uHasTex, 1f)
      } else {
        GLES20.glUniform1f(uHasTex, 0f)
      }
      GLES20.glUniform4fv(uBaseColor, 1, p.baseColorFactor, 0)
      GLES20.glUniform1f(uAlphaCutoff, p.alphaCutoff)

      p.draw(aPos, aNormal, aUv)
    }
  }

  private fun findKeyframeInterval(times: FloatArray, t: Float): Int {
    if (times.size <= 1 || t <= times[0]) return 0
    val last = times.lastIndex
    if (t >= times[last]) return last - 1
    var lo = 0
    var hi = last - 1
    while (lo <= hi) {
      val mid = (lo + hi) ushr 1
      if (times[mid] <= t && t <= times[mid + 1]) return mid
      if (times[mid] < t) lo = mid + 1 else hi = mid - 1
    }
    return 0
  }

  private fun sampleVec3(s: GlbSampler, t: Float, out: FloatArray) {
    val n = s.times.size
    if (n == 0) { out[0] = 0f; out[1] = 0f; out[2] = 0f; return }
    val stride = if (s.interpolation == "CUBICSPLINE") 9 else 3
    val off = if (s.interpolation == "CUBICSPLINE") 3 else 0
    if (n == 1 || t <= s.times[0]) {
      out[0] = s.values[off]; out[1] = s.values[off + 1]; out[2] = s.values[off + 2]; return
    }
    if (t >= s.times[n - 1]) {
      val b = (n - 1) * stride + off
      out[0] = s.values[b]; out[1] = s.values[b + 1]; out[2] = s.values[b + 2]; return
    }
    val i = findKeyframeInterval(s.times, t)
    val b0 = i * stride + off
    if (s.interpolation == "STEP") {
      out[0] = s.values[b0]; out[1] = s.values[b0 + 1]; out[2] = s.values[b0 + 2]
    } else {
      val f = ((t - s.times[i]) / max(s.times[i + 1] - s.times[i], 1e-6f)).coerceIn(0f, 1f)
      val b1 = (i + 1) * stride + off
      out[0] = s.values[b0] + (s.values[b1] - s.values[b0]) * f
      out[1] = s.values[b0 + 1] + (s.values[b1 + 1] - s.values[b0 + 1]) * f
      out[2] = s.values[b0 + 2] + (s.values[b1 + 2] - s.values[b0 + 2]) * f
    }
  }

  private fun sampleQuatSlerp(s: GlbSampler, t: Float, out: FloatArray) {
    val n = s.times.size
    if (n == 0) { out[0] = 0f; out[1] = 0f; out[2] = 0f; out[3] = 1f; return }
    val stride = if (s.interpolation == "CUBICSPLINE") 12 else 4
    val off = if (s.interpolation == "CUBICSPLINE") 4 else 0
    if (n == 1 || t <= s.times[0]) {
      out[0] = s.values[off]; out[1] = s.values[off + 1]; out[2] = s.values[off + 2]; out[3] = s.values[off + 3]; return
    }
    if (t >= s.times[n - 1]) {
      val b = (n - 1) * stride + off
      out[0] = s.values[b]; out[1] = s.values[b + 1]; out[2] = s.values[b + 2]; out[3] = s.values[b + 3]; return
    }
    val i = findKeyframeInterval(s.times, t)
    val b0 = i * stride + off
    if (s.interpolation == "STEP") {
      out[0] = s.values[b0]; out[1] = s.values[b0 + 1]; out[2] = s.values[b0 + 2]; out[3] = s.values[b0 + 3]; return
    }
    val b1 = (i + 1) * stride + off
    val f = ((t - s.times[i]) / max(s.times[i + 1] - s.times[i], 1e-6f)).coerceIn(0f, 1f)
    val ax = s.values[b0]; val ay = s.values[b0 + 1]; val az = s.values[b0 + 2]; val aw = s.values[b0 + 3]
    var bx = s.values[b1]; var by = s.values[b1 + 1]; var bz = s.values[b1 + 2]; var bw = s.values[b1 + 3]
    var dot = ax * bx + ay * by + az * bz + aw * bw
    if (dot < 0f) { dot = -dot; bx = -bx; by = -by; bz = -bz; bw = -bw }
    val s0: Float
    val s1: Float
    if (dot > 0.9995f) {
      s0 = 1f - f; s1 = f
    } else {
      val theta = acos(dot.coerceIn(-1f, 1f))
      val sinTheta = sin(theta).coerceAtLeast(1e-6f)
      s0 = sin((1f - f) * theta) / sinTheta
      s1 = sin(f * theta) / sinTheta
    }
    val rx = ax * s0 + bx * s1; val ry = ay * s0 + by * s1; val rz = az * s0 + bz * s1; val rw = aw * s0 + bw * s1
    val invLen = 1f / sqrt(max(rx * rx + ry * ry + rz * rz + rw * rw, 1e-8f))
    out[0] = rx * invLen; out[1] = ry * invLen; out[2] = rz * invLen; out[3] = rw * invLen
  }

  private fun trsToMatrix(t: FloatArray, q: FloatArray, s: FloatArray, out: FloatArray) {
    val x = q[0]; val y = q[1]; val z = q[2]; val w = q[3]
    val xx = x * x; val yy = y * y; val zz = z * z
    val xy = x * y; val xz = x * z; val yz = y * z
    val wx = w * x; val wy = w * y; val wz = w * z
    out[0] = (1f - 2f * (yy + zz)) * s[0]; out[1] = (2f * (xy + wz)) * s[0]; out[2] = (2f * (xz - wy)) * s[0]; out[3] = 0f
    out[4] = (2f * (xy - wz)) * s[1]; out[5] = (1f - 2f * (xx + zz)) * s[1]; out[6] = (2f * (yz + wx)) * s[1]; out[7] = 0f
    out[8] = (2f * (xz + wy)) * s[2]; out[9] = (2f * (yz - wx)) * s[2]; out[10] = (1f - 2f * (xx + yy)) * s[2]; out[11] = 0f
    out[12] = t[0]; out[13] = t[1]; out[14] = t[2]; out[15] = 1f
  }
}

class GlbNode(
  val name: String,
  val children: IntArray,
  val bindMatrix: FloatArray,
  private val origUseTrs: Boolean,
  private val origT: FloatArray,
  private val origR: FloatArray,
  private val origS: FloatArray,
) {
  var useTrs = origUseTrs
  val animT = origT.copyOf()
  val animR = origR.copyOf()
  val animS = origS.copyOf()

  fun resetToBind() {
    useTrs = origUseTrs
    System.arraycopy(origT, 0, animT, 0, 3)
    System.arraycopy(origR, 0, animR, 0, 4)
    System.arraycopy(origS, 0, animS, 0, 3)
  }
}

class GlbSkin(
  val joints: IntArray,
  val inverseBindMatrices: Array<FloatArray>,
) {
  val jointMatrices = Array(joints.size) { FloatArray(16) }
}

class GlbSampler(val times: FloatArray, val values: FloatArray, val interpolation: String)
class GlbChannel(val nodeIndex: Int, val path: String, val sampler: GlbSampler)
class GlbAnimation(val name: String, val duration: Float, val channels: List<GlbChannel>)

class GlbTexture(
  private val imageBytes: ByteArray?,
  private val wrapS: Int,
  private val wrapT: Int,
) {
  var glId = 0
    private set

  fun uploadToGpu() {
    val bytes = imageBytes ?: return
    val opts = BitmapFactory.Options().apply {
      inScaled = false
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return
    val targetW = nearestPotClamped(raw.width, 1024)
    val targetH = nearestPotClamped(raw.height, 1024)
    val bitmap = if (raw.width != targetW || raw.height != targetH) {
      Bitmap.createScaledBitmap(raw, targetW, targetH, true).also { raw.recycle() }
    } else {
      raw
    }

    val ids = IntArray(1)
    GLES20.glGenTextures(1, ids, 0)
    glId = ids[0]
    if (glId != 0) {
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glId)
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrapS)
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrapT)
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
      GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
      GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }
    bitmap.recycle()
  }

  fun releaseGpu() {
    if (glId != 0) {
      GLES20.glDeleteTextures(1, intArrayOf(glId), 0)
      glId = 0
    }
  }

  private fun nearestPotClamped(v: Int, maxDim: Int): Int {
    var p = 1
    while (p * 2 <= v && p * 2 <= maxDim) p *= 2
    return p.coerceAtLeast(16)
  }
}

class GlbPrimitive(
  val nodeIndex: Int,
  val skinIndex: Int,
  val texIndex: Int,
  val baseColorFactor: FloatArray,
  val alphaCutoff: Float,
  internal val baseVertices: FloatArray,
  private val vertexCount: Int,
  private val joints: IntArray?,
  private val weights: FloatArray?,
) {
  private var vboId = 0
  private var dynamicBuffer: FloatBuffer? = null
  private val skinnedData: FloatArray? = if (skinIndex >= 0 && joints != null && weights != null) baseVertices.copyOf() else null

  internal fun currentVertices(): FloatArray = skinnedData ?: baseVertices

  fun uploadToGpu() {
    val src = skinnedData ?: baseVertices
    if (skinnedData != null) {
      val buf = ByteBuffer.allocateDirect(src.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
      buf.put(src).position(0)
      dynamicBuffer = buf
      return
    }
    val buf = ByteBuffer.allocateDirect(src.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    buf.put(src).position(0)
    val ids = IntArray(1)
    GLES20.glGenBuffers(1, ids, 0)
    vboId = ids[0]
    GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
    GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, src.size * 4, buf, GLES20.GL_STATIC_DRAW)
    GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
  }

  fun releaseGpu() {
    if (vboId != 0) {
      GLES20.glDeleteBuffers(1, intArrayOf(vboId), 0)
      vboId = 0
    }
    dynamicBuffer = null
  }

  fun updateCpuSkin(skin: GlbSkin, worldMats: Array<FloatArray>, uploadToDirect: Boolean) {
    val out = skinnedData ?: return
    val jIdx = joints ?: return
    val wArr = weights ?: return
    val jMats = skin.jointMatrices
    val lastJ = jMats.lastIndex
    for (k in skin.joints.indices) {
      Matrix.multiplyMM(jMats[k], 0, worldMats[skin.joints[k]], 0, skin.inverseBindMatrices[k], 0)
    }
    for (v in 0 until vertexCount) {
      val vb = v * 8
      val jb = v * 4
      val px = baseVertices[vb]; val py = baseVertices[vb + 1]; val pz = baseVertices[vb + 2]
      val nx = baseVertices[vb + 3]; val ny = baseVertices[vb + 4]; val nz = baseVertices[vb + 5]
      var ox = 0f; var oy = 0f; var oz = 0f
      var onx = 0f; var ony = 0f; var onz = 0f
      var wSum = 0f
      for (c in 0 until 4) {
        val w = wArr[jb + c]
        if (w <= 0.0001f) continue
        wSum += w
        val j = jIdx[jb + c].coerceIn(0, lastJ)
        val m = jMats[j]
        ox += (m[0] * px + m[4] * py + m[8] * pz + m[12]) * w
        oy += (m[1] * px + m[5] * py + m[9] * pz + m[13]) * w
        oz += (m[2] * px + m[6] * py + m[10] * pz + m[14]) * w
        onx += (m[0] * nx + m[4] * ny + m[8] * nz) * w
        ony += (m[1] * nx + m[5] * ny + m[9] * nz) * w
        onz += (m[2] * nx + m[6] * ny + m[10] * nz) * w
      }
      if (wSum > 0.0001f) {
        val invW = 1f / wSum
        val nLen = sqrt(max(onx * onx + ony * ony + onz * onz, 1e-8f))
        out[vb] = ox * invW; out[vb + 1] = oy * invW; out[vb + 2] = oz * invW
        out[vb + 3] = onx / nLen; out[vb + 4] = ony / nLen; out[vb + 5] = onz / nLen
      }
    }
    if (uploadToDirect) {
      dynamicBuffer?.let {
        it.position(0)
        it.put(out)
        it.position(0)
      }
    }
  }

  fun draw(aPos: Int, aNormal: Int, aUv: Int) {
    val stride = 8 * 4
    val dyn = dynamicBuffer
    if (dyn != null) {
      GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
      dyn.position(0)
      GLES20.glEnableVertexAttribArray(aPos)
      GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, dyn)
      dyn.position(3)
      GLES20.glEnableVertexAttribArray(aNormal)
      GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, stride, dyn)
      dyn.position(6)
      GLES20.glEnableVertexAttribArray(aUv)
      GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, stride, dyn)
      GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
      GLES20.glDisableVertexAttribArray(aPos)
      GLES20.glDisableVertexAttribArray(aNormal)
      GLES20.glDisableVertexAttribArray(aUv)
    } else if (vboId != 0) {
      GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
      GLES20.glEnableVertexAttribArray(aPos)
      GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, 0)
      GLES20.glEnableVertexAttribArray(aNormal)
      GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, stride, 3 * 4)
      GLES20.glEnableVertexAttribArray(aUv)
      GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, stride, 6 * 4)
      GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
      GLES20.glDisableVertexAttribArray(aPos)
      GLES20.glDisableVertexAttribArray(aNormal)
      GLES20.glDisableVertexAttribArray(aUv)
      GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }
  }
}

object GlbModelLoader {
  private const val TAG = "GlbModelLoader"
  private const val GLB_MAGIC = 0x46546C67
  private const val CHUNK_JSON = 0x4E4F534A
  private const val CHUNK_BIN = 0x004E4942

  fun loadFromAssets(
    context: Context,
    assetPath: String,
    targetSize: Float = 4.0f,
    sizeMode: GlbSizeMode = GlbSizeMode.HEIGHT,
    groundAtZero: Boolean = true,
    autoAlignForward: Boolean = false,
    initialClipNames: Array<String> = emptyArray(),
  ): GlbModel? {
    return try {
      val bytes = context.assets.open(assetPath).use { it.readBytes() }
      parseGlb(bytes, assetPath, targetSize, sizeMode, groundAtZero, autoAlignForward, initialClipNames)
    } catch (t: Throwable) {
      Log.w(TAG, "Failed to load GLB from assets/$assetPath: ${t.message}")
      null
    }
  }

  private fun parseGlb(
    bytes: ByteArray,
    name: String,
    targetSize: Float,
    sizeMode: GlbSizeMode,
    groundAtZero: Boolean,
    autoAlignForward: Boolean,
    initialClipNames: Array<String>,
  ): GlbModel? {
    val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    if (bytes.size < 20) return null
    val magic = bb.int
    val version = bb.int
    val totalLen = bb.int
    if (magic != GLB_MAGIC || version != 2 || totalLen > bytes.size) return null

    var jsonStr: String? = null
    var binBytes = ByteArray(0)
    while (bb.remaining() >= 8) {
      val chunkLen = bb.int
      val chunkType = bb.int
      if (chunkLen < 0 || chunkLen > bb.remaining()) break
      val chunkData = ByteArray(chunkLen)
      bb.get(chunkData)
      when (chunkType) {
        CHUNK_JSON -> jsonStr = String(chunkData, Charsets.UTF_8)
        CHUNK_BIN -> binBytes = chunkData
      }
    }
    val json = jsonStr?.let { JSONObject(it) } ?: return null

    val reqExts = json.optJSONArray("extensionsRequired")
    if (reqExts != null) {
      for (i in 0 until reqExts.length()) {
        val ext = reqExts.optString(i)
        if (ext.contains("draco", ignoreCase = true) || ext.contains("meshopt", ignoreCase = true)) {
          Log.e(TAG, "Unsupported extension in $name: $ext")
          return null
        }
      }
    }

    val bufferViews = json.optJSONArray("bufferViews") ?: JSONArray()
    val accessors = json.optJSONArray("accessors") ?: JSONArray()
    val binBuf = ByteBuffer.wrap(binBytes).order(ByteOrder.LITTLE_ENDIAN)

    val samplersArr = json.optJSONArray("samplers") ?: JSONArray()
    val imagesArr = json.optJSONArray("images") ?: JSONArray()
    val texturesArr = json.optJSONArray("textures") ?: JSONArray()
    val textures = ArrayList<GlbTexture>()
    for (i in 0 until texturesArr.length()) {
      val tObj = texturesArr.getJSONObject(i)
      val srcIdx = tObj.optInt("source", -1)
      val sampIdx = tObj.optInt("sampler", -1)
      var wrapS = GLES20.GL_REPEAT
      var wrapT = GLES20.GL_REPEAT
      if (sampIdx in 0 until samplersArr.length()) {
        val sObj = samplersArr.getJSONObject(sampIdx)
        wrapS = sObj.optInt("wrapS", GLES20.GL_REPEAT)
        wrapT = sObj.optInt("wrapT", GLES20.GL_REPEAT)
      }
      var imgBytes: ByteArray? = null
      if (srcIdx in 0 until imagesArr.length()) {
        val imObj = imagesArr.getJSONObject(srcIdx)
        val bvIdx = imObj.optInt("bufferView", -1)
        if (bvIdx in 0 until bufferViews.length()) {
          val bv = bufferViews.getJSONObject(bvIdx)
          val off = bv.optInt("byteOffset", 0)
          val len = bv.getInt("byteLength")
          if (off >= 0 && off + len <= binBytes.size) imgBytes = binBytes.copyOfRange(off, off + len)
        }
      }
      textures.add(GlbTexture(imgBytes, wrapS, wrapT))
    }

    val materialsArr = json.optJSONArray("materials") ?: JSONArray()
    val matTex = IntArray(materialsArr.length()) { -1 }
    val matFactor = Array(materialsArr.length()) { floatArrayOf(1f, 1f, 1f, 1f) }
    val matCutoff = FloatArray(materialsArr.length()) { -1f }
    for (i in 0 until materialsArr.length()) {
      val m = materialsArr.getJSONObject(i)
      val pbr = m.optJSONObject("pbrMetallicRoughness")
      if (pbr != null) {
        pbr.optJSONObject("baseColorTexture")?.let { matTex[i] = it.optInt("index", -1) }
        pbr.optJSONArray("baseColorFactor")?.let { bcf ->
          if (bcf.length() == 4) for (c in 0 until 4) matFactor[i][c] = bcf.getDouble(c).toFloat()
        }
      }
      if (m.optString("alphaMode") == "MASK") matCutoff[i] = m.optDouble("alphaCutoff", 0.5).toFloat()
    }

    val nodesArr = json.optJSONArray("nodes") ?: JSONArray()
    val nodes = ArrayList<GlbNode>(nodesArr.length())
    val hasParent = BooleanArray(nodesArr.length())
    for (i in 0 until nodesArr.length()) {
      val n = nodesArr.getJSONObject(i)
      val chArr = n.optJSONArray("children")
      val ch = if (chArr != null) IntArray(chArr.length()) { idx ->
        chArr.getInt(idx).also { if (it in hasParent.indices) hasParent[it] = true }
      } else IntArray(0)

      val bindMat = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
      val t = floatArrayOf(0f, 0f, 0f)
      val r = floatArrayOf(0f, 0f, 0f, 1f)
      val s = floatArrayOf(1f, 1f, 1f)
      var useTrs = false

      val matArr = n.optJSONArray("matrix")
      if (matArr != null && matArr.length() == 16) {
        for (k in 0 until 16) bindMat[k] = matArr.getDouble(k).toFloat()
      } else {
        useTrs = true
        n.optJSONArray("translation")?.let {
          t[0] = it.getDouble(0).toFloat(); t[1] = it.getDouble(1).toFloat(); t[2] = it.getDouble(2).toFloat()
        }
        n.optJSONArray("rotation")?.let {
          r[0] = it.getDouble(0).toFloat(); r[1] = it.getDouble(1).toFloat(); r[2] = it.getDouble(2).toFloat(); r[3] = it.getDouble(3).toFloat()
        }
        n.optJSONArray("scale")?.let {
          s[0] = it.getDouble(0).toFloat(); s[1] = it.getDouble(1).toFloat(); s[2] = it.getDouble(2).toFloat()
        }
      }
      nodes.add(GlbNode(n.optString("name", "node_$i"), ch, bindMat, useTrs, t, r, s))
    }

    val sceneRootList = ArrayList<Int>()
    val scenesArr = json.optJSONArray("scenes")
    val defaultSceneIdx = json.optInt("scene", 0)
    if (scenesArr != null && defaultSceneIdx in 0 until scenesArr.length()) {
      scenesArr.getJSONObject(defaultSceneIdx).optJSONArray("nodes")?.let { sNodes ->
        for (i in 0 until sNodes.length()) sceneRootList.add(sNodes.getInt(i))
      }
    }
    if (sceneRootList.isEmpty()) {
      for (i in hasParent.indices) if (!hasParent[i]) sceneRootList.add(i)
    }
    val rootNodes = sceneRootList.toIntArray()

    val skinsArr = json.optJSONArray("skins") ?: JSONArray()
    val skins = ArrayList<GlbSkin>()
    for (i in 0 until skinsArr.length()) {
      val sk = skinsArr.getJSONObject(i)
      val jArr = sk.getJSONArray("joints")
      val joints = IntArray(jArr.length()) { jArr.getInt(it) }
      val ibmIdx = sk.optInt("inverseBindMatrices", -1)
      val ibmList = Array(joints.size) { FloatArray(16).also { m -> Matrix.setIdentityM(m, 0) } }
      if (ibmIdx in 0 until accessors.length()) {
        val flat = readFloatAccessor(accessors.getJSONObject(ibmIdx), bufferViews, binBuf)
        for (j in joints.indices) {
          if (j * 16 + 15 < flat.size) System.arraycopy(flat, j * 16, ibmList[j], 0, 16)
        }
      }
      skins.add(GlbSkin(joints, ibmList))
    }

    val animsArr = json.optJSONArray("animations") ?: JSONArray()
    val animations = ArrayList<GlbAnimation>()
    for (i in 0 until animsArr.length()) {
      val aObj = animsArr.getJSONObject(i)
      val samplersJson = aObj.optJSONArray("samplers") ?: JSONArray()
      val channelsJson = aObj.optJSONArray("channels") ?: JSONArray()
      val parsedSamplers = ArrayList<GlbSampler>()
      var maxDur = 0f
      for (si in 0 until samplersJson.length()) {
        val sObj = samplersJson.getJSONObject(si)
        val times = readFloatAccessor(accessors.getJSONObject(sObj.getInt("input")), bufferViews, binBuf)
        val vals = readFloatAccessor(accessors.getJSONObject(sObj.getInt("output")), bufferViews, binBuf)
        if (times.isNotEmpty()) maxDur = max(maxDur, times.last())
        parsedSamplers.add(GlbSampler(times, vals, sObj.optString("interpolation", "LINEAR")))
      }
      val parsedChannels = ArrayList<GlbChannel>()
      for (ci in 0 until channelsJson.length()) {
        val cObj = channelsJson.getJSONObject(ci)
        val tgt = cObj.optJSONObject("target") ?: continue
        val nodeIdx = tgt.optInt("node", -1)
        val path = tgt.optString("path", "")
        val sampIdx = cObj.optInt("sampler", -1)
        if (nodeIdx >= 0 && sampIdx in parsedSamplers.indices && path.isNotEmpty()) {
          parsedChannels.add(GlbChannel(nodeIdx, path, parsedSamplers[sampIdx]))
        }
      }
      if (parsedChannels.isNotEmpty()) {
        animations.add(GlbAnimation(aObj.optString("name", "anim_$i"), maxDur, parsedChannels))
      }
    }

    val meshesArr = json.optJSONArray("meshes") ?: JSONArray()
    val primitives = ArrayList<GlbPrimitive>()
    for (nodeIdx in 0 until nodesArr.length()) {
      val nObj = nodesArr.getJSONObject(nodeIdx)
      val meshIdx = nObj.optInt("mesh", -1)
      if (meshIdx !in 0 until meshesArr.length()) continue
      val skinIdx = nObj.optInt("skin", -1)
      val primsArr = meshesArr.getJSONObject(meshIdx).optJSONArray("primitives") ?: continue
      for (pi in 0 until primsArr.length()) {
        val pObj = primsArr.getJSONObject(pi)
        if (pObj.optInt("mode", 4) != 4) continue
        val attrs = pObj.optJSONObject("attributes") ?: continue
        val posIdx = attrs.optInt("POSITION", -1)
        if (posIdx !in 0 until accessors.length()) continue

        val pos = readFloatAccessor(accessors.getJSONObject(posIdx), bufferViews, binBuf)
        val normIdx = attrs.optInt("NORMAL", -1)
        val norm = if (normIdx in 0 until accessors.length()) readFloatAccessor(accessors.getJSONObject(normIdx), bufferViews, binBuf) else null
        val uvIdx = attrs.optInt("TEXCOORD_0", -1)
        val uv = if (uvIdx in 0 until accessors.length()) readFloatAccessor(accessors.getJSONObject(uvIdx), bufferViews, binBuf) else null

        val jIdxAttr = attrs.optInt("JOINTS_0", -1)
        val wAttr = attrs.optInt("WEIGHTS_0", -1)
        val rawJoints = if (skinIdx >= 0 && jIdxAttr in 0 until accessors.length()) readIntAccessor(accessors.getJSONObject(jIdxAttr), bufferViews, binBuf) else null
        val rawWeights = if (skinIdx >= 0 && wAttr in 0 until accessors.length()) readFloatAccessor(accessors.getJSONObject(wAttr), bufferViews, binBuf) else null

        val indices = if (pObj.has("indices")) {
          readIntAccessor(accessors.getJSONObject(pObj.getInt("indices")), bufferViews, binBuf)
        } else {
          IntArray(pos.size / 3) { it }
        }
        val outVertCount = (indices.size / 3) * 3
        if (outVertCount == 0) continue

        val interleaved = FloatArray(outVertCount * 8)
        val outJoints = if (rawJoints != null && rawWeights != null) IntArray(outVertCount * 4) else null
        val outWeights = if (rawJoints != null && rawWeights != null) FloatArray(outVertCount * 4) else null

        for (i in 0 until outVertCount) {
          val vi = indices[i]
          val ob = i * 8
          val pb = vi * 3
          interleaved[ob] = pos[pb]; interleaved[ob + 1] = pos[pb + 1]; interleaved[ob + 2] = pos[pb + 2]
          if (norm != null && pb + 2 < norm.size) {
            interleaved[ob + 3] = norm[pb]; interleaved[ob + 4] = norm[pb + 1]; interleaved[ob + 5] = norm[pb + 2]
          } else {
            interleaved[ob + 3] = 0f; interleaved[ob + 4] = 1f; interleaved[ob + 5] = 0f
          }
          val ub = vi * 2
          if (uv != null && ub + 1 < uv.size) {
            interleaved[ob + 6] = uv[ub]; interleaved[ob + 7] = uv[ub + 1]
          }
          if (rawJoints != null && rawWeights != null && outJoints != null && outWeights != null && vi * 4 + 3 < rawJoints.size) {
            val jb = i * 4; val rjb = vi * 4
            outJoints[jb] = rawJoints[rjb]; outJoints[jb + 1] = rawJoints[rjb + 1]
            outJoints[jb + 2] = rawJoints[rjb + 2]; outJoints[jb + 3] = rawJoints[rjb + 3]
            outWeights[jb] = rawWeights[rjb]; outWeights[jb + 1] = rawWeights[rjb + 1]
            outWeights[jb + 2] = rawWeights[rjb + 2]; outWeights[jb + 3] = rawWeights[rjb + 3]
          }
        }

        val matIdx = pObj.optInt("material", -1)
        val texIdx = if (matIdx in matTex.indices) matTex[matIdx] else -1
        val factor = if (matIdx in matFactor.indices) matFactor[matIdx] else floatArrayOf(1f, 1f, 1f, 1f)
        val cutoff = if (matIdx in matCutoff.indices) matCutoff[matIdx] else -1f

        primitives.add(
          GlbPrimitive(
            nodeIndex = nodeIdx,
            skinIndex = if (outJoints != null) skinIdx else -1,
            texIndex = texIdx,
            baseColorFactor = factor,
            alphaCutoff = cutoff,
            baseVertices = interleaved,
            vertexCount = outVertCount,
            joints = outJoints,
            weights = outWeights,
          )
        )
      }
    }

    if (primitives.isEmpty()) return null
    Log.i(TAG, "Parsed $name: prims=${primitives.size}, tex=${textures.size}, skins=${skins.size}, anims=${animations.size}")
    return GlbModel(name, nodes, rootNodes, primitives, textures, skins, animations, targetSize, sizeMode, groundAtZero, autoAlignForward, initialClipNames)
  }

  private fun componentCount(type: String): Int = when (type) {
    "SCALAR" -> 1
    "VEC2" -> 2
    "VEC3" -> 3
    "VEC4" -> 4
    "MAT2" -> 4
    "MAT3" -> 9
    "MAT4" -> 16
    else -> 1
  }

  private fun componentByteSize(compType: Int): Int = when (compType) {
    5120, 5121 -> 1
    5122, 5123 -> 2
    5125, 5126 -> 4
    else -> 4
  }

  private fun readFloatAccessor(acc: JSONObject, bufferViews: JSONArray, bin: ByteBuffer): FloatArray {
    val bvIdx = acc.optInt("bufferView", -1)
    if (bvIdx !in 0 until bufferViews.length()) return FloatArray(0)
    val bv = bufferViews.getJSONObject(bvIdx)
    val count = acc.getInt("count")
    val comps = componentCount(acc.getString("type"))
    val compType = acc.getInt("componentType")
    val normalized = acc.optBoolean("normalized", false)
    val elemSize = componentByteSize(compType)
    val stride = bv.optInt("byteStride", 0).let { if (it > 0) it else comps * elemSize }
    val baseOff = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)

    val out = FloatArray(count * comps)
    for (i in 0 until count) {
      val rowOff = baseOff + i * stride
      for (c in 0 until comps) {
        val pos = rowOff + c * elemSize
        if (pos + elemSize > bin.capacity()) break
        out[i * comps + c] = when (compType) {
          5126 -> bin.getFloat(pos)
          5121 -> (bin.get(pos).toInt() and 0xFF).toFloat().let { if (normalized) it / 255f else it }
          5120 -> bin.get(pos).toFloat().let { if (normalized) max(it / 127f, -1f) else it }
          5123 -> (bin.getShort(pos).toInt() and 0xFFFF).toFloat().let { if (normalized) it / 65535f else it }
          5122 -> bin.getShort(pos).toFloat().let { if (normalized) max(it / 32767f, -1f) else it }
          5125 -> (bin.getInt(pos).toLong() and 0xFFFFFFFFL).toFloat()
          else -> 0f
        }
      }
    }
    return out
  }

  private fun readIntAccessor(acc: JSONObject, bufferViews: JSONArray, bin: ByteBuffer): IntArray {
    val bvIdx = acc.optInt("bufferView", -1)
    if (bvIdx !in 0 until bufferViews.length()) return IntArray(0)
    val bv = bufferViews.getJSONObject(bvIdx)
    val count = acc.getInt("count")
    val comps = componentCount(acc.getString("type"))
    val compType = acc.getInt("componentType")
    val elemSize = componentByteSize(compType)
    val stride = bv.optInt("byteStride", 0).let { if (it > 0) it else comps * elemSize }
    val baseOff = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)

    val out = IntArray(count * comps)
    for (i in 0 until count) {
      val rowOff = baseOff + i * stride
      for (c in 0 until comps) {
        val pos = rowOff + c * elemSize
        if (pos + elemSize > bin.capacity()) break
        out[i * comps + c] = when (compType) {
          5121 -> bin.get(pos).toInt() and 0xFF
          5123 -> bin.getShort(pos).toInt() and 0xFFFF
          5125 -> bin.getInt(pos)
          5120 -> bin.get(pos).toInt()
          5122 -> bin.getShort(pos).toInt()
          else -> 0
        }
      }
    }
    return out
  }
}
