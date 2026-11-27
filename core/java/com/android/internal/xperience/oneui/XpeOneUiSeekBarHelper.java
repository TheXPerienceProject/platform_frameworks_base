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

import android.animation.ValueAnimator;
import android.annotation.NonNull;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AbsSeekBar;
import android.widget.ProgressBar;

/**
 * Samsung One UI 9 SeekBar & horizontal ProgressBar renderer/animator helper.
 * Ported natively from SESL9 {@code SeslAbsSeekBar} (SliderDrawable + ThumbDrawable).
 *
 * @hide
 */
public final class XpeOneUiSeekBarHelper implements XpeOneUiConfig.OnConfigChangedListener {

    private static final long TRACK_ANIM_DURATION_MS = 250L;
    private static final long THUMB_PRESS_DURATION_MS = 100L;
    private static final long THUMB_RELEASE_DURATION_MS = 300L;
    private static final long PROGRESS_SMOOTH_DURATION_MS = 120L;

    private final AbsSeekBar mSeekBar;
    private final Context mContext;
    private final float mDensity;

    private final float mMinTrackWidth;
    private final float mMaxTrackWidth;
    private final float mThumbMaxRadius;
    private final float mThumbStrokeWidth;

    private float mCurrentTrackWidth;
    private float mCurrentThumbRadius;
    private float mDisplayFraction = -1f;
    private boolean mIsPressed = false;
    private boolean mIsDragging = false;
    private int mLastHapticBoundary = Integer.MIN_VALUE;

    private final ValueAnimator mTrackAnimator = new ValueAnimator();
    private final ValueAnimator mThumbAnimator = new ValueAnimator();
    private final ValueAnimator mProgressAnimator = new ValueAnimator();

    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSecondaryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mActivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumbFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumbStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumbShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float mHaloAlpha = 0f;
    private final ValueAnimator mHaloAnimator = new ValueAnimator();

    public XpeOneUiSeekBarHelper(@NonNull AbsSeekBar seekBar) {
        mSeekBar = seekBar;
        mContext = seekBar.getContext();
        mDensity = mContext.getResources().getDisplayMetrics().density;

        mMinTrackWidth = 4.0f * mDensity;
        mMaxTrackWidth = 13.0f * mDensity;
        mThumbMaxRadius = 6.5f * mDensity;
        mThumbStrokeWidth = 2.0f * mDensity;

        mCurrentTrackWidth = mMinTrackWidth;
        mCurrentThumbRadius = mThumbMaxRadius;

        mBgPaint.setStyle(Paint.Style.STROKE);
        mBgPaint.setStrokeCap(Paint.Cap.ROUND);
        mSecondaryPaint.setStyle(Paint.Style.STROKE);
        mSecondaryPaint.setStrokeCap(Paint.Cap.ROUND);
        mActivePaint.setStyle(Paint.Style.STROKE);
        mActivePaint.setStrokeCap(Paint.Cap.ROUND);

        mThumbFillPaint.setStyle(Paint.Style.FILL);
        mThumbStrokePaint.setStyle(Paint.Style.STROKE);
        mThumbStrokePaint.setStrokeWidth(mThumbStrokeWidth);
        mThumbShadowPaint.setStyle(Paint.Style.FILL);
        mHaloPaint.setStyle(Paint.Style.FILL);
        mTickPaint.setStyle(Paint.Style.FILL);

        initAnimators();
    }

    private void initAnimators() {
        mTrackAnimator.setDuration(TRACK_ANIM_DURATION_MS);
        mTrackAnimator.setInterpolator(XpeOneUiAnimUtils.SINE_IN_OUT_80);
        mTrackAnimator.addUpdateListener(anim -> {
            mCurrentTrackWidth = (Float) anim.getAnimatedValue();
            mSeekBar.invalidate();
        });

        mThumbAnimator.addUpdateListener(anim -> {
            mCurrentThumbRadius = (Float) anim.getAnimatedValue();
            mSeekBar.invalidate();
        });

        mHaloAnimator.setDuration(200L);
        mHaloAnimator.setInterpolator(XpeOneUiAnimUtils.SINE_IN_OUT_80);
        mHaloAnimator.addUpdateListener(anim -> {
            mHaloAlpha = (Float) anim.getAnimatedValue();
            mSeekBar.invalidate();
        });

        mProgressAnimator.setDuration(PROGRESS_SMOOTH_DURATION_MS);
        mProgressAnimator.setInterpolator(XpeOneUiAnimUtils.SINE_IN_OUT_80);
        mProgressAnimator.addUpdateListener(anim -> {
            mDisplayFraction = (Float) anim.getAnimatedValue();
            mSeekBar.invalidate();
        });
    }

    public void onAttachedToWindow() {
        XpeOneUiConfig.ensureInitialized(mContext);
        XpeOneUiConfig.addListener(this);
    }

    public void onDetachedFromWindow() {
        XpeOneUiConfig.removeListener(this);
        mTrackAnimator.cancel();
        mThumbAnimator.cancel();
        mHaloAnimator.cancel();
        mProgressAnimator.cancel();
    }

    @Override
    public void onOneUiConfigChanged() {
        mSeekBar.postInvalidate();
    }

    public boolean isEnabled() {
        return XpeOneUiConfig.isSeekBarEnabled(mContext);
    }

    /**
     * Returns true if {@code thumbRes} is zero or points to a standard platform thumb drawable
     * (avoiding direct {@code R.drawable} symbol lookups for unexposed framework drawables).
     */
    public static boolean isDefaultThumbResource(@NonNull Context context, int thumbRes) {
        if (thumbRes == 0) {
            return true;
        }
        try {
            String name = context.getResources().getResourceEntryName(thumbRes);
            return name != null && (name.startsWith("seekbar_thumb_") || name.startsWith("scrubber_"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public void onTouchEvent(@NonNull MotionEvent event) {
        if (!isEnabled()) {
            return;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mIsDragging = true;
                setPressed(true);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mIsDragging = false;
                mLastHapticBoundary = Integer.MIN_VALUE;
                setPressed(false);
                break;
        }
    }

    public void setPressed(boolean pressed) {
        if (mIsPressed == pressed) {
            return;
        }
        mIsPressed = pressed;
        if (!isEnabled()) {
            mCurrentTrackWidth = mMinTrackWidth;
            mCurrentThumbRadius = mThumbMaxRadius;
            return;
        }
        if (mTrackAnimator.isRunning()) mTrackAnimator.cancel();
        mTrackAnimator.setFloatValues(mCurrentTrackWidth, pressed ? mMaxTrackWidth : mMinTrackWidth);
        mTrackAnimator.start();

        if (mThumbAnimator.isRunning()) mThumbAnimator.cancel();
        mThumbAnimator.setDuration(pressed ? THUMB_PRESS_DURATION_MS : THUMB_RELEASE_DURATION_MS);
        mThumbAnimator.setInterpolator(
                pressed ? XpeOneUiAnimUtils.LINEAR : XpeOneUiAnimUtils.SINE_IN_OUT_90);
        mThumbAnimator.setFloatValues(mCurrentThumbRadius, pressed ? 0.0f : mThumbMaxRadius);
        mThumbAnimator.start();

        if (mHaloAnimator.isRunning()) mHaloAnimator.cancel();
        mHaloAnimator.setFloatValues(mHaloAlpha, pressed ? 1.0f : 0.0f);
        mHaloAnimator.start();
    }

    public void onProgressChanged(int progress, int min, int max, boolean fromUser) {
        if (!isEnabled()) {
            mDisplayFraction = -1f;
            return;
        }
        float target = computeFraction(progress, min, max);
        if (fromUser && mIsDragging) {
            if (mProgressAnimator.isRunning()) {
                mProgressAnimator.cancel();
            }
            mDisplayFraction = target;
            if ((progress == min || progress == max) && progress != mLastHapticBoundary) {
                mLastHapticBoundary = progress;
                mSeekBar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            } else if (progress != min && progress != max) {
                mLastHapticBoundary = Integer.MIN_VALUE;
            }
        } else if (mSeekBar.isAttachedToWindow() && mSeekBar.isLaidOut() && mDisplayFraction >= 0f) {
            if (Math.abs(target - mDisplayFraction) > 0.002f) {
                if (mProgressAnimator.isRunning()) {
                    mProgressAnimator.cancel();
                }
                mProgressAnimator.setFloatValues(mDisplayFraction, target);
                mProgressAnimator.start();
            } else {
                mDisplayFraction = target;
            }
        } else {
            mDisplayFraction = target;
        }
    }

    private float computeFraction(int progress, int min, int max) {
        int range = max - min;
        if (range <= 0) return 0f;
        float f = (progress - min) / (float) range;
        return Math.max(0f, Math.min(1f, f));
    }

    public boolean onDraw(@NonNull Canvas canvas) {
        if (!isEnabled()) {
            return false;
        }

        final int width = mSeekBar.getWidth();
        final int height = mSeekBar.getHeight();
        final int padL = mSeekBar.getPaddingLeft();
        final int padR = mSeekBar.getPaddingRight();
        final int padT = mSeekBar.getPaddingTop();
        final int padB = mSeekBar.getPaddingBottom();

        final float trackPadding = Math.max(mMaxTrackWidth / 2f, mThumbMaxRadius + mThumbStrokeWidth);
        final float startX = padL + trackPadding;
        final float endX = width - padR - trackPadding;
        if (endX <= startX) {
            return false;
        }

        final float centerY = padT + (height - padT - padB) / 2f;
        final int min = mSeekBar.getMin();
        final int max = mSeekBar.getMax();
        final float fraction = mDisplayFraction >= 0f
                ? mDisplayFraction
                : computeFraction(mSeekBar.getProgress(), min, max);
        final float secondaryFraction = computeFraction(mSeekBar.getSecondaryProgress(), min, max);

        final boolean isRtl = mSeekBar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        final float effectiveFraction = isRtl ? (1f - fraction) : fraction;

        final int accentColor = resolveAccentColor();
        final int inactiveColor = resolveTrackBgColor();
        final int disabledAlpha = mSeekBar.isEnabled() ? 255 : 102;

        mBgPaint.setStrokeWidth(mCurrentTrackWidth);
        mBgPaint.setColor(withAlpha(inactiveColor,
                Math.round(Color.alpha(inactiveColor) * (disabledAlpha / 255f))));
        canvas.drawLine(startX, centerY, endX, centerY, mBgPaint);

        if (secondaryFraction > 0f) {
            float secStart = isRtl ? endX - (endX - startX) * secondaryFraction : startX;
            float secEnd = isRtl ? endX : startX + (endX - startX) * secondaryFraction;
            mSecondaryPaint.setStrokeWidth(mCurrentTrackWidth);
            mSecondaryPaint.setColor(withAlpha(accentColor, Math.round(80 * (disabledAlpha / 255f))));
            canvas.drawLine(secStart, centerY, secEnd, centerY, mSecondaryPaint);
        }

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

        // Draw tick marks if configured
        final Drawable tickMark = mSeekBar.getTickMark();
        final int tickCount = max - min;
        if (tickMark != null && tickCount > 1 && tickCount <= 20) {
            mTickPaint.setColor(withAlpha(isDarkMode() ? 0x55FFFFFF : 0x44000000, disabledAlpha));
            float tickRadius = 1.75f * mDensity;
            float spacing = (endX - startX) / (float) tickCount;
            for (int i = 0; i <= tickCount; i++) {
                canvas.drawCircle(startX + spacing * i, centerY, tickRadius, mTickPaint);
            }
        }

        // Draw soft touch halo around thumb when pressed/dragged (matches One UI SeekBar showcase)
        if (mHaloAlpha > 0.01f) {
            final int haloBase = isDarkMode() ? 0x26FFFFFF : 0x1F000000;
            mHaloPaint.setColor(withAlpha(haloBase,
                    Math.round(Color.alpha(haloBase) * mHaloAlpha * (disabledAlpha / 255f))));
            canvas.drawCircle(thumbX, centerY, 16.0f * mDensity, mHaloPaint);
        }

        // Draw One UI morphing thumb (dark/surface center in Dark Mode, white in Light Mode, accent ring)
        if (mCurrentThumbRadius > 0.4f) {
            final int thumbCenterColor = resolveThumbCenterColor();
            mThumbShadowPaint.setColor(withAlpha(0x28000000, disabledAlpha));
            canvas.drawCircle(thumbX, centerY + 1.0f * mDensity,
                    mCurrentThumbRadius + mThumbStrokeWidth * 0.6f, mThumbShadowPaint);

            mThumbFillPaint.setColor(withAlpha(thumbCenterColor, disabledAlpha));
            canvas.drawCircle(thumbX, centerY, mCurrentThumbRadius, mThumbFillPaint);

            mThumbStrokePaint.setColor(withAlpha(accentColor, disabledAlpha));
            canvas.drawCircle(thumbX, centerY, mCurrentThumbRadius, mThumbStrokePaint);
        }

        return true;
    }

    /**
     * Draws a One UI pill-shaped determinate horizontal {@link ProgressBar}.
     */
    public static boolean drawHorizontalProgressBar(
            @NonNull ProgressBar bar, @NonNull Canvas canvas) {
        final Context ctx = bar.getContext();
        if (bar.isIndeterminate() || !XpeOneUiConfig.isSeekBarEnabled(ctx)) {
            return false;
        }
        final int width = bar.getWidth();
        final int height = bar.getHeight();
        final int padL = bar.getPaddingLeft();
        final int padR = bar.getPaddingRight();
        final int padT = bar.getPaddingTop();
        final int padB = bar.getPaddingBottom();

        final float availW = width - padL - padR;
        if (availW <= 0f) return false;

        final float density = ctx.getResources().getDisplayMetrics().density;
        final float barHeight = Math.min(Math.max(4f * density, (height - padT - padB) * 0.5f),
                6f * density);
        final float centerY = padT + (height - padT - padB) / 2f;
        final float startX = padL + barHeight / 2f;
        final float endX = width - padR - barHeight / 2f;
        if (endX <= startX) return false;

        final int range = bar.getMax() - bar.getMin();
        final float fraction = range > 0
                ? Math.max(0f, Math.min(1f, (bar.getProgress() - bar.getMin()) / (float) range))
                : 0f;

        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(barHeight);

        final boolean dark = (ctx.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        paint.setColor(dark ? 0x33FFFFFF : 0x26000000);
        canvas.drawLine(startX, centerY, endX, centerY, paint);

        if (fraction > 0f) {
            int accent = resolveAccentFromContext(ctx, bar.getProgressTintList());
            paint.setColor(accent);
            final boolean isRtl = bar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            if (isRtl) {
                float pStart = endX - (endX - startX) * fraction;
                canvas.drawLine(pStart, centerY, endX, centerY, paint);
            } else {
                float pEnd = startX + (endX - startX) * fraction;
                canvas.drawLine(startX, centerY, pEnd, centerY, paint);
            }
        }
        return true;
    }

    private int resolveAccentColor() {
        ColorStateList thumbTint = mSeekBar.getThumbTintList();
        if (thumbTint != null) {
            return thumbTint.getColorForState(mSeekBar.getDrawableState(),
                    thumbTint.getDefaultColor());
        }
        return resolveAccentFromContext(mContext, mSeekBar.getProgressTintList());
    }

    private int resolveThumbCenterColor() {
        TypedValue tv = new TypedValue();
        if (mContext.getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data;
        }
        return isDarkMode() ? 0xFF1C1C1E : 0xFFFFFFFF;
    }

    private static int resolveAccentFromContext(Context context, ColorStateList overrideTint) {
        if (overrideTint != null) {
            return overrideTint.getDefaultColor();
        }
        TypedValue tv = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.colorControlActivated, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data;
        }
        if (context.getTheme().resolveAttribute(android.R.attr.colorAccent, tv, true)
                && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data;
        }
        final boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return context.getResources().getColor(
                dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600,
                context.getTheme());
    }

    private int resolveTrackBgColor() {
        ColorStateList bgTint = mSeekBar.getProgressBackgroundTintList();
        if (bgTint != null) {
            return withAlpha(bgTint.getDefaultColor(), 0x45);
        }
        return isDarkMode() ? 0x40FFFFFF : 0x2E000000;
    }

    private boolean isDarkMode() {
        return (mContext.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int withAlpha(int color, int alpha) {
        if (alpha < 0) alpha = 0;
        if (alpha > 255) alpha = 255;
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
