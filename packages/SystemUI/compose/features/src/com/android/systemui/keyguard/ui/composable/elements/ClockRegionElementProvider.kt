/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.systemui.keyguard.ui.composable.elements

import android.content.Context
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.animation.scene.ElementContentScope
import com.android.systemui.customization.clocks.R as clocksR
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.keyguard.domain.interactor.DepthWallpaperController
import com.android.systemui.keyguard.ui.view.layout.sections.LiquidGlassWidgetsSection
import com.android.systemui.keyguard.ui.view.layout.sections.LiquidGlassWidgetsUiState
import com.android.systemui.keyguard.ui.viewmodel.KeyguardClockViewModel
import com.android.systemui.plugins.keyguard.VRectF
import com.android.systemui.plugins.keyguard.ui.composable.elements.BaseLockscreenElement.ElementSource
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElement
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys.Clock
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys.Smartspace
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementProvider
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenScope
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenScope.Companion.LockscreenElement
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

@SysUISingleton
/** Provides default clock regions, if not overridden by the clock itself */
class ClockRegionElementProvider
private constructor(
    @ShadeDisplayAware private val context: Context,
    private val keyguardClockViewModel: KeyguardClockViewModel,
    private val liquidGlassWidgetsSectionProvider: (() -> LiquidGlassWidgetsSection)?,
    private val depthWallpaperControllerProvider: (() -> DepthWallpaperController)?,
) : LockscreenElementProvider {
    @Inject
    constructor(
        @ShadeDisplayAware context: Context,
        keyguardClockViewModel: KeyguardClockViewModel,
        liquidGlassWidgetsSection: LiquidGlassWidgetsSection,
        depthWallpaperController: DepthWallpaperController,
    ) : this(
        context,
        keyguardClockViewModel,
        { liquidGlassWidgetsSection },
        { depthWallpaperController },
    )

    constructor(
        context: Context,
        keyguardClockViewModel: KeyguardClockViewModel,
    ) : this(context, keyguardClockViewModel, null, null)
    override val elements: List<LockscreenElement> by lazy {
        listOf(SmallClockRegionElement(), LargeClockRegionElement())
    }

    private inner class SmallClockRegionElement : LockscreenElement {
        override val key = LockscreenElementKeys.Region.Clock.Small
        override val context = this@ClockRegionElementProvider.context
        override val source = ElementSource.STANDARD

        @Composable
        override fun LockscreenScope<ElementContentScope>.LockscreenElement() {
            val shouldDateWeatherBeBelowSmallClock: Boolean by
                keyguardClockViewModel.shouldDateWeatherBeBelowSmallClock
                    .collectAsStateWithLifecycle()
            val clockBounds: VRectF by
                keyguardClockViewModel.clockEventController.smallClockBounds
                    .collectAsStateWithLifecycle()

            val clockXPadding = dimensionResource(clocksR.dimen.small_clock_horizontal_padding)
            val smartspaceXPadding = dimensionResource(R.dimen.smartspace_padding_horizontal)
            val clockTopPadding = dimensionResource(R.dimen.keyguard_clock_top_margin)

            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = clockTopPadding),
                ) {
                    with(LocalDensity.current) {
                        Box(
                            modifier =
                                Modifier.padding(horizontal = clockXPadding)
                                    .widthIn(min = clockBounds.width.toDp())
                                    .heightIn(
                                        min = clockBounds.height.toDp(),
                                        max = dimensionResource(clocksR.dimen.small_clock_height),
                                    )
                        ) {
                            LockscreenElement(Clock.Small, Modifier.zIndex(0f))
                            depthWallpaperControllerProvider?.invoke()?.let { dw ->
                                DepthWallpaperOverlay(dw, Modifier.matchParentSize().zIndex(1f))
                            }
                        }
                    }

                    if (!shouldDateWeatherBeBelowSmallClock) {
                        LockscreenElement(
                            Smartspace.DWA.SmallClock.Column,
                            Modifier.zIndex(2f).padding(horizontal = smartspaceXPadding),
                        )
                    }
                }

                if (shouldDateWeatherBeBelowSmallClock) {
                    LockscreenElement(
                        Smartspace.DWA.SmallClock.Row,
                        Modifier.zIndex(2f).padding(horizontal = smartspaceXPadding),
                    )
                }

                LockscreenElement(Smartspace.Cards, Modifier.zIndex(2f))
            }
        }
    }

    private inner class LargeClockRegionElement : LockscreenElement {
        override val key = LockscreenElementKeys.Region.Clock.Large
        override val context = this@ClockRegionElementProvider.context
        override val source = ElementSource.STANDARD

        @Composable
        override fun LockscreenScope<ElementContentScope>.LockscreenElement() {
            val shouldDateWeatherBeBelowLargeClock: Boolean by
                keyguardClockViewModel.shouldDateWeatherBeBelowLargeClock
                    .collectAsStateWithLifecycle()
            val currentClock by
                keyguardClockViewModel.currentClock.collectAsStateWithLifecycle()
            val isLiquidGlassClock = currentClock?.config?.id == "LiquidGlassClock"
            val clockBounds: VRectF by
                keyguardClockViewModel.clockEventController.largeClockBounds
                    .collectAsStateWithLifecycle()

            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Top,
                modifier =
                    Modifier.fillMaxSize()
                        .padding(top = dimensionResource(R.dimen.keyguard_clock_top_margin)),
            ) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.Top,
                    modifier = Modifier.fillMaxWidth().zIndex(2f),
                ) {
                    if (!shouldDateWeatherBeBelowLargeClock) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment =
                                if (isLiquidGlassClock) Alignment.Center else Alignment.CenterStart,
                        ) {
                            LockscreenElement(Smartspace.DWA.LargeClock.Above)
                        }
                    }

                    LockscreenElement(
                        Smartspace.Cards,
                        // Always reserve space for smartspace cards, even if they're not
                        // visible. This keeps the clock position stable when smartspace
                        // enters/exits.
                        Modifier.heightIn(
                            min = dimensionResource(clocksR.dimen.enhanced_smartspace_height)
                        ),
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement =
                        Arrangement.spacedBy(
                            dimensionResource(R.dimen.smartspace_padding_vertical),
                            Alignment.CenterVertically,
                        ),
                    modifier = Modifier.fillMaxWidth().weight(1f).zIndex(0f),
                ) {
                    with(LocalDensity.current) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier.zIndex(0f)
                                    .widthIn(min = clockBounds.width.toDp())
                                    .heightIn(min = clockBounds.height.toDp()),
                        ) {
                            LockscreenElement(Clock.Large, Modifier.zIndex(0f))
                            depthWallpaperControllerProvider?.invoke()?.let { dw ->
                                DepthWallpaperOverlay(dw, Modifier.matchParentSize().zIndex(1f))
                            }
                        }
                    }
                    if (shouldDateWeatherBeBelowLargeClock) {
                        LockscreenElement(Smartspace.DWA.LargeClock.Below, Modifier.zIndex(2f))
                    }
                    liquidGlassWidgetsSectionProvider?.invoke()?.let { section ->
                        LiquidGlassWidgetsCardSlot(section)
                    }
                }
            }
        }
    }

    @Composable
    private fun LockscreenScope<ElementContentScope>.LiquidGlassWidgetsCardSlot(
        section: LiquidGlassWidgetsSection
    ) {
        DisposableEffect(section) {
            section.acquireCallbacks()
            onDispose { section.releaseCallbacks() }
        }

        val targetAlpha by section.sceneVisibilityAlpha.collectAsStateWithLifecycle(initialValue = 0f)
        val uiState by section.uiState.collectAsStateWithLifecycle()
        if (targetAlpha <= 0.01f) return

        LiquidGlassWidgetsCard(
            state = uiState,
            alpha = targetAlpha,
            onBatteryClick = { section.openBatterySettings() },
            onRightClick = { section.openRightSlotTarget() },
            modifier =
                Modifier.zIndex(2f)
                    .padding(top = 6.dp, start = 16.dp, end = 16.dp)
                    .widthIn(max = 328.dp)
                    .fillMaxWidth()
                    .burnInAware(isClock = false)
                    .nonAuthUI(),
        )
    }

    @Composable
    private fun DepthWallpaperOverlay(
        controller: DepthWallpaperController,
        modifier: Modifier = Modifier,
    ) {
        val dwState by controller.state.collectAsStateWithLifecycle()
        val overlayAlpha by controller.overlayAlpha.collectAsStateWithLifecycle(initialValue = 0f)
        if (!dwState.enabled || overlayAlpha <= 0.01f) return
        val bitmap = dwState.bitmap ?: return
        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
        var originInWindow by remember { mutableStateOf(Offset.Zero) }
        val fullBounds =
            remember(context) {
                context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds
            }
        val wmWallpaperZoom =
            remember(context) {
                com.android.systemui.wallpapers.domain.interactor.WallpaperFocalAreaInteractor
                    .getSystemWallpaperMaximumScale(context)
            }

        Canvas(
            modifier =
                modifier.onGloballyPositioned { coords ->
                    originInWindow = coords.positionInWindow()
                }
        ) {
            val metrics = context.resources.displayMetrics
            val screenW = (fullBounds?.width() ?: metrics.widthPixels).toFloat()
            val screenH = (fullBounds?.height() ?: metrics.heightPixels).toFloat()
            val bw = imageBitmap.width.toFloat().coerceAtLeast(1f)
            val bh = imageBitmap.height.toFloat().coerceAtLeast(1f)
            val autoZoom =
                if (dwState.mode == DepthWallpaperController.MODE_AUTO) wmWallpaperZoom else 1f
            val baseScale = max(screenW / bw, screenH / bh) * autoZoom * dwState.scale
            val drawnW = bw * baseScale
            val drawnH = bh * baseScale

            val left = -originInWindow.x + (screenW - drawnW) / 2f + dwState.offsetXdp.dp.toPx()
            val top = -originInWindow.y + (screenH - drawnH) / 2f + dwState.offsetYdp.dp.toPx()
            // Match ScrimController.KEYGUARD_SCRIM_ALPHA (0.2f black scrim behind Keyguard) so
            // bright subjects inside the clock cutout match the darkened wallpaper outside it.
            val scrimFilter =
                if (dwState.mode == DepthWallpaperController.MODE_AUTO) {
                    KEYGUARD_SCRIM_COLOR_FILTER
                } else {
                    null
                }

            clipRect {
                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                    dstSize = IntSize(drawnW.roundToInt(), drawnH.roundToInt()),
                    alpha = overlayAlpha,
                    colorFilter = scrimFilter,
                )
            }
        }
    }

    @Composable
    private fun LiquidGlassWidgetsCard(
        state: LiquidGlassWidgetsUiState,
        alpha: Float,
        onBatteryClick: () -> Unit,
        onRightClick: () -> Unit,
        modifier: Modifier = Modifier,
    ) {
        val cardShape = RoundedCornerShape(22.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                modifier
                    .graphicsLayer { this.alpha = alpha }
                    .clip(cardShape)
                    .background(
                        brush =
                            Brush.verticalGradient(
                                listOf(Color(0x34FFFFFF), Color(0x18FFFFFF))
                            ),
                        shape = cardShape,
                    )
                    .border(
                        width = 1.1.dp,
                        brush =
                            Brush.verticalGradient(
                                listOf(Color(0x62FFFFFF), Color(0x28FFFFFF))
                            ),
                        shape = cardShape,
                    )
                    .padding(horizontal = 16.dp, vertical = 11.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f).clickable(onClick = onBatteryClick),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(state.batteryIconRes),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "${state.batteryLevel}%",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                Text(
                    text = state.batterySubLabel,
                    color = Color(0xCCFFFFFF),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0x36FFFFFF)),
                ) {
                    val fraction = (state.batteryLevel / 100f).coerceIn(0.06f, 1f)
                    Box(
                        modifier =
                            Modifier.fillMaxHeight()
                                .fillMaxWidth(fraction)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xEBFFFFFF)),
                    )
                }
            }

            Spacer(Modifier.width(12.dp))
            Box(
                modifier =
                    Modifier.width(1.dp)
                        .height(36.dp)
                        .background(Color(0x33FFFFFF)),
            )
            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1.05f).clickable(onClick = onRightClick),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(state.rightIconRes),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = state.rightTitle,
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = state.rightSubtitle,
                    color = Color(0xCCFFFFFF),
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }

    private companion object {
        val KEYGUARD_SCRIM_COLOR_FILTER =
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.8f, 0f, 0f, 0f, 0f,
                        0f, 0.8f, 0f, 0f, 0f,
                        0f, 0f, 0.8f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
            )
    }
}
