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

import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

/**
 * Samsung One UI 9 animation curves and timing constants.
 * Ported natively from SESL9 {@code SeslAnimationUtils} and {@code CachedInterpolatorFactory}.
 *
 * @hide
 */
public final class XpeOneUiAnimUtils {

    private XpeOneUiAnimUtils() {
    }

    public static final Interpolator LINEAR = new LinearInterpolator();

    /** Standard One UI symmetric ease-in-out curve (0.33, 0.0, 0.67, 1.0). */
    public static final Interpolator SINE_IN_OUT_33 =
            new PathInterpolator(0.33f, 0.0f, 0.67f, 1.0f);

    /** One UI ease-in-out 60% ratio (0.33, 0.0, 0.4, 1.0). */
    public static final Interpolator SINE_IN_OUT_60 =
            new PathInterpolator(0.33f, 0.0f, 0.4f, 1.0f);

    /** One UI ease-in-out 70% ratio (0.33, 0.0, 0.3, 1.0). */
    public static final Interpolator SINE_IN_OUT_70 =
            new PathInterpolator(0.33f, 0.0f, 0.3f, 1.0f);

    /** One UI ease-in-out 80% ratio (0.33, 0.0, 0.2, 1.0). */
    public static final Interpolator SINE_IN_OUT_80 =
            new PathInterpolator(0.33f, 0.0f, 0.2f, 1.0f);

    /** One UI ease-in-out 90% ratio (0.33, 0.0, 0.1, 1.0). */
    public static final Interpolator SINE_IN_OUT_90 =
            new PathInterpolator(0.33f, 0.0f, 0.1f, 1.0f);

    /** One UI ease-out 33% ratio (0.17, 0.17, 0.67, 1.0). */
    public static final Interpolator SINE_OUT_33 =
            new PathInterpolator(0.17f, 0.17f, 0.67f, 1.0f);

    /** One UI ease-out 70% ratio (0.17, 0.17, 0.3, 1.0). */
    public static final Interpolator SINE_OUT_70 =
            new PathInterpolator(0.17f, 0.17f, 0.3f, 1.0f);

    /** One UI ease-out 80% ratio (0.17, 0.17, 0.2, 1.0). */
    public static final Interpolator SINE_OUT_80 =
            new PathInterpolator(0.17f, 0.17f, 0.2f, 1.0f);

    /** Signature One UI fluid UI panel / recoil release curve (0.22, 0.25, 0.0, 1.0). */
    public static final Interpolator PATH_0_22_0_25_0_0_1_0 =
            new PathInterpolator(0.22f, 0.25f, 0.0f, 1.0f);

    /** One UI dialog exit / list popup curve (0.4, 0.0, 1.0, 1.0). */
    public static final Interpolator DIALOG_EXIT =
            new PathInterpolator(0.4f, 0.0f, 1.0f, 1.0f);

    /** Recoil press curve (linear compression). */
    public static final Interpolator RECOIL_PRESSED = LINEAR;

    /** Recoil release curve (smooth elastic deceleration). */
    public static final Interpolator RECOIL_RELEASED = PATH_0_22_0_25_0_0_1_0;

    /** Elastic interpolator with 40% tension. */
    public static final Interpolator ELASTIC_40 =
            new XpeElasticInterpolator(1.0f, 0.8f);

    /** Elastic interpolator with 50% tension. */
    public static final Interpolator ELASTIC_50 =
            new XpeElasticInterpolator(1.0f, 0.7f);

    /** Elastic interpolator used for TipPopup expansion (amplitude 1.0, period 1.3). */
    public static final Interpolator ELASTIC_POPUP =
            new XpeElasticInterpolator(1.0f, 1.3f);

    public static final long RECOIL_PRESS_DURATION_MS = 100L;
    public static final long RECOIL_RELEASE_DURATION_MS = 350L;
    public static final long POPUP_ENTER_DURATION_MS = 350L;
    public static final long POPUP_EXIT_DURATION_MS = 200L;
    public static final long DIALOG_ENTER_DURATION_MS = 300L;
    public static final long DIALOG_EXIT_DURATION_MS = 250L;
}
