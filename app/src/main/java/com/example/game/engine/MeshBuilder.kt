package com.example.game.engine

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved vertex layout: pos(3) + normal(3) + color(4) = 10 floats (40 bytes).
 */
class ColorMesh(
  val buffer: FloatBuffer,
  val vertexCount: Int,
  val mode: Int = GLES20.GL_TRIANGLES,
) {
  companion object {
    const val FLOATS_PER_VERTEX = 10
    const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
  }

  var vboId: Int = 0
    private set

  fun uploadToGpu() {
    if (vertexCount <= 0) return
    val ids = IntArray(1)
    GLES20.glGenBuffers(1, ids, 0)
    vboId = ids[0]
    buffer.position(0)
    GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
    GLES20.glBufferData(
      GLES20.GL_ARRAY_BUFFER,
      vertexCount * STRIDE_BYTES,
      buffer,
      GLES20.GL_STATIC_DRAW,
    )
    GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
  }

  fun draw(aPos: Int, aNormal: Int, aColor: Int) {
    if (vertexCount <= 0) return
    if (vboId != 0) {
      GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
      GLES20.glEnableVertexAttribArray(aPos)
      GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
      GLES20.glEnableVertexAttribArray(aNormal)
      GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 12)
      GLES20.glEnableVertexAttribArray(aColor)
      GLES20.glVertexAttribPointer(aColor, 4, GLES20.GL_FLOAT, false, STRIDE_BYTES, 24)
      GLES20.glDrawArrays(mode, 0, vertexCount)
      GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    } else {
      buffer.position(0)
      GLES20.glEnableVertexAttribArray(aPos)
      GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)
      buffer.position(3)
      GLES20.glEnableVertexAttribArray(aNormal)
      GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)
      buffer.position(6)
      GLES20.glEnableVertexAttribArray(aColor)
      GLES20.glVertexAttribPointer(aColor, 4, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)
      GLES20.glDrawArrays(mode, 0, vertexCount)
    }
  }
}

class MeshBuilder(initialCapacityFloats: Int = 65536) {
  private var data = FloatArray(initialCapacityFloats)
  private var size = 0

  private fun ensure(extra: Int) {
    if (size + extra > data.size) {
      var newLen = data.size * 2
      while (newLen < size + extra) newLen *= 2
      data = data.copyOf(newLen)
    }
  }

  fun vertex(
    x: Float, y: Float, z: Float,
    nx: Float, ny: Float, nz: Float,
    r: Float, g: Float, b: Float, a: Float = 1f,
  ) {
    ensure(10)
    val i = size
    data[i] = x; data[i + 1] = y; data[i + 2] = z
    data[i + 3] = nx; data[i + 4] = ny; data[i + 5] = nz
    data[i + 6] = r; data[i + 7] = g; data[i + 8] = b; data[i + 9] = a
    size = i + 10
  }

  fun triFlat(
    x0: Float, y0: Float, z0: Float,
    x1: Float, y1: Float, z1: Float,
    x2: Float, y2: Float, z2: Float,
    r: Float, g: Float, b: Float, a: Float = 1f,
  ) {
    val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
    val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
    var nx = uy * vz - uz * vy
    var ny = uz * vx - ux * vz
    var nz = ux * vy - uy * vx
    val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
    nx /= len; ny /= len; nz /= len
    vertex(x0, y0, z0, nx, ny, nz, r, g, b, a)
    vertex(x1, y1, z1, nx, ny, nz, r, g, b, a)
    vertex(x2, y2, z2, nx, ny, nz, r, g, b, a)
  }

  fun quadFlat(
    x0: Float, y0: Float, z0: Float,
    x1: Float, y1: Float, z1: Float,
    x2: Float, y2: Float, z2: Float,
    x3: Float, y3: Float, z3: Float,
    r: Float, g: Float, b: Float, a: Float = 1f,
  ) {
    triFlat(x0, y0, z0, x1, y1, z1, x2, y2, z2, r, g, b, a)
    triFlat(x0, y0, z0, x2, y2, z2, x3, y3, z3, r, g, b, a)
  }

  fun box(
    cx: Float, cy: Float, cz: Float,
    sx: Float, sy: Float, sz: Float,
    r: Float, g: Float, b: Float, a: Float = 1f,
  ) {
    val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
    val x0 = cx - hx; val x1 = cx + hx
    val y0 = cy - hy; val y1 = cy + hy
    val z0 = cz - hz; val z1 = cz + hz
    quadFlat(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a) // front
    quadFlat(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, a) // back
    quadFlat(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r * 1.08f, g * 1.08f, b * 1.08f, a) // top
    quadFlat(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r * 0.72f, g * 0.72f, b * 0.78f, a) // bottom
    quadFlat(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r * 0.92f, g * 0.92f, b * 0.95f, a) // right
    quadFlat(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r * 0.86f, g * 0.86f, b * 0.92f, a) // left
  }

  fun coneOrTaperedCylinder(
    cx: Float, yBase: Float, cz: Float,
    rBottom: Float, rTop: Float, height: Float,
    segments: Int,
    r: Float, g: Float, b: Float, a: Float = 1f,
    rTopColor: Float = r, gTopColor: Float = g, bTopColor: Float = b,
    jitterSeed: Float = 0f,
    jitterAmt: Float = 0f,
  ) {
    val yTop = yBase + height
    for (i in 0 until segments) {
      val a0 = (i.toFloat() / segments) * (2f * kotlin.math.PI.toFloat())
      val a1 = ((i + 1).toFloat() / segments) * (2f * kotlin.math.PI.toFloat())
      val j0 = 1f + sin(a0 * 3f + jitterSeed) * jitterAmt
      val j1 = 1f + sin(a1 * 3f + jitterSeed) * jitterAmt
      val bx0 = cx + cos(a0) * rBottom * j0
      val bz0 = cz + sin(a0) * rBottom * j0
      val bx1 = cx + cos(a1) * rBottom * j1
      val bz1 = cz + sin(a1) * rBottom * j1
      val tx0 = cx + cos(a0) * rTop * j0
      val tz0 = cz + sin(a0) * rTop * j0
      val tx1 = cx + cos(a1) * rTop * j1
      val tz1 = cz + sin(a1) * rTop * j1
      val midR = (r + rTopColor) * 0.5f
      val midG = (g + gTopColor) * 0.5f
      val midB = (b + bTopColor) * 0.5f
      triFlat(bx0, yBase, bz0, bx1, yBase, bz1, tx1, yTop, tz1, midR, midG, midB, a)
      if (rTop > 0.02f) {
        triFlat(bx0, yBase, bz0, tx1, yTop, tz1, tx0, yTop, tz0, midR, midG, midB, a)
        triFlat(cx, yTop, cz, tx1, yTop, tz1, tx0, yTop, tz0, rTopColor, gTopColor, bTopColor, a)
      }
    }
  }

  fun build(): ColorMesh {
    val buf = ByteBuffer.allocateDirect(size * 4)
      .order(ByteOrder.nativeOrder())
      .asFloatBuffer()
    buf.put(data, 0, size)
    buf.position(0)
    return ColorMesh(buf, size / ColorMesh.FLOATS_PER_VERTEX)
  }
}

/**
 * Simple position-only FloatBuffer mesh (e.g., sky dome sphere, ocean grid).
 */
class SimpleMesh(
  val buffer: FloatBuffer,
  val vertexCount: Int,
  val floatsPerVertex: Int = 3,
) {
  var vboId: Int = 0
    private set

  fun uploadToGpu() {
    if (vertexCount <= 0) return
    val ids = IntArray(1)
    GLES20.glGenBuffers(1, ids, 0)
    vboId = ids[0]
    buffer.position(0)
    GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
    GLES20.glBufferData(
      GLES20.GL_ARRAY_BUFFER,
      vertexCount * floatsPerVertex * 4,
      buffer,
      GLES20.GL_STATIC_DRAW,
    )
    GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
  }

  fun draw(aPos: Int) {
    if (vboId != 0) {
      GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
      GLES20.glEnableVertexAttribArray(aPos)
      GLES20.glVertexAttribPointer(aPos, floatsPerVertex, GLES20.GL_FLOAT, false, floatsPerVertex * 4, 0)
      GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
      GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    } else {
      buffer.position(0)
      GLES20.glEnableVertexAttribArray(aPos)
      GLES20.glVertexAttribPointer(aPos, floatsPerVertex, GLES20.GL_FLOAT, false, floatsPerVertex * 4, buffer)
      GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }
  }
}
