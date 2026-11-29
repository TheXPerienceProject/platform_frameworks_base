/*
 * SPDX-FileCopyrightText: 2026 The XPerience Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.lockscreen

import android.app.smartspace.SmartspaceAction
import android.app.smartspace.SmartspaceTarget
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.UserHandle
import android.view.View
import com.android.internal.util.android.OmniJawsClient
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.plugins.keyguard.data.model.WeatherData
import com.android.systemui.plugins.keyguard.data.model.WeatherData.WeatherStateIcon
import kotlin.math.roundToInt

/**
 * Shared adapter converting [OmniJawsClient.WeatherInfo] snapshots into SystemUI [WeatherData]
 * and synthetic [SmartspaceTarget.FEATURE_WEATHER] targets for Smartspace / normal lockscreen views.
 */
internal object OmniJawsWeatherHelper {

    private const val MAX_ICON_PX = 96

    fun toWeatherData(
        info: OmniJawsClient.WeatherInfo,
        client: OmniJawsClient,
        activityStarter: ActivityStarter,
    ): WeatherData? {
        val tempInt = info.temp?.trim()?.toFloatOrNull()?.roundToInt() ?: return null
        val desc = info.condition?.takeIf { it.isNotBlank() } ?: info.city.orEmpty()
        val isCelsius = info.tempUnits?.endsWith("C") != false
        val clickAction: (View) -> Unit = {
            val intent = client.getWeatherActivityIntent() ?: client.getSettingsIntent()
            if (intent != null) {
                activityStarter.postStartActivityDismissingKeyguard(intent, 0)
            }
        }
        return WeatherData(
            description = desc,
            state = mapCondition(info.conditionCode),
            useCelsius = isCelsius,
            temperature = tempInt,
            touchAction = clickAction,
        )
    }

    fun buildSmartspaceTarget(
        context: Context,
        userHandle: UserHandle,
        client: OmniJawsClient,
        info: OmniJawsClient.WeatherInfo,
        weatherData: WeatherData,
    ): SmartspaceTarget {
        val unit = if (weatherData.useCelsius) "C" else "F"
        val tempText = "${weatherData.temperature}°$unit"
        val contentDesc =
            if (weatherData.description.isNotBlank()) "${weatherData.description}, $tempText"
            else tempText

        val iconBitmap = drawableToBitmap(client.getWeatherConditionImage(info.conditionCode))
        val actionBuilder =
            SmartspaceAction.Builder("omnijaws_weather_action", tempText)
                .setContentDescription(contentDesc)
        if (iconBitmap != null) {
            actionBuilder.setIcon(Icon.createWithBitmap(iconBitmap))
        }
        (client.getWeatherActivityIntent() ?: client.getSettingsIntent())?.let { intent ->
            actionBuilder.setIntent(intent)
        }
        val extras =
            Bundle().apply {
                putString(WeatherData.DESCRIPTION_KEY, weatherData.description)
                putInt(WeatherData.STATE_KEY, weatherData.state.id)
                putBoolean(WeatherData.USE_CELSIUS_KEY, weatherData.useCelsius)
                putInt(WeatherData.TEMPERATURE_KEY, weatherData.temperature)
            }
        actionBuilder.setExtras(extras)

        return SmartspaceTarget.Builder(
                "omnijaws_weather",
                ComponentName(context, LockscreenSmartspaceController::class.java),
                userHandle,
            )
            .setFeatureType(SmartspaceTarget.FEATURE_WEATHER)
            .setHeaderAction(actionBuilder.build())
            .build()
    }

    fun mapCondition(code: Int): WeatherStateIcon {
        return when (code) {
            32, 36 -> WeatherStateIcon.SUNNY
            31 -> WeatherStateIcon.CLEAR_NIGHT
            34 -> WeatherStateIcon.MOSTLY_SUNNY
            33 -> WeatherStateIcon.MOSTLY_CLEAR_NIGHT
            28, 30 -> WeatherStateIcon.PARTLY_CLOUDY
            27, 29 -> WeatherStateIcon.PARTLY_CLOUDY_NIGHT
            26, 44 -> WeatherStateIcon.CLOUDY
            in 19..22 -> WeatherStateIcon.HAZE_FOG_DUST_SMOKE
            9 -> WeatherStateIcon.DRIZZLE
            12, 40 -> WeatherStateIcon.HEAVY_RAIN
            11, 39, 45 -> WeatherStateIcon.SHOWERS_RAIN
            3, 4, 37, 38, 47 -> WeatherStateIcon.STRONG_TSTORMS
            in 13..16, in 41..43, 46 -> WeatherStateIcon.SNOW_SHOWERS_SNOW
            in 5..8, 10, 17, 18, 35 -> WeatherStateIcon.SLEET_HAIL
            0 -> WeatherStateIcon.TORNADO
            1, 2 -> WeatherStateIcon.TROPICAL_STORM_HURRICANE
            23, 24 -> WeatherStateIcon.WINDY_BREEZY
            else -> WeatherStateIcon.UNKNOWN_ICON
        }
    }

    private fun drawableToBitmap(drawable: Drawable?): Bitmap? {
        if (drawable == null) return null
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val bmp = drawable.bitmap
            if (bmp.width <= MAX_ICON_PX && bmp.height <= MAX_ICON_PX) {
                return bmp
            }
            return Bitmap.createScaledBitmap(bmp, MAX_ICON_PX, MAX_ICON_PX, true)
        }
        val w = drawable.intrinsicWidth.coerceIn(24, MAX_ICON_PX)
        val h = drawable.intrinsicHeight.coerceIn(24, MAX_ICON_PX)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(canvas)
        return bmp
    }
}
