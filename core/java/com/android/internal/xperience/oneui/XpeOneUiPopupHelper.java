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
import android.app.Activity;
import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;

import com.android.internal.R;

/**
 * Helper centralizing Samsung One UI 9 popup, dialog, bottom-sheet, toast, and tooltip
 * window animations, rounded outlines, and dialog button recoil hooks.
 *
 * @hide
 */
public final class XpeOneUiPopupHelper {

    private static final float POPUP_CORNER_RADIUS_DP = 24f;
    private static final float DIALOG_CORNER_RADIUS_DP = 26f;

    private XpeOneUiPopupHelper() {
    }

    private static boolean isDefaultPlatformPopupStyle(@NonNull Context context, int animStyle) {
        if (animStyle == -1 /* ANIMATION_STYLE_DEFAULT */
                || animStyle == 0
                || animStyle == R.style.Animation_PopupWindow
                || animStyle == R.style.Animation_DropDownUp
                || animStyle == R.style.Animation_DropDownDown) {
            return true;
        }
        try {
            String name = context.getResources().getResourceEntryName(animStyle);
            return "Animation.Material.Popup".equals(name)
                    || "Animation.PopupWindow.ActionMode".equals(name)
                    || "Animation.DeviceDefault.Popup".equals(name);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isDefaultPlatformDialogStyle(@NonNull Context context, int animStyle) {
        if (animStyle == 0 || animStyle == R.style.Animation_Dialog) {
            return true;
        }
        try {
            String name = context.getResources().getResourceEntryName(animStyle);
            return "Animation.Material.Dialog".equals(name)
                    || "Animation.DeviceDefault.Dialog".equals(name);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Resolves the animation style resource for {@link android.widget.PopupWindow}.
     */
    public static int resolvePopupAnimationStyle(
            @Nullable Context context, int currentAnimStyle, boolean aboveAnchor) {
        if (context == null || !XpeOneUiConfig.isPopupsEnabled(context)) {
            return currentAnimStyle;
        }
        if (isDefaultPlatformPopupStyle(context, currentAnimStyle)) {
            return aboveAnchor
                    ? R.style.Animation_XpeOneUi_PopupWindow_Bottom
                    : R.style.Animation_XpeOneUi_PopupWindow;
        }
        return currentAnimStyle;
    }

    /**
     * Applies One UI 9 rounded corners to default theme popup background containers.
     */
    public static void applyPopupCornerOutline(
            @Nullable Context context, @Nullable View backgroundView, boolean hasThemeBg) {
        if (context == null || backgroundView == null || !hasThemeBg
                || !XpeOneUiConfig.isPopupsEnabled(context)) {
            return;
        }
        final float radiusPx = POPUP_CORNER_RADIUS_DP * context.getResources().getDisplayMetrics().density;
        backgroundView.setClipToOutline(true);
        backgroundView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
    }

    private static boolean isExcludedDialogType(int windowType) {
        return windowType == WindowManager.LayoutParams.TYPE_INPUT_METHOD
                || windowType == WindowManager.LayoutParams.TYPE_VOICE_INTERACTION
                || windowType == WindowManager.LayoutParams.TYPE_WALLPAPER
                || windowType == WindowManager.LayoutParams.TYPE_PRESENTATION
                || windowType == WindowManager.LayoutParams.TYPE_TOAST
                || windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                || windowType == WindowManager.LayoutParams.TYPE_STATUS_BAR
                || windowType == WindowManager.LayoutParams.TYPE_NAVIGATION_BAR;
    }

    /**
     * Applies One UI 9 dialog / bottom-sheet animations and rounded window outline on {@link android.app.Dialog#show()}.
     */
    public static void applyDialogStyle(
            @Nullable Context context, @Nullable Window window, @NonNull WindowManager.LayoutParams lp) {
        if (context == null || isExcludedDialogType(lp.type)
                || !XpeOneUiConfig.isPopupsEnabled(context)) {
            return;
        }
        if (isDefaultPlatformDialogStyle(context, lp.windowAnimations)) {
            final boolean isBottomAnchored =
                    (lp.gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM;
            lp.windowAnimations = isBottomAnchored
                    ? R.style.Animation_XpeOneUi_BottomSheet
                    : R.style.Animation_XpeOneUi_Dialog;
        }
        if (window != null) {
            Drawable bg = window.getDecorView() != null ? window.getDecorView().getBackground() : null;
            if (bg instanceof GradientDrawable) {
                final float radiusPx = DIALOG_CORNER_RADIUS_DP
                        * context.getResources().getDisplayMetrics().density;
                ((GradientDrawable) bg.mutate()).setCornerRadius(radiusPx);
            }
            applyWindowBlur(context, window, lp);
        }
    }

    /**
     * Applies subtle One UI 9 frosted window blur only to modal dimmed dialogs when
     * cross-window blur is enabled on the device.
     */
    private static void applyWindowBlur(
            @NonNull Context context, @NonNull Window window, @NonNull WindowManager.LayoutParams lp) {
        if ((lp.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) == 0) {
            return;
        }
        final WindowManager wm = context.getSystemService(WindowManager.class);
        if (wm == null || !wm.isCrossWindowBlurEnabled()) {
            return;
        }
        lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
        final float density = context.getResources().getDisplayMetrics().density;
        lp.setBlurBehindRadius(Math.round(10f * density));
        window.setBackgroundBlurRadius(Math.round(18f * density));
    }

    /**
     * Applies One UI 9 bottom-sheet activity open/close transitions and subtle behind-window
     * frosted blur to translucent resolver/sheet activities.
     */
    public static void applyBottomSheetActivityStyle(@Nullable Activity activity) {
        if (activity == null || !XpeOneUiConfig.isPopupsEnabled(activity)) {
            return;
        }
        activity.overrideActivityTransition(
                Activity.OVERRIDE_TRANSITION_OPEN, R.anim.xpe_oneui_bottom_sheet_enter, 0);
        activity.overrideActivityTransition(
                Activity.OVERRIDE_TRANSITION_CLOSE, 0, R.anim.xpe_oneui_bottom_sheet_exit);
        final Window window = activity.getWindow();
        if (window != null) {
            final WindowManager.LayoutParams lp = window.getAttributes();
            final WindowManager wm = activity.getSystemService(WindowManager.class);
            if (wm != null && wm.isCrossWindowBlurEnabled()) {
                final float density = activity.getResources().getDisplayMetrics().density;
                lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                lp.setBlurBehindRadius(Math.round(12f * density));
                window.setAttributes(lp);
            }
        }
    }

    /**
     * Resolves Toast window animations when One UI popup/overlay design is active.
     */
    public static int resolveToastAnimation(@Nullable Context context, int fallbackAnim) {
        if (context != null && XpeOneUiConfig.isPopupsEnabled(context)) {
            return R.style.Animation_XpeOneUi_Toast;
        }
        return fallbackAnim;
    }

    /**
     * Resolves Tooltip window animations when One UI popup/overlay design is active.
     */
    public static int resolveTooltipAnimation(@Nullable Context context, int fallbackAnim) {
        if (context != null && XpeOneUiConfig.isPopupsEnabled(context)) {
            return R.style.Animation_XpeOneUi_Tooltip;
        }
        return fallbackAnim;
    }

    /**
     * Attaches One UI Recoil press/release scale animation to a View (e.g., dialog buttons or cards).
     */
    public static void attachRecoil(@Nullable View view, float scaleRatio) {
        if (view == null) return;
        final Context ctx = view.getContext();
        final XpeRecoilAnimator.Holder holder = new XpeRecoilAnimator.Holder(ctx, scaleRatio);
        view.setOnTouchListener((v, event) -> {
            if (XpeOneUiConfig.isRecoilEnabled(ctx)) {
                holder.onTouchEvent(v, event);
            }
            return false;
        });
    }

    /**
     * Attaches Recoil without replacing an existing {@link View.OnTouchListener} by invoking
     * the helper directly from a dispatchTouchEvent / onTouchEvent hook.
     */
    public static XpeRecoilAnimator.Holder createRecoilHolder(@NonNull Context context, float scaleRatio) {
        return new XpeRecoilAnimator.Holder(context, scaleRatio);
    }

    public static void dispatchRecoilTouch(
            @Nullable XpeRecoilAnimator.Holder holder, @NonNull View view, @NonNull MotionEvent event) {
        if (holder != null && view != null && event != null) {
            holder.onTouchEvent(view, event);
        }
    }
}
