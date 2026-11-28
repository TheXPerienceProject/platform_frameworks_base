/*
 * SPDX-FileCopyrightText: 2026 The XPerience Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.domain.interactor

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import com.android.systemui.broadcast.BroadcastDispatcher
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.keyguard.util.DepthSubjectExtractor
import com.android.systemui.shade.ShadeDisplayAware
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class DepthWallpaperState(
    val enabled: Boolean = false,
    val mode: Int = DepthWallpaperController.MODE_AUTO,
    val opacity: Float = 1f,
    val offsetXdp: Float = 0f,
    val offsetYdp: Float = 0f,
    val scale: Float = 1f,
    val bitmap: Bitmap? = null,
)

/**
 * Global Depth Wallpaper subject controller for ALL lockscreen clocks.
 *
 * Pre-computes and caches the transparent foreground cutout on disk once per wallpaper
 * or custom subject selection so lockscreen rendering executes zero segmentation at runtime.
 */
@SysUISingleton
class DepthWallpaperController
@Inject
constructor(
    @ShadeDisplayAware private val context: Context,
    @Application private val applicationScope: CoroutineScope,
    @Background private val bgDispatcher: CoroutineDispatcher,
    private val broadcastDispatcher: BroadcastDispatcher,
    private val keyguardInteractor: KeyguardInteractor,
) {
    private val _state = MutableStateFlow(DepthWallpaperState())
    val state: StateFlow<DepthWallpaperState> = _state.asStateFlow()

    val overlayAlpha: Flow<Float> =
        combine(
            _state,
            keyguardInteractor.dozeAmount,
            keyguardInteractor.isKeyguardShowing,
        ) { dwState, doze, keyguardShowing ->
            if (!dwState.enabled || dwState.bitmap == null || !keyguardShowing || doze >= 0.25f) {
                0f
            } else {
                ((1f - (doze / 0.25f)) * dwState.opacity).coerceIn(0f, 1f)
            }
        }

    private var lastCacheKey: String = ""
    private var reloadJob: Job? = null

    init {
        registerSettingsObserver()
        broadcastDispatcher
            .broadcastFlow(IntentFilter(Intent.ACTION_WALLPAPER_CHANGED), user = UserHandle.ALL)
            .onEach { refreshFromSettings(forceReextract = true) }
            .launchIn(applicationScope)
        refreshFromSettings(forceReextract = false)
    }

    private fun registerSettingsObserver() {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                val force = uri?.lastPathSegment == SETTING_UPDATED ||
                    uri?.lastPathSegment == SETTING_MODE
                refreshFromSettings(forceReextract = force)
            }
        }
        val resolver = context.contentResolver
        listOf(
            SETTING_ENABLED,
            SETTING_MODE,
            SETTING_OPACITY,
            SETTING_OFFSET_X,
            SETTING_OFFSET_Y,
            SETTING_SCALE,
            SETTING_UPDATED,
        ).forEach { key ->
            try {
                resolver.registerContentObserver(
                    Settings.System.getUriFor(key),
                    false,
                    observer,
                    UserHandle.USER_ALL,
                )
            } catch (_: SecurityException) {
            }
        }
    }

    private fun readSettingsSnapshot(): DepthWallpaperState {
        val resolver = context.contentResolver
        val enabled = Settings.System.getIntForUser(
            resolver, SETTING_ENABLED, 0, UserHandle.USER_CURRENT
        ) == 1
        val mode = Settings.System.getIntForUser(
            resolver, SETTING_MODE, MODE_AUTO, UserHandle.USER_CURRENT
        ).coerceIn(MODE_AUTO, MODE_CUSTOM)
        val opacity = Settings.System.getIntForUser(
            resolver, SETTING_OPACITY, 100, UserHandle.USER_CURRENT
        ).coerceIn(20, 100) / 100f
        val offsetX = Settings.System.getIntForUser(
            resolver, SETTING_OFFSET_X, 0, UserHandle.USER_CURRENT
        ).coerceIn(-120, 120).toFloat()
        val offsetY = Settings.System.getIntForUser(
            resolver, SETTING_OFFSET_Y, 0, UserHandle.USER_CURRENT
        ).coerceIn(-120, 120).toFloat()
        val scale = Settings.System.getIntForUser(
            resolver, SETTING_SCALE, 100, UserHandle.USER_CURRENT
        ).coerceIn(80, 130) / 100f

        return _state.value.copy(
            enabled = enabled,
            mode = mode,
            opacity = opacity,
            offsetXdp = offsetX,
            offsetYdp = offsetY,
            scale = scale,
        )
    }

    private fun refreshFromSettings(forceReextract: Boolean) {
        val snap = readSettingsSnapshot()
        if (!snap.enabled) {
            lastCacheKey = ""
            reloadJob?.cancel()
            _state.value = snap.copy(bitmap = null)
            return
        }
        _state.value = snap

        val updatedTs = Settings.System.getLongForUser(
            context.contentResolver,
            SETTING_UPDATED,
            0L,
            UserHandle.USER_CURRENT,
        )
        val cacheKey = buildCacheKey(snap.mode, updatedTs)
        if (!forceReextract && cacheKey == lastCacheKey && _state.value.bitmap != null) {
            return
        }

        reloadJob?.cancel()
        reloadJob = applicationScope.launch(bgDispatcher) {
            val loaded = loadOrExtractSubject(snap.mode, cacheKey, forceReextract)
            withContext(applicationScope.coroutineContext) {
                lastCacheKey = cacheKey
                _state.value = _state.value.copy(bitmap = loaded)
            }
        }
    }

    private fun buildCacheKey(mode: Int, updatedTs: Long): String {
        return if (mode == MODE_CUSTOM) {
            "v2_custom_$updatedTs"
        } else {
            val wm = WallpaperManager.getInstance(context)
            val lockId = wm.getWallpaperId(WallpaperManager.FLAG_LOCK)
            val sysId = wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
            "v2_auto_${lockId}_${sysId}_$updatedTs"
        }
    }

    private fun loadOrExtractSubject(mode: Int, cacheKey: String, force: Boolean): Bitmap? {
        val cacheDir = File(context.filesDir, CACHE_DIR_NAME).apply { mkdirs() }
        val cacheFile = File(cacheDir, CACHE_PNG_NAME)
        val keyFile = File(cacheDir, CACHE_KEY_NAME)

        if (!force && cacheFile.exists() && keyFile.exists()) {
            val storedKey = try {
                keyFile.readText().trim()
            } catch (_: Exception) {
                ""
            }
            if (storedKey == cacheKey) {
                BitmapFactory.decodeFile(cacheFile.absolutePath)?.let { return it }
            }
        }

        val (sourceBitmap, shouldRecycleSource) = if (mode == MODE_CUSTOM) {
            decodeCustomSubject() to true
        } else {
            decodeLockscreenWallpaper()
        }
        if (sourceBitmap == null) return null

        val maxW = getFullDisplayWidth().coerceIn(720, 1440)
        val cutout = try {
            DepthSubjectExtractor.extractForegroundCutout(sourceBitmap, maxOutWidth = maxW)
        } finally {
            if (shouldRecycleSource && !sourceBitmap.isRecycled) {
                sourceBitmap.recycle()
            }
        } ?: return null

        try {
            FileOutputStream(cacheFile).use { out ->
                cutout.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            keyFile.writeText(cacheKey)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist depth cache", e)
        }
        return cutout
    }

    private fun decodeCustomSubject(): Bitmap? {
        return try {
            context.contentResolver.openInputStream(CUSTOM_SUBJECT_URI)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read custom depth subject", e)
            null
        }
    }

    private fun getFullDisplayWidth(): Int {
        val wmBounds = context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds
        return wmBounds?.width()?.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
    }

    /**
     * Loads the exact cropped wallpaper bitmap rendered by ImageWallpaper:
     * FLAG_LOCK when a dedicated lockscreen wallpaper exists, else FLAG_SYSTEM.
     *
     * Note: bitmaps returned by WallpaperManager.getBitmapAsUser may be shared in
     * WallpaperManager's in-process cache, so we never recycle them (second return value = false).
     */
    private fun decodeLockscreenWallpaper(): Pair<Bitmap?, Boolean> {
        val wm = WallpaperManager.getInstance(context)
        try {
            val cropped =
                wm.getBitmapAsUser(context.userId, false, WallpaperManager.FLAG_LOCK, false)
                    ?: wm.getBitmapAsUser(
                        context.userId,
                        false,
                        WallpaperManager.FLAG_SYSTEM,
                        true,
                    )
            if (cropped != null && !cropped.isRecycled) {
                return cropped to false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to obtain cropped wallpaper bitmap", e)
        }

        val pfd: ParcelFileDescriptor? = try {
            wm.getWallpaperFile(WallpaperManager.FLAG_LOCK)
                ?: wm.getWallpaperFile(WallpaperManager.FLAG_SYSTEM)
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot read wallpaper file", e)
            null
        }
        if (pfd != null) {
            val decoded = pfd.use {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFileDescriptor(it.fileDescriptor, null, opts)
                val maxW = getFullDisplayWidth().coerceIn(720, 1440)
                val sampleSize = calculateInSampleSize(opts.outWidth, maxW)
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeFileDescriptor(it.fileDescriptor, null, decodeOpts)
            }
            return decoded to true
        }
        return null to false
    }

    private fun calculateInSampleSize(rawWidth: Int, reqWidth: Int): Int {
        var inSampleSize = 1
        if (rawWidth > reqWidth) {
            while ((rawWidth / (inSampleSize * 2)) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    companion object {
        private const val TAG = "DepthWallpaperController"
        private const val CACHE_DIR_NAME = "depth_wallpaper"
        private const val CACHE_PNG_NAME = "subject_cutout.png"
        private const val CACHE_KEY_NAME = "subject_key.txt"

        const val MODE_AUTO = 0
        const val MODE_CUSTOM = 1

        const val SETTING_ENABLED = "xpe_depth_wallpaper_enabled"
        const val SETTING_MODE = "xpe_depth_wallpaper_mode"
        const val SETTING_OPACITY = "xpe_depth_wallpaper_opacity"
        const val SETTING_OFFSET_X = "xpe_depth_wallpaper_offset_x"
        const val SETTING_OFFSET_Y = "xpe_depth_wallpaper_offset_y"
        const val SETTING_SCALE = "xpe_depth_wallpaper_scale"
        const val SETTING_UPDATED = "xpe_depth_wallpaper_updated"

        val CUSTOM_SUBJECT_URI: Uri =
            Uri.parse("content://com.android.settings.depthwallpaper/subject")
    }
}
