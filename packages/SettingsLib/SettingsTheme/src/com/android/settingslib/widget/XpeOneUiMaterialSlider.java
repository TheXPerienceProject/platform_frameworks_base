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

import android.animation.ValueAnimator;
import android.content.ContentResolver;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.slider.Slider;

/**
 * Material {@link Slider} subclass that renders Samsung One UI 9 expandable pill track,
 * morphing ring thumb, touch halo, and step dots with system Monet colors when enabled via
 * {@link Settings.System}, falling back seamlessly on-the-fly when disabled.
 */
public class XpeOneUiMaterialSlider extends Slider {

    private static final String KEY_MASTER = "xpe_oneui_design_master";
    private static final String KEY_SEEKBAR = "xpe_oneui_design_seekbar";

    private static final long TRACK_ANIM_DURATION_MS = 250L;
    private static final long THUMB_PRESS_DURATION_MS = 100L;
    private static final long THUMB_RELEASE_DURATION_MS = 300L;

    private static final PathInterpolator SINE_IN_OUT_80 =
            new PathInterpolator(0.33f, 0.0f, 0.2f, 1.0f);
    private static final PathInterpolator SINE_IN_OUT_90 =
            new PathInterpolator(0.33f, 0.0f, 0.1f, 1.0f);
    private static final LinearInterpolator LINEAR = new LinearInterpolator();

    private float mDensity;
    private float mMinTrackWidth;
    private float mMaxTrackWidth;
    private float mThumbMaxRadius;
    private float mThumbStrokeWidth;

    private float mCurrentTrackWidth;
    private float mCurrentThumbRadius;
    private float mHaloAlpha = 0f;
    private float mDisplayFraction = -1f;
    private boolean mIsPressedState = false;
    private boolean mIsDragging = false;
    private boolean mOneUiEnabled = true;

    private final ValueAnimator mTrackAnimator = new ValueAnimator();
    private final ValueAnimator mThumbAnimator = new ValueAnimator();
    private final ValueAnimator mHaloAnimator = new ValueAnimator();
    private final ValueAnimator mProgressAnimator = new ValueAnimator();

    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mActivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumbFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumbStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumbShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private ContentObserver mObserver;

    public XpeOneUiMaterialSlider(@NonNull Context context) {
        this(context, null);
    }

    public XpeOneUiMaterialSlider(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public XpeOneUiMaterialSlider(
            @NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        mDensity = getResources().getDisplayMetrics().density;
        mMinTrackWidth = 4.0f * mDensity;
        mMaxTrackWidth = 13.0f * mDensity;
        mThumbMaxRadius = 6.5f * mDensity;
        mThumbStrokeWidth = 2.0f * mDensity;

        mCurrentTrackWidth = mMinTrackWidth;
        mCurrentThumbRadius = mThumbMaxRadius;

        mBgPaint.setStyle(Paint.Style.STROKE);
        mBgPaint.setStrokeCap(Paint.Cap.ROUND);
        mActivePaint.setStyle(Paint.Style.STROKE);
        mActivePaint.setStrokeCap(Paint.Cap.ROUND);
        mThumbFillPaint.setStyle(Paint.Style.FILL);
        mThumbStrokePaint.setStyle(Paint.Style.STROKE);
        mThumbStrokePaint.setStrokeWidth(mThumbStrokeWidth);
        mThumbShadowPaint.setStyle(Paint.Style.FILL);
        mHaloPaint.setStyle(Paint.Style.FILL);
        mTickPaint.setStyle(Paint.Style.FILL);

        mTrackAnimator.setDuration(TRACK_ANIM_DURATION_MS);
        mTrackAnimator.setInterpolator(SINE_IN_OUT_80);
        mTrackAnimator.addUpdateListener(anim -> {
            mCurrentTrackWidth = (Float) anim.getAnimatedValue();
            invalidate();
        });

        mThumbAnimator.addUpdateListener(anim -> {
            mCurrentThumbRadius = (Float) anim.getAnimatedValue();
            invalidate();
        });

        mHaloAnimator.setDuration(200L);
        mHaloAnimator.setInterpolator(SINE_IN_OUT_80);
        mHaloAnimator.addUpdateListener(anim -> {
            mHaloAlpha = (Float) anim.getAnimatedValue();
            invalidate();
        });

        mProgressAnimator.setDuration(120L);
        mProgressAnimator.setInterpolator(SINE_IN_OUT_80);
        mProgressAnimator.addUpdateListener(anim -> {
            mDisplayFraction = (Float) anim.getAnimatedValue();
            invalidate();
        });

        refreshOneUiFlag();
    }

    private void refreshOneUiFlag() {
        try {
            ContentResolver cr = getContext().getContentResolver();
            boolean master = Settings.System.getInt(cr, KEY_MASTER, 1) == 1;
            boolean seekbar = Settings.System.getInt(cr, KEY_SEEKBAR, 1) == 1;
            mOneUiEnabled = master && seekbar;
        } catch (Throwable ignored) {
            mOneUiEnabled = true;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshOneUiFlag();
        mDisplayFraction = computeFraction();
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
            Uri u2 = Settings.System.getUriFor(KEY_SEEKBAR);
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
        mTrackAnimator.cancel();
        mThumbAnimator.cancel();
        mHaloAnimator.cancel();
        mProgressAnimator.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    public void setValue(float value) {
        super.setValue(value);
        if (!mOneUiEnabled) {
            mDisplayFraction = -1f;
            return;
        }
        float target = computeFraction();
        if (mIsDragging || !isAttachedToWindow() || !isLaidOut() || mDisplayFraction < 0f) {
            if (mProgressAnimator.isRunning()) {
                mProgressAnimator.cancel();
            }
            mDisplayFraction = target;
            invalidate();
        } else if (Math.abs(target - mDisplayFraction) > 0.002f) {
            if (mProgressAnimator.isRunning()) {
                mProgressAnimator.cancel();
            }
            mProgressAnimator.setFloatValues(mDisplayFraction, target);
            mProgressAnimator.start();
        } else {
            mDisplayFraction = target;
        }
    }

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (mOneUiEnabled && isEnabled()) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mIsDragging = true;
                    setOneUiPressed(true);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    mIsDragging = false;
                    setOneUiPressed(false);
                    break;
            }
        }
        final boolean handled = super.onTouchEvent(event);
        if (mOneUiEnabled && mIsDragging) {
            mDisplayFraction = computeFraction();
            invalidate();
        }
        return handled;
    }

    private void setOneUiPressed(boolean pressed) {
        if (mIsPressedState == pressed) {
            return;
        }
        mIsPressedState = pressed;
        if (mTrackAnimator.isRunning()) mTrackAnimator.cancel();
        mTrackAnimator.setFloatValues(mCurrentTrackWidth, pressed ? mMaxTrackWidth : mMinTrackWidth);
        mTrackAnimator.start();

        if (mThumbAnimator.isRunning()) mThumbAnimator.cancel();
        mThumbAnimator.setDuration(pressed ? THUMB_PRESS_DURATION_MS : THUMB_RELEASE_DURATION_MS);
        mThumbAnimator.setInterpolator(pressed ? LINEAR : SINE_IN_OUT_90);
        mThumbAnimator.setFloatValues(mCurrentThumbRadius, pressed ? 0.0f : mThumbMaxRadius);
        mThumbAnimator.start();

        if (mHaloAnimator.isRunning()) mHaloAnimator.cancel();
        mHaloAnimator.setFloatValues(mHaloAlpha, pressed ? 1.0f : 0.0f);
        mHaloAnimator.start();
    }

    private float computeFraction() {
        float range = getValueTo() - getValueFrom();
        if (range <= 0f) return 0f;
        float f = (getValue() - getValueFrom()) / range;
        return Math.max(0f, Math.min(1f, f));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (!mOneUiEnabled) {
            super.onDraw(canvas);
            return;
        }

        final int trackWidth = getTrackWidth();
        if (trackWidth <= 0) {
            super.onDraw(canvas);
            return;
        }

        final float startX = getTrackSidePadding();
        final float endX = startX + trackWidth;
        final float centerY = getPaddingTop()
                + (getHeight() - getPaddingTop() - getPaddingBottom()) / 2f;

        final float fraction = mDisplayFraction >= 0f ? mDisplayFraction : computeFraction();
        final boolean isRtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        final float effectiveFraction = isRtl ? (1f - fraction) : fraction;

        final int accentColor = resolveActiveAccentColor();
        final int inactiveColor = resolveInactiveTrackColor();
        final int disabledAlpha = isEnabled() ? 255 : 102;

        mBgPaint.setStrokeWidth(mCurrentTrackWidth);
        mBgPaint.setColor(withAlpha(inactiveColor,
                Math.round(Color.alpha(inactiveColor) * (disabledAlpha / 255f))));
        canvas.drawLine(startX, centerY, endX, centerY, mBgPaint);

        final float thumbX = startX + (endX - startX) * effectiveFraction;
        if (fraction > 0f) {
            mActivePaint.setStrokeWidth(mCurrentTrackWidth);
            mActivePaint.setColor(withAlpha(accentColor, disabledAlpha));
            if (isRtl) {
                canvas.drawLine(thumbX, centerY, endX, centerY, mActivePaint);
            } else {
                canvas.drawLine(startX, centerY, thumbX, centerY, mActivePaint);
            }
        }

        // Draw discrete step dots when stepSize > 0
        final float step = getStepSize();
        final float range = getValueTo() - getValueFrom();
        if (step > 0f && range > 0f) {
            int steps = Math.round(range / step);
            if (steps > 1 && steps <= 24) {
                mTickPaint.setColor(withAlpha(isDarkMode() ? 0x55FFFFFF : 0x44000000, disabledAlpha));
                float tickRadius = 1.75f * mDensity;
                float spacing = (endX - startX) / (float) steps;
                for (int i = 0; i <= steps; i++) {
                    canvas.drawCircle(startX + spacing * i, centerY, tickRadius, mTickPaint);
                }
            }
        }

        // Touch halo when dragging/pressed
        if (mHaloAlpha > 0.01f) {
            final int haloBase = isDarkMode() ? 0x26FFFFFF : 0x1F000000;
            mHaloPaint.setColor(withAlpha(haloBase,
                    Math.round(Color.alpha(haloBase) * mHaloAlpha * (disabledAlpha / 255f))));
            canvas.drawCircle(thumbX, centerY, 16.0f * mDensity, mHaloPaint);
        }

        // Morphing One UI thumb (dark center in Night Mode + Monet accent ring)
        if (mCurrentThumbRadius > 0.4f) {
            final int centerColor = resolveThumbCenterColor();
            mThumbShadowPaint.setColor(withAlpha(0x28000000, disabledAlpha));
            canvas.drawCircle(thumbX, centerY + 1.0f * mDensity,
                    mCurrentThumbRadius + mThumbStrokeWidth * 0.6f, mThumbShadowPaint);

            mThumbFillPaint.setColor(withAlpha(centerColor, disabledAlpha));
            canvas.drawCircle(thumbX, centerY, mCurrentThumbRadius, mThumbFillPaint);

            mThumbStrokePaint.setColor(withAlpha(accentColor, disabledAlpha));
            canvas.drawCircle(thumbX, centerY, mCurrentThumbRadius, mThumbStrokePaint);
        }
    }

    private int resolveActiveAccentColor() {
        ColorStateList activeTint = getTrackActiveTintList();
        if (activeTint != null) {
            int c = activeTint.getColorForState(getDrawableState(), 0);
            if (c != 0) {
                return c;
            }
        }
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
        return getResources().getColor(
                isDarkMode() ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600,
                getContext().getTheme());
    }

    private int resolveInactiveTrackColor() {
        ColorStateList inactiveTint = getTrackInactiveTintList();
        if (inactiveTint != null) {
            int c = inactiveTint.getColorForState(getDrawableState(), 0);
            if (c != 0) {
                return withAlpha(c, 0x55);
            }
        }
        return isDarkMode() ? 0x40FFFFFF : 0x2E000000;
    }

    private int resolveThumbCenterColor() {
        TypedValue tv = new TypedValue();
        if (getContext().getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data;
        }
        return isDarkMode() ? 0xFF1C1C1E : 0xFFFFFFFF;
    }

    private boolean isDarkMode() {
        return (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }
}
