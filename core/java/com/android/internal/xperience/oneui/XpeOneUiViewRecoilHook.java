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

package com.android.internal.xperience.oneui;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.Context;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.webkit.WebView;
import android.widget.AbsSeekBar;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Switch;

/**
 * Safe global press/release Recoil hook for {@link View#setPressed(boolean)}.
 * Applies subtle Samsung One UI 9 elastic touch compression to clickable cards,
 * list rows, preference items, and buttons while ignoring scroll containers,
 * Compose hosts, and custom-scaled views.
 *
 * @hide
 */
public final class XpeOneUiViewRecoilHook {

    private static final float WIDE_CARD_THRESHOLD_DP = 180f;
    private static final float MAX_HEIGHT_SCREEN_RATIO = 0.45f;

    private XpeOneUiViewRecoilHook() {
    }

    @Nullable
    public static XpeRecoilAnimator onPressedChanged(
            @NonNull View view, boolean pressed, @Nullable XpeRecoilAnimator existing) {
        if (!pressed) {
            if (existing != null) {
                existing.setRelease();
            }
            return existing;
        }

        final Context ctx = view.getContext();
        if (ctx == null || !XpeOneUiConfig.isRecoilEnabled(ctx)) {
            return existing;
        }
        if (!isEligibleForRecoil(view, ctx)) {
            return existing;
        }

        XpeRecoilAnimator animator = existing;
        if (animator == null) {
            animator = new XpeRecoilAnimator(view, ctx);
        }
        final float density = ctx.getResources().getDisplayMetrics().density;
        final float widthDp = view.getWidth() / Math.max(1f, density);
        final float ratio = widthDp >= WIDE_CARD_THRESHOLD_DP
                ? XpeRecoilAnimator.CARD_SCALE_RATIO
                : XpeRecoilAnimator.BUTTON_SCALE_RATIO;
        animator.setScaleRatio(ratio);
        animator.setPress();
        return animator;
    }

    private static boolean isEligibleForRecoil(@NonNull View view, @NonNull Context ctx) {
        if (!view.isAttachedToWindow()) {
            return false;
        }
        if (!view.isClickable() && !view.isLongClickable()) {
            return false;
        }
        final int w = view.getWidth();
        final int h = view.getHeight();
        if (w <= 0 || h <= 0) {
            return false;
        }
        final int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        if (h > screenH * MAX_HEIGHT_SCREEN_RATIO) {
            return false;
        }
        // Avoid interfering with widgets that have their own press/scale physics or text cursors
        if (view instanceof AbsSeekBar
                || view instanceof ProgressBar
                || view instanceof Switch
                || view instanceof EditText
                || view instanceof SurfaceView
                || view instanceof TextureView
                || view instanceof WebView) {
            return false;
        }
        final String clsName = view.getClass().getName();
        if (clsName.contains("AndroidComposeView")
                || clsName.contains("MaterialSwitch")
                || clsName.contains("SwitchCompat")) {
            return false;
        }
        // Respect views that are already mid-scale from another animation
        if (Math.abs(view.getScaleX() - 1.0f) > 0.001f
                || Math.abs(view.getScaleY() - 1.0f) > 0.001f) {
            return false;
        }
        return true;
    }
}
