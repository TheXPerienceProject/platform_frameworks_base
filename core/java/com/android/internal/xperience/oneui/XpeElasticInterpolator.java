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

/**
 * Samsung One UI elastic ease-out interpolator producing an overshoot and damped oscillation.
 * Ported natively from SESL9 {@code SeslElasticInterpolator}.
 *
 * @hide
 */
public class XpeElasticInterpolator implements Interpolator {

    private float mAmplitude;
    private float mPeriod;

    public XpeElasticInterpolator(float amplitude, float period) {
        mAmplitude = amplitude;
        mPeriod = period;
    }

    private float out(float t, float amplitude, float period) {
        if (t == 0f) {
            return 0f;
        }
        if (t >= 1f) {
            return 1f;
        }
        if (period == 0f) {
            period = 0.3f;
        }
        float s;
        if (amplitude == 0f || amplitude < 1f) {
            amplitude = 1f;
            s = period / 4f;
        } else {
            double p = period / (2.0 * Math.PI);
            s = (float) (Math.asin(1.0 / amplitude) * p);
        }
        return (float) (amplitude * Math.pow(2.0, -10.0 * t)
                * Math.sin((t - s) * (2.0 * Math.PI) / period) + 1.0);
    }

    public float getAmplitude() {
        return mAmplitude;
    }

    public float getPeriod() {
        return mPeriod;
    }

    public void setAmplitude(float amplitude) {
        mAmplitude = amplitude;
    }

    public void setPeriod(float period) {
        mPeriod = period;
    }

    @Override
    public float getInterpolation(float input) {
        return out(input, mAmplitude, mPeriod);
    }
}
