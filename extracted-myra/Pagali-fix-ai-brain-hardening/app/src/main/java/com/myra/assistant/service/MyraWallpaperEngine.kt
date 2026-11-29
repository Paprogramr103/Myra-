package com.myra.assistant.service

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin

/**
 * Rebuilt MYRA AURA wallpaper renderer.
 * This is a new implementation based on the requested visual elements,
 * not a recovered copy of the unavailable historical source file.
 */
internal class MyraWallpaperEngine {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val avatar = Path()
    private val colors = intArrayOf(
        Color.rgb(3, 8, 20), Color.rgb(7, 15, 34), Color.rgb(2, 5, 15)
    )

    fun render(canvas: Canvas, phase: Float, rippleX: Float, rippleY: Float, rippleRadius: Float): Float {
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()
        if (w <= 0f || h <= 0f) return 0f
        val cx = w * 0.5f
        val cy = h * 0.46f
        val unit = minOf(w, h)
        val pulse = 1f + 0.035f * sin(phase * 1.4f)

        paint.shader = RadialGradient(cx, h * 0.42f, maxOf(w, h) * 0.82f,
            intArrayOf(Color.rgb(13, 29, 58), Color.rgb(5, 10, 24), Color.rgb(1, 3, 10)),
            null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        drawStars(canvas, w, h, phase)
        drawEarth(canvas, cx, h, unit, phase)
        drawPortal(canvas, cx, cy, unit, phase, pulse)
        drawAvatar(canvas, cx, cy, unit, phase)
        drawHudRings(canvas, cx, cy, unit, phase)
        drawOrbitIcons(canvas, cx, cy, unit, phase)
        drawCore(canvas, cx, cy, unit, phase, pulse)

        if (rippleRadius > 0f && rippleX >= 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = maxOf(1.5f, unit * 0.004f)
            paint.color = Color.argb(
                (230f * (1f - rippleRadius / (unit * 0.48f))).toInt().coerceIn(0, 230),
                6, 182, 212
            )
            canvas.drawCircle(rippleX, rippleY, rippleRadius, paint)
            paint.style = Paint.Style.FILL
            return if (rippleRadius < unit * 0.48f) rippleRadius + unit * 0.018f else 0f
        }
        return 0f
    }

    private fun drawStars(c: Canvas, w: Float, h: Float, phase: Float) {
        paint.shader = null
        for (i in 0 until 86) {
            val x = ((i * 97.31f + 19f) % 997f) / 997f * w
            val y = ((i * 173.73f + 41f) % 991f) / 991f * h
            val twinkle = (0.35f + 0.65f * (0.5f + 0.5f * sin(phase * (0.7f + (i % 5) * 0.12f) + i))).coerceIn(0f, 1f)
            paint.color = Color.argb((35 + twinkle * 170).toInt(), 170, 220, 255)
            c.drawCircle(x, y, if (i % 9 == 0) 2.2f else 1.1f, paint)
        }
    }

    private fun drawEarth(c: Canvas, cx: Float, h: Float, unit: Float, phase: Float) {
        val r = unit * 0.43f
        val y = h * 1.03f
        paint.shader = RadialGradient(cx, y - r * 0.35f, r * 1.35f,
            intArrayOf(Color.rgb(27, 116, 168), Color.rgb(8, 39, 79), Color.rgb(2, 9, 25)),
            null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, y, r, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit * 0.004f
        paint.color = Color.argb(150, 40, 190, 230)
        c.drawArc(cx - r, y - r, cx + r, y + r, 190f, 160f, false, paint)
        paint.color = Color.argb(70, 90, 190, 255)
        c.drawOval(cx - r * 0.78f, y - r * 0.38f, cx + r * 0.78f, y + r * 0.38f, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawPortal(c: Canvas, cx: Float, cy: Float, unit: Float, phase: Float, pulse: Float) {
        val r = unit * 0.30f * pulse
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit * 0.009f
        paint.color = Color.argb(115, 6, 182, 212)
        c.drawCircle(cx, cy, r, paint)
        paint.strokeWidth = unit * 0.003f
        paint.color = Color.argb(180, 59, 130, 246)
        rect.set(cx - r * 0.84f, cy - r * 1.12f, cx + r * 0.84f, cy + r * 1.12f)
        c.save()
        c.rotate(phase * 13f, cx, cy)
        c.drawOval(rect, paint)
        c.restore()
        paint.color = Color.argb(100, 167, 139, 250)
        c.drawArc(cx - r * 1.12f, cy - r * 1.12f, cx + r * 1.12f, cy + r * 1.12f,
            phase * 30f, 95f, false, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawAvatar(c: Canvas, cx: Float, cy: Float, unit: Float, phase: Float) {
        val headR = unit * 0.073f
        val headY = cy - unit * 0.055f
        paint.color = Color.argb(65, 6, 182, 212)
        c.drawCircle(cx, headY, headR * 1.35f, paint)
        paint.shader = RadialGradient(cx - headR * 0.25f, headY - headR * 0.3f, headR * 1.5f,
            intArrayOf(Color.rgb(105, 218, 255), Color.rgb(39, 104, 165), Color.rgb(9, 25, 56)),
            null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, headY, headR, paint)
        paint.shader = null
        avatar.reset()
        avatar.moveTo(cx - unit * 0.16f, cy + unit * 0.19f)
        avatar.cubicTo(cx - unit * 0.15f, cy + unit * 0.07f, cx - unit * 0.10f, cy + unit * 0.035f, cx, cy + unit * 0.035f)
        avatar.cubicTo(cx + unit * 0.10f, cy + unit * 0.035f, cx + unit * 0.15f, cy + unit * 0.07f, cx + unit * 0.16f, cy + unit * 0.19f)
        avatar.close()
        paint.shader = RadialGradient(cx, cy + unit * 0.12f, unit * 0.24f,
            intArrayOf(Color.argb(130, 29, 143, 205), Color.argb(70, 10, 48, 100), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP)
        c.drawPath(avatar, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit * 0.003f
        paint.color = Color.argb(165, 68, 205, 245)
        c.drawPath(avatar, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawHudRings(c: Canvas, cx: Float, cy: Float, unit: Float, phase: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit * 0.0025f
        for (i in 0..2) {
            val r = unit * (0.355f + i * 0.035f)
            rect.set(cx - r, cy - r * 0.78f, cx + r, cy + r * 0.78f)
            paint.color = Color.argb(65 + i * 22, 6, 182, 212)
            c.save()
            c.rotate(if (i % 2 == 0) phase * 16f else -phase * 12f, cx, cy)
            c.drawArc(rect, 25f + i * 30f, 105f + i * 18f, false, paint)
            c.drawArc(rect, 205f + i * 20f, 70f, false, paint)
            c.restore()
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawOrbitIcons(c: Canvas, cx: Float, cy: Float, unit: Float, phase: Float) {
        val labels = arrayOf("AI", "CALL", "MAP", "PC", "CAM", "BOT")
        val radius = unit * 0.405f
        val iconR = unit * 0.026f
        for (i in labels.indices) {
            val a = phase * 0.18f + i * (Math.PI.toFloat() * 2f / labels.size)
            val x = cx + radius * cos(a)
            val y = cy + radius * 0.73f * sin(a)
            paint.color = Color.argb(180, 7, 19, 42)
            c.drawCircle(x, y, iconR, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = unit * 0.0025f
            paint.color = Color.argb(205, 6, 182, 212)
            c.drawCircle(x, y, iconR, paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(190, 235, 255)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = unit * if (labels[i].length > 3) 0.012f else 0.018f
            c.drawText(labels[i], x, y + paint.textSize * 0.34f, paint)
        }
        paint.textAlign = Paint.Align.LEFT
    }

    private fun drawCore(c: Canvas, cx: Float, cy: Float, unit: Float, phase: Float, pulse: Float) {
        val r = unit * 0.105f * pulse
        paint.shader = RadialGradient(cx - r * 0.28f, cy - r * 0.3f, r * 1.25f,
            intArrayOf(Color.rgb(210, 250, 255), Color.rgb(6, 182, 212), Color.rgb(31, 67, 150), Color.rgb(4, 10, 28)),
            floatArrayOf(0f, 0.32f, 0.72f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, paint)
        paint.shader = null
        paint.color = Color.argb(75, 6, 182, 212)
        c.drawCircle(cx, cy, r * 1.42f, paint)
    }
}
