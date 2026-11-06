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
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.systemui.brightness.domain.model.GammaBrightness
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.controls.ui.ControlsActivity
import com.android.systemui.plugins.qs.QSTile
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.ui.composable.QuickSettingsShade
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.res.R
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// helper to observe setting reactively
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

// safe painter helper to load vectors, selectors or bitmaps without compose blowing up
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
 * Samsung One UI style Quick Settings Layout.
 * Supports both Dual Shade overlay and classic single shade.
 */
@Composable
fun ContentScope.SamsungQuickSettingsLayout(
    containerViewModel: QuickSettingsContainerViewModel,
    modifier: Modifier = Modifier,
    volumeSliderViewModel: AudioStreamSliderViewModel? = null,
    onEditClick: (() -> Unit)? = null,
    onPowerClick: (() -> Unit)? = null,
    onSettingsClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val allTiles = containerViewModel.tileGridViewModel.tileViewModels

    // lets extract wifi and bluetooth tiles if they exist in the grid
    val wifiTile = remember(allTiles) {
        allTiles.find { it.spec.spec == "internet" || it.spec.spec == "wifi" }
    }
    val btTile = remember(allTiles) {
        allTiles.find { it.spec.spec == "bt" || it.spec.spec == "bluetooth" }
    }

    // the rest of tiles for the 4x2 grid
    val gridTiles = remember(allTiles, wifiTile, btTile) {
        allTiles.filter { it != wifiTile && it != btTile }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Top Samsung Header (Clock, Date, Action icons)
        SamsungHeaderRow(
            onEditClick = onEditClick ?: {
                containerViewModel.editModeViewModel.startEditing()
            },
            onPowerClick = onPowerClick,
            onSettingsClick = onSettingsClick ?: {
                val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        )

        // 2. Dual Pills Row (Wi-Fi & Bluetooth)
        SamsungDualPillsRow(
            wifiTile = wifiTile,
            btTile = btTile,
        )

        // 3. Main Circular Tiles Grid Card (4x2 layout)
        SamsungTileGridCard(
            tiles = gridTiles,
        )

        // 4. Media Player & Dual Vertical Sliders Row
        SamsungMediaAndSlidersRow(
            brightnessViewModel = containerViewModel.brightnessSliderViewModel,
            volumeSliderViewModel = volumeSliderViewModel,
        )

        // 5. Secondary Actions Row (Smart View + Dark theme + Sound mode)
        SamsungSecondaryActionsRow()

        // 6. SIM Manager Card (Dynamic from SubscriptionManager)
        SamsungSimManagerCard()

        // 7. Bottom Row (Nearby devices + SmartThings / Device control)
        SamsungBottomPillsRow()

        Spacer(modifier = Modifier.height(16.dp))
    }
}

/**
 * Top header showing live clock, date, and quick action icons.
 */
@Composable
private fun SamsungHeaderRow(
    onEditClick: () -> Unit,
    onPowerClick: (() -> Unit)?,
    onSettingsClick: () -> Unit,
) {
    var currentTime by remember { mutableStateOf("") }
    var currentDate by remember { mutableStateOf("") }

    // ticker for clock update
    LaunchedEffect(Unit) {
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        while (true) {
            val now = Date()
            currentTime = timeFormat.format(now)
            currentDate = dateFormat.format(now)
            delay(1000L)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Clock and Date
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = currentTime.ifEmpty { "12:00" },
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = currentDate,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }

        // Action buttons: Edit, Power, Settings
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Edit button (Pencil)
            HeaderIconButton(
                iconRes = R.drawable.ic_edit,
                contentDescription = "Edit tiles",
                onClick = onEditClick,
            )

            // Power button
            if (onPowerClick != null) {
                HeaderIconButton(
                    iconRes = R.drawable.ic_settings_power,
                    contentDescription = "Power menu",
                    onClick = onPowerClick,
                )
            }

            // Settings button (Gear)
            HeaderIconButton(
                iconRes = R.drawable.ic_settings,
                contentDescription = "Settings",
                onClick = onSettingsClick,
            )
        }
    }
}

@Composable
private fun HeaderIconButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color(0x22FFFFFF))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberIconPainter(iconRes),
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Top large dual pills for Wi-Fi and Bluetooth.
 */
@Composable
private fun SamsungDualPillsRow(
    wifiTile: TileViewModel?,
    btTile: TileViewModel?,
) {
    val context = LocalContext.current
    val accentColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Wi-Fi Pill
        SamsungTopPill(
            title = stringResource(R.string.qs_samsung_wifi),
            tile = wifiTile,
            defaultIcon = R.drawable.ic_statusbar_wifi_standard,
            accentColor = accentColor,
            modifier = Modifier.weight(1f),
            onToggle = {
                wifiTile?.let {
                    if (it.currentState.dualTarget) it.toggleClick() else it.mainClick(null)
                } ?: run {
                    // fallback to open wifi settings
                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            onOpenSettings = {
                wifiTile?.settingsClick(null) ?: run {
                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        )

        // Bluetooth Pill
        SamsungTopPill(
            title = stringResource(R.string.qs_samsung_bluetooth),
            tile = btTile,
            defaultIcon = R.drawable.ic_bluetooth_connected,
            accentColor = accentColor,
            modifier = Modifier.weight(1f),
            onToggle = {
                btTile?.let {
                    if (it.currentState.dualTarget) it.toggleClick() else it.mainClick(null)
                } ?: run {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            onOpenSettings = {
                btTile?.settingsClick(null) ?: run {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        )
    }
}

@Composable
private fun SamsungTopPill(
    title: String,
    tile: TileViewModel?,
    defaultIcon: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val tileState by produceState(tile?.currentState?.state ?: QSTile.State.DEFAULT_STATE, tile) {
        tile?.state?.collect { value = it.state }
    }
    val isActive = tileState == 2 // QSTile.STATE_ACTIVE = 2

    val iconBgColor by animateColorAsState(
        targetValue = if (isActive) accentColor else Color(0x22FFFFFF),
        label = "PillIconBg"
    )

    Box(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x25FFFFFF))
            .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenSettings)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Icon button inside pill
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(iconBgColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggle
                    ),
                contentAlignment = Alignment.Center
            ) {
                val iconDrawable = tile?.currentState?.icon?.getDrawable(context)
                if (iconDrawable != null) {
                    Icon(
                        painter = rememberDrawablePainter(iconDrawable),
                        contentDescription = title,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Icon(
                        painter = rememberIconPainter(defaultIcon),
                        contentDescription = title,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Title and Subtitle
            Column(
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subText = tile?.currentState?.secondaryLabel?.toString()
                    ?: if (isActive) "On" else "Off"
                if (subText.isNotEmpty()) {
                    Text(
                        text = subText,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * 4x2 Circular Tile Grid Card with subtle indicator handle at the bottom.
 */
@Composable
private fun SamsungTileGridCard(
    tiles: List<TileViewModel>,
    modifier: Modifier = Modifier,
) {
    // take top 8 tiles for 4x2 view
    val displayTiles = tiles.take(8)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x25FFFFFF))
            .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp))
            .padding(top = 16.dp, bottom = 10.dp, start = 8.dp, end = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // First row of 4 circular tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                for (i in 0 until 4) {
                    if (i < displayTiles.size) {
                        SamsungCircularTile(tile = displayTiles[i])
                    } else {
                        Spacer(modifier = Modifier.size(54.dp))
                    }
                }
            }

            // Second row of 4 circular tiles
            if (displayTiles.size > 4) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    for (i in 4 until 8) {
                        if (i < displayTiles.size) {
                            SamsungCircularTile(tile = displayTiles[i])
                        } else {
                            Spacer(modifier = Modifier.size(54.dp))
                        }
                    }
                }
            }

            // Indicator pill handle
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x40FFFFFF))
            )
        }
    }
}

@Composable
private fun SamsungCircularTile(
    tile: TileViewModel,
) {
    val context = LocalContext.current
    val accentColor = MaterialTheme.colorScheme.primary

    val tileState by produceState(tile.currentState.state, tile) {
        tile.state.collect { value = it.state }
    }
    val isActive = tileState == 2

    val animatedBg by animateColorAsState(
        targetValue = if (isActive) accentColor else Color(0x22FFFFFF),
        label = "TileBg"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.width(68.dp)
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(animatedBg)
                .clickable {
                    if (tile.currentState.dualTarget) {
                        tile.toggleClick()
                    } else {
                        tile.mainClick(null)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val iconDrawable = tile.currentState.icon?.getDrawable(context)
            if (iconDrawable != null) {
                Icon(
                    painter = rememberDrawablePainter(iconDrawable),
                    contentDescription = tile.currentState.label?.toString(),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            } else {
                Icon(
                    painter = rememberIconPainter(R.drawable.ic_settings),
                    contentDescription = tile.currentState.label?.toString(),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Text(
            text = tile.currentState.label?.toString() ?: "",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * 50% Media Player Card on the left, and 50% Dual Vertical Sliders (Brightness & Volume) on the right.
 */
@Composable
private fun SamsungMediaAndSlidersRow(
    brightnessViewModel: BrightnessSliderViewModel,
    volumeSliderViewModel: AudioStreamSliderViewModel?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(144.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Media player (Left half)
        SamsungMediaPlayerCard(
            modifier = Modifier.weight(1f)
        )

        // Dual vertical sliders (Right half)
        SamsungDualVerticalSliders(
            brightnessViewModel = brightnessViewModel,
            volumeSliderViewModel = volumeSliderViewModel,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * Compact Media Player widget.
 */
@Composable
private fun SamsungMediaPlayerCard(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    var isPlaying by remember { mutableStateOf(audioManager?.isMusicActive == true) }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x25FFFFFF))
            .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp))
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top icon header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = rememberIconPainter(R.drawable.ic_volume_media),
                    contentDescription = "Media",
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
                Icon(
                    painter = rememberIconPainter(R.drawable.ic_cast),
                    contentDescription = "Output switcher",
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }

            // Track info
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Media Player",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isPlaying) "Playing music" else "Tap play to resume",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Playback controls (Prev, Play/Pause, Next)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Prev
                IconButton(
                    onClick = {
                        dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        painter = rememberIconPainter(android.R.drawable.ic_media_previous),
                        contentDescription = "Previous",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Play / Pause
                IconButton(
                    onClick = {
                        isPlaying = !isPlaying
                        dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = rememberIconPainter(
                            if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                        ),
                        contentDescription = "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Next
                IconButton(
                    onClick = {
                        dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_NEXT)
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        painter = rememberIconPainter(android.R.drawable.ic_media_next),
                        contentDescription = "Next",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun dispatchMediaKey(audioManager: AudioManager?, keyCode: Int) {
    if (audioManager == null) return
    audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
    audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
}

/**
 * Dual Vertical Capsule Sliders:
 * Left: Brightness
 * Right: Volume
 */
@Composable
private fun SamsungDualVerticalSliders(
    brightnessViewModel: BrightnessSliderViewModel,
    volumeSliderViewModel: AudioStreamSliderViewModel?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxHeight(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Vertical Brightness Capsule
        SamsungVerticalBrightnessSlider(
            viewModel = brightnessViewModel,
            modifier = Modifier.weight(1f)
        )

        // Vertical Volume Capsule
        SamsungVerticalVolumeSlider(
            volumeSliderViewModel = volumeSliderViewModel,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * Vertical Brightness Slider with sun icon.
 */
@Composable
private fun SamsungVerticalBrightnessSlider(
    viewModel: BrightnessSliderViewModel,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val minVal = viewModel.minBrightness.value.toFloat()
    val maxVal = viewModel.maxBrightness.value.toFloat()
    val currVal = viewModel.currentBrightness.value.toFloat().coerceIn(minVal, maxVal)

    // calculate vertical drag percetange
    var progress by remember(currVal) {
        mutableFloatStateOf(if (maxVal > minVal) (currVal - minVal) / (maxVal - minVal) else 0.5f)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x25FFFFFF))
            .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp))
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { deltaY ->
                    // invert because dragging up increases value
                    val deltaFraction = -deltaY / 144f
                    progress = (progress + deltaFraction).coerceIn(0f, 1f)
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
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        // filled bar from bottom
        val filledHeight = maxHeight * progress
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(filledHeight)
                .background(Color(0x55E57399)) // soft pink/accent tint matching Samsung
        )

        // Sun Icon near bottom
        Box(
            modifier = Modifier
                .padding(bottom = 14.dp)
                .size(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = rememberIconPainter(R.drawable.ic_brightness_medium),
                contentDescription = "Brightness",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Vertical Volume Slider with speaker icon.
 */
@Composable
private fun SamsungVerticalVolumeSlider(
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

    var progress by remember(currentVol) {
        mutableFloatStateOf(
            if (maxVol > minVol) (currentVol - minVol).toFloat() / (maxVol - minVol).toFloat() else 0.5f
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x25FFFFFF))
            .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp))
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { deltaY ->
                    // drag up increases volume
                    val deltaFraction = -deltaY / 144f
                    progress = (progress + deltaFraction).coerceIn(0f, 1f)
                    val targetVol = (minVol + progress * (maxVol - minVol)).toInt()
                    if (targetVol != currentVol) {
                        currentVol = targetVol
                        audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                    }
                }
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        // filled portion
        val filledHeight = maxHeight * progress
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(filledHeight)
                .background(Color(0x55E57399))
        )

        // Speaker icon
        Box(
            modifier = Modifier
                .padding(bottom = 14.dp)
                .size(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = rememberIconPainter(R.drawable.ic_volume_media),
                contentDescription = "Volume",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Secondary actions row:
 * Left: "Smart View" (Mirror screen / Cast)
 * Right: Dark mode toggle & Sound mode toggle
 */
@Composable
private fun SamsungSecondaryActionsRow() {
    val context = LocalContext.current
    val uiModeManager = remember { context.getSystemService(UiModeManager::class.java) }
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }

    var isNightMode by remember {
        mutableStateOf(
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        )
    }

    var ringerMode by remember {
        mutableIntStateOf(audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL)
    }

    val accentColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Smart View Pill (Mirror Screen)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(58.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0x25FFFFFF))
                .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp))
                .clickable {
                    // launch Cast settings or screen mirroring
                    val intent = Intent("android.settings.CAST_SETTINGS")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        // fallback intent aki
                        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0x22FFFFFF)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = rememberIconPainter(R.drawable.ic_cast),
                        contentDescription = "Smart View",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column {
                    Text(
                        text = stringResource(R.string.qs_samsung_smart_view),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.qs_samsung_mirror_screen),
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
            }
        }

        // Two circular toggles (Dark Theme & Sound Mode)
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Dark Mode Button
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(if (isNightMode) accentColor else Color(0x25FFFFFF))
                    .border(0.5.dp, Color(0x22FFFFFF), CircleShape)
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
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            // Sound Mode Button (Normal, Vibrate, Silent)
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(if (ringerMode == AudioManager.RINGER_MODE_NORMAL) accentColor else Color(0x25FFFFFF))
                    .border(0.5.dp, Color(0x22FFFFFF), CircleShape)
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
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

/**
 * SIM Manager dynamic card.
 * Shows active SIM card information from SubscriptionManager.
 * Hides gracefully on 0 SIMs (e.g. emulator without cellular).
 */
@Composable
private fun SamsungSimManagerCard() {
    val context = LocalContext.current
    val subscriptionManager = remember { context.getSystemService(SubscriptionManager::class.java) }

    // check active subs list safely
    val activeSubs = remember {
        try {
            subscriptionManager?.activeSubscriptionInfoList ?: emptyList<SubscriptionInfo>()
        } catch (e: Exception) {
            emptyList<SubscriptionInfo>()
        }
    }

    // if no SIM present, let's omit or show single clean pill
    if (activeSubs.isEmpty()) {
        // on emulator we gracefully don't crowd the screen
        return
    }

    val firstSimName = activeSubs.firstOrNull()?.displayName?.toString() ?: "SIM 1"
    val secondSimName = activeSubs.getOrNull(1)?.displayName?.toString() ?: firstSimName

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x25FFFFFF))
            .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(20.dp))
            .clickable {
                context.startActivity(
                    Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Calls
            SimCardItem(
                title = stringResource(R.string.qs_samsung_calls),
                subtitle = stringResource(R.string.qs_samsung_ask_always),
            )

            // Divider
            Box(modifier = Modifier.width(1.dp).height(20.dp).background(Color(0x20FFFFFF)))

            // Messages
            SimCardItem(
                title = stringResource(R.string.qs_samsung_messages),
                subtitle = secondSimName,
            )

            // Divider
            Box(modifier = Modifier.width(1.dp).height(20.dp).background(Color(0x20FFFFFF)))

            // Mobile Data
            SimCardItem(
                title = stringResource(R.string.qs_samsung_mobile_data),
                subtitle = firstSimName,
            )
        }
    }
}

@Composable
private fun SimCardItem(
    title: String,
    subtitle: String,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.9f)
        )
        Text(
            text = subtitle,
            fontSize = 10.sp,
            color = Color.White.copy(alpha = 0.65f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Bottom Pills Row:
 * Left: "Nearby devices" (Nearby Share / Quick Share)
 * Right: "SmartThings" / "Device control"
 */
@Composable
private fun SamsungBottomPillsRow() {
    val context = LocalContext.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Nearby devices pill
        Box(
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0x25FFFFFF))
                .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp))
                .clickable {
                    // launch Quick Share or Nearby sharing
                    val nearbyIntent = Intent("com.google.android.gms.nearby.sharing.ACTION_NEARBY_SHARING")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(nearbyIntent)
                    } catch (e: Exception) {
                        // fallback to bluetooth settings
                        context.startActivity(
                            Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = rememberIconPainter(R.drawable.ic_screenshot_share),
                    contentDescription = "Nearby devices",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.qs_samsung_nearby_devices),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // SmartThings / Device control pill
        Box(
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0x25FFFFFF))
                .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp))
                .clickable {
                    // launch system device controls
                    val controlsIntent = Intent(context, ControlsActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(controlsIntent)
                }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = rememberIconPainter(R.drawable.controls_icon),
                    contentDescription = "SmartThings",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = stringResource(R.string.qs_samsung_smart_things),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.qs_samsung_device_control),
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
            }
        }
    }
}
