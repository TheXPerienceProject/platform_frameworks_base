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
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import com.android.systemui.broadcast.BroadcastDispatcher
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.keyguard.util.DepthSubjectExtractor
import com.android.systemui.keyguard.util.MlSubjectSegmenter
import com.android.systemui.shade.ShadeDisplayAware
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
 *
 * "No subject found" is cached too (key file without PNG) so a wallpaper the extractor rejects
 * is not re-processed on every settings change / boot.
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

    /** Key of the subject currently held in [_state] (or known to have no subject). */
    @Volatile private var lastCacheKey: String = ""
    /** Key of the extraction currently running, to drop stale results. */
    @Volatile private var pendingKey: String = ""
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
                // Only an explicit "updated" bump (new custom subject) forces re-extraction.
                // Mode changes already produce a different cache key.
                val force = uri?.lastPathSegment == SETTING_UPDATED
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

    /** Reads user settings only; the bitmap is merged atomically by the caller. */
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

        return DepthWallpaperState(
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
            pendingKey = ""
            reloadJob?.cancel()
            _state.update { snap.copy(bitmap = null) }
            return
        }

        val updatedTs = Settings.System.getLongForUser(
            context.contentResolver,
            SETTING_UPDATED,
            0L,
            UserHandle.USER_CURRENT,
        )
        val cacheKey = buildCacheKey(snap.mode, updatedTs)

        // Already have (or are already computing) this exact subject: only sliders changed.
        // NOTE: also true when the subject is "none" (bitmap == null) -> no re-extraction loop.
        if (!forceReextract && (cacheKey == lastCacheKey || cacheKey == pendingKey)) {
            _state.update { snap.copy(bitmap = it.bitmap) }
            return
        }

        // Different subject: never keep showing the previous wallpaper's cutout.
        val keepBitmap = cacheKey == lastCacheKey
        _state.update { snap.copy(bitmap = if (keepBitmap) it.bitmap else null) }

        pendingKey = cacheKey
        reloadJob?.cancel()
        reloadJob = applicationScope.launch(bgDispatcher) {
            val loaded = loadOrExtractSubject(snap.mode, cacheKey, forceReextract)
            ensureActive()
            if (pendingKey != cacheKey) return@launch // superseded by a newer request
            // MutableStateFlow is thread-safe; no need to hop back to another context.
            _state.update { it.copy(bitmap = loaded) }
            lastCacheKey = cacheKey
        }
    }

    private fun buildCacheKey(mode: Int, updatedTs: Long): String {
        val d = getFullDisplaySize()
        return if (mode == MODE_CUSTOM) {
            "${CACHE_VERSION}_custom_${d.x}x${d.y}_$updatedTs"
        } else {
            val wm = WallpaperManager.getInstance(context)
            val lockId = wm.getWallpaperId(WallpaperManager.FLAG_LOCK)
            val sysId = wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
            "${CACHE_VERSION}_auto_${lockId}_${sysId}_${d.x}x${d.y}_$updatedTs"
        }
    }

    private fun loadOrExtractSubject(mode: Int, cacheKey: String, force: Boolean): Bitmap? {
        val cacheDir = File(context.filesDir, CACHE_DIR_NAME).apply { mkdirs() }
        val cacheFile = File(cacheDir, CACHE_PNG_NAME)
        val keyFile = File(cacheDir, CACHE_KEY_NAME)

        if (!force && keyFile.exists()) {
            val storedKey = try {
                keyFile.readText().trim()
            } catch (_: Exception) {
                ""
            }
            if (storedKey == cacheKey) {
                // Key present but no PNG => extractor already decided "no subject" for this key.
                if (!cacheFile.exists()) return null
                BitmapFactory.decodeFile(cacheFile.absolutePath)?.let { return it }
            }
        }

        // Invalidate first so a crash mid-write can never leave a valid key next to a bad PNG.
        keyFile.delete()
        cacheFile.delete()

        val (sourceBitmap, shouldRecycleSource) = if (mode == MODE_CUSTOM) {
            decodeCustomSubject() to true
        } else {
            decodeLockscreenWallpaper()
        }
        // Could not read the source (transient): do NOT negative-cache.
        if (sourceBitmap == null) return null

        val maxW = getFullDisplayWidth().coerceIn(720, 1440)
        val cutout = try {
            // Preferred: bundled ML model. If the model is missing / fails (mask == null) fall
            // back to the heuristic. If the model ran but found no usable subject, that is a
            // real "no subject" answer and we do NOT fall back.
            // A custom PNG that already has a hand-made alpha must keep it: running the model
            // would replace the user's matte with the model's. extractForegroundCutout() returns
            // such images untouched (it detects the existing transparency).
            val keepUserAlpha = mode == MODE_CUSTOM &&
                DepthSubjectExtractor.hasMeaningfulTransparency(sourceBitmap)
            val mlMask = if (keepUserAlpha) {
                null
            } else {
                try {
                    MlSubjectSegmenter.segment(context, sourceBitmap)
                } finally {
                    // Free the native interpreter + model buffer: SystemUI is a persistent
                    // process and we only need the model once per wallpaper change.
                    MlSubjectSegmenter.release()
                }
            }
            if (mlMask != null) {
                DepthSubjectExtractor.cutoutFromMask(
                    sourceBitmap, maxW, mlMask.data, mlMask.width, mlMask.height,
                )
            } else {
                DepthSubjectExtractor.extractForegroundCutout(sourceBitmap, maxOutWidth = maxW)
            }
        } finally {
            if (shouldRecycleSource && !sourceBitmap.isRecycled) {
                sourceBitmap.recycle()
            }
        }

        try {
            if (cutout != null) {
                FileOutputStream(cacheFile).use { out ->
                    cutout.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
            // Written last. cutout == null => key without PNG => cached "no subject".
            keyFile.writeText(cacheKey)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist depth cache", e)
            cacheFile.delete()
            keyFile.delete()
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

    private fun getFullDisplaySize(): Point {
        val wmBounds = context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds
        val metrics = context.resources.displayMetrics
        val w = wmBounds?.width()?.takeIf { it > 0 } ?: metrics.widthPixels
        val h = wmBounds?.height()?.takeIf { it > 0 } ?: metrics.heightPixels
        return Point(w, h)
    }

    private fun getFullDisplayWidth(): Int = getFullDisplaySize().x

    /**
     * Loads the exact lockscreen wallpaper sub-crop rendered by ImageWallpaper + WallpaperController:
     * FLAG_LOCK when a dedicated lockscreen wallpaper exists, else FLAG_SYSTEM, then applies
     * multi-crop bounds for the display size when present.
     *
     * The bitmaps are the full (uncropped) wallpaper; the crop rect from getBitmapCrops() is
     * relative to that full image, which is what we apply below.
     *
     * Bitmaps returned by WallpaperManager.getBitmapAsUser may be shared in WallpaperManager's
     * in-process cache, so we never recycle them (second return value = false).
     */
    private fun decodeLockscreenWallpaper(): Pair<Bitmap?, Boolean> {
        val wm = WallpaperManager.getInstance(context)
        try {
            var which = WallpaperManager.FLAG_LOCK
            var baseBitmap =
                wm.getBitmapAsUser(context.userId, false, WallpaperManager.FLAG_LOCK, false)
            if (baseBitmap == null) {
                which = WallpaperManager.FLAG_SYSTEM
                // 4th arg is returnDefault (NOT "cropped"): true so the built-in default
                // wallpaper is returned too instead of null.
                baseBitmap =
                    wm.getBitmapAsUser(context.userId, false, WallpaperManager.FLAG_SYSTEM, true)
            }
            if (baseBitmap != null && !baseBitmap.isRecycled) {
                val displaySize = getFullDisplaySize()
                val rawCrop = try {
                    wm.getBitmapCrops(listOf(displaySize), which, false).firstOrNull()
                } catch (_: Exception) {
                    null
                }
                val cropRect =
                    Rect(rawCrop?.takeIf { !it.isEmpty } ?: Rect(0, 0, baseBitmap.width, baseBitmap.height))
                if (cropRect.intersect(0, 0, baseBitmap.width, baseBitmap.height)) {
                    stripWallpaperParallax(cropRect, displaySize)
                    if (
                        cropRect.width() >= 32 &&
                            cropRect.height() >= 32 &&
                            (cropRect.left > 0 ||
                                cropRect.top > 0 ||
                                cropRect.right < baseBitmap.width ||
                                cropRect.bottom < baseBitmap.height)
                    ) {
                        val sliced =
                            Bitmap.createBitmap(
                                baseBitmap,
                                cropRect.left,
                                cropRect.top,
                                cropRect.width(),
                                cropRect.height(),
                            )
                        return sliced to true
                    }
                }
                return baseBitmap to false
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

    /**
     * Matches WallpaperController.updateWallpaperOffsetLocked(): getBitmapCrops() preserves
     * extra width (or height) for launcher parallax, while the lockscreen displays the crop at
     * mWallpaperX = 0.0 (or 1.0 in RTL) and mWallpaperY = 0.5. Stripping that parallax here gives
     * the exact display-aspect viewport shown behind the lockscreen clock.
     */
    private fun stripWallpaperParallax(cropRect: Rect, displaySize: Point) {
        if (cropRect.isEmpty || displaySize.x <= 0 || displaySize.y <= 0) return
        val screenRatio = displaySize.x.toFloat() / displaySize.y.toFloat()
        val cropRatio = cropRect.width().toFloat() / cropRect.height().toFloat()
        if (cropRatio > screenRatio) {
            val visibleW = (cropRect.height() * screenRatio).roundToInt()
            if (visibleW in 32 until cropRect.width()) {
                val isRtl =
                    context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
                if (isRtl) {
                    cropRect.left = cropRect.right - visibleW
                } else {
                    cropRect.right = cropRect.left + visibleW
                }
            }
        } else if (cropRatio < screenRatio) {
            val visibleH = (cropRect.width() / screenRatio).roundToInt()
            if (visibleH in 32 until cropRect.height()) {
                val trimTop = (cropRect.height() - visibleH) / 2
                cropRect.top += trimTop
                cropRect.bottom = cropRect.top + visibleH
            }
        }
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

        /** Bump whenever DepthSubjectExtractor output changes so stale cutouts are discarded. */
        private const val CACHE_VERSION = "v6"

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
