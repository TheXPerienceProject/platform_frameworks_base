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

import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.service.quicksettings.Tile
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import kotlin.math.abs
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.android.compose.animation.scene.ContentScope
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.systemui.animation.Expandable
import com.android.systemui.brightness.domain.model.GammaBrightness
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.controls.ui.ControlsActivity
import com.android.systemui.grid.ui.compose.VerticalSpannedGrid
import com.android.systemui.plugins.qs.QSTile
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.ui.composable.QuickSettingsShade
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.res.R
import com.android.systemui.statusbar.util.MediaSessionTrackHelper
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Surface container background adapting dynamically across Dark and Light themes per One UI design specifications.
@Composable
private fun containerBgColor(): Color {
    val isDark = isSystemInDarkTheme()
    return if (isDark) {
        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    }
}
private val ContainerRadius = RoundedCornerShape(28.dp)
private val PillRadius = RoundedCornerShape(999.dp)

// Helper to observe setting reactively
@Composable
fun rememberSamsungStyleEnabled(): Boolean {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var enabled by remember {
        mutableStateOf(
            Settings.System.getIntForUser(
                resolver,
                "qs_samsung_style",
                1,
                UserHandle.USER_CURRENT
            ) == 1
        )
    }

    DisposableEffect(resolver) {
        val uri = Settings.System.getUriFor("qs_samsung_style")
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                enabled = Settings.System.getIntForUser(
                    resolver,
                    "qs_samsung_style",
                    1,
                    UserHandle.USER_CURRENT
                ) == 1
            }
        }
        resolver.registerContentObserver(uri, false, observer)
        onDispose {
            resolver.unregisterContentObserver(observer)
        }
    }
    return enabled
}

// Safe painter helper to load vectors, selectors or bitmaps without compose blowing up
@Composable
private fun rememberIconPainter(resId: Int): Painter {
    val context = LocalContext.current
    val drawable = remember(resId) {
        try {
            context.getDrawable(resId)
        } catch (_: Throwable) {
            null
        }
    }
    return rememberDrawablePainter(drawable)
}

/**
 * Circular minus badge shown on editable items in One UI 9 in-place edit mode.
 */
@Composable
private fun EditBadgeMinus(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color.White)
            .border(0.5.dp, Color(0x33000000), CircleShape)
            .clickable(enabled = onClick != null) { onClick?.invoke() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(Color(0xFF202020))
        )
    }
}

/**
 * One UI 9 side resize handle shown in edit mode on the right edge of cards and tiles.
 * Drawn as a straight rounded vertical white pill (4.5dp x 24dp) centered on the right border.
 * Touch area is generous (28dp x 44dp).
 * Resizes ONLY via horizontal drag gestures (totalDragX > 15f = expand, totalDragX < -15f = shrink).
 */
@Composable
private fun SideResizeHandle(
    modifier: Modifier = Modifier,
    onExpand: (() -> Unit)? = null,
    onShrink: (() -> Unit)? = null,
    onToggle: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val handleToggle = onToggle ?: onClick
    var totalDragX by remember { mutableFloatStateOf(0f) }
    var consumedInGesture by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(width = 36.dp, height = 48.dp)
            .systemGestureExclusion()
            .then(
                if (handleToggle != null || onExpand != null || onShrink != null) {
                    Modifier.pointerInput(handleToggle, onExpand, onShrink) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                totalDragX = 0f
                                consumedInGesture = false
                            },
                            onDragEnd = {
                                totalDragX = 0f
                                consumedInGesture = false
                            },
                            onDragCancel = {
                                totalDragX = 0f
                                consumedInGesture = false
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                totalDragX += dragAmount
                                if (!consumedInGesture) {
                                    if (totalDragX > 15f) {
                                        consumedInGesture = true
                                        (onExpand ?: handleToggle)?.invoke()
                                    } else if (totalDragX < -15f) {
                                        consumedInGesture = true
                                        (onShrink ?: handleToggle)?.invoke()
                                    }
                                }
                            }
                        )
                    }
                } else Modifier
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                handleToggle?.invoke()
            },
        contentAlignment = Alignment.CenterEnd
    ) {
        Canvas(
            modifier = Modifier
                .size(24.dp)
                .padding(end = 2.dp)
        ) {
            val strokeW = 3.5.dp.toPx()
            drawArc(
                color = Color.White,
                startAngle = -90f,
                sweepAngle = 180f,
                useCenter = false,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * One UI 9 curved arc corner resize handle shown in edit mode at the bottom-right corner
 * of cards and sliders (compact media player, vertical sliders, etc.).
 * Drawn as a smooth quarter-circle arc (0° to 90°) with 3.5dp stroke and round cap.
 */
@Composable
private fun CurvedCornerResizeHandle(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    strokeWidth: Dp = 3.5.dp,
    onResize: (() -> Unit)? = null,
) {
    var totalDragX by remember { mutableFloatStateOf(0f) }
    var totalDragY by remember { mutableFloatStateOf(0f) }
    var consumedInGesture by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size)
            .systemGestureExclusion()
            .pointerInput(onResize) {
                detectTapGestures(
                    onTap = { onResize?.invoke() }
                )
            }
            .pointerInput(onResize) {
                detectDragGestures(
                    onDragStart = {
                        totalDragX = 0f
                        totalDragY = 0f
                        consumedInGesture = false
                    },
                    onDragEnd = {
                        totalDragX = 0f
                        totalDragY = 0f
                        consumedInGesture = false
                    },
                    onDragCancel = {
                        totalDragX = 0f
                        totalDragY = 0f
                        consumedInGesture = false
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        totalDragX += dragAmount.x
                        totalDragY += dragAmount.y
                        if (!consumedInGesture) {
                            if (abs(totalDragX) > 15f || abs(totalDragY) > 15f) {
                                consumedInGesture = true
                                onResize?.invoke()
                            }
                        }
                    }
                )
            },
        contentAlignment = Alignment.BottomEnd
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = (size * 0.12f).coerceAtLeast(2.dp), bottom = (size * 0.12f).coerceAtLeast(2.dp))
        ) {
            val strokeW = strokeWidth.toPx()
            drawArc(
                color = Color.White,
                startAngle = 0f,
                sweepAngle = 90f,
                useCenter = false,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * One UI 9 bottom resize handle shown in edit mode on the bottom edge of cards.
 * Drawn as a straight rounded horizontal white pill (24dp x 4.5dp) centered on the bottom border.
 * Touch area is generous (44dp x 28dp).
 * Resizes via vertical drag gestures (totalDragY < -15f = shrink, totalDragY > 15f = expand).
 */
@Composable
private fun BottomResizeHandle(
    modifier: Modifier = Modifier,
    onExpand: (() -> Unit)? = null,
    onShrink: (() -> Unit)? = null,
    onToggle: (() -> Unit)? = null,
) {
    val handleToggle = onToggle
    var totalDragY by remember { mutableFloatStateOf(0f) }
    var consumedInGesture by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(width = 44.dp, height = 28.dp)
            .then(
                if (handleToggle != null || onExpand != null || onShrink != null) {
                    Modifier.pointerInput(handleToggle, onExpand, onShrink) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                totalDragY = 0f
                                consumedInGesture = false
                            },
                            onDragEnd = {
                                totalDragY = 0f
                                consumedInGesture = false
                            },
                            onDragCancel = {
                                totalDragY = 0f
                                consumedInGesture = false
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                totalDragY += dragAmount
                                if (!consumedInGesture) {
                                    if (totalDragY > 15f) {
                                        consumedInGesture = true
                                        (onExpand ?: handleToggle)?.invoke()
                                    } else if (totalDragY < -15f) {
                                        consumedInGesture = true
                                        (onShrink ?: handleToggle)?.invoke()
                                    }
                                }
                            }
                        )
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.fillMaxSize().clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                handleToggle?.invoke()
            }
        )
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(4.5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White)
                .border(0.5.dp, Color(0x33000000), RoundedCornerShape(999.dp))
        )
    }
}

/**
 * Reorder handle buttons shown in edit mode to move blocks up or down.
 */
@Composable
private fun BlockReorderControls(
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (canMoveUp) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0x55FFFFFF))
                    .clickable { onMoveUp() },
                contentAlignment = Alignment.Center
            ) {
                Text(text = "▲", fontSize = 10.sp, color = Color.White)
            }
        }
        if (canMoveDown) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0x55FFFFFF))
                    .clickable { onMoveDown() },
                contentAlignment = Alignment.Center
            ) {
                Text(text = "▼", fontSize = 10.sp, color = Color.White)
            }
        }
    }
}

/**
 * Samsung One UI Quick Settings Layout with dynamic modular grid reordering,
 * crash-proof Wi-Fi & Bluetooth dialog launching, SquigglyProgress media player,
 * and 999dp capsule sliders.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContentScope.SamsungQuickSettingsLayout(
    containerViewModel: QuickSettingsContainerViewModel,
    modifier: Modifier = Modifier,
    volumeSliderViewModel: AudioStreamSliderViewModel? = null,
    onEditClick: (() -> Unit)? = null,
    onPowerClick: (() -> Unit)? = null,
    onSettingsClick: (() -> Unit)? = null,
    onDismissShade: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val isDark = isSystemInDarkTheme()
    val allTiles = containerViewModel.tileGridViewModel.tileViewModels

    // In-place edit mode state (One UI does NOT switch to a different screen!)
    var isEditMode by remember {
        mutableStateOf(
            Settings.System.getIntForUser(
                resolver,
                "qs_samsung_edit_mode",
                0,
                UserHandle.USER_CURRENT
            ) == 1
        )
    }

    DisposableEffect(resolver) {
        val uri = Settings.System.getUriFor("qs_samsung_edit_mode")
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                isEditMode = Settings.System.getIntForUser(
                    resolver,
                    "qs_samsung_edit_mode",
                    0,
                    UserHandle.USER_CURRENT
                ) == 1
            }
        }
        resolver.registerContentObserver(uri, false, observer)
        onDispose {
            resolver.unregisterContentObserver(observer)
        }
    }

    // Extract wifi and bluetooth tiles if they exist in the grid
    val wifiTile = remember(allTiles) {
        allTiles.find { it.spec.spec == "internet" || it.spec.spec == "wifi" }
    }
    val btTile = remember(allTiles) {
        allTiles.find { it.spec.spec == "bt" || it.spec.spec == "bluetooth" }
    }

    // All other tiles go into the 4x2 grid
    val gridTiles = remember(allTiles, wifiTile, btTile) {
        allTiles.filter { it != wifiTile && it != btTile }
    }

    val editableGridTiles = remember { mutableStateListOf<TileViewModel>() }
    LaunchedEffect(gridTiles) {
        editableGridTiles.clear()
        editableGridTiles.addAll(gridTiles)
    }

    // In-memory fluid reorder for buttery-smooth drag-and-drop
    fun moveTile(fromSpec: String, toSpec: String) {
        val fromIdx = editableGridTiles.indexOfFirst { it.spec.spec == fromSpec }
        val toIdx = editableGridTiles.indexOfFirst { it.spec.spec == toSpec }
        if (fromIdx != -1 && toIdx != -1 && fromIdx != toIdx) {
            val item = editableGridTiles.removeAt(fromIdx)
            editableGridTiles.add(toIdx, item)
        }
    }

    // Persist final tile order to Settings.Secure once the drag gesture completes
    fun commitTileOrder() {
        try {
            val allSpecs = allTiles.map { it.spec.spec }.toMutableList()
            val gridSpecs = editableGridTiles.map { it.spec.spec }
            val reordered = mutableListOf<String>()
            for (s in allSpecs) {
                if (gridSpecs.contains(s)) {
                    if (!reordered.containsAll(gridSpecs)) {
                        reordered.addAll(gridSpecs)
                    }
                } else {
                    reordered.add(s)
                }
            }
            Settings.Secure.putStringForUser(
                resolver,
                Settings.Secure.QS_TILES,
                reordered.distinct().joinToString(","),
                UserHandle.myUserId()
            )
        } catch (_: Exception) {}
    }

    // Media player 2-state: false = Compacto/Mediano (152dp), true = Expandido/Grande (180dp)
    var isMediaExpanded by remember {
        mutableStateOf(
            Settings.System.getIntForUser(
                resolver,
                "qs_samsung_media_expanded",
                0,
                UserHandle.USER_CURRENT
            ) == 1
        )
    }

    DisposableEffect(resolver) {
        val uri = Settings.System.getUriFor("qs_samsung_media_expanded")
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                isMediaExpanded = Settings.System.getIntForUser(
                    resolver,
                    "qs_samsung_media_expanded",
                    0,
                    UserHandle.USER_CURRENT
                ) == 1
            }
        }
        resolver.registerContentObserver(uri, false, observer)
        onDispose {
            resolver.unregisterContentObserver(observer)
        }
    }

    val toggleMediaExpand: () -> Unit = {
        val next = !isMediaExpanded
        isMediaExpanded = next
        Settings.System.putIntForUser(
            resolver,
            "qs_samsung_media_expanded",
            if (next) 1 else 0,
            UserHandle.USER_CURRENT
        )
    }

    // Compact media position: false = left, true = right
    var mediaOnRight by remember {
        mutableStateOf(
            Settings.System.getIntForUser(
                resolver,
                "qs_samsung_media_right",
                0,
                UserHandle.USER_CURRENT
            ) == 1
        )
    }

    // Sliders mode: 0 = horizontal (One UI 9 default), 1 = vertical (matching compact media layout)
    var slidersOrientation by remember {
        mutableStateOf(
            Settings.System.getIntForUser(
                resolver,
                "qs_samsung_sliders_orientation",
                1,
                UserHandle.USER_CURRENT
            )
        )
    }

    DisposableEffect(resolver) {
        val uri = Settings.System.getUriFor("qs_samsung_sliders_orientation")
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                slidersOrientation = Settings.System.getIntForUser(
                    resolver,
                    "qs_samsung_sliders_orientation",
                    1,
                    UserHandle.USER_CURRENT
                )
            }
        }
        resolver.registerContentObserver(uri, false, observer)
        onDispose {
            resolver.unregisterContentObserver(observer)
        }
    }

    // Dynamic 2x1 large tile specs persisted in Settings.System
    val savedLargeTiles = remember {
        Settings.System.getStringForUser(resolver, "qs_samsung_large_tiles", UserHandle.USER_CURRENT)
    }
    val largeTileSpecs = remember {
        val initialList = if (!savedLargeTiles.isNullOrBlank()) {
            savedLargeTiles.split(",").filter { it.isNotBlank() }
        } else {
            emptyList()
        }
        mutableStateListOf<String>().apply { addAll(initialList) }
    }

    fun toggleTileSize(spec: String) {
        if (largeTileSpecs.contains(spec)) {
            largeTileSpecs.remove(spec)
        } else {
            largeTileSpecs.add(spec)
        }
        Settings.System.putStringForUser(
            resolver,
            "qs_samsung_large_tiles",
            largeTileSpecs.joinToString(","),
            UserHandle.USER_CURRENT
        )
    }

    // Sliders swap state: false = slider left, true = slider right
    var slidersOnRight by remember {
        mutableStateOf(
            Settings.System.getIntForUser(
                resolver,
                "qs_samsung_sliders_swap",
                0,
                UserHandle.USER_CURRENT
            ) == 1
        )
    }

    // Dynamic grid layout block order saved in Settings.System
    val defaultBlockOrder = listOf("pills", "grid", "sliders", "media", "cast", "nearby", "sim", "smartthings")
    val savedOrderStr = remember {
        Settings.System.getStringForUser(resolver, "qs_samsung_block_order", UserHandle.USER_CURRENT)
    }
    val blockOrder = remember {
        val initialList = if (!savedOrderStr.isNullOrBlank()) {
            val parsed = savedOrderStr.split(",").map { it.trim() }.flatMap {
                if (it == "secondary") listOf("cast", "nearby") else listOf(it)
            }.filter { it.isNotBlank() }
            if (parsed.containsAll(defaultBlockOrder)) parsed else defaultBlockOrder
        } else {
            defaultBlockOrder
        }
        mutableStateListOf<String>().apply { addAll(initialList) }
    }

    fun saveBlockOrder() {
        Settings.System.putStringForUser(
            resolver,
            "qs_samsung_block_order",
            blockOrder.joinToString(","),
            UserHandle.USER_CURRENT
        )
    }

    fun moveBlock(index: Int, up: Boolean) {
        val targetIndex = if (up) index - 1 else index + 1
        if (targetIndex in 0 until blockOrder.size) {
            val item = blockOrder.removeAt(index)
            blockOrder.add(targetIndex, item)
            saveBlockOrder()
        }
    }

    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .animateContentSize(
                animationSpec = spring(
                    stiffness = Spring.StiffnessMediumLow,
                    dampingRatio = Spring.DampingRatioNoBouncy
                )
            )
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(28.dp))

        // Top Header Row
        SamsungHeaderRow(
            isEditMode = isEditMode,
            onToggleEditMode = {
                val newMode = !isEditMode
                isEditMode = newMode
                Settings.System.putIntForUser(
                    resolver,
                    "qs_samsung_edit_mode",
                    if (newMode) 1 else 0,
                    UserHandle.USER_CURRENT
                )
            },
            onPowerClick = onPowerClick?.let { action ->
                {
                    try {
                        action.invoke()
                    } catch (_: Throwable) {}
                }
            },
            onSettingsClick = {
                try {
                    onSettingsClick?.invoke() ?: run {
                        val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }
                } catch (_: Throwable) {
                    val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
                onDismissShade?.invoke()
            },
            onSettingsLongClick = {
                val intent = Intent("com.android.settings.SHADE_SETTINGS")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(intent)
                } catch (_: Exception) {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                onDismissShade?.invoke()
            }
        )

        // Callback to remove tile from active QS tiles
        val onRemoveTile: (TileViewModel) -> Unit = { tileToRemove ->
            try {
                val currentTiles = allTiles.map { it.spec.spec }
                val newTiles = currentTiles.filter { it != tileToRemove.spec.spec }
                Settings.Secure.putStringForUser(
                    resolver,
                    Settings.Secure.QS_TILES,
                    newTiles.joinToString(","),
                    UserHandle.myUserId()
                )
            } catch (_: Exception) {}
        }

        // Dynamic Modular Block Grid: Renders each block in persisted order!
        var draggedBlockId by remember { mutableStateOf<String?>(null) }
        var blockDragOffsetY by remember { mutableFloatStateOf(0f) }

        val toggleSlidersOrientation: () -> Unit = {
            slidersOrientation = if (slidersOrientation == 0) 1 else 0
            Settings.System.putIntForUser(
                resolver,
                "qs_samsung_sliders_orientation",
                slidersOrientation,
                UserHandle.USER_CURRENT
            )
        }

        val isCombinedMediaAndVerticalSliders = !isMediaExpanded && slidersOrientation == 1
        var combinedMediaAndSlidersRendered = false

        blockOrder.forEachIndexed { index, blockId ->
            if (isCombinedMediaAndVerticalSliders && (blockId == "sliders" || blockId == "media")) {
                if (!combinedMediaAndSlidersRendered) {
                    combinedMediaAndSlidersRendered = true
                    AnimatedContent(
                        targetState = isCombinedMediaAndVerticalSliders,
                        transitionSpec = {
                            (fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                             slideInVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy))) togetherWith
                            (fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                             slideOutVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy)))
                        },
                        label = "CombinedMediaSlidersTransition"
                    ) { isCombined ->
                        if (isCombined) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(152.dp)
                                    .animateContentSize(animationSpec = tween(300)),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    SamsungMediaPlayerCompactCard(
                                        modifier = Modifier.fillMaxSize(),
                                        onToggleExpand = toggleMediaExpand,
                                        onSwapSide = {
                                            mediaOnRight = !mediaOnRight
                                            Settings.System.putIntForUser(
                                                resolver,
                                                "qs_samsung_media_right",
                                                if (mediaOnRight) 1 else 0,
                                                UserHandle.USER_CURRENT
                                            )
                                        },
                                        isEditMode = isEditMode,
                                        onDismissShade = onDismissShade,
                                    )
                                }
                                Row(
                                    modifier = Modifier.width(120.dp).fillMaxHeight(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SamsungVerticalBrightnessSlider(
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        viewModel = containerViewModel.brightnessSliderViewModel,
                                        isEditMode = isEditMode,
                                        onToggleOrientation = toggleSlidersOrientation,
                                    )
                                    SamsungVerticalVolumeSlider(
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        volumeSliderViewModel = volumeSliderViewModel,
                                        isEditMode = isEditMode,
                                        onToggleOrientation = toggleSlidersOrientation,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val isBeingDragged = draggedBlockId == blockId
            val blockModifier = Modifier
                .fillMaxWidth()
                .zIndex(if (isBeingDragged) 10f else 1f)
                .graphicsLayer {
                    if (isBeingDragged) {
                        translationY = blockDragOffsetY
                        scaleX = 1.02f
                        scaleY = 1.02f
                        shadowElevation = 8.dp.toPx()
                    }
                }
                .then(
                    if (isEditMode) {
                        Modifier.pointerInput(blockId) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggedBlockId = blockId
                                    blockDragOffsetY = 0f
                                },
                                onDragEnd = {
                                    draggedBlockId = null
                                    blockDragOffsetY = 0f
                                },
                                onDragCancel = {
                                    draggedBlockId = null
                                    blockDragOffsetY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    blockDragOffsetY += dragAmount.y
                                    if (blockDragOffsetY > 80f && index < blockOrder.size - 1) {
                                        blockDragOffsetY -= 80f
                                        val item = blockOrder.removeAt(index)
                                        blockOrder.add(index + 1, item)
                                        saveBlockOrder()
                                    } else if (blockDragOffsetY < -80f && index > 0) {
                                        blockDragOffsetY += 80f
                                        val item = blockOrder.removeAt(index)
                                        blockOrder.add(index - 1, item)
                                        saveBlockOrder()
                                    }
                                }
                            )
                        }
                    } else Modifier
                )

            Box(modifier = blockModifier) {
                when (blockId) {
                    "pills" -> {
                        SamsungDualPillsRow(
                            wifiTile = wifiTile,
                            btTile = btTile,
                            isEditMode = isEditMode,
                            onDismissShade = onDismissShade,
                        )
                    }

                    "grid" -> {
                        SamsungTileGridCard(
                            tiles = if (editableGridTiles.isNotEmpty()) editableGridTiles else gridTiles,
                            largeTileSpecs = largeTileSpecs,
                            isEditMode = isEditMode,
                            onToggleTileSize = { toggleTileSize(it) },
                            onMoveTile = { s1, s2 -> moveTile(s1, s2) },
                            onCommitTileOrder = { commitTileOrder() },
                            onAutoScroll = { delta ->
                                coroutineScope.launch {
                                    scrollState.scrollBy(delta)
                                }
                            },
                            onCustomiseTiles = {
                                containerViewModel.editModeViewModel.startEditing()
                            },
                            onRemoveTile = onRemoveTile,
                            onDismissShade = onDismissShade,
                        )
                    }

                    "sliders" -> {
                        val toggleSlidersOrientation: () -> Unit = {
                            slidersOrientation = if (slidersOrientation == 0) 1 else 0
                            Settings.System.putIntForUser(
                                resolver,
                                "qs_samsung_sliders_orientation",
                                slidersOrientation,
                                UserHandle.USER_CURRENT
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(animationSpec = tween(300)),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isMediaExpanded || slidersOrientation == 0) {
                                // HORIZONTAL MODE (One UI 9 Default & when media is expanded)
                                SamsungBrightnessAndDarkRow(
                                    brightnessViewModel = containerViewModel.brightnessSliderViewModel,
                                    isEditMode = isEditMode,
                                    isSliderOnRight = slidersOnRight,
                                    onSwapSide = {
                                        slidersOnRight = !slidersOnRight
                                        Settings.System.putIntForUser(
                                            resolver,
                                            "qs_samsung_sliders_swap",
                                            if (slidersOnRight) 1 else 0,
                                            UserHandle.USER_CURRENT
                                        )
                                    },
                                    onToggleOrientation = toggleSlidersOrientation,
                                )
                                SamsungVolumeAndSoundRow(
                                    volumeSliderViewModel = volumeSliderViewModel,
                                    isEditMode = isEditMode,
                                    isSliderOnRight = slidersOnRight,
                                    onSwapSide = {
                                        slidersOnRight = !slidersOnRight
                                        Settings.System.putIntForUser(
                                            resolver,
                                            "qs_samsung_sliders_swap",
                                            if (slidersOnRight) 1 else 0,
                                            UserHandle.USER_CURRENT
                                        )
                                    },
                                    onToggleOrientation = toggleSlidersOrientation,
                                )
                            } else {
                                // VERTICAL CAPSULE MODE (One UI 9 Style: slender 56dp x 152dp capsules)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SamsungVerticalBrightnessSlider(
                                        modifier = Modifier.width(56.dp).height(152.dp),
                                        viewModel = containerViewModel.brightnessSliderViewModel,
                                        isEditMode = isEditMode,
                                        onToggleOrientation = toggleSlidersOrientation,
                                    )
                                    SamsungVerticalVolumeSlider(
                                        modifier = Modifier.width(56.dp).height(152.dp),
                                        volumeSliderViewModel = volumeSliderViewModel,
                                        isEditMode = isEditMode,
                                        onToggleOrientation = toggleSlidersOrientation,
                                    )
                                }
                            }
                        }
                    }

                    "media" -> {
                        AnimatedContent(
                            targetState = isMediaExpanded,
                            transitionSpec = {
                                (fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                 slideInVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy))) togetherWith
                                (fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                 slideOutVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy)))
                            },
                            label = "MediaExpandTransition"
                        ) { expanded ->
                            if (expanded) {
                                // Expanded State: Full 4x2 interactive card with dynamic waveforms and transport controls
                                SamsungMediaPlayerExpandedCard(
                                    onToggleCollapse = toggleMediaExpand,
                                    isEditMode = isEditMode,
                                    onDismissShade = onDismissShade,
                                )
                            } else {
                                // Compact State: Half-width card (152dp height) alongside vertical brightness/volume sliders
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(152.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (mediaOnRight) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clickable(
                                                    enabled = isEditMode,
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    mediaOnRight = false
                                                    Settings.System.putIntForUser(
                                                        resolver,
                                                        "qs_samsung_media_right",
                                                        0,
                                                        UserHandle.USER_CURRENT
                                                    )
                                                }
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        SamsungMediaPlayerCompactCard(
                                            modifier = Modifier.fillMaxSize(),
                                            onToggleExpand = toggleMediaExpand,
                                            onSwapSide = {
                                                mediaOnRight = !mediaOnRight
                                                Settings.System.putIntForUser(
                                                    resolver,
                                                    "qs_samsung_media_right",
                                                    if (mediaOnRight) 1 else 0,
                                                    UserHandle.USER_CURRENT
                                                )
                                            },
                                            isEditMode = isEditMode,
                                            onDismissShade = onDismissShade,
                                        )
                                    }
                                    if (!mediaOnRight) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clickable(
                                                    enabled = isEditMode,
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    mediaOnRight = true
                                                    Settings.System.putIntForUser(
                                                        resolver,
                                                        "qs_samsung_media_right",
                                                        1,
                                                        UserHandle.USER_CURRENT
                                                    )
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    "cast" -> {
                        SamsungCastTile(
                            modifier = Modifier.fillMaxWidth(),
                            isEditMode = isEditMode,
                            onDismissShade = onDismissShade,
                        )
                    }

                    "nearby" -> {
                        SamsungNearbyTile(
                            modifier = Modifier.fillMaxWidth(),
                            isEditMode = isEditMode,
                            onDismissShade = onDismissShade,
                        )
                    }

                    "secondary" -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                SamsungCastTile(
                                    modifier = Modifier.fillMaxWidth(),
                                    isEditMode = isEditMode,
                                    onDismissShade = onDismissShade
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                SamsungNearbyTile(
                                    modifier = Modifier.fillMaxWidth(),
                                    isEditMode = isEditMode,
                                    onDismissShade = onDismissShade
                                )
                            }
                        }
                    }

                    "sim" -> {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            SamsungSimManagerCard(onDismissShade = onDismissShade)
                            if (isEditMode) {
                                EditBadgeMinus(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .offset(x = 4.dp, y = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        // Edit Mode Bottom Pill: "(+) Add a control"
        if (isEditMode) {
            val isDark = isSystemInDarkTheme()
            val addControlBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
            val addControlTint = MaterialTheme.colorScheme.onSurface
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .clip(PillRadius)
                    .background(addControlBg)
                    .clickable {
                        containerViewModel.editModeViewModel.startEditing()
                    }
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = rememberIconPainter(R.drawable.ic_add_circle),
                        contentDescription = "Add control",
                        tint = addControlTint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.qs_samsung_add_control),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = addControlTint
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

/**
 * Top header row:
 * Normal mode: Carrier name on left, Edit/Settings/Power on right.
 * Edit mode: [ ⚙ Panel settings ] on left, [ Done ] on right, and subtitle below.
 */
@Composable
private fun SamsungHeaderRow(
    isEditMode: Boolean,
    onToggleEditMode: () -> Unit,
    onPowerClick: (() -> Unit)?,
    onSettingsClick: () -> Unit,
    onSettingsLongClick: () -> Unit,
) {
    val context = LocalContext.current
    val telephonyManager = remember { context.getSystemService(TelephonyManager::class.java) }
    val subscriptionManager = remember { context.getSystemService(SubscriptionManager::class.java) }

    val carrierName = remember {
        val activeSubList = try {
            subscriptionManager?.activeSubscriptionInfoList
        } catch (_: Exception) {
            null
        }
        val subCarrier = activeSubList?.firstOrNull()?.carrierName?.toString()
        val simOperator = telephonyManager?.simOperatorName
        val netOperator = telephonyManager?.networkOperatorName
        when {
            !subCarrier.isNullOrBlank() -> subCarrier
            !simOperator.isNullOrBlank() -> simOperator
            !netOperator.isNullOrBlank() -> netOperator
            else -> ""
        }
    }

    val isDark = isSystemInDarkTheme()

    if (isEditMode) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // [ ⚙ Panel settings ]
                val panelSettingsBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
                val panelSettingsTint = if (isDark) Color.White else Color(0xFF1E1E22)
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(PillRadius)
                        .background(panelSettingsBg)
                        .clickable { onSettingsLongClick() }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = rememberIconPainter(R.drawable.ic_settings),
                            contentDescription = "Panel settings",
                            tint = panelSettingsTint,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.qs_samsung_panel_settings),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = panelSettingsTint
                        )
                    }
                }

                // [ Done ]
                val doneBg = MaterialTheme.colorScheme.primary
                val doneText = if (isDark) Color.Black else Color.White
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(PillRadius)
                        .background(doneBg)
                        .clickable { onToggleEditMode() }
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.qs_samsung_done),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = doneText
                    )
                }
            }

            // Subtitle: "Touch and hold to change order." + "Edit"
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = stringResource(R.string.qs_samsung_touch_and_hold),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.qs_samsung_edit),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Carrier name on left (e.g. TELCEL, T-Mobile)
            Text(
                text = carrierName.uppercase(Locale.getDefault()),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp)
            )

            // Action buttons: Edit (pencil), Settings (gear), Power
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Edit button (Pencil) -> Toggles in-place Edit Mode!
                HeaderIconButton(
                    iconRes = R.drawable.ic_edit,
                    contentDescription = "Edit tiles",
                    onClick = onToggleEditMode,
                )

                // Settings button (Gear) - click: settings, long click: dual shade menu!
                HeaderIconButton(
                    iconRes = R.drawable.ic_settings,
                    contentDescription = "Settings",
                    onClick = onSettingsClick,
                    onLongClick = onSettingsLongClick,
                )

                // Power button
                if (onPowerClick != null) {
                    HeaderIconButton(
                        iconRes = R.drawable.ic_settings_power,
                        contentDescription = "Power menu",
                        onClick = onPowerClick,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeaderIconButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val isDark = isSystemInDarkTheme()
    val headerBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
    val headerIconTint = MaterialTheme.colorScheme.onSurface

    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(headerBg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberIconPainter(iconRes),
            contentDescription = contentDescription,
            tint = headerIconTint,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Top large dual pills for Wi-Fi and Bluetooth.
 * Passes null to mainClick/settingsClick to avoid LaunchableView/dynamicTargetResolution crash,
 * with try/catch fallback to Settings activity!
 */
@Composable
private fun SamsungDualPillsRow(
    wifiTile: TileViewModel?,
    btTile: TileViewModel?,
    isEditMode: Boolean = false,
    onDismissShade: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val accentColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Wi-Fi Pill
        Box(modifier = Modifier.weight(1f)) {
            SamsungTopPill(
                title = stringResource(R.string.qs_samsung_wifi),
                tile = wifiTile,
                defaultIcon = R.drawable.ic_statusbar_wifi_standard,
                accentColor = accentColor,
                modifier = Modifier.fillMaxWidth(),
                onPillClick = {
                    wifiTile?.let {
                        try {
                            it.mainClick(null)
                        } catch (_: Throwable) {
                            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            onDismissShade?.invoke()
                        }
                    } ?: run {
                        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        onDismissShade?.invoke()
                    }
                },
                onIconClick = {
                    wifiTile?.let {
                        if (it.currentState.dualTarget) it.toggleClick() else {
                            try {
                                it.mainClick(null)
                            } catch (_: Throwable) {
                                context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                onDismissShade?.invoke()
                            }
                        }
                    }
                },
                onLongClick = {
                    wifiTile?.let {
                        try {
                            it.settingsClick(null)
                        } catch (_: Throwable) {
                            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            onDismissShade?.invoke()
                        }
                    } ?: run {
                        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        onDismissShade?.invoke()
                    }
                }
            )
        }

        // Bluetooth Pill
        Box(modifier = Modifier.weight(1f)) {
            SamsungTopPill(
                title = stringResource(R.string.qs_samsung_bluetooth),
                tile = btTile,
                defaultIcon = R.drawable.ic_bluetooth_connected,
                accentColor = accentColor,
                modifier = Modifier.fillMaxWidth(),
                onPillClick = {
                    btTile?.let {
                        try {
                            it.mainClick(null)
                        } catch (_: Throwable) {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            onDismissShade?.invoke()
                        }
                    } ?: run {
                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        onDismissShade?.invoke()
                    }
                },
                onIconClick = {
                    btTile?.toggleClick()
                },
                onLongClick = {
                    btTile?.let {
                        try {
                            it.settingsClick(null)
                        } catch (_: Throwable) {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            onDismissShade?.invoke()
                        }
                    } ?: run {
                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        onDismissShade?.invoke()
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SamsungTopPill(
    title: String,
    tile: TileViewModel?,
    defaultIcon: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onPillClick: () -> Unit,
    onIconClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val pillTextColor = MaterialTheme.colorScheme.onSurface
    val pillSecondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    val tileState by produceState(tile?.currentState?.state ?: QSTile.State.DEFAULT_STATE, tile) {
        tile?.state?.collect { value = it.state }
    }
    val isActive = tileState == 2 // QSTile.STATE_ACTIVE = 2

    val iconBgColor by animateColorAsState(
        targetValue = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
        label = "PillIconBg"
    )

    Box(
        modifier = modifier
            .height(58.dp)
            .clip(PillRadius)
            .background(containerBgColor())
            .combinedClickable(
                onClick = onPillClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Icon button inside pill (tap toggles on/off)
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconBgColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onIconClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                val iconTint = if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                val iconDrawable = tile?.currentState?.icon?.getDrawable(context)
                if (iconDrawable != null) {
                    Icon(
                        painter = rememberDrawablePainter(iconDrawable),
                        contentDescription = title,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        painter = rememberIconPainter(defaultIcon),
                        contentDescription = title,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Title and Subtitle
            Column(
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = pillTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subText = tile?.currentState?.secondaryLabel?.toString()
                    ?: if (isActive) "On" else "Off"
                if (subText.isNotEmpty()) {
                    Text(
                        text = subText,
                        fontSize = 10.sp,
                        color = pillSecondaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Dynamic Spanned Tile Grid Card with 28dp cornerRadius and bottom handle (32dp x 4dp).
 * Supports real-time resizing between 1x1 circular icons (48dp) and 2x1 pill tiles (56dp).
 * In edit mode, tiles morph smoothly and can be dragged & dropped to reorder with auto-scroll.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun SamsungTileGridCard(
    tiles: List<TileViewModel>,
    largeTileSpecs: List<String>,
    modifier: Modifier = Modifier,
    isEditMode: Boolean = false,
    onToggleTileSize: (String) -> Unit = {},
    onMoveTile: ((String, String) -> Unit)? = null,
    onCommitTileOrder: (() -> Unit)? = null,
    onAutoScroll: ((Float) -> Unit)? = null,
    onCustomiseTiles: (() -> Unit)? = null,
    onRemoveTile: ((TileViewModel) -> Unit)? = null,
    onDismissShade: (() -> Unit)? = null,
) {
    val view = LocalView.current
    val pages = if (tiles.isEmpty()) listOf(emptyList()) else tiles.chunked(8)
    val pagerState = rememberPagerState(pageCount = { pages.size })

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (!isEditMode) Modifier.clip(ContainerRadius) else Modifier)
            .background(containerBgColor(), ContainerRadius)
            .animateContentSize(animationSpec = tween(300))
            .then(
                if (isEditMode) {
                    Modifier.pointerInteropFilter { motionEvent ->
                        when (motionEvent.actionMasked) {
                            MotionEvent.ACTION_DOWN,
                            MotionEvent.ACTION_MOVE -> view.parent?.requestDisallowInterceptTouchEvent(true)
                            MotionEvent.ACTION_UP,
                            MotionEvent.ACTION_CANCEL -> view.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                        false
                    }
                } else Modifier
            )
            .padding(top = 16.dp, bottom = 12.dp, start = 12.dp, end = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = tween(300)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (pages.size <= 1) {
                    val pageTiles = pages.firstOrNull() ?: emptyList()
                    SamsungTileGridPage(
                        tiles = pageTiles,
                        largeTileSpecs = largeTileSpecs,
                        isEditMode = isEditMode,
                        onToggleTileSize = onToggleTileSize,
                        onMoveTile = onMoveTile,
                        onCommitTileOrder = onCommitTileOrder,
                        onAutoScroll = onAutoScroll,
                        onRemoveTile = onRemoveTile,
                    )
                } else {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxWidth(),
                    ) { pageIndex ->
                        val pageTiles = pages.getOrElse(pageIndex) { emptyList() }
                        SamsungTileGridPage(
                            tiles = pageTiles,
                            largeTileSpecs = largeTileSpecs,
                            isEditMode = isEditMode,
                            onToggleTileSize = onToggleTileSize,
                            onMoveTile = onMoveTile,
                            onCommitTileOrder = onCommitTileOrder,
                            onAutoScroll = onAutoScroll,
                            onRemoveTile = onRemoveTile,
                        )
                    }
                }
            }

            // Subtitle inside card when editing: "Drag buttons here to add them to this area."
            if (isEditMode) {
                val isDark = isSystemInDarkTheme()
                Text(
                    text = stringResource(R.string.qs_samsung_drag_buttons_hint),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Normal,
                    color = if (isDark) Color.White.copy(alpha = 0.70f) else Color(0xFF1E1E22).copy(alpha = 0.70f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                )
            }

            // Bottom horizontal handle 32dp x 4dp for expanding / indicating
            Box(
                modifier = Modifier
                    .padding(top = 2.dp, bottom = 2.dp)
                    .width(32.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x40FFFFFF))
            )
        }
    }
}

@Composable
private fun SamsungTileGridPage(
    tiles: List<TileViewModel>,
    largeTileSpecs: List<String>,
    isEditMode: Boolean = false,
    onToggleTileSize: (String) -> Unit = {},
    onMoveTile: ((String, String) -> Unit)? = null,
    onCommitTileOrder: (() -> Unit)? = null,
    onAutoScroll: ((Float) -> Unit)? = null,
    onRemoveTile: ((TileViewModel) -> Unit)? = null,
) {
    val spans = tiles.map { if (largeTileSpecs.contains(it.spec.spec)) 2 else 1 }
    var draggedTileSpec by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    val itemBoundsMap = remember { mutableMapOf<String, Rect>() }
    val coroutineScope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    stiffness = Spring.StiffnessMediumLow,
                    dampingRatio = Spring.DampingRatioNoBouncy
                )
            )
    ) {
        VerticalSpannedGrid(
            columns = 4,
            columnSpacing = 12.dp,
            rowSpacing = 16.dp,
            spans = spans,
            modifier = Modifier.fillMaxWidth(),
            keys = { tiles[it].spec.spec }
        ) { spanIndex, column, _, _ ->
            val tile = tiles[spanIndex]
            val spec = tile.spec.spec
            val span = spans[spanIndex]
            val isBeingDragged = draggedTileSpec == spec

            var lastRecordedPos by remember(spec) { mutableStateOf<Offset?>(null) }
            val displacementAnim = remember(spec) { Animatable(Offset.Zero, Offset.VectorConverter) }

            val cellModifier = Modifier
                .onGloballyPositioned { coords ->
                    itemBoundsMap[spec] = coords.boundsInRoot()

                    val newPos = coords.positionInParent()
                    val oldPos = lastRecordedPos
                    if (oldPos != null && oldPos != newPos && !isBeingDragged) {
                        val delta = oldPos - newPos
                        if (abs(delta.x) > 1f || abs(delta.y) > 1f) {
                            coroutineScope.launch {
                                displacementAnim.snapTo(delta)
                                displacementAnim.animateTo(
                                    Offset.Zero,
                                    spring(
                                        stiffness = Spring.StiffnessMediumLow,
                                        dampingRatio = Spring.DampingRatioNoBouncy
                                    )
                                )
                            }
                        }
                    }
                    lastRecordedPos = newPos
                }
                .then(if (isBeingDragged) Modifier.systemGestureExclusion() else Modifier)
                .zIndex(if (isBeingDragged) 100f else 1f)
                .graphicsLayer {
                    if (isBeingDragged) {
                        translationX = dragOffset.x
                        translationY = dragOffset.y
                        scaleX = 1.06f
                        scaleY = 1.06f
                        shadowElevation = 20.dp.toPx()
                        alpha = 0.88f
                    } else {
                        translationX = displacementAnim.value.x
                        translationY = displacementAnim.value.y
                    }
                }
                .then(
                    if (isEditMode && onMoveTile != null) {
                        Modifier.pointerInput(spec) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggedTileSpec = spec
                                    dragOffset = Offset.Zero
                                },
                                onDragEnd = {
                                    draggedTileSpec = null
                                    dragOffset = Offset.Zero
                                    onCommitTileOrder?.invoke()
                                },
                                onDragCancel = {
                                    draggedTileSpec = null
                                    dragOffset = Offset.Zero
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffset += dragAmount

                                    val currentRect = itemBoundsMap[spec]
                                    if (currentRect != null) {
                                        val pointerInRoot = currentRect.center + dragOffset

                                        // Auto-scroll when dragging near viewport edges
                                        val topThreshold = 220f
                                        val bottomThreshold = 1700f
                                        if (pointerInRoot.y < topThreshold) {
                                            val factor = ((topThreshold - pointerInRoot.y) / topThreshold).coerceIn(0f, 1f)
                                            onAutoScroll?.invoke(-factor * 22f)
                                        } else if (pointerInRoot.y > bottomThreshold) {
                                            val factor = ((pointerInRoot.y - bottomThreshold) / 220f).coerceIn(0f, 1f)
                                            onAutoScroll?.invoke(factor * 22f)
                                        }

                                        // Hover over another tile triggers fluid reorder
                                        val targetEntry = itemBoundsMap.entries.firstOrNull { (otherSpec, rect) ->
                                            otherSpec != spec && rect.contains(pointerInRoot)
                                        }
                                        if (targetEntry != null) {
                                            val targetSpec = targetEntry.key
                                            val fromCenter = currentRect.center
                                            val toCenter = targetEntry.value.center
                                            dragOffset -= (toCenter - fromCenter)
                                            onMoveTile(spec, targetSpec)
                                        }
                                    }
                                }
                            )
                        }
                    } else Modifier
                )

            Box(modifier = cellModifier) {
                SamsungMorphingTile(
                    tile = tile,
                    isLarge = span == 2,
                    isEditMode = isEditMode,
                    isBeingDragged = isBeingDragged,
                    onToggleSize = { onToggleTileSize(spec) },
                    onRemoveTile = onRemoveTile?.let { { it.invoke(tile) } }
                )
            }
        }
    }
}

/**
 * One UI 9 Morphing Tile:
 * Smoothly morphs between 1x1 circular icon (48dp x 48dp, 24dp cornerRadius)
 * and 2x1 pill tile (56dp height, 28dp cornerRadius) with animated corner radius,
 * animated height, and animated text fade/expansion.
 *
 * In Edit Mode, resize is triggered ONLY by horizontal dragging on the SideResizeHandle,
 * avoiding any gesture conflicts with vertical panel scrolling or long-press tile reordering.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SamsungMorphingTile(
    tile: TileViewModel,
    isLarge: Boolean,
    isEditMode: Boolean = false,
    isBeingDragged: Boolean = false,
    onToggleSize: (() -> Unit)? = null,
    onRemoveTile: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()

    DisposableEffect(tile) {
        val token = Any()
        tile.startListening(token)
        onDispose {
            tile.stopListening(token)
        }
    }

    var optimisticActive by remember(tile.spec.spec) { mutableStateOf<Boolean?>(null) }
    val tileState by produceState(tile.currentState.state, tile) {
        tile.state.collect {
            value = it.state
            optimisticActive = null
        }
    }
    val isActive = optimisticActive ?: (tileState == Tile.STATE_ACTIVE)

    val activeTileBg = MaterialTheme.colorScheme.primary
    val activeTileTint = MaterialTheme.colorScheme.onPrimary
    val inactiveTileBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f)
    val inactiveTileTint = MaterialTheme.colorScheme.onSurface
    val tileTextColor = MaterialTheme.colorScheme.onSurface
    val tileSecondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    val circleTileBg by animateColorAsState(
        targetValue = if (isActive) activeTileBg else inactiveTileBg,
        animationSpec = tween(200),
        label = "TileCircleBg"
    )
    val circleIconTint by animateColorAsState(
        targetValue = if (isActive) activeTileTint else inactiveTileTint,
        animationSpec = tween(200),
        label = "TileCircleTint"
    )

    val pillIconBg by animateColorAsState(
        targetValue = if (isActive) activeTileBg else inactiveTileBg,
        animationSpec = tween(200),
        label = "PillIconBg"
    )
    val pillIconTint by animateColorAsState(
        targetValue = if (isActive) activeTileTint else inactiveTileTint,
        animationSpec = tween(200),
        label = "PillIconTint"
    )

    val animatedCornerRadius by animateDpAsState(
        targetValue = if (isLarge) 28.dp else 26.dp,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioLowBouncy
        ),
        label = "TileCornerRadius"
    )
    val animatedHeight by animateDpAsState(
        targetValue = if (isLarge) 56.dp else 52.dp,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioLowBouncy
        ),
        label = "TileHeight"
    )

    val tileShape = RoundedCornerShape(animatedCornerRadius)
    val outerBg = if (isLarge) containerBgColor() else circleTileBg

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .then(
                    if (isLarge) {
                        Modifier
                            .fillMaxWidth()
                            .height(animatedHeight)
                    } else {
                        Modifier
                            .size(animatedHeight)
                    }
                )
                .clip(tileShape)
                .background(outerBg)
                .then(
                    if (isBeingDragged) {
                        Modifier.border(1.dp, Color.White.copy(alpha = 0.5f), tileShape)
                    } else Modifier
                )
                .then(
                    if (isEditMode && !isLarge && onToggleSize != null) {
                        Modifier.pointerInput(onToggleSize) {
                            var totalDragX = 0f
                            var consumed = false
                            detectHorizontalDragGestures(
                                onDragStart = { totalDragX = 0f; consumed = false },
                                onDragEnd = { totalDragX = 0f; consumed = false },
                                onDragCancel = { totalDragX = 0f; consumed = false },
                                onHorizontalDrag = { change, dragAmount ->
                                    totalDragX += dragAmount
                                    if (!consumed && totalDragX > 15f) {
                                        consumed = true
                                        change.consume()
                                        onToggleSize.invoke()
                                    }
                                }
                            )
                        }
                    } else Modifier
                )
                .then(
                    if (!isEditMode) {
                        Modifier.combinedClickable(
                            onClick = {
                                optimisticActive = !isActive
                                val isDualTarget = tile.currentState.dualTarget
                                if (isDualTarget) {
                                    tile.toggleClick()
                                } else {
                                    try {
                                        tile.mainClick(null)
                                    } catch (_: Exception) {
                                        try {
                                            tile.toggleClick()
                                        } catch (_: Exception) {}
                                    }
                                }
                            },
                            onLongClick = {
                                try {
                                    tile.settingsClick(null)
                                } catch (_: Exception) {}
                            }
                        )
                    } else Modifier
                ),
            contentAlignment = if (isLarge) Alignment.CenterStart else Alignment.Center
        ) {
            val iconDrawable = tile.currentState.icon?.getDrawable(context)
            val iconPainter = if (iconDrawable != null) {
                rememberDrawablePainter(iconDrawable)
            } else {
                rememberIconPainter(R.drawable.ic_settings)
            }
            val label = tile.currentState.label?.toString() ?: ""
            val secondaryLabel = tile.currentState.secondaryLabel?.toString()

            if (isLarge) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 8.dp, end = if (isEditMode) 28.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Circular 40dp icon container (matching Wi-Fi / Bluetooth pills)
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(pillIconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = iconPainter,
                            contentDescription = label,
                            tint = pillIconTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    AnimatedVisibility(
                        visible = isLarge,
                        enter = fadeIn(tween(250, delayMillis = 40)) + expandHorizontally(tween(250)),
                        exit = fadeOut(tween(160)) + shrinkHorizontally(tween(160)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 10.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = tileTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!secondaryLabel.isNullOrBlank()) {
                                Text(
                                    text = secondaryLabel,
                                    fontSize = 10.sp,
                                    color = tileSecondaryTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                Icon(
                    painter = iconPainter,
                    contentDescription = label,
                    tint = circleIconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        if (isEditMode) {
            // Minus badge on top-left of the tile
            EditBadgeMinus(
                modifier = Modifier
                    .then(
                        if (isLarge) {
                            Modifier.align(Alignment.TopStart).offset(x = 2.dp, y = 2.dp)
                        } else {
                            Modifier.align(Alignment.Center).offset(x = (-20).dp, y = (-20).dp)
                        }
                    ),
                onClick = onRemoveTile
            )

            // Dynamic Resize Handles (One UI 9) - Corner arc only
            if (isLarge) {
                CurvedCornerResizeHandle(
                    size = 32.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 4.dp, bottom = 4.dp),
                    onResize = onToggleSize
                )
            } else {
                CurvedCornerResizeHandle(
                    size = 20.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(x = 20.dp, y = 20.dp),
                    onResize = onToggleSize
                )
            }
        }
    }
}

/**
 * Backward compatibility delegates for SamsungCircularTile and SamsungResizablePillTile
 */
@Composable
private fun SamsungCircularTile(
    tile: TileViewModel,
    isEditMode: Boolean = false,
    isSelectedForSwap: Boolean = false,
    onToggleSize: (() -> Unit)? = null,
    onClickForSwap: (() -> Unit)? = null,
    onRemoveTile: (() -> Unit)? = null,
) {
    SamsungMorphingTile(
        tile = tile,
        isLarge = false,
        isEditMode = isEditMode,
        onToggleSize = onToggleSize,
        onRemoveTile = onRemoveTile
    )
}

@Composable
private fun SamsungResizablePillTile(
    tile: TileViewModel,
    isEditMode: Boolean = false,
    isSelectedForSwap: Boolean = false,
    onToggleSize: (() -> Unit)? = null,
    onClickForSwap: (() -> Unit)? = null,
    onRemoveTile: (() -> Unit)? = null,
) {
    SamsungMorphingTile(
        tile = tile,
        isLarge = true,
        isEditMode = isEditMode,
        onToggleSize = onToggleSize,
        onRemoveTile = onRemoveTile
    )
}

/**
 * Row 1: Horizontal Brightness Capsule Slider (999dp) + Circular Dark Mode Button (no border stroke).
 */
@Composable
private fun SamsungBrightnessAndDarkRow(
    brightnessViewModel: BrightnessSliderViewModel,
    isEditMode: Boolean = false,
    isSliderOnRight: Boolean = false,
    onSwapSide: (() -> Unit)? = null,
    onToggleOrientation: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val uiModeManager = remember { context.getSystemService(UiModeManager::class.java) }

    var isNightMode by remember {
        val currentNight = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        mutableStateOf(currentNight == Configuration.UI_MODE_NIGHT_YES)
    }

    val sliderContent: @Composable RowScope.() -> Unit = {
        Box(modifier = Modifier.weight(1f)) {
            SamsungHorizontalBrightnessSlider(
                viewModel = brightnessViewModel,
                modifier = Modifier.fillMaxSize()
            )
            if (isEditMode) {
                EditBadgeMinus(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = 4.dp, y = 4.dp)
                )
                BottomResizeHandle(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = 2.dp),
                    onToggle = onToggleOrientation
                )
            }
        }
    }

    val isDark = isSystemInDarkTheme()
    val buttonContent: @Composable RowScope.() -> Unit = {
        Box(modifier = Modifier.size(52.dp)) {
            val buttonBg = if (isNightMode) MaterialTheme.colorScheme.primary else containerBgColor()
            val buttonTint = if (isNightMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(buttonBg)
                    .clickable {
                        val newMode = !isNightMode
                        isNightMode = newMode
                        uiModeManager?.setNightModeActivated(newMode)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = rememberIconPainter(R.drawable.vd_night_light),
                    contentDescription = "Dark mode",
                    tint = buttonTint,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (isEditMode) {
                EditBadgeMinus(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = 2.dp, y = 2.dp)
                )
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSliderOnRight) {
            buttonContent()
            sliderContent()
        } else {
            sliderContent()
            buttonContent()
        }
    }
}

/**
 * Horizontal Brightness Capsule Slider with 999dp radius and floating circular base.
 */
@Composable
private fun SamsungHorizontalBrightnessSlider(
    viewModel: BrightnessSliderViewModel,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val isDark = isSystemInDarkTheme()
    val minVal = viewModel.minBrightness.value.toFloat()
    val maxVal = viewModel.maxBrightness.value.toFloat()
    val currVal = viewModel.currentBrightness.value.toFloat().coerceIn(minVal, maxVal)

    var progress by remember(currVal) {
        mutableFloatStateOf(if (maxVal > minVal) (currVal - minVal) / (maxVal - minVal) else 0.5f)
    }

    val sliderFillColor = MaterialTheme.colorScheme.primary

    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx()}


    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(PillRadius)
            .background(containerBgColor())
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { deltaX ->
                    // Use screen width to normalize drag sensitivity across devices
                    val fractionDelta = deltaX / screenWidthPx
                    progress = (progress + fractionDelta).coerceIn(0f, 1f)
                    val newBrightness = (minVal + progress * (maxVal - minVal)).toInt()
                    coroutineScope.launch {
                        viewModel.onDrag(Drag.Dragging(GammaBrightness(newBrightness)))
                    }
                },
                onDragStopped = {
                    val finalBrightness = (minVal + progress * (maxVal - minVal)).toInt()
                    coroutineScope.launch {
                        viewModel.onDrag(Drag.Stopped(GammaBrightness(finalBrightness)))
                    }
                }
            )
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                    progress = fraction
                    val newBrightness = (minVal + fraction * (maxVal - minVal)).toInt()
                    coroutineScope.launch {
                        viewModel.onDrag(Drag.Dragging(GammaBrightness(newBrightness)))
                        viewModel.onDrag(Drag.Stopped(GammaBrightness(newBrightness)))
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val filledWidth = if (progress > 0.01f) (maxWidth * progress).coerceAtLeast(52.dp) else 0.dp
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(filledWidth)
                .clip(PillRadius)
                .background(sliderFillColor)
        )

        // Floating icon at the left base
        Box(
            modifier = Modifier
                .padding(start = 6.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isDark) Color(0x20FFFFFF) else Color(0x18000000)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = rememberIconPainter(R.drawable.ic_brightness_medium),
                contentDescription = "Brightness",
                tint = if (progress > 0.2f) (if (isDark) Color(0xFF1E1E22) else Color.White) else (if (isDark) Color.White else Color(0xFF1E1E22)),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Vertical Brightness Capsule Slider: Slender 76dp x 126dp capsule (matching grid proportions).
 */
@Composable
private fun SamsungVerticalBrightnessSlider(
    viewModel: BrightnessSliderViewModel,
    isEditMode: Boolean = false,
    onToggleOrientation: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(56.dp).height(152.dp),
) {
    val coroutineScope = rememberCoroutineScope()
    val minVal = viewModel.minBrightness.value.toFloat()
    val maxVal = viewModel.maxBrightness.value.toFloat()
    val currVal = viewModel.currentBrightness.value.toFloat().coerceIn(minVal, maxVal)

    val isDark = isSystemInDarkTheme()
    var progress by remember(currVal) {
        mutableFloatStateOf(if (maxVal > minVal) (currVal - minVal) / (maxVal - minVal) else 0.5f)
    }

    val sliderFillColor = MaterialTheme.colorScheme.primary

    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx()}

    BoxWithConstraints(
        modifier = modifier
            .clip(PillRadius)
            .background(containerBgColor())
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { deltaY ->
                    // We use the screen height to calculate the fraction
                    val fractionDelta = -deltaY / screenHeightPx
                    progress = (progress + fractionDelta).coerceIn(0f, 1f)
                    val newBrightness = (minVal + progress * (maxVal - minVal)).toInt()
                    coroutineScope.launch {
                        viewModel.onDrag(Drag.Dragging(GammaBrightness(newBrightness)))
                    }
                },
                onDragStopped = {
                    val finalBrightness = (minVal + progress * (maxVal - minVal)).toInt()
                    coroutineScope.launch {
                        viewModel.onDrag(Drag.Stopped(GammaBrightness(finalBrightness)))
                    }
                }
            )
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val fraction = (1f - (offset.y / size.height)).coerceIn(0f, 1f)
                    progress = fraction
                    val newBrightness = (minVal + fraction * (maxVal - minVal)).toInt()
                    coroutineScope.launch {
                        viewModel.onDrag(Drag.Dragging(GammaBrightness(newBrightness)))
                        viewModel.onDrag(Drag.Stopped(GammaBrightness(newBrightness)))
                    }
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        val filledHeight = maxHeight * progress
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(filledHeight)
                .background(sliderFillColor)
        )

        // Floating circular base inside the pill
        Box(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isDark) Color(0x20FFFFFF) else Color(0x18000000)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = rememberIconPainter(R.drawable.ic_brightness_medium),
                contentDescription = "Brightness",
                tint = if (progress > 0.28f) (if (isDark) Color(0xFF1E1E22) else Color.White) else (if (isDark) Color.White else Color(0xFF1E1E22)),
                modifier = Modifier.size(20.dp)
            )
        }

        if (isEditMode) {
            EditBadgeMinus(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 4.dp, y = 4.dp)
            )
            CurvedCornerResizeHandle(
                size = 24.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 6.dp),
                onResize = onToggleOrientation
            )
        }
    }
}

/**
 * Row 2: Horizontal Volume Capsule Slider (999dp) + Circular Sound Mode Button (no border stroke).
 */
@Composable
private fun SamsungVolumeAndSoundRow(
    volumeSliderViewModel: AudioStreamSliderViewModel?,
    isEditMode: Boolean = false,
    isSliderOnRight: Boolean = false,
    onSwapSide: (() -> Unit)? = null,
    onToggleOrientation: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }

    var ringerMode by remember {
        mutableIntStateOf(audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL)
    }

    val sliderContent: @Composable RowScope.() -> Unit = {
        Box(modifier = Modifier.weight(1f)) {
            SamsungHorizontalVolumeSlider(
                volumeSliderViewModel = volumeSliderViewModel,
                modifier = Modifier.fillMaxSize()
            )
            if (isEditMode) {
                EditBadgeMinus(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = 4.dp, y = 4.dp)
                )
                BottomResizeHandle(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = 2.dp),
                    onToggle = onToggleOrientation
                )
            }
        }
    }

    val isDark = isSystemInDarkTheme()
    val buttonContent: @Composable RowScope.() -> Unit = {
        Box(modifier = Modifier.size(52.dp)) {
            val isNormal = ringerMode == AudioManager.RINGER_MODE_NORMAL
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (isNormal) MaterialTheme.colorScheme.primary else containerBgColor())
                    .clickable {
                        val nextMode = when (ringerMode) {
                            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                            else -> AudioManager.RINGER_MODE_NORMAL
                        }
                        ringerMode = nextMode
                        audioManager?.ringerMode = nextMode
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = rememberIconPainter(
                        when (ringerMode) {
                            AudioManager.RINGER_MODE_VIBRATE -> R.drawable.ic_volume_alarm
                            AudioManager.RINGER_MODE_SILENT -> R.drawable.ic_volume_media_low
                            else -> R.drawable.ic_volume_media
                        }
                    ),
                    contentDescription = "Sound mode",
                    tint = if (isNormal) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (isEditMode) {
                EditBadgeMinus(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = 2.dp, y = 2.dp)
                )
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSliderOnRight) {
            buttonContent()
            sliderContent()
        } else {
            sliderContent()
            buttonContent()
        }
    }
}

/**
 * Horizontal Volume Capsule Slider with BroadcastReceiver for real-time sync.
 */
@Composable
private fun SamsungHorizontalVolumeSlider(
    volumeSliderViewModel: AudioStreamSliderViewModel?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }

    val maxVol = remember { audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15 }
    val minVol = remember { audioManager?.getStreamMinVolume(AudioManager.STREAM_MUSIC) ?: 0 }
    var currentVol by remember {
        mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVol / 2))
    }

    DisposableEffect(context) {
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                    val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                    if (stream == AudioManager.STREAM_MUSIC) {
                        val newVol = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                        if (newVol >= 0) {
                            currentVol = newVol
                        }
                    }
                }
            }
        }
        context.registerReceiver(receiver, filter)
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {}
        }
    }

    val isDark = isSystemInDarkTheme()
    var progress by remember(currentVol) {
        mutableFloatStateOf(
            if (maxVol > minVol) (currentVol - minVol).toFloat() / (maxVol - minVol).toFloat() else 0.5f
        )
    }

    val sliderFillColor = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(PillRadius)
            .background(containerBgColor())
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { deltaX ->
                    val fractionDelta = deltaX / screenWidthPx
                    progress = (progress + fractionDelta).coerceIn(0f, 1f)
                    val targetVol = (minVol + progress * (maxVol - minVol)).toInt()
                    if (targetVol != currentVol) {
                        currentVol = targetVol
                        audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                    }
                }
            )
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                    progress = fraction
                    val targetVol = (minVol + fraction * (maxVol - minVol)).toInt()
                    currentVol = targetVol
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val filledWidth = if (progress > 0.01f) (maxWidth * progress).coerceAtLeast(52.dp) else 0.dp
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(filledWidth)
                .clip(PillRadius)
                .background(sliderFillColor)
        )

        // Floating icon at the left base
        Box(
            modifier = Modifier
                .padding(start = 6.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isDark) Color(0x20FFFFFF) else Color(0x18000000)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = rememberIconPainter(R.drawable.ic_volume_media),
                contentDescription = "Volume",
                tint = if (progress > 0.2f) (if (isDark) Color(0xFF1E1E22) else Color.White) else (if (isDark) Color.White else Color(0xFF1E1E22)),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Vertical Volume Capsule Slider: Slender 76dp x 126dp capsule.
 */
@Composable
private fun SamsungVerticalVolumeSlider(
    volumeSliderViewModel: AudioStreamSliderViewModel?,
    isEditMode: Boolean = false,
    onToggleOrientation: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(56.dp).height(152.dp),
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }

    val maxVol = remember { audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15 }
    val minVol = remember { audioManager?.getStreamMinVolume(AudioManager.STREAM_MUSIC) ?: 0 }
    var currentVol by remember {
        mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVol / 2))
    }

    DisposableEffect(context) {
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                    val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                    if (stream == AudioManager.STREAM_MUSIC) {
                        val newVol = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                        if (newVol >= 0) {
                            currentVol = newVol
                        }
                    }
                }
            }
        }
        context.registerReceiver(receiver, filter)
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {}
        }
    }

    val isDark = isSystemInDarkTheme()
    var progress by remember(currentVol) {
        mutableFloatStateOf(
            if (maxVol > minVol) (currentVol - minVol).toFloat() / (maxVol - minVol).toFloat() else 0.5f
        )
    }

    val sliderFillColor = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .clip(PillRadius)
            .background(containerBgColor())
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { deltaY ->
                    val fractionDelta = -deltaY / screenHeightPx
                    progress = (progress + fractionDelta).coerceIn(0f, 1f)
                    val targetVol = (minVol + progress * (maxVol - minVol)).toInt()
                    if (targetVol != currentVol) {
                        currentVol = targetVol
                        audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                    }
                }
            )
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val fraction = (1f - (offset.y / size.height)).coerceIn(0f, 1f)
                    progress = fraction
                    val targetVol = (minVol + fraction * (maxVol - minVol)).toInt()
                    currentVol = targetVol
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        val filledHeight = maxHeight * progress
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(filledHeight)
                .background(sliderFillColor)
        )

        // Floating circular base inside the pill
        Box(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isDark) Color(0x20FFFFFF) else Color(0x18000000)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = rememberIconPainter(R.drawable.ic_volume_media),
                contentDescription = "Volume",
                tint = if (progress > 0.28f) (if (isDark) Color(0xFF1E1E22) else Color.White) else (if (isDark) Color.White else Color(0xFF1E1E22)),
                modifier = Modifier.size(20.dp)
            )
        }

        if (isEditMode) {
            EditBadgeMinus(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 4.dp, y = 4.dp)
            )
            CurvedCornerResizeHandle(
                size = 24.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 6.dp),
                onResize = onToggleOrientation
            )
        }
    }
}

/**
 * Helper to launch system Media Output Dialog (Cast dialog).
 */
private fun launchMediaOutputDialog(context: Context, controller: android.media.session.MediaController?) {
    val intent = if (!controller?.packageName.isNullOrEmpty()) {
        Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
            setPackage("com.android.systemui")
            putExtra("package_name", controller?.packageName)
            controller?.sessionToken?.let { putExtra("key_media_session_token", it) }
            flags = Intent.FLAG_RECEIVER_FOREGROUND
        }
    } else {
        Intent("com.android.systemui.action.LAUNCH_SYSTEM_MEDIA_OUTPUT_DIALOG").apply {
            setPackage("com.android.systemui")
            flags = Intent.FLAG_RECEIVER_FOREGROUND
        }
    }
    try {
        context.sendBroadcast(intent)
    } catch (_: Exception) {
        try {
            context.startActivity(Intent("android.settings.CAST_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {}
    }
}

/**
 * Resolves and launches the Quick Share (formerly Nearby Share) interface.
 *
 * Evaluation hierarchy:
 * 1. Primary: GMS Quick Share settings intent ("com.google.android.gms.settings.SHARING")
 *    which configures device visibility and nearby discovery.
 * 2. Secondary: GMS SHARE_NEARBY intent with wildcard MIME type to satisfy
 *    the static MIME filter declared by TransparentTrampolineActivity / MainActivity.
 * 3. Tertiary: Direct component resolution targeting GMS SettingsMainActivity.
 * 4. Fallback: Standard AOSP Bluetooth settings when GMS is unavailable or unresolvable.
 */
private fun launchQuickShareOrNearby(context: Context) {
    val hasGms = try {
        context.packageManager.getPackageInfo("com.google.android.gms", 0) != null
    } catch (_: Exception) {
        false
    }
    if (hasGms) {
        // 1. Primary: Official Google Play Services Quick Share / Nearby Sharing Settings intent
        val settingsIntent = Intent("com.google.android.gms.settings.SHARING").apply {
            setPackage("com.google.android.gms")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (context.packageManager.resolveActivity(settingsIntent, 0) != null) {
            try {
                context.startActivity(settingsIntent)
                return
            } catch (_: Exception) {}
        }

        // 2. Secondary: SHARE_NEARBY action requiring wildcard MIME type (*/*) to match GMS intent filters
        val shareNearbyIntent = Intent("com.google.android.gms.SHARE_NEARBY").apply {
            type = "*/*"
            setPackage("com.google.android.gms")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (context.packageManager.resolveActivity(shareNearbyIntent, 0) != null) {
            try {
                context.startActivity(shareNearbyIntent)
                return
            } catch (_: Exception) {}
        }

        // 3. Tertiary: Explicit ComponentName fallback for GMS SettingsMainActivity
        try {
            val directIntent = Intent().apply {
                component = ComponentName("com.google.android.gms", "com.google.android.gms.nearby.sharing.main.SettingsMainActivity")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (context.packageManager.resolveActivity(directIntent, 0) != null) {
                context.startActivity(directIntent)
                return
            }
        } catch (_: Exception) {}
    }

    // 4. Fallback: Route to AOSP Bluetooth settings when GMS is absent or unresolved
    try {
        context.startActivity(
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {}
}

/**
 * Solid Dark Frosted Media Player Card with SquigglyProgress animated wave,
 * Dynamic Album Art Palette extraction (Vibrant, DarkMuted, LightVibrant glow),
 * and 28dp corner radius.
 */
@Composable
private fun SamsungMediaPlayerExpandedCard(
    onToggleCollapse: () -> Unit,
    isEditMode: Boolean = false,
    onDismissShade: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    val mediaHelper = remember { MediaSessionTrackHelper.getInstance(context) }

    var title by remember { mutableStateOf<String?>(null) }
    var artist by remember { mutableStateOf<String?>(null) }
    var albumArt by remember { mutableStateOf<Bitmap?>(null) }
    var isPlaying by remember { mutableStateOf(mediaHelper.isMediaPlaying()) }
    var currentPosition by remember { mutableLongStateOf(0L) }
    var totalDuration by remember { mutableLongStateOf(0L) }

    DisposableEffect(mediaHelper) {
        val listener = object : MediaSessionTrackHelper.MediaMetadataListener {
            override fun onMediaMetadataChanged() {
                val meta = mediaHelper.getCurrentMediaMetadata()
                title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                albumArt = mediaHelper.getMediaBitmap()
                totalDuration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                isPlaying = mediaHelper.isMediaPlaying()
            }

            override fun onPlaybackStateChanged() {
                val state = mediaHelper.getMediaControllerPlaybackState()
                isPlaying = mediaHelper.isMediaPlaying()
                currentPosition = state?.position ?: 0L
            }
        }
        mediaHelper.addMediaMetadataListener(listener)

        val meta = mediaHelper.getCurrentMediaMetadata()
        title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        albumArt = mediaHelper.getMediaBitmap()
        totalDuration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val state = mediaHelper.getMediaControllerPlaybackState()
        isPlaying = mediaHelper.isMediaPlaying()
        currentPosition = state?.position ?: 0L

        onDispose {
            mediaHelper.removeMediaMetadataListener(listener)
        }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            val state = mediaHelper.getMediaControllerPlaybackState()
            currentPosition = state?.position ?: 0L
            delay(1000L)
        }
    }

    val controller = mediaHelper.getCurrentMediaController()
    val appPackageName = controller?.packageName
    val appIconDrawable = remember(appPackageName) {
        if (appPackageName != null) {
            try {
                context.packageManager.getApplicationIcon(appPackageName)
            } catch (_: Throwable) {
                null
            }
        } else null
    }

    // Dynamic Palette extraction from Album Art (One UI 9 style)
    val palette = remember(albumArt) {
        if (albumArt != null) {
            try {
                Palette.from(albumArt!!).generate()
            } catch (_: Throwable) {
                null
            }
        } else null
    }

    val fallbackPrimary = MaterialTheme.colorScheme.primary
    val vibrantColor = remember(palette, fallbackPrimary) {
        val candidate = palette?.vibrantSwatch?.rgb
            ?: palette?.lightVibrantSwatch?.rgb
            ?: palette?.dominantSwatch?.rgb
        if (candidate != null) {
            val lum = ColorUtils.calculateLuminance(candidate)
            if (lum >= 0.2f) Color(candidate) else fallbackPrimary
        } else {
            fallbackPrimary
        }
    }

    val darkMutedColor = remember(palette) {
        val candidate = palette?.darkMutedSwatch?.rgb
            ?: palette?.dominantSwatch?.rgb
            ?: palette?.darkVibrantSwatch?.rgb
        if (candidate != null) Color(candidate) else Color(0xFF141418)
    }

    val lightVibrantColor = remember(palette, vibrantColor) {
        val candidate = palette?.lightVibrantSwatch?.rgb
            ?: palette?.vibrantSwatch?.rgb
        if (candidate != null) Color(candidate) else vibrantColor
    }

    val isDark = isSystemInDarkTheme()
    val isLightNoAlbum = !isDark && albumArt == null

    val cardBg = if (albumArt != null) darkMutedColor.copy(alpha = 0.85f) else containerBgColor()
    val primaryTextColor = if (isLightNoAlbum) Color(0xFF1E1E22) else Color.White
    val secondaryTextColor = if (isLightNoAlbum) Color(0xFF1E1E22).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.65f)
    val unframedIconTint = if (isLightNoAlbum) Color(0xFF1E1E22) else Color.White
    val prevNextBg = if (isLightNoAlbum) Color(0xFF3A3A40) else Color(0x25FFFFFF)
    val transportIconTint = Color.White

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(ContainerRadius)
                .background(cardBg)
        ) {
            // Album Art Background with smooth darkening scrim
            if (albumArt != null) {
                Image(
                    bitmap = albumArt!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(ContainerRadius)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(ContainerRadius)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    darkMutedColor.copy(alpha = 0.78f),
                                    Color(0xF508080A)
                                )
                            )
                        )
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top Row: Local audio device route label on the left, Media Output dialog trigger on the right
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = if (isEditMode) 28.dp else 0.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.clickable {
                            launchMediaOutputDialog(context, controller)
                            onDismissShade?.invoke()
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.qs_samsung_this_phone),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.clickable {
                            launchMediaOutputDialog(context, controller)
                            onDismissShade?.invoke()
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.qs_samsung_media_output),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = {
                                launchMediaOutputDialog(context, controller)
                                onDismissShade?.invoke()
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                painter = rememberIconPainter(R.drawable.ic_cast),
                                contentDescription = "Media output",
                                tint = if (isLightNoAlbum) Color(0xFF1E1E22).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                // Second Row: App icon + Title • Artist (Full-width line)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            try {
                                controller?.sessionActivity?.send()
                            } catch (_: Exception) {}
                            onDismissShade?.invoke()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (appIconDrawable != null) {
                        Image(
                            painter = rememberDrawablePainter(appIconDrawable),
                            contentDescription = null,
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Icon(
                            painter = rememberIconPainter(R.drawable.ic_volume_media),
                            contentDescription = null,
                            tint = unframedIconTint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    val fullTrackLabel = buildString {
                        append(title ?: stringResource(R.string.qs_samsung_media_player))
                        if (!artist.isNullOrBlank()) {
                            append(" • ")
                            append(artist)
                        }
                    }
                    Text(
                        text = fullTrackLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // One UI 9 Waveform Progress Bar with Timestamps
                val progressFraction = if (totalDuration > 0) {
                    (currentPosition.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    SamsungWaveProgressBar(
                        progressFraction = progressFraction,
                        isPlaying = isPlaying,
                        onSeek = { fraction ->
                            if (totalDuration > 0) {
                                val targetMs = (fraction * totalDuration).toLong()
                                currentPosition = targetMs
                                try {
                                    controller?.transportControls?.seekTo(targetMs)
                                } catch (_: Exception) {}
                            }
                        },
                        accentColor = vibrantColor,
                        unplayedLineColor = if (isLightNoAlbum) Color(0x33000000) else Color(0x3DFFFFFF),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                    )

                    // Timestamps row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatMillis(currentPosition),
                            fontSize = 10.sp,
                            color = secondaryTextColor
                        )
                        Text(
                            text = if (totalDuration > 0) formatMillis(totalDuration) else "--:--",
                            fontSize = 10.sp,
                            color = secondaryTextColor
                        )
                    }
                }

                // Transport Row (Shuffle, Prev, Play/Pause circle, Next, Add)
                var isShuffle by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Shuffle
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable {
                                isShuffle = !isShuffle
                                try {
                                    val bundle = Bundle().apply { putBoolean("SHUFFLE", isShuffle) }
                                    controller?.transportControls?.sendCustomAction("ACTION_SHUFFLE", bundle)
                                } catch (_: Exception) {}
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = rememberIconPainter(R.drawable.ax_accord_ic_nowplaying_shuffle),
                            contentDescription = "Shuffle",
                            tint = if (isShuffle) vibrantColor else if (isLightNoAlbum) Color(0xFF1E1E22).copy(alpha = 0.75f) else Color.White.copy(alpha = 0.75f),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // Prev
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(prevNextBg)
                            .clickable {
                                try {
                                    controller?.transportControls?.skipToPrevious()
                                } catch (_: Exception) {
                                    dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = rememberIconPainter(android.R.drawable.ic_media_previous),
                            contentDescription = "Prev",
                            tint = transportIconTint,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // Play / Pause Circle
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(vibrantColor)
                            .clickable {
                                try {
                                    if (isPlaying) controller?.transportControls?.pause()
                                    else controller?.transportControls?.play()
                                } catch (_: Exception) {
                                    dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = rememberIconPainter(if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                            contentDescription = "Play/Pause",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Next
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(prevNextBg)
                            .clickable {
                                try {
                                    controller?.transportControls?.skipToNext()
                                } catch (_: Exception) {
                                    dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_NEXT)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = rememberIconPainter(android.R.drawable.ic_media_next),
                            contentDescription = "Next",
                            tint = transportIconTint,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // Add / Favorite (+)
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable {
                                try {
                                    controller?.transportControls?.sendCustomAction("ACTION_ADD_FAVORITE", Bundle())
                                } catch (_: Exception) {}
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = rememberIconPainter(R.drawable.ic_add_circle),
                            contentDescription = "Add",
                            tint = if (isLightNoAlbum) Color(0xFF1E1E22).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (isEditMode) {
            EditBadgeMinus(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 10.dp, y = 10.dp)
            )
            CurvedCornerResizeHandle(
                size = 28.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 6.dp),
                onResize = onToggleCollapse
            )
        }
    }
}

/**
 * Compact Half-Width Media Player Card with 28dp cornerRadius,
 * Dynamic Album Art Palette extraction (Vibrant, DarkMuted, LightVibrant glow),
 * Cast Output dialog trigger, and Expand button.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SamsungMediaPlayerCompactCard(
    modifier: Modifier = Modifier,
    onToggleExpand: () -> Unit,
    onSwapSide: (() -> Unit)? = null,
    isEditMode: Boolean = false,
    onDismissShade: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    val mediaHelper = remember { MediaSessionTrackHelper.getInstance(context) }

    var title by remember { mutableStateOf<String?>(null) }
    var artist by remember { mutableStateOf<String?>(null) }
    var albumArt by remember { mutableStateOf<Bitmap?>(null) }
    var isPlaying by remember { mutableStateOf(mediaHelper.isMediaPlaying()) }
    var currentPosition by remember { mutableLongStateOf(0L) }
    var totalDuration by remember { mutableLongStateOf(0L) }

    DisposableEffect(mediaHelper) {
        val listener = object : MediaSessionTrackHelper.MediaMetadataListener {
            override fun onMediaMetadataChanged() {
                val meta = mediaHelper.getCurrentMediaMetadata()
                title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                albumArt = mediaHelper.getMediaBitmap()
                isPlaying = mediaHelper.isMediaPlaying()
                totalDuration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            }

            override fun onPlaybackStateChanged() {
                isPlaying = mediaHelper.isMediaPlaying()
                val controller = mediaHelper.getCurrentMediaController()
                currentPosition = controller?.playbackState?.position ?: 0L
            }
        }
        mediaHelper.addMediaMetadataListener(listener)

        val meta = mediaHelper.getCurrentMediaMetadata()
        title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
        artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
        albumArt = mediaHelper.getMediaBitmap()
        isPlaying = mediaHelper.isMediaPlaying()
        totalDuration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L

        val controller = mediaHelper.getCurrentMediaController()
        currentPosition = controller?.playbackState?.position ?: 0L

        onDispose {
            mediaHelper.removeMediaMetadataListener(listener)
        }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            val controller = mediaHelper.getCurrentMediaController()
            currentPosition = controller?.playbackState?.position ?: 0L
            delay(1000L)
        }
    }

    val controller = mediaHelper.getCurrentMediaController()
    val appPackageName = controller?.packageName
    val appIconDrawable = remember(appPackageName) {
        if (appPackageName != null) {
            try {
                context.packageManager.getApplicationIcon(appPackageName)
            } catch (_: Throwable) {
                null
            }
        } else null
    }

    // Dynamic Palette extraction from Album Art
    val palette = remember(albumArt) {
        if (albumArt != null) {
            try {
                Palette.from(albumArt!!).generate()
            } catch (_: Throwable) {
                null
            }
        } else null
    }

    val fallbackPrimary = MaterialTheme.colorScheme.primary
    val vibrantColor = remember(palette, fallbackPrimary) {
        val candidate = palette?.vibrantSwatch?.rgb
            ?: palette?.lightVibrantSwatch?.rgb
            ?: palette?.dominantSwatch?.rgb
        if (candidate != null) {
            val lum = ColorUtils.calculateLuminance(candidate)
            if (lum >= 0.2f) Color(candidate) else fallbackPrimary
        } else {
            fallbackPrimary
        }
    }

    val darkMutedColor = remember(palette) {
        val candidate = palette?.darkMutedSwatch?.rgb
            ?: palette?.dominantSwatch?.rgb
            ?: palette?.darkVibrantSwatch?.rgb
        if (candidate != null) Color(candidate) else Color(0xFF141418)
    }

    val lightVibrantColor = remember(palette, vibrantColor) {
        val candidate = palette?.lightVibrantSwatch?.rgb
            ?: palette?.vibrantSwatch?.rgb
        if (candidate != null) Color(candidate) else vibrantColor
    }

    val isDark = isSystemInDarkTheme()
    val isLightNoAlbum = !isDark && albumArt == null

    val cardBg = if (albumArt != null) darkMutedColor.copy(alpha = 0.85f) else containerBgColor()
    val primaryTextColor = if (isLightNoAlbum) Color(0xFF1E1E22) else Color.White
    val secondaryTextColor = if (isLightNoAlbum) Color(0xFF1E1E22).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.65f)
    val unframedIconTint = if (isLightNoAlbum) Color(0xFF1E1E22) else Color.White
    val prevNextBg = if (isLightNoAlbum) Color(0xFF3A3A40) else Color(0x25FFFFFF)
    val transportIconTint = Color.White

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(152.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(ContainerRadius)
                .background(cardBg)
                .combinedClickable(
                    onClick = {
                        if (isEditMode) {
                            onSwapSide?.invoke()
                        } else {
                            try {
                                controller?.sessionActivity?.send()
                            } catch (_: Exception) {}
                            onDismissShade?.invoke()
                        }
                    },
                    onLongClick = {
                        if (isEditMode) {
                            onSwapSide?.invoke()
                        }
                    }
                )
                .then(
                    if (isEditMode) {
                        Modifier.pointerInput(Unit) {
                            detectHorizontalDragGestures { _, dragAmount ->
                                if (dragAmount > 25f || dragAmount < -25f) {
                                    onSwapSide?.invoke()
                                }
                            }
                        }
                    } else Modifier
                )
        ) {
            // Album art background with darkening scrim
            if (albumArt != null) {
                Image(
                    bitmap = albumArt!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(ContainerRadius)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(ContainerRadius)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    darkMutedColor.copy(alpha = 0.78f),
                                    Color(0xF508080A)
                                )
                            )
                        )
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top Row: Local audio device route label on the left, Cast and card expansion toggles on the right
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = if (isEditMode) 28.dp else 0.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                launchMediaOutputDialog(context, controller)
                                onDismissShade?.invoke()
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.qs_samsung_this_phone),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                launchMediaOutputDialog(context, controller)
                                onDismissShade?.invoke()
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                painter = rememberIconPainter(R.drawable.ic_cast),
                                contentDescription = "Media output",
                                tint = if (isLightNoAlbum) Color(0xFF1E1E22).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        IconButton(
                            onClick = { onToggleExpand() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                painter = rememberIconPainter(R.drawable.ic_chevron_right),
                                contentDescription = "Expand",
                                tint = if (isLightNoAlbum) Color(0xFF1E1E22).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                // Second Row: App icon + Title • Artist (Full-width line)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            try {
                                controller?.sessionActivity?.send()
                            } catch (_: Exception) {}
                            onDismissShade?.invoke()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (appIconDrawable != null) {
                        Image(
                            painter = rememberDrawablePainter(appIconDrawable),
                            contentDescription = null,
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Icon(
                            painter = rememberIconPainter(R.drawable.ic_volume_media),
                            contentDescription = "Media",
                            tint = unframedIconTint.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    val compactLabel = buildString {
                        append(title ?: stringResource(R.string.qs_samsung_media_player))
                        if (!artist.isNullOrBlank()) {
                            append(" • ")
                            append(artist)
                        }
                    }
                    Text(
                        text = compactLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Middle: Waveform Progress Bar
                val progressFraction = if (totalDuration > 0) {
                    (currentPosition.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }

                SamsungWaveProgressBar(
                    progressFraction = progressFraction,
                    isPlaying = isPlaying,
                    onSeek = { fraction ->
                        if (totalDuration > 0) {
                            val targetMs = (fraction * totalDuration).toLong()
                            currentPosition = targetMs
                            try {
                                controller?.transportControls?.seekTo(targetMs)
                            } catch (_: Exception) {}
                        }
                    },
                    accentColor = vibrantColor,
                    unplayedLineColor = if (isLightNoAlbum) Color(0x33000000) else Color(0x3DFFFFFF),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                )

                // Bottom: 3 Transport Controls (Prev, Play/Pause circle with vibrantColor, Next)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(prevNextBg)
                            .clickable {
                                try {
                                    controller?.transportControls?.skipToPrevious()
                                } catch (_: Exception) {
                                    dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = rememberIconPainter(android.R.drawable.ic_media_previous),
                            contentDescription = "Prev",
                            tint = transportIconTint,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(vibrantColor)
                            .clickable {
                                try {
                                    if (isPlaying) controller?.transportControls?.pause()
                                    else controller?.transportControls?.play()
                                } catch (_: Exception) {
                                    dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = rememberIconPainter(if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                            contentDescription = "Play/Pause",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(prevNextBg)
                            .clickable {
                                try {
                                    controller?.transportControls?.skipToNext()
                                } catch (_: Exception) {
                                    dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_NEXT)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = rememberIconPainter(android.R.drawable.ic_media_next),
                            contentDescription = "Next",
                            tint = transportIconTint,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        if (isEditMode) {
            EditBadgeMinus(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 10.dp, y = 10.dp)
            )
            CurvedCornerResizeHandle(
                size = 28.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 6.dp),
                onResize = onToggleExpand
            )
        }
    }
}

private fun formatMillis(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000L
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.getDefault(), "%02d:%02d", min, sec)
}

private fun dispatchMediaKey(audioManager: AudioManager?, keyCode: Int) {
    if (audioManager == null) return
    audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
    audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
}

/**
 * Full-width Cast Capsule Tile.
 */
@Composable
private fun SamsungCastTile(
    modifier: Modifier = Modifier,
    isEditMode: Boolean = false,
    onDismissShade: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val pillTextColor = MaterialTheme.colorScheme.onSurface
    val pillSecondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val iconTint = MaterialTheme.colorScheme.onSurface
    val iconBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(ContainerRadius)
            .background(containerBgColor())
            .clickable {
                val intent = Intent("android.settings.CAST_SETTINGS")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(intent)
                } catch (e: Exception) {
                    try {
                        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                }
                onDismissShade?.invoke()
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = rememberIconPainter(R.drawable.ic_cast),
                    contentDescription = "Cast",
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Cast",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = pillTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.qs_samsung_mirror_screen),
                    fontSize = 10.sp,
                    color = pillSecondaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isEditMode) {
            EditBadgeMinus(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 4.dp, y = 4.dp)
            )
        }
    }
}

/**
 * Full-width Nearby Devices Capsule Tile.
 */
@Composable
private fun SamsungNearbyTile(
    modifier: Modifier = Modifier,
    isEditMode: Boolean = false,
    onDismissShade: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val pillTextColor = MaterialTheme.colorScheme.onSurface
    val pillSecondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val iconTint = MaterialTheme.colorScheme.onSurface
    val iconBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(ContainerRadius)
            .background(containerBgColor())
            .clickable {
                launchQuickShareOrNearby(context)
                onDismissShade?.invoke()
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = rememberIconPainter(R.drawable.ic_screenshot_share),
                    contentDescription = stringResource(R.string.qs_samsung_nearby_devices),
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(R.string.qs_samsung_nearby_devices),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = pillTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.qs_samsung_quick_share),
                    fontSize = 10.sp,
                    color = pillSecondaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isEditMode) {
            EditBadgeMinus(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 4.dp, y = 4.dp)
            )
        }
    }
}

/**
 * Backward compatibility half-width Cast pill (999dp radius, 100% Monet).
 */
@Composable
private fun SamsungSmartViewHalfPill(
    modifier: Modifier = Modifier,
    onDismissShade: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val pillTextColor = MaterialTheme.colorScheme.onSurface
    val pillSecondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val iconTint = MaterialTheme.colorScheme.onSurface
    val iconBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)

    Box(
        modifier = modifier
            .height(46.dp)
            .clip(PillRadius)
            .background(containerBgColor())
            .clickable {
                val intent = Intent("android.settings.CAST_SETTINGS")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(intent)
                } catch (e: Exception) {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                onDismissShade?.invoke()
            }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = rememberIconPainter(R.drawable.ic_cast),
                    contentDescription = "Cast",
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }

            Column {
                Text(
                    text = "Cast",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = pillTextColor
                )
                Text(
                    text = stringResource(R.string.qs_samsung_mirror_screen),
                    fontSize = 9.sp,
                    color = pillSecondaryTextColor
                )
            }
        }
    }
}

/**
 * Backward compatibility half-width Nearby devices pill.
 */
@Composable
private fun SamsungNearbyHalfPill(
    modifier: Modifier = Modifier,
    onDismissShade: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val pillTextColor = MaterialTheme.colorScheme.onSurface
    val iconTint = MaterialTheme.colorScheme.onSurface
    val iconBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)

    Box(
        modifier = modifier
            .height(46.dp)
            .clip(PillRadius)
            .background(containerBgColor())
            .clickable {
                launchQuickShareOrNearby(context)
                onDismissShade?.invoke()
            }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = rememberIconPainter(R.drawable.ic_screenshot_share),
                    contentDescription = "Nearby devices",
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }

            Text(
                text = stringResource(R.string.qs_samsung_nearby_devices),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = pillTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Dynamic SIM Card Manager Card (28dp cornerRadius, no border stroke).
 */
@Composable
private fun SamsungSimManagerCard(
    onDismissShade: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val subscriptionManager = remember { context.getSystemService(SubscriptionManager::class.java) }
    val cm = remember { context.getSystemService(ConnectivityManager::class.java) }

    val activeSubs = remember {
        try {
            subscriptionManager?.activeSubscriptionInfoList ?: emptyList<SubscriptionInfo>()
        } catch (e: Exception) {
            emptyList<SubscriptionInfo>()
        }
    }

    if (activeSubs.isEmpty()) {
        return
    }

    val firstSimName = activeSubs.firstOrNull()?.displayName?.toString() ?: "SIM 1"
    val secondSimName = activeSubs.getOrNull(1)?.displayName?.toString() ?: firstSimName

    val isWifiConnected = remember {
        val net = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(net)
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    val dividerColor = if (isDark) Color(0x20FFFFFF) else Color(0x20000000)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(ContainerRadius)
            .background(containerBgColor())
            .clickable {
                context.startActivity(
                    Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                onDismissShade?.invoke()
            }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SimCardItem(
                title = stringResource(R.string.qs_samsung_calls),
                subtitle = stringResource(R.string.qs_samsung_ask_always),
            )

            Box(modifier = Modifier.width(1.dp).height(16.dp).background(dividerColor))

            SimCardItem(
                title = stringResource(R.string.qs_samsung_messages),
                subtitle = secondSimName,
            )

            Box(modifier = Modifier.width(1.dp).height(16.dp).background(dividerColor))

            SimCardItem(
                title = stringResource(R.string.qs_samsung_mobile_data),
                subtitle = if (isWifiConnected) "Wi-Fi" else firstSimName,
            )
        }
    }
}

@Composable
private fun SimCardItem(
    title: String,
    subtitle: String,
) {
    val isDark = isSystemInDarkTheme()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


