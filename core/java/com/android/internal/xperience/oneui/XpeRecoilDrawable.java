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
import android.annotation.ColorInt;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.res.ColorStateList;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.animation.Interpolator;

/**
 * Samsung One UI soft touch highlight drawable replacing traditional Material ripples.
 * Ported natively from SESL9 {@code SeslRecoilDrawable}.
 *
 * @hide
 */
public class XpeRecoilDrawable extends LayerDrawable {

    private static final int DEFAULT_TINT_COLOR = 0x19000000;
    private static final int RADIUS_AUTO = -1;
    private static final int ID_MASK = android.R.id.mask;
    private static final long PRESS_ANIMATION_DURATION = 100L;
    private static final long RELEASE_ANIMATION_DURATION = 350L;
    private static final Interpolator PRESS_INTERPOLATOR = XpeOneUiAnimUtils.LINEAR;
    private static final Interpolator RELEASE_INTERPOLATOR = XpeOneUiAnimUtils.SINE_OUT_33;

    public interface RecoilDrawableListener {
        void onReleaseAnimationStart();
    }

    private final ValueAnimator mAnimator;
    private float mHotspotPointX;
    private float mHotspotPointY;
    private boolean mIsActive = false;
    private boolean mIsPressed = false;
    private RecoilDrawableListener mListener;
    private Drawable mMask;
    private long mPressDuration = PRESS_ANIMATION_DURATION;
    private int mRadius = RADIUS_AUTO;
    private long mReleaseDuration = RELEASE_ANIMATION_DURATION;
    private int mTintColor = DEFAULT_TINT_COLOR;
    private final Paint mHotspotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public XpeRecoilDrawable() {
        super(new Drawable[0]);
        mAnimator = ValueAnimator.ofFloat(0.0f);
        init();
    }

    public XpeRecoilDrawable(@NonNull Drawable[] layers) {
        super(layers);
        mAnimator = ValueAnimator.ofFloat(0.0f);
        init();
    }

    public XpeRecoilDrawable(@ColorInt int tintColor, @NonNull Drawable[] layers,
            @Nullable Drawable mask) {
        this(layers);
        mTintColor = tintColor;
        if (mask != null) {
            mMask = mask;
            setId(addLayer(mask), ID_MASK);
            updateMaskLayer();
        }
    }

    private void init() {
        mAnimator.addUpdateListener(animation -> {
            setTint();
            invalidateSelf();
        });
        setPaddingMode(PADDING_MODE_STACK);
    }

    private static int setAlphaComponent(int color, int alpha) {
        if (alpha < 0) alpha = 0;
        if (alpha > 255) alpha = 255;
        return (color & 0x00ffffff) | (alpha << 24);
    }

    private int getAnimatingTintColor() {
        float animVal = (Float) mAnimator.getAnimatedValue();
        int baseAlpha = Color.alpha(mTintColor);
        return setAlphaComponent(mTintColor, Math.round(animVal * baseAlpha));
    }

    private float getRadius() {
        if (mRadius > 0) {
            return mRadius;
        }
        Rect rect = new Rect();
        getHotspotBounds(rect);
        int height = rect.height() / 2;
        return height > 0 ? height : getBounds().height() / 2f;
    }

    private boolean isDrawHotspot() {
        return getNumberOfLayers() <= 0;
    }

    private void drawHotspot(Canvas canvas) {
        float x = mHotspotPointX;
        float y = mHotspotPointY;
        Rect rect = new Rect();
        getHotspotBounds(rect);
        if (rect.height() > 0) {
            x = rect.centerX();
            y = rect.centerY();
        }
        canvas.translate(x, y);
        mHotspotPaint.setColor(getAnimatingTintColor());
        canvas.drawCircle(0.0f, 0.0f, getRadius(), mHotspotPaint);
        canvas.translate(-x, -y);
    }

    private void setActive(boolean isFocused, boolean isHovered, boolean isPressed) {
        boolean isActive = isFocused || isHovered || isPressed;
        if (isPressed) {
            mIsPressed = true;
            startEnterAnimation(1.0f);
        } else if (isHovered) {
            startEnterAnimation(0.6f);
        } else if (isFocused) {
            startEnterAnimation(0.8f);
        } else if (mIsActive && !isActive) {
            startExitAnimation();
        }
        mIsActive = isActive;
        mIsPressed = isPressed;
    }

    private void setTint() {
        int animatingTintColor = getAnimatingTintColor();
        Drawable mask = findDrawableByLayerId(ID_MASK);
        if (mask != null) {
            mask.setTint(animatingTintColor);
            return;
        }
        setTintBlendMode(BlendMode.HARD_LIGHT);
        setTint(animatingTintColor);
    }

    private void startEnterAnimation(float target) {
        if (mAnimator.isRunning()) {
            mAnimator.cancel();
        }
        mAnimator.setFloatValues((Float) mAnimator.getAnimatedValue(), target);
        mAnimator.setInterpolator(PRESS_INTERPOLATOR);
        mAnimator.setDuration(mPressDuration);
        mAnimator.start();
    }

    private void startExitAnimation() {
        if (mAnimator.isRunning()) {
            mAnimator.cancel();
        }
        mAnimator.setFloatValues(!mIsPressed ? (Float) mAnimator.getAnimatedValue() : 1.0f, 0.0f);
        mAnimator.setInterpolator(RELEASE_INTERPOLATOR);
        mAnimator.setDuration(mReleaseDuration);
        mAnimator.start();
        if (mListener != null) {
            mListener.onReleaseAnimationStart();
        }
    }

    private void updateMaskLayer() {
        Drawable mask = findDrawableByLayerId(ID_MASK);
        if (mask != null) {
            mask.setTint(0);
            mask.setTintBlendMode(BlendMode.SRC_IN);
        }
    }

    public void setTintColor(@ColorInt int tintColor) {
        mTintColor = tintColor;
    }

    public void setRadius(int radius) {
        mRadius = radius;
    }

    public void setListener(@Nullable RecoilDrawableListener listener) {
        mListener = listener;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        int saveCount = canvas.getSaveCount();
        if (isDrawHotspot()) {
            drawHotspot(canvas);
        } else {
            super.draw(canvas);
        }
        canvas.restoreToCount(saveCount);
    }

    @Override
    @Nullable
    public ConstantState getConstantState() {
        return null;
    }

    @Override
    public boolean hasFocusStateSpecified() {
        return true;
    }

    public boolean isActive() {
        return mIsActive || mAnimator.isRunning();
    }

    @Override
    public void jumpToCurrentState() {
        super.jumpToCurrentState();
        if (mAnimator.isRunning()) {
            mAnimator.end();
        }
    }

    @Override
    public boolean isProjected() {
        return isDrawHotspot();
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    public boolean onStateChange(@NonNull int[] state) {
        boolean isPressed = false;
        boolean isFocused = false;
        boolean isHovered = false;
        for (int s : state) {
            switch (s) {
                case android.R.attr.state_focused:
                    isFocused = true;
                    break;
                case android.R.attr.state_pressed:
                    isPressed = true;
                    break;
                case android.R.attr.state_hovered:
                    isHovered = true;
                    break;
            }
        }
        setActive(isFocused, isHovered, isPressed);
        return super.onStateChange(state);
    }

    public void setCancel() {
        setState(new int[0]);
    }

    @Override
    public void setHotspot(float x, float y) {
        super.setHotspot(x, y);
        mHotspotPointX = x;
        mHotspotPointY = y;
    }

    @Override
    public void setTintBlendMode(@NonNull BlendMode blendMode) {
        super.setTintBlendMode(blendMode);
        Drawable mask = findDrawableByLayerId(ID_MASK);
        if (mask != null) {
            mask.setTintBlendMode(BlendMode.SRC_IN);
        }
    }

    @Override
    public void setTintList(@NonNull ColorStateList colorStateList) {
        super.setTintList(colorStateList);
        Drawable mask = findDrawableByLayerId(ID_MASK);
        if (mask != null) {
            mask.setTint(getAnimatingTintColor());
        }
    }
}
