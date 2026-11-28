/*
 * SPDX-FileCopyrightText: 2026 The XPerience Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.ui.view.layout.sections

import android.content.Context
import android.graphics.LightingColorFilter
import android.view.View
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.constraintlayout.widget.ConstraintSet.BOTTOM
import androidx.constraintlayout.widget.ConstraintSet.END
import androidx.constraintlayout.widget.ConstraintSet.PARENT_ID
import androidx.constraintlayout.widget.ConstraintSet.START
import androidx.constraintlayout.widget.ConstraintSet.TOP
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.keyguard.domain.interactor.DepthWallpaperController
import com.android.systemui.keyguard.shared.model.KeyguardSection
import com.android.systemui.lifecycle.repeatWhenAttached
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.wallpapers.domain.interactor.WallpaperFocalAreaInteractor
import javax.inject.Inject
import kotlinx.coroutines.DisposableHandle

/**
 * Legacy blueprint overlay section for Depth Wallpaper (placed directly above clockSection
 * and below smartspace, widgets, shortcuts, notifications, and UDFPS).
 */
@SysUISingleton
class DepthWallpaperSection
@Inject
constructor(
    @ShadeDisplayAware private val context: Context,
    private val depthWallpaperController: DepthWallpaperController,
) : KeyguardSection() {

    private val depthViewId = R.id.xpe_depth_wallpaper_view
    private var attachHandle: DisposableHandle? = null

    override fun addViews(constraintLayout: ConstraintLayout) {
        if (constraintLayout.findViewById<View>(depthViewId) != null) return
        val imageView = ImageView(constraintLayout.context).apply {
            id = depthViewId
            scaleType = ImageView.ScaleType.CENTER_CROP
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.GONE
        }
        constraintLayout.addView(imageView)
    }

    override fun bindData(constraintLayout: ConstraintLayout) {
        val imageView = constraintLayout.findViewById<ImageView>(depthViewId) ?: return
        attachHandle?.dispose()
        val density = context.resources.displayMetrics.density

        attachHandle = imageView.repeatWhenAttached {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    val wmWallpaperZoom =
                        WallpaperFocalAreaInteractor.getSystemWallpaperMaximumScale(context)
                    val scrimFilter = LightingColorFilter(0xFFCCCCCC.toInt(), 0)
                    depthWallpaperController.state.collect { state ->
                        if (state.enabled && state.bitmap != null) {
                            val autoZoom =
                                if (state.mode == DepthWallpaperController.MODE_AUTO) {
                                    wmWallpaperZoom
                                } else {
                                    1f
                                }
                            val totalScale = autoZoom * state.scale
                            imageView.setImageBitmap(state.bitmap)
                            imageView.colorFilter =
                                if (state.mode == DepthWallpaperController.MODE_AUTO) {
                                    scrimFilter
                                } else {
                                    null
                                }
                            imageView.translationX = state.offsetXdp * density
                            imageView.translationY = state.offsetYdp * density
                            imageView.scaleX = totalScale
                            imageView.scaleY = totalScale
                        } else {
                            imageView.setImageDrawable(null)
                        }
                    }
                }
                launch {
                    depthWallpaperController.overlayAlpha.collect { alpha ->
                        if (alpha <= 0.01f) {
                            if (imageView.visibility != View.GONE) {
                                imageView.visibility = View.GONE
                            }
                        } else {
                            if (imageView.visibility != View.VISIBLE) {
                                imageView.visibility = View.VISIBLE
                            }
                            imageView.alpha = alpha
                        }
                    }
                }
            }
        }
    }

    override fun applyConstraints(constraintSet: ConstraintSet) {
        constraintSet.apply {
            constrainWidth(depthViewId, ConstraintSet.MATCH_CONSTRAINT)
            constrainHeight(depthViewId, ConstraintSet.MATCH_CONSTRAINT)
            connect(depthViewId, START, PARENT_ID, START)
            connect(depthViewId, END, PARENT_ID, END)
            connect(depthViewId, TOP, PARENT_ID, TOP)
            // Must span the FULL screen: the cutout is a display-sized crop of the wallpaper, so
            // any smaller box (e.g. ending at the clock) rescales/crops it differently from the
            // wallpaper underneath and produces flat clipped edges + ghost outlines.
            connect(depthViewId, BOTTOM, PARENT_ID, BOTTOM)
            setVisibilityMode(depthViewId, ConstraintSet.VISIBILITY_MODE_IGNORE)
        }
    }

    override fun removeViews(constraintLayout: ConstraintLayout) {
        attachHandle?.dispose()
        attachHandle = null
        constraintLayout.removeView(depthViewId)
    }
}
