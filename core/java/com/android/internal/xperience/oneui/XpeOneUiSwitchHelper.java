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

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.annotation.NonNull;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.widget.Switch;

/**
 * Samsung One UI 9 Switch renderer and animation helper for {@link Switch}.
 * Ported natively from SESL9 {@code SwitchCompat} (300ms 0.22/0.25/0/1 curve + pill geometry).
 *
 * @hide
 */
public final class XpeOneUiSwitchHelper implements XpeOneUiConfig.OnConfigChangedListener {

    public static final int ANIMATION_DURATION_MS = 300;

    private final Switch mSwitch;
    private final Context mContext;
    private final float mDensity;
    private final ArgbEvaluator mColorEvaluator = new ArgbEvaluator();
    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mTrackRect = new RectF();
    private final RectF mThumbRect = new RectF();

    public XpeOneUiSwitchHelper(@NonNull Switch switchView) {
        mSwitch = switchView;
        mContext = switchView.getContext();
        mDensity = mContext.getResources().getDisplayMetrics().density;

        mTrackPaint.setStyle(Paint.Style.FILL);
        mThumbPaint.setStyle(Paint.Style.FILL);
        mShadowPaint.setStyle(Paint.Style.FILL);
    }

    public void onAttachedToWindow() {
        XpeOneUiConfig.ensureInitialized(mContext);
        XpeOneUiConfig.addListener(this);
    }

    public void onDetachedFromWindow() {
        XpeOneUiConfig.removeListener(this);
    }

    @Override
    public void onOneUiConfigChanged() {
        mSwitch.postInvalidate();
    }

    public boolean isEnabled() {
        return XpeOneUiConfig.isSwitchesEnabled(mContext);
    }

    public void configureAnimator(@NonNull ObjectAnimator animator) {
        if (animator != null && isEnabled()) {
            animator.setDuration(ANIMATION_DURATION_MS);
            animator.setInterpolator(XpeOneUiAnimUtils.PATH_0_22_0_25_0_0_1_0);
        }
    }

    public boolean onDraw(@NonNull Canvas canvas, float thumbPosition,
            int switchLeft, int switchTop, int switchRight, int switchBottom) {
        if (!isEnabled()) {
            return false;
        }
        final int areaW = switchRight - switchLeft;
        final int areaH = switchBottom - switchTop;
        if (areaW <= 0 || areaH <= 0) {
            return false;
        }

        // One UI 9 pill switch proportions: ~44dp x 24dp centered in switch bounds
        final float trackW = Math.min(areaW, 44.0f * mDensity);
        final float trackH = Math.min(areaH, 24.0f * mDensity);
        final float cx = (switchLeft + switchRight) / 2f;
        final float cy = (switchTop + switchBottom) / 2f;
        final float left = cx - trackW / 2f;
        final float top = cy - trackH / 2f;
        final float radius = trackH / 2f;

        mTrackRect.set(left, top, left + trackW, top + trackH);

        final float clampedPos = Math.max(0f, Math.min(1f, thumbPosition));
        final float effectivePos = (mSwitch.getLayoutDirection() == Switch.LAYOUT_DIRECTION_RTL)
                ? (1f - clampedPos) : clampedPos;

        final int offColor = resolveOffTrackColor();
        final int onColor = resolveOnTrackColor();
        int trackColor = (int) mColorEvaluator.evaluate(clampedPos, offColor, onColor);
        if (!mSwitch.isEnabled()) {
            trackColor = withAlpha(trackColor, Math.round(Color.alpha(trackColor) * 0.45f));
        }

        mTrackPaint.setColor(trackColor);
        canvas.drawRoundRect(mTrackRect, radius, radius, mTrackPaint);

        // One UI thumb: crisp circular pill with slight horizontal stretch mid-transition
        final float thumbDiameter = trackH - 5.0f * mDensity;
        final float thumbInset = (trackH - thumbDiameter) / 2f;
        final float travel = trackW - thumbDiameter - thumbInset * 2f;
        final float midStretch = (float) Math.sin(clampedPos * Math.PI) * (3.0f * mDensity);
        final float pressShrink = mSwitch.isPressed() ? 0.92f : 1.0f;

        final float thumbCenterX = left + thumbInset + thumbDiameter / 2f + travel * effectivePos;
        final float halfW = (thumbDiameter / 2f + midStretch * 0.5f) * pressShrink;
        final float halfH = (thumbDiameter / 2f) * pressShrink;

        // Soft elevation shadow under thumb
        mShadowPaint.setColor(mSwitch.isEnabled() ? 0x24000000 : 0x10000000);
        mThumbRect.set(thumbCenterX - halfW, cy - halfH + 0.8f * mDensity,
                thumbCenterX + halfW, cy + halfH + 0.8f * mDensity);
        canvas.drawRoundRect(mThumbRect, halfH, halfH, mShadowPaint);

        mThumbPaint.setColor(mSwitch.isEnabled() ? 0xFFFFFFFF : 0xFFEAEAEA);
        mThumbRect.set(thumbCenterX - halfW, cy - halfH,
                thumbCenterX + halfW, cy + halfH);
        canvas.drawRoundRect(mThumbRect, halfH, halfH, mThumbPaint);

        return true;
    }

    private int resolveOnTrackColor() {
        ColorStateList tint = mSwitch.getTrackTintList();
        if (tint != null) {
            int checked = tint.getColorForState(
                    new int[]{android.R.attr.state_enabled, android.R.attr.state_checked}, 0);
            if (checked != 0) {
                return checked;
            }
        }
        TypedValue tv = new TypedValue();
        if (mContext.getTheme().resolveAttribute(android.R.attr.colorControlActivated, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data;
        }
        if (mContext.getTheme().resolveAttribute(android.R.attr.colorAccent, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data;
        }
        final boolean dark = (mContext.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return mContext.getResources().getColor(
                dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600,
                mContext.getTheme());
    }

    private int resolveOffTrackColor() {
        final boolean dark = (mContext.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return dark ? 0xFF5A5A60 : 0xFFB0B0B6;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }
}
