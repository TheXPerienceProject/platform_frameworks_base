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

package com.android.settingslib.widget;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * MaterialSwitch subclass that renders Samsung One UI 9 pill switch geometry and
 * 300ms (0.22, 0.25, 0, 1) cubic-bezier motion when enabled via Settings.System,
 * falling back seamlessly on-the-fly to MaterialSwitch when disabled.
 */
public class XpeOneUiMaterialSwitch extends MaterialSwitch {

    private static final String KEY_MASTER = "xpe_oneui_design_master";
    private static final String KEY_SWITCHES = "xpe_oneui_design_switches";
    private static final long ANIM_DURATION_MS = 300L;
    private static final PathInterpolator ONEUI_INTERPOLATOR =
            new PathInterpolator(0.22f, 0.25f, 0.0f, 1.0f);

    private final ArgbEvaluator mColorEvaluator = new ArgbEvaluator();
    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mTrackRect = new RectF();
    private final RectF mThumbRect = new RectF();
    private final ValueAnimator mPosAnimator = new ValueAnimator();

    private float mThumbPos;
    private boolean mOneUiEnabled = true;
    private ContentObserver mObserver;

    public XpeOneUiMaterialSwitch(@NonNull Context context) {
        this(context, null);
    }

    public XpeOneUiMaterialSwitch(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public XpeOneUiMaterialSwitch(
            @NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        mTrackPaint.setStyle(Paint.Style.FILL);
        mThumbPaint.setStyle(Paint.Style.FILL);
        mShadowPaint.setStyle(Paint.Style.FILL);

        mThumbPos = isChecked() ? 1.0f : 0.0f;
        mPosAnimator.setDuration(ANIM_DURATION_MS);
        mPosAnimator.setInterpolator(ONEUI_INTERPOLATOR);
        mPosAnimator.addUpdateListener(anim -> {
            mThumbPos = (Float) anim.getAnimatedValue();
            invalidate();
        });
        refreshOneUiFlag();
    }

    private void refreshOneUiFlag() {
        try {
            ContentResolver cr = getContext().getContentResolver();
            boolean master = Settings.System.getInt(cr, KEY_MASTER, 1) == 1;
            boolean switches = Settings.System.getInt(cr, KEY_SWITCHES, 1) == 1;
            mOneUiEnabled = master && switches;
        } catch (Throwable ignored) {
            mOneUiEnabled = true;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshOneUiFlag();
        mThumbPos = isChecked() ? 1.0f : 0.0f;
        try {
            ContentResolver cr = getContext().getContentResolver();
            if (mObserver == null) {
                mObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        refreshOneUiFlag();
                        invalidate();
                    }
                };
            }
            Uri u1 = Settings.System.getUriFor(KEY_MASTER);
            Uri u2 = Settings.System.getUriFor(KEY_SWITCHES);
            if (u1 != null) cr.registerContentObserver(u1, false, mObserver);
            if (u2 != null) cr.registerContentObserver(u2, false, mObserver);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mObserver != null) {
            try {
                getContext().getContentResolver().unregisterContentObserver(mObserver);
            } catch (Throwable ignored) {
            }
        }
        mPosAnimator.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    public void setChecked(boolean checked) {
        boolean old = isChecked();
        super.setChecked(checked);
        boolean actual = isChecked();
        if (mPosAnimator == null) {
            return;
        }
        float target = actual ? 1.0f : 0.0f;
        if (isAttachedToWindow() && isLaidOut() && old != actual && mOneUiEnabled) {
            if (mPosAnimator.isRunning()) {
                mPosAnimator.cancel();
            }
            mPosAnimator.setFloatValues(mThumbPos, target);
            mPosAnimator.start();
        } else {
            if (mPosAnimator.isRunning()) {
                mPosAnimator.cancel();
            }
            mThumbPos = target;
            invalidate();
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (!mOneUiEnabled) {
            super.onDraw(canvas);
            return;
        }
        final int w = getWidth();
        final int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        final float density = getResources().getDisplayMetrics().density;
        final float trackW = Math.min(w, 46.0f * density);
        final float trackH = Math.min(h, 25.0f * density);
        final float cx = w / 2f;
        final float cy = h / 2f;
        final float left = cx - trackW / 2f;
        final float top = cy - trackH / 2f;
        final float radius = trackH / 2f;

        mTrackRect.set(left, top, left + trackW, top + trackH);

        final float clamped = Math.max(0f, Math.min(1f, mThumbPos));
        final float effective = (getLayoutDirection() == View.LAYOUT_DIRECTION_RTL)
                ? (1f - clamped) : clamped;

        final int offColor = resolveOffColor();
        final int onColor = resolveOnColor();
        int trackColor = (int) mColorEvaluator.evaluate(clamped, offColor, onColor);
        if (!isEnabled()) {
            trackColor = withAlpha(trackColor, Math.round(Color.alpha(trackColor) * 0.45f));
        }

        mTrackPaint.setColor(trackColor);
        canvas.drawRoundRect(mTrackRect, radius, radius, mTrackPaint);

        final float thumbDiameter = trackH - 5.0f * density;
        final float thumbInset = (trackH - thumbDiameter) / 2f;
        final float travel = trackW - thumbDiameter - thumbInset * 2f;
        final float midStretch = (float) Math.sin(clamped * Math.PI) * (3.0f * density);
        final float pressShrink = isPressed() ? 0.92f : 1.0f;

        final float thumbCenterX = left + thumbInset + thumbDiameter / 2f + travel * effective;
        final float halfW = (thumbDiameter / 2f + midStretch * 0.5f) * pressShrink;
        final float halfH = (thumbDiameter / 2f) * pressShrink;

        mShadowPaint.setColor(isEnabled() ? 0x24000000 : 0x10000000);
        mThumbRect.set(thumbCenterX - halfW, cy - halfH + 0.8f * density,
                thumbCenterX + halfW, cy + halfH + 0.8f * density);
        canvas.drawRoundRect(mThumbRect, halfH, halfH, mShadowPaint);

        mThumbPaint.setColor(isEnabled() ? 0xFFFFFFFF : 0xFFEAEAEA);
        mThumbRect.set(thumbCenterX - halfW, cy - halfH,
                thumbCenterX + halfW, cy + halfH);
        canvas.drawRoundRect(mThumbRect, halfH, halfH, mThumbPaint);
    }

    private int resolveOnColor() {
        TypedValue tv = new TypedValue();
        if (getContext().getTheme().resolveAttribute(
                androidx.appcompat.R.attr.colorPrimary, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data;
        }
        if (getContext().getTheme().resolveAttribute(android.R.attr.colorAccent, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data;
        }
        final boolean dark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return getResources().getColor(
                dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600,
                getContext().getTheme());
    }

    private int resolveOffColor() {
        final boolean dark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return dark ? 0xFF5A5A60 : 0xFFB0B0B6;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }
}
