package com.example.game.engine

import android.content.Context
import android.opengl.GLSurfaceView

class DragonGLSurfaceView(
  context: Context,
  val renderer: DragonRenderer,
) : GLSurfaceView(context) {
  init {
    setEGLContextClientVersion(2)
    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
    setRenderer(renderer)
    renderMode = RENDERMODE_CONTINUOUSLY
    preserveEGLContextOnPause = true
  }
}
