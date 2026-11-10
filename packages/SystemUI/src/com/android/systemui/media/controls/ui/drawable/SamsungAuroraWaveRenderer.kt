/*
 * Copyright (C) 2026 The XPerience Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.media.controls.ui.drawable

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.os.SystemClock
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.sin

/**
 * High-performance One UI 9 Aurora Wave renderer for AOSP Media SeekBars.
 *
 * Implements a time-delta driven multi-layer sinusoidal fluid wave that adapts
 * to arbitrary native display refresh rates (60Hz, 90Hz, 120Hz+) without throttling
 * or forcing panel refresh rates.
 */
class SamsungAuroraWaveRenderer {

    private val wavePath1 = Path()
    private val wavePath2 = Path()
    private val wavePath3 = Path()

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var phase: Float = 0f
    private var lastFrameTime: Long = -1L

    // Palette cache
    private var lastTint: Int = 0
    private var cachedBaseColor: Int = 0
    private var cachedLayer1: Int = 0
    private var cachedLayer2: Int = 0
    private var cachedLayer3: Int = 0

    // Static Aurora harmonic spectrum references
    private val auroraPink = 0xFFFF5277.toInt()
    private val auroraPurple = 0xFF9C27B0.toInt()
    private val auroraBlue = 0xFF2196F3.toInt()

    // Shader cache to avoid native Skia shader re-allocations in every frame
    private var cachedShader: LinearGradient? = null
    private var cachedWidth: Float = 0f
    private var cachedColorHash: Int = 0

    companion object {
        private const val TABLE_SIZE = 256
        private const val TWO_PI = (2.0 * PI).toFloat()
        private val SIN_TABLE = FloatArray(TABLE_SIZE) { i ->
            sin(2.0 * PI * i / TABLE_SIZE).toFloat()
        }

        /** Fast lookup table approximation for sin(x) */
        @JvmStatic
        fun fastSin(x: Float): Float {
            val normalized = (x / TWO_PI) % 1.0f
            val wrapped = if (normalized < 0f) normalized + 1.0f else normalized
            val index = (wrapped * TABLE_SIZE).toInt() and (TABLE_SIZE - 1)
            return SIN_TABLE[index]
        }
    }

    private fun updatePaletteCache(tintColor: Int) {
        if (tintColor == lastTint && cachedBaseColor != 0) return
        lastTint = tintColor

        val lum = ColorUtils.calculateLuminance(tintColor)
        val adjustedAccent = if (lum < 0.2f) {
            ColorUtils.blendARGB(tintColor, Color.WHITE, 0.4f)
        } else {
            tintColor
        }
        val finalLum = ColorUtils.calculateLuminance(adjustedAccent)
        cachedBaseColor = if (finalLum < 0.25f) auroraPink else adjustedAccent

        cachedLayer1 = if (finalLum < 0.25f) auroraPink else ColorUtils.blendARGB(cachedBaseColor, auroraPink, 0.4f)
        cachedLayer2 = if (finalLum < 0.25f) auroraPurple else ColorUtils.blendARGB(cachedBaseColor, auroraPurple, 0.6f)
        cachedLayer3 = if (finalLum < 0.25f) auroraBlue else ColorUtils.blendARGB(cachedBaseColor, auroraBlue, 0.8f)
    }

    /**
     * Renders the fluid One UI 9 wave on the provided Canvas.
     */
    fun draw(
        canvas: Canvas,
        bounds: Rect,
        progressFraction: Float,
        heightFraction: Float,
        isPlaying: Boolean,
        tintColor: Int,
        unplayedColor: Int,
        density: Float = 3f,
    ) {
        val width = bounds.width().toFloat()
        if (width <= 0f) return

        updatePaletteCache(tintColor)

        // Time-delta phase accumulation respecting display VSYNC rate
        if (isPlaying) {
            val now = SystemClock.uptimeMillis()
            if (lastFrameTime > 0L) {
                val dt = (now - lastFrameTime) / 1000f
                // 6.0 second complete loop period
                val angularVelocity = ((2.0 * PI) / 6.0).toFloat()
                phase = (phase + dt * angularVelocity) % (2.0 * PI).toFloat()
            }
            lastFrameTime = now
        } else {
            lastFrameTime = -1L
        }

        val effectiveDensity = if (density > 0f) density else (if (canvas.density > 0) canvas.density / 160f else 3f)
        val centerY = bounds.exactCenterY()
        val startX = bounds.left.toFloat()
        val totalWidth = width
        val thumbX = startX + (totalWidth * progressFraction.coerceIn(0f, 1f))
        
        // Base amplitude of 16dp unconstrained by bounds.height() (e.g. 2dp)
        val maxWaveAmp = 16f * effectiveDensity

        canvas.save()

        // 1. Unplayed background line (3dp)
        val unplayedWidth = 3f * effectiveDensity
        linePaint.color = unplayedColor
        linePaint.strokeWidth = unplayedWidth
        canvas.drawLine(thumbX, centerY, startX + totalWidth, centerY, linePaint)

        // 2. Aurora 3-layer wave fill
        if (heightFraction > 0.01f && (thumbX - startX) > (10f * effectiveDensity)) {
            val colorHash = cachedLayer1 + cachedLayer2 + cachedLayer3
            val auroraShader = if (cachedShader != null && totalWidth == cachedWidth && colorHash == cachedColorHash) {
                cachedShader!!
            } else {
                val shader = LinearGradient(
                    startX, centerY, startX + totalWidth, centerY,
                    intArrayOf(cachedLayer1, cachedLayer2, cachedLayer3),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                cachedShader = shader
                cachedWidth = totalWidth
                cachedColorHash = colorHash
                shader
            }
            fillPaint.shader = auroraShader
            fillPaint.alpha = 220

            drawWaveLayer(canvas, wavePath1, fillPaint, startX, thumbX, centerY, maxWaveAmp, 1.0f, phase, heightFraction)
            drawWaveLayer(canvas, wavePath2, fillPaint, startX, thumbX, centerY, maxWaveAmp * 0.8f, 2.0f, -phase * 2f, heightFraction)
            drawWaveLayer(canvas, wavePath3, fillPaint, startX, thumbX, centerY, maxWaveAmp * 0.6f, 1.4f, phase * 3f, heightFraction)

            fillPaint.shader = null
        }

        // 3. Played baseline (4dp)
        val playedWidth = 4f * effectiveDensity
        linePaint.color = cachedBaseColor
        linePaint.strokeWidth = playedWidth
        canvas.drawLine(startX, centerY, thumbX, centerY, linePaint)

        // 4. Circular scrubber knob with halo
        val outerRadius = 7f * effectiveDensity
        val innerRadius = 4.5f * effectiveDensity
        thumbPaint.color = Color.WHITE
        canvas.drawCircle(thumbX, centerY, outerRadius, thumbPaint)
        thumbPaint.color = cachedBaseColor
        canvas.drawCircle(thumbX, centerY, innerRadius, thumbPaint)

        canvas.restore()
    }

    private fun drawWaveLayer(
        canvas: Canvas,
        path: Path,
        paint: Paint,
        startX: Float,
        endX: Float,
        baseY: Float,
        maxAmp: Float,
        freq: Float,
        phaseOffset: Float,
        heightFraction: Float,
    ) {
        path.reset()
        path.moveTo(startX, baseY)
        val distance = endX - startX
        if (distance <= 0f) return

        val steps = 32
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = startX + (t * distance)
            val envelope = fastSin(PI.toFloat() * t)
            val wave = ((fastSin((t * TWO_PI * freq) + phaseOffset) + 1.0f) * 0.5f)
            val y = baseY - (wave * maxAmp * envelope * heightFraction)
            path.lineTo(x, y)
        }
        path.lineTo(endX, baseY)
        path.close()
        canvas.drawPath(path, paint)
    }
}
