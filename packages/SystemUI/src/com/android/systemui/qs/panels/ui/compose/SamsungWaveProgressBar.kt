/*
 * Copyright (C) 2026 The XPerience Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.qs.panels.ui.compose

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.sin

/**
 * Samsung One UI 9 Media Waveform Progress Bar:
 * Samsung One UI 9 Advanced Media Waveform Progress Bar:
 * - Dynamic system accent-driven multi-layer waves that rise higher towards the text.
 * - Harmonized secondary tones blended automatically from system accent color.
 */
@Composable
fun SamsungWaveProgressBar(
    progressFraction: Float,
    isPlaying: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = Color(0xFFFF5277),
    unplayedLineColor: Color = Color(0x3DFFFFFF),
) {
    val infiniteTransition = rememberInfiniteTransition(label = "WaveInfiniteTransition")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "WavePhase"
    )

    val heightFraction by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "WaveHeightFraction"
    )

    val wavePath1 = remember { Path() }
    val wavePath2 = remember { Path() }
    val wavePath3 = remember { Path() }
    val linePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND } }
    val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val thumbPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }

    val nativeAccent = remember(accentColor) {
        val argb = accentColor.toArgb()
        val lum = ColorUtils.calculateLuminance(argb)
        if (lum < 0.2f) ColorUtils.blendARGB(argb, android.graphics.Color.WHITE, 0.4f) else argb
    }

    val nativeUnplayed = remember(unplayedLineColor) { unplayedLineColor.toArgb() }
    val nativeWhite = android.graphics.Color.WHITE

    // Check album art luminance to determine Aurora fallback
    val finalLuminance = ColorUtils.calculateLuminance(nativeAccent)

    // Aurora colors based on accent
    val auroraPink = 0xFFFF5277.toInt()
    val auroraPurple = 0xFF9C27B0.toInt()
    val auroraBlue = 0xFF2196F3.toInt()

    // Fallback to Aurora colors if the extracted color lacks sufficient luminance.
    // When album art luminance is adequate, harmonize the extracted palette with Aurora secondary tones.
    val baseColor = if (finalLuminance < 0.25f) auroraPink else nativeAccent

    val colorLayer1 = remember(baseColor) {
        if (finalLuminance < 0.25f) auroraPink else ColorUtils.blendARGB(baseColor, auroraPink, 0.4f)
    }
    val colorLayer2 = remember(baseColor) {
        if (finalLuminance < 0.25f) auroraPurple else ColorUtils.blendARGB(baseColor, auroraPurple, 0.6f)
    }
    val colorLayer3 = remember(baseColor) {
        if (finalLuminance < 0.25f) auroraBlue else ColorUtils.blendARGB(baseColor, auroraBlue, 0.8f)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset -> onSeek((offset.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> onSeek((change.position.x / size.width).coerceIn(0f, 1f)) }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawIntoCanvas { composeCanvas ->
                val canvas = composeCanvas.nativeCanvas
                val totalWidth = size.width
                val centerY = size.height / 2f - 2.dp.toPx()
                val thumbX = (totalWidth * progressFraction.coerceIn(0f, 1f))

                // 1. Unplayed background line
                linePaint.color = nativeUnplayed
                linePaint.strokeWidth = 3.dp.toPx()
                canvas.drawLine(thumbX, centerY, totalWidth, centerY, linePaint)

                // 2. Aurora Wave (3 waves )
                if (heightFraction > 0.01f && thumbX > 10.dp.toPx()) {
                    val maxWaveAmp = (size.height * 0.45f).coerceAtMost(16.dp.toPx())
                    
                    // Gradient covers full width
                    val auroraShader = android.graphics.LinearGradient(
                        0f, centerY, totalWidth, centerY,
                        intArrayOf(colorLayer1, colorLayer2, colorLayer3),
                        floatArrayOf(0f, 0.5f, 1f),
                        android.graphics.Shader.TileMode.CLAMP
                    )
                    fillPaint.shader = auroraShader
                    fillPaint.alpha = 220

                    // Draw 3 layers of waves
                    drawWaveLayer(canvas, wavePath1, fillPaint, thumbX, centerY, maxWaveAmp, 1.0f, phase, heightFraction)
                    drawWaveLayer(canvas, wavePath2, fillPaint, thumbX, centerY, maxWaveAmp * 0.8f, 2.0f, -phase * 2f, heightFraction)
                    drawWaveLayer(canvas, wavePath3, fillPaint, thumbX, centerY, maxWaveAmp * 0.6f, 1.4f, phase * 3f, heightFraction)

                    fillPaint.shader = null
                }

                // 3. Played line
                linePaint.color = nativeAccent
                linePaint.strokeWidth = 4.dp.toPx()
                canvas.drawLine(0f, centerY, thumbX, centerY, linePaint)

                // 4. Thumb
                thumbPaint.color = nativeWhite
                canvas.drawCircle(thumbX, centerY, 7.dp.toPx(), thumbPaint)
                thumbPaint.color = nativeAccent
                canvas.drawCircle(thumbX, centerY, 4.5.dp.toPx(), thumbPaint)
            }
        }
    }
}

private fun drawWaveLayer(
    canvas: android.graphics.Canvas,
    path: Path,
    paint: Paint,
    endX: Float,
    baseY: Float,
    maxAmp: Float,
    freq: Float,
    phaseOffset: Float,
    heightFraction: Float,
) {
    path.reset()
    path.moveTo(0f, baseY)
    val steps = 50
    for (i in 0..steps) {
        val t = i.toFloat() / steps
        val x = t * endX
        val envelope = sin(PI * t).toFloat()
        val wave = ((sin((t * 2.0 * PI * freq) + phaseOffset) + 1.0) * 0.5).toFloat()
        val y = baseY - (wave * maxAmp * envelope * heightFraction)
        path.lineTo(x, y)
    }
    path.lineTo(endX, baseY)
    path.close()
    canvas.drawPath(path, paint)
}
