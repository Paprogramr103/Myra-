package com.myra.assistant.service

import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder

/**
 * MYRA AURA wallpaper host. The renderer lives in MyraWallpaperEngine.kt.
 * The frame loop runs only while the wallpaper is visible.
 */
class MyraLiveWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = MyraOrbEngine()

    inner class MyraOrbEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val renderer = MyraWallpaperEngine()
        private var visible = false
        private var phase = 0f
        private var rippleRadius = 0f
        private var rippleX = -1f
        private var rippleY = -1f

        private val drawRunnable = object : Runnable {
            override fun run() {
                if (!visible) return
                drawFrame()
                if (visible) handler.postDelayed(this, 33L)
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            handler.removeCallbacks(drawRunnable)
            if (visible) handler.post(drawRunnable)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder?) {
            visible = false
            handler.removeCallbacks(drawRunnable)
            super.onSurfaceDestroyed(holder)
        }

        override fun onTouchEvent(event: MotionEvent?) {
            if (event?.action == MotionEvent.ACTION_DOWN) {
                rippleX = event.x
                rippleY = event.y
                rippleRadius = 2f
            }
            super.onTouchEvent(event)
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    phase = (phase + 0.035f) % (Math.PI.toFloat() * 200f)
                    rippleRadius = renderer.render(canvas, phase, rippleX, rippleY, rippleRadius)
                }
            } catch (_: RuntimeException) {
                // Wallpaper surfaces can disappear while the system changes screens.
            } finally {
                if (canvas != null) {
                    runCatching { holder.unlockCanvasAndPost(canvas) }
                }
            }
        }
    }
}
