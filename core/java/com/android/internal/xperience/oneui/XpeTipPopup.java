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

import android.annotation.ColorInt;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.ScaleAnimation;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

/**
 * Samsung One UI 9 elastic TipPopup balloon with scale+bounce entrance animation.
 * Ported natively from {@code dev.oneuiproject.oneui.widget.TipPopup}.
 *
 * @hide
 */
public class XpeTipPopup {

    public static final int DIRECTION_TOP_LEFT = 0;
    public static final int DIRECTION_TOP_RIGHT = 1;
    public static final int DIRECTION_BOTTOM_LEFT = 2;
    public static final int DIRECTION_BOTTOM_RIGHT = 3;

    private static final long DURATION_ENTER = 500L;
    private static final long DURATION_BOUNCE_SCALE_1 = 250L;
    private static final long DURATION_BOUNCE_SCALE_2 = 250L;
    private static final long OFFSET_BOUNCE_SCALE = 1500L;

    private final Context mContext;
    private final View mAnchor;
    private final PopupWindow mPopupWindow;
    private final LinearLayout mContainer;
    private final TextView mMessageView;
    private int mDirection = DIRECTION_BOTTOM_LEFT;
    private long mAutoDismissMs = 5000L;

    public XpeTipPopup(@NonNull View anchor) {
        mAnchor = anchor;
        mContext = anchor.getContext();
        float density = mContext.getResources().getDisplayMetrics().density;

        mContainer = new LinearLayout(mContext);
        mContainer.setOrientation(LinearLayout.VERTICAL);
        int padH = Math.round(18 * density);
        int padV = Math.round(12 * density);
        mContainer.setPadding(padH, padV, padH, padV);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(22 * density);
        bg.setColor(resolveAccentColor(mContext));
        mContainer.setBackground(bg);
        mContainer.setElevation(8 * density);

        mMessageView = new TextView(mContext);
        mMessageView.setTextColor(Color.WHITE);
        mMessageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        mContainer.addView(mMessageView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mPopupWindow = new PopupWindow(mContainer,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                false);
        mPopupWindow.setOutsideTouchable(true);
        mPopupWindow.setTouchable(true);
        mContainer.setOnClickListener(v -> dismiss());
    }

    private static int resolveAccentColor(Context context) {
        TypedValue tv = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.colorAccent, tv, true)) {
            return tv.data;
        }
        final boolean dark = (context.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        return context.getResources().getColor(
                dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600,
                context.getTheme());
    }

    public XpeTipPopup setMessage(@NonNull CharSequence message) {
        mMessageView.setText(message);
        return this;
    }

    public XpeTipPopup setBackgroundColor(@ColorInt int color) {
        if (mContainer.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) mContainer.getBackground()).setColor(color);
        }
        return this;
    }

    public XpeTipPopup setTextColor(@ColorInt int color) {
        mMessageView.setTextColor(color);
        return this;
    }

    public XpeTipPopup setAutoDismissDuration(long durationMs) {
        mAutoDismissMs = durationMs;
        return this;
    }

    public void show(int direction) {
        mDirection = direction;
        if (!mAnchor.isAttachedToWindow()) {
            return;
        }
        mContainer.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int[] loc = new int[2];
        mAnchor.getLocationInWindow(loc);

        int x = loc[0];
        int y = (direction == DIRECTION_TOP_LEFT || direction == DIRECTION_TOP_RIGHT)
                ? loc[1] - mContainer.getMeasuredHeight()
                : loc[1] + mAnchor.getHeight();

        mPopupWindow.showAtLocation(mAnchor, Gravity.NO_GRAVITY, x, Math.max(0, y));
        animateEnter();
    }

    private void animateEnter() {
        float pivotX = (mDirection == DIRECTION_TOP_LEFT || mDirection == DIRECTION_BOTTOM_LEFT)
                ? 1.0f : 0.0f;
        float pivotY = (mDirection == DIRECTION_TOP_LEFT || mDirection == DIRECTION_TOP_RIGHT)
                ? 1.0f : 0.0f;

        ScaleAnimation scale = new ScaleAnimation(
                0.0f, 1.0f, 0.0f, 1.0f,
                Animation.RELATIVE_TO_SELF, pivotX,
                Animation.RELATIVE_TO_SELF, pivotY);
        scale.setInterpolator(XpeOneUiAnimUtils.ELASTIC_50);
        scale.setDuration(DURATION_ENTER);

        AlphaAnimation alpha = new AlphaAnimation(0.0f, 1.0f);
        alpha.setInterpolator(XpeOneUiAnimUtils.SINE_OUT_80);
        alpha.setDuration(200L);

        AnimationSet set = new AnimationSet(false);
        set.addAnimation(scale);
        set.addAnimation(alpha);
        set.setAnimationListener(new Animation.AnimationListener() {
            @Override public void onAnimationStart(Animation animation) {}
            @Override public void onAnimationRepeat(Animation animation) {}
            @Override
            public void onAnimationEnd(Animation animation) {
                scheduleDismiss();
                animateBounce(pivotX, pivotY);
            }
        });
        mContainer.startAnimation(set);
    }

    private void animateBounce(float pivotX, float pivotY) {
        if (!mPopupWindow.isShowing()) return;
        AnimationSet bounce = new AnimationSet(false);
        ScaleAnimation up = new ScaleAnimation(
                1.0f, 1.06f, 1.0f, 1.06f,
                Animation.RELATIVE_TO_SELF, pivotX,
                Animation.RELATIVE_TO_SELF, pivotY);
        up.setDuration(DURATION_BOUNCE_SCALE_1);
        up.setInterpolator(XpeOneUiAnimUtils.SINE_IN_OUT_70);

        ScaleAnimation down = new ScaleAnimation(
                1.0f, 0.943f, 1.0f, 0.943f,
                Animation.RELATIVE_TO_SELF, pivotX,
                Animation.RELATIVE_TO_SELF, pivotY);
        down.setStartOffset(DURATION_BOUNCE_SCALE_1);
        down.setDuration(DURATION_BOUNCE_SCALE_2);
        down.setInterpolator(XpeOneUiAnimUtils.SINE_IN_OUT_33);

        bounce.addAnimation(up);
        bounce.addAnimation(down);
        bounce.setStartOffset(OFFSET_BOUNCE_SCALE);
        mContainer.startAnimation(bounce);
    }

    private void scheduleDismiss() {
        if (mAutoDismissMs > 0) {
            mContainer.postDelayed(this::dismiss, mAutoDismissMs);
        }
    }

    public void dismiss() {
        if (mPopupWindow.isShowing()) {
            mContainer.clearAnimation();
            mPopupWindow.dismiss();
        }
    }
}
