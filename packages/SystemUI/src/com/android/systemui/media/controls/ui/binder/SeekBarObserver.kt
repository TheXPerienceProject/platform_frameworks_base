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

package com.android.systemui.media.controls.ui.binder

import android.animation.Animator
import android.animation.ObjectAnimator
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.text.format.DateUtils
import androidx.annotation.ColorInt
import androidx.annotation.UiThread
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Observer
import androidx.palette.graphics.Palette
import com.android.app.animation.Interpolators
import com.android.app.tracing.TraceStateLogger
import com.android.internal.annotations.VisibleForTesting
import com.android.systemui.media.controls.ui.drawable.SquigglyProgress
import com.android.systemui.media.controls.ui.view.MediaViewHolder
import com.android.systemui.media.controls.ui.viewmodel.SeekBarViewModel
import com.android.systemui.res.R

private const val TAG = "SeekBarObserver"

/**
 * Observer for changes from SeekBarViewModel.
 *
 * <p>Updates the seek bar views in response to changes to the model.
 */
open class SeekBarObserver(private val holder: MediaViewHolder) :
    Observer<SeekBarViewModel.Progress> {

    companion object {
        @JvmStatic val RESET_ANIMATION_DURATION_MS: Int = 750
        @JvmStatic val RESET_ANIMATION_THRESHOLD_MS: Int = 250
    }

    // Trace state loggers for playing and listening states of progress bar.
    private val playingStateLogger = TraceStateLogger("$TAG#playing")
    private val listeningStateLogger = TraceStateLogger("$TAG#listening")

    val seekBarEnabledMaxHeight =
        holder.seekBar.context.resources.getDimensionPixelSize(
            R.dimen.qs_media_enabled_seekbar_height
        )
    val seekBarDisabledHeight =
        holder.seekBar.context.resources.getDimensionPixelSize(
            R.dimen.qs_media_disabled_seekbar_height
        )
    val seekBarEnabledVerticalPadding =
        holder.seekBar.context.resources.getDimensionPixelSize(
            R.dimen.qs_media_session_enabled_seekbar_vertical_padding
        )
    val seekBarDisabledVerticalPadding =
        holder.seekBar.context.resources.getDimensionPixelSize(
            R.dimen.qs_media_session_disabled_seekbar_vertical_padding
        )
    var seekBarResetAnimator: Animator? = null
    var animationEnabled: Boolean = true
    
    // Cache para evitar llamadas IPC en onChanged (Optimización de rendimiento)
    private var isWaveEnabled: Boolean = true

    // Cache to prevent expensive Palette generation on every playback frame
    private var lastTrackKey: String? = null
    private var cachedVibrantColor: Int? = null

    init {
        val seekBarProgressWavelength =
            holder.seekBar.context.resources
                .getDimensionPixelSize(R.dimen.qs_media_seekbar_progress_wavelength)
                .toFloat()
        val seekBarProgressAmplitude =
            holder.seekBar.context.resources
                .getDimensionPixelSize(R.dimen.qs_media_seekbar_progress_amplitude)
                .toFloat()
        val seekBarProgressPhase =
            holder.seekBar.context.resources
                .getDimensionPixelSize(R.dimen.qs_media_seekbar_progress_phase)
                .toFloat()
        val seekBarProgressStrokeWidth =
            holder.seekBar.context.resources
                .getDimensionPixelSize(R.dimen.qs_media_seekbar_progress_stroke_width)
                .toFloat()
        
        val progressDrawable = holder.seekBar.progressDrawable as? SquigglyProgress
        val density = holder.seekBar.context.resources.displayMetrics.density

        progressDrawable?.let {
            it.waveLength = seekBarProgressWavelength
            it.lineAmplitude = seekBarProgressAmplitude
            it.phaseSpeed = seekBarProgressPhase
            it.strokeWidth = seekBarProgressStrokeWidth
            it.density = density
        }

        val resolver = holder.seekBar.context.contentResolver
        val uri = Settings.System.getUriFor("qs_media_wave_progress")
        fun updateWaveSetting() {
            isWaveEnabled = Settings.System.getIntForUser(
                resolver,
                "qs_media_wave_progress",
                1,
                UserHandle.USER_CURRENT
            ) == 1
            progressDrawable?.useSamsungWave = isWaveEnabled
            holder.seekBar.postInvalidate()
        }
        updateWaveSetting()

        resolver.registerContentObserver(uri, false, object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                updateWaveSetting()
            }
        })
    }

    /** Updates seek bar views when the data model changes. */
    @UiThread
    override fun onChanged(data: SeekBarViewModel.Progress) {
        val progressDrawable = holder.seekBar.progressDrawable as? SquigglyProgress

        if (!data.enabled) {
            if (holder.seekBar.maxHeight != seekBarDisabledHeight) {
                holder.seekBar.maxHeight = seekBarDisabledHeight
                setVerticalPadding(seekBarDisabledVerticalPadding)
            }
            holder.seekBar.isEnabled = false
            progressDrawable?.animate = false
            holder.seekBar.thumb.alpha = 0
            holder.seekBar.progress = 0
            holder.seekBar.contentDescription = ""
            holder.scrubbingElapsedTimeView.text = ""
            holder.scrubbingTotalTimeView.text = ""
            return
        }

        playingStateLogger.log("${data.playing}")
        listeningStateLogger.log("${data.listening}")

        holder.seekBar.thumb.alpha = if (isWaveEnabled) 0 else (if (data.seekAvailable) 255 else 0)
        holder.seekBar.isEnabled = data.seekAvailable
        progressDrawable?.animate =
            data.playing && !data.scrubbing && animationEnabled && data.listening
        progressDrawable?.transitionEnabled = !data.seekAvailable

        if (holder.seekBar.maxHeight != seekBarEnabledMaxHeight) {
            holder.seekBar.maxHeight = seekBarEnabledMaxHeight
            setVerticalPadding(seekBarEnabledVerticalPadding)
        }

        holder.seekBar.setMax(data.duration)
        if (data.scrubbing) {
            holder.scrubbingTotalTimeView.text = formatTimeLabel(data.duration)
        }

        if (isWaveEnabled) {
            updateAlbumArtColorIfNeeded(data)
        }

        data.elapsedTime?.let {
            if (!data.scrubbing && !(seekBarResetAnimator?.isRunning ?: false)) {
                if (
                    it <= RESET_ANIMATION_THRESHOLD_MS &&
                        holder.seekBar.progress > RESET_ANIMATION_THRESHOLD_MS
                ) {
                    // This animation resets for every additional update to zero.
                    val animator = buildResetAnimator(it)
                    animator.start()
                    seekBarResetAnimator = animator
                } else {
                    holder.seekBar.progress = it
                }
            }

            if (data.scrubbing) {
                holder.scrubbingElapsedTimeView.text = formatTimeLabel(it)
            }
        }
    }

    /**
     * Extracts vibrant album art palette and applies it as tint to [SquigglyProgress].
     * Caches the computed palette by track key to guarantee zero expensive Palette
     * extractions or Binder IPC during regular progress tick frames.
     */
    private fun updateAlbumArtColorIfNeeded(data: SeekBarViewModel.Progress) {
        val progressDrawable = holder.seekBar.progressDrawable as? SquigglyProgress ?: return

        val currentDrawable = holder.albumView.drawable
        val currentTrackKey = "${System.identityHashCode(currentDrawable)}_${data.duration}"

        if (currentTrackKey != lastTrackKey || cachedVibrantColor == null) {
            lastTrackKey = currentTrackKey

            val bitmap = when (currentDrawable) {
                is BitmapDrawable -> currentDrawable.bitmap
                is LayerDrawable -> {
                    if (currentDrawable.numberOfLayers > 0) {
                        (currentDrawable.getDrawable(0) as? BitmapDrawable)?.bitmap
                            ?: try {
                                currentDrawable.getDrawable(0).toBitmap()
                            } catch (_: Exception) {
                                null
                            }
                    } else null
                }
                else -> try {
                    currentDrawable?.toBitmap()
                } catch (_: Exception) {
                    null
                }
            }

            if (bitmap != null) {
                val palette = Palette.from(bitmap).generate()
                val rawColor =
                    palette.vibrantSwatch?.rgb
                        ?: palette.dominantSwatch?.rgb
                        ?: palette.mutedSwatch?.rgb
                if (rawColor != null) {
                    val lum = ColorUtils.calculateLuminance(rawColor)
                    val adjustedAccent =
                        if (lum < 0.2f) {
                            ColorUtils.blendARGB(rawColor, Color.WHITE, 0.4f)
                        } else {
                            rawColor
                        }
                    val finalLum = ColorUtils.calculateLuminance(adjustedAccent)
                    cachedVibrantColor = if (finalLum < 0.25f) 0xFFFF5277.toInt() else adjustedAccent
                }
            }
        }

        cachedVibrantColor?.let { color ->
            progressDrawable.setTint(color)
        }
    }

    /** Explicit setter to update album art color from external controllers if available. */
    fun updateAlbumArtColor(@ColorInt color: Int) {
        cachedVibrantColor = color
        (holder.seekBar.progressDrawable as? SquigglyProgress)?.setTint(color)
    }

    /** Explicit setter to process a new album art Bitmap directly. */
    fun updateAlbumArt(bitmap: Bitmap?) {
        if (bitmap == null) return
        val palette = Palette.from(bitmap).generate()
        val rawColor =
            palette.vibrantSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: palette.mutedSwatch?.rgb
        if (rawColor != null) {
            val lum = ColorUtils.calculateLuminance(rawColor)
            val adjustedAccent =
                if (lum < 0.2f) {
                    ColorUtils.blendARGB(rawColor, Color.WHITE, 0.4f)
                } else {
                    rawColor
                }
            val finalLum = ColorUtils.calculateLuminance(adjustedAccent)
            val finalColor = if (finalLum < 0.25f) 0xFFFF5277.toInt() else adjustedAccent
            updateAlbumArtColor(finalColor)
        }
    }

    /** Returns a time string suitable for display, e.g. "12:34" */
    private fun formatTimeLabel(milliseconds: Int): String {
        return DateUtils.formatElapsedTime(milliseconds / DateUtils.SECOND_IN_MILLIS)
    }

    @UiThread
    fun updateContentDescription(
        elapsedTimeDescription: CharSequence,
        durationDescription: CharSequence,
    ) {
        holder.seekBar.contentDescription =
            holder.seekBar.context.getString(
                R.string.controls_media_seekbar_description,
                elapsedTimeDescription,
                durationDescription,
            )
    }

    @VisibleForTesting
    open fun buildResetAnimator(targetTime: Int): Animator {
        val animator =
            ObjectAnimator.ofInt(
                holder.seekBar,
                "progress",
                holder.seekBar.progress,
                targetTime + RESET_ANIMATION_DURATION_MS,
            )
        animator.setAutoCancel(true)
        animator.duration = RESET_ANIMATION_DURATION_MS.toLong()
        animator.interpolator = Interpolators.EMPHASIZED
        return animator
    }

    @UiThread
    fun setVerticalPadding(padding: Int) {
        val leftPadding = holder.seekBar.paddingLeft
        val rightPadding = holder.seekBar.paddingRight
        val bottomPadding = holder.seekBar.paddingBottom
        holder.seekBar.setPadding(leftPadding, padding, rightPadding, bottomPadding)
    }
}