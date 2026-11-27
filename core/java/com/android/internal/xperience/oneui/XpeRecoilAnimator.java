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

import android.animation.Animator;
import android.animation.ValueAnimator;
import android.annotation.NonNull;
import android.content.Context;
import android.graphics.Matrix;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;

/**
 * Provides Samsung One UI recoil press/release scale animation for views, cards, and list rows.
 * Ported natively from SESL9 {@code SeslRecoilAnimator}.
 *
 * @hide
 */
public class XpeRecoilAnimator {

    public static final float DEFAULT_SCALE_RATIO = 0.97f;
    public static final float CARD_SCALE_RATIO = 0.985f;
    public static final float BUTTON_SCALE_RATIO = 0.96f;

    private final ValueAnimator mAnimator;
    private final Context mContext;
    private View mTarget;

    private final long mPressDuration = XpeOneUiAnimUtils.RECOIL_PRESS_DURATION_MS;
    private final long mReleaseDuration = XpeOneUiAnimUtils.RECOIL_RELEASE_DURATION_MS;
    private float mScaleRatio = DEFAULT_SCALE_RATIO;

    private boolean mIsScaleOnlyChildren = false;
    private boolean mIsPressed = false;
    private final Matrix mChildTransformMatrix = new Matrix();

    public static class Holder {
        private final ArrayList<XpeRecoilAnimator> mAnimators = new ArrayList<>();
        private final Context mContext;
        private float mScaleRatio = DEFAULT_SCALE_RATIO;

        public Holder(@NonNull Context context) {
            mContext = context;
        }

        public Holder(@NonNull Context context, float scaleRatio) {
            mContext = context;
            mScaleRatio = scaleRatio;
        }

        private XpeRecoilAnimator createOrReuseAnimator(View view) {
            for (XpeRecoilAnimator animator : mAnimators) {
                if (animator.getTarget() == view) {
                    return animator;
                }
            }
            for (XpeRecoilAnimator animator : mAnimators) {
                if (!animator.isActive()) {
                    animator.bindTarget(view);
                    animator.setScaleRatio(mScaleRatio);
                    return animator;
                }
            }
            XpeRecoilAnimator animator = new XpeRecoilAnimator(view, mContext);
            animator.setScaleRatio(mScaleRatio);
            mAnimators.add(animator);
            return animator;
        }

        public void setPress(@NonNull View view) {
            if (view == null || !XpeOneUiConfig.isRecoilEnabled(mContext)) {
                return;
            }
            createOrReuseAnimator(view).setPress();
        }

        public void setRelease() {
            for (XpeRecoilAnimator animator : mAnimators) {
                animator.setRelease();
            }
        }

        public void onTouchEvent(@NonNull View view, @NonNull MotionEvent event) {
            if (view == null || event == null || !XpeOneUiConfig.isRecoilEnabled(mContext)) {
                return;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    setPress(view);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    setRelease();
                    break;
            }
        }
    }

    public XpeRecoilAnimator(@NonNull View target, @NonNull Context context) {
        mTarget = target;
        mContext = context;
        mAnimator = ValueAnimator.ofFloat(1.0f);
        initAnimator();
    }

    private void initAnimator() {
        mAnimator.addUpdateListener(animation -> {
            animateValue((Float) animation.getAnimatedValue());
        });
        mAnimator.addListener(new Animator.AnimatorListener() {
            @Override
            public void onAnimationStart(@NonNull Animator animation) {
            }

            @Override
            public void onAnimationEnd(@NonNull Animator animation) {
                animateValue((Float) ((ValueAnimator) animation).getAnimatedValue());
            }

            @Override
            public void onAnimationCancel(@NonNull Animator animation) {
            }

            @Override
            public void onAnimationRepeat(@NonNull Animator animation) {
            }
        });
    }

    private void animateValue(float scale) {
        if (mTarget == null) return;
        if (mIsScaleOnlyChildren && (mTarget instanceof ViewGroup)) {
            setScaleChildren(scale);
        } else {
            setScale(scale);
        }
    }

    private void bindTarget(@NonNull View view) {
        mTarget = view;
    }

    private View getTarget() {
        return mTarget;
    }

    public void setScaleRatio(float ratio) {
        mScaleRatio = ratio;
    }

    private void setScale(float scale) {
        mTarget.setScaleX(scale);
        mTarget.setScaleY(scale);
    }

    private void setScaleChildren(float scale) {
        ViewGroup viewGroup = (ViewGroup) mTarget;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            mChildTransformMatrix.reset();
            float dx = (mTarget.getWidth() / 2.0f) - child.getLeft();
            float dy = (mTarget.getHeight() / 2.0f) - child.getTop();
            mChildTransformMatrix.setTranslate(-dx, -dy);
            mChildTransformMatrix.postScale(scale, scale);
            mChildTransformMatrix.postTranslate(dx, dy);
            child.setAnimationMatrix(mChildTransformMatrix);
        }
    }

    public boolean isActive() {
        return mIsPressed || mAnimator.isRunning();
    }

    public void setPress() {
        if (mTarget == null || mIsPressed || !XpeOneUiConfig.isRecoilEnabled(mContext)) {
            return;
        }
        mIsPressed = true;
        if (mAnimator.isRunning()) {
            mAnimator.cancel();
        }
        float current = (Float) mAnimator.getAnimatedValue();
        if (current == 0.0f) {
            current = 1.0f;
        }
        mAnimator.setFloatValues(current, mScaleRatio);
        mAnimator.setDuration(mPressDuration);
        mAnimator.setInterpolator(XpeOneUiAnimUtils.RECOIL_PRESSED);
        mAnimator.start();
    }

    public void setRelease() {
        if (mIsPressed) {
            mIsPressed = false;
            if (mAnimator.isRunning()) {
                mAnimator.cancel();
            }
            float current = (Float) mAnimator.getAnimatedValue();
            if (current == 0.0f) {
                current = mScaleRatio;
            }
            mAnimator.setFloatValues(current, 1.0f);
            mAnimator.setDuration(mReleaseDuration);
            mAnimator.setInterpolator(XpeOneUiAnimUtils.RECOIL_RELEASED);
            mAnimator.start();
        }
    }

    public void setScaleOnlyChildren(boolean enable) {
        mIsScaleOnlyChildren = enable && (mTarget instanceof ViewGroup);
    }
}
