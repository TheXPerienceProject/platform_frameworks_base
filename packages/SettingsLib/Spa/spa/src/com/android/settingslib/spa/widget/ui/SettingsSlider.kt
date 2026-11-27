/*
 * Copyright (C) 2022 The Android Open Source Project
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

package com.android.settingslib.spa.widget.ui

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.android.settingslib.spa.framework.theme.surfaceTone
import kotlin.math.roundToInt

private const val KEY_MASTER = "xpe_oneui_design_master"
private const val KEY_SEEKBAR = "xpe_oneui_design_seekbar"
private val SineInOut80 = CubicBezierEasing(0.33f, 0f, 0.2f, 1f)
private val SineInOut90 = CubicBezierEasing(0.33f, 0f, 0.1f, 1f)

@Composable
private fun rememberOneUiSpaSeekBarEnabled(): Boolean {
    val context = LocalContext.current
    fun readFlag(): Boolean = try {
        val cr: ContentResolver = context.contentResolver
        Settings.System.getInt(cr, KEY_MASTER, 1) == 1 &&
            Settings.System.getInt(cr, KEY_SEEKBAR, 1) == 1
    } catch (_: Throwable) {
        true
    }

    val enabled = remember(context) { mutableStateOf(readFlag()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enabled.value = readFlag()
            }
        }
        try {
            val cr = context.contentResolver
            Settings.System.getUriFor(KEY_MASTER)?.let { cr.registerContentObserver(it, false, observer) }
            Settings.System.getUriFor(KEY_SEEKBAR)?.let { cr.registerContentObserver(it, false, observer) }
        } catch (_: Throwable) {
        }
        enabled.value = readFlag()
        onDispose {
            try {
                context.contentResolver.unregisterContentObserver(observer)
            } catch (_: Throwable) {
            }
        }
    }
    return enabled.value
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSlider(
    initValue: Int,
    modifier: Modifier = Modifier,
    valueRange: IntRange = 0..100,
    onValueChange: ((value: Int) -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    showSteps: Boolean = false,
) {
    var sliderPosition by rememberSaveable { mutableStateOf(initValue.toFloat()) }
    val oneUiEnabled = rememberOneUiSpaSeekBarEnabled()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDragged by interactionSource.collectIsDraggedAsState()
    val active = isPressed || isDragged

    if (!oneUiEnabled) {
        Slider(
            value = sliderPosition,
            onValueChange = {
                sliderPosition = it
                onValueChange?.invoke(sliderPosition.roundToInt())
            },
            modifier = modifier,
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
            steps = if (showSteps) (valueRange.count() - 2) else 0,
            onValueChangeFinished = onValueChangeFinished,
            colors = SliderDefaults.colors(
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceTone
            ),
            interactionSource = interactionSource,
        )
        return
    }

    val trackHeight by animateDpAsState(
        targetValue = if (active) 13.dp else 4.dp,
        animationSpec = tween(durationMillis = 250, easing = SineInOut80),
        label = "oneUiSpaTrackHeight",
    )
    val thumbRadius by animateDpAsState(
        targetValue = if (active) 0.dp else 6.5.dp,
        animationSpec = tween(
            durationMillis = if (active) 100 else 300,
            easing = if (active) CubicBezierEasing(0f, 0f, 1f, 1f) else SineInOut90,
        ),
        label = "oneUiSpaThumbRadius",
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (active) 0.16f else 0f,
        animationSpec = tween(durationMillis = 200, easing = SineInOut80),
        label = "oneUiSpaHaloAlpha",
    )

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val haloColor = MaterialTheme.colorScheme.onSurface.copy(alpha = haloAlpha)
    val rangeStart = valueRange.first.toFloat()
    val rangeEnd = valueRange.last.toFloat()
    val stepsCount = if (showSteps) (valueRange.count() - 2).coerceAtLeast(0) else 0

    Slider(
        value = sliderPosition,
        onValueChange = {
            sliderPosition = it
            onValueChange?.invoke(sliderPosition.roundToInt())
        },
        modifier = modifier,
        valueRange = rangeStart..rangeEnd,
        steps = stepsCount,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactionSource,
        colors = SliderDefaults.colors(
            activeTrackColor = activeColor,
            inactiveTrackColor = inactiveColor,
            thumbColor = activeColor,
        ),
        thumb = {
            Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(32.dp)) {
                    if (haloAlpha > 0.01f) {
                        drawCircle(color = haloColor, radius = 16.dp.toPx())
                    }
                    val r = thumbRadius.toPx()
                    if (r > 0.5f) {
                        drawCircle(color = surfaceColor, radius = r)
                        drawCircle(
                            color = activeColor,
                            radius = r,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
            }
        },
        track = { sliderState ->
            val span = (rangeEnd - rangeStart).takeIf { it > 0f } ?: 1f
            val fraction = ((sliderState.value - rangeStart) / span).coerceIn(0f, 1f)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
            ) {
                val strokePx = trackHeight.toPx()
                val cy = size.height / 2f
                val pad = strokePx / 2f
                val startX = pad
                val endX = (size.width - pad).coerceAtLeast(startX)
                drawLine(
                    color = inactiveColor,
                    start = Offset(startX, cy),
                    end = Offset(endX, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
                if (fraction > 0f) {
                    val activeEnd = startX + (endX - startX) * fraction
                    drawLine(
                        color = activeColor,
                        start = Offset(startX, cy),
                        end = Offset(activeEnd, cy),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                }
                if (showSteps && stepsCount in 1..20) {
                    val total = stepsCount + 1
                    val stepSpacing = (endX - startX) / total.toFloat()
                    for (i in 0..total) {
                        drawCircle(
                            color = surfaceColor.copy(alpha = 0.55f),
                            radius = 1.75.dp.toPx(),
                            center = Offset(startX + stepSpacing * i, cy),
                        )
                    }
                }
            }
        },
    )
}
