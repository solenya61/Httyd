package com.example.game.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import android.util.Log

/**
 * Loads bundled seamless textures as power-of-two mipmapped GL_REPEAT 2D textures
 * for OpenGL ES 2.0 world-space tri-planar shading.
 */
object TextureLoader {
  private const val TAG = "TextureLoader"

  fun loadTileableTexture(context: Context, resId: Int, targetSize: Int = 512): Int {
    val opts = BitmapFactory.Options().apply {
      inScaled = false
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val raw = BitmapFactory.decodeResource(context.resources, resId, opts)
    if (raw == null) {
      Log.e(TAG, "Failed to decode texture resId=$resId")
      return 0
    }

    val bitmap = if (raw.width != targetSize || raw.height != targetSize) {
      Bitmap.createScaledBitmap(raw, targetSize, targetSize, true).also {
        raw.recycle()
      }
    } else {
      raw
    }

    val texIds = IntArray(1)
    GLES20.glGenTextures(1, texIds, 0)
    val id = texIds[0]
    if (id == 0) {
      bitmap.recycle()
      Log.e(TAG, "glGenTextures failed for resId=$resId")
      return 0
    }

    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
    GLES20.glTexParameteri(
      GLES20.GL_TEXTURE_2D,
      GLES20.GL_TEXTURE_MIN_FILTER,
      GLES20.GL_LINEAR_MIPMAP_LINEAR,
    )
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)

    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
    GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)

    bitmap.recycle()
    return id
  }
}
