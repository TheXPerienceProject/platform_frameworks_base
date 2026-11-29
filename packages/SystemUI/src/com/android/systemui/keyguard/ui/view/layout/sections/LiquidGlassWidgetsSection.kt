/*
 * SPDX-FileCopyrightText: 2026 The XPerience Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.ui.view.layout.sections

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.Settings
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.Immutable
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.constraintlayout.widget.ConstraintSet.BOTTOM
import androidx.constraintlayout.widget.ConstraintSet.END
import androidx.constraintlayout.widget.ConstraintSet.PARENT_ID
import androidx.constraintlayout.widget.ConstraintSet.START
import androidx.constraintlayout.widget.ConstraintSet.TOP
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.internal.util.android.OmniJawsClient
import com.android.keyguard.KeyguardUpdateMonitor
import com.android.keyguard.KeyguardUpdateMonitorCallback
import com.android.systemui.axdynamicbar.ui.AxDynamicBarChipViewModel
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.keyguard.domain.interactor.KeyguardInteractor
import com.android.systemui.keyguard.shared.model.KeyguardSection
import com.android.systemui.keyguard.ui.viewmodel.KeyguardClockViewModel
import com.android.systemui.lifecycle.repeatWhenAttached
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.plugins.keyguard.data.model.WeatherData
import com.android.systemui.plugins.keyguard.ui.clocks.ClockViewIds
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.statusbar.policy.BatteryController
import com.android.systemui.statusbar.policy.NextAlarmController
import com.android.systemui.statusbar.policy.ZenModeController
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

@Immutable
data class LiquidGlassWidgetsUiState(
    val enabled: Boolean = true,
    val batteryLevel: Int = 100,
    val batteryIconRes: Int = R.drawable.vd_battery_saver,
    val batterySubLabel: String = "",
    val rightIconRes: Int = R.drawable.ic_alarm,
    val rightTitle: String = "",
    val rightSubtitle: String = "",
)

/**
 * Lightweight Liquid Glass lockscreen widgets card (Battery bar + Focus / Next Alarm / Status).
 *
 * Designed for low overhead on SM8350 and mid-tier SoCs:
 * - Supports both legacy KeyguardBlueprint views and SceneContainer / DualShade Compose lockscreen.
 * - Pure Views / Compose gradients & strokes (no per-frame RenderEffect/blur passes).
 * - Automatically hides when notifications shrink the large clock, during AOD, or when
 *   AxDynamicBar expands on lockscreen.
 */
@SysUISingleton
class LiquidGlassWidgetsSection
@Inject
constructor(
    @ShadeDisplayAware private val context: Context,
    private val keyguardClockViewModel: KeyguardClockViewModel,
    private val keyguardInteractor: KeyguardInteractor,
    private val axDynamicBarChipViewModel: AxDynamicBarChipViewModel,
    private val batteryController: BatteryController,
    private val nextAlarmController: NextAlarmController,
    private val zenModeController: ZenModeController,
    private val keyguardUpdateMonitor: KeyguardUpdateMonitor,
    private val activityStarter: ActivityStarter,
    @Application private val applicationScope: CoroutineScope,
    @Background private val bgDispatcher: CoroutineDispatcher,
    @Main private val mainDispatcher: CoroutineDispatcher,
) : KeyguardSection() {

    private val widgetsViewId = R.id.xpe_liquid_glass_widgets
    private val widgetsEnabledFlow = MutableStateFlow(true)
    private val _uiState = MutableStateFlow(LiquidGlassWidgetsUiState())
    val uiState: StateFlow<LiquidGlassWidgetsUiState> = _uiState.asStateFlow()

    val sceneVisibilityAlpha: Flow<Float> =
        combine(
            widgetsEnabledFlow,
            keyguardClockViewModel.currentClock,
            keyguardInteractor.dozeAmount,
            axDynamicBarChipViewModel.isKeyguardExpanded,
        ) { enabled, currentClock, doze, axExpanded ->
            computeVisibilityAlpha(
                enabled = enabled,
                isLiquidGlassClock = currentClock?.config?.id == LIQUID_GLASS_CLOCK_ID,
                isLargeClockVisible = true,
                doze = doze,
                axExpanded = axExpanded,
            )
        }

    private var callbackRefCount = 0
    private var legacyBound = false
    private var visibilityHandle: DisposableHandle? = null
    private var settingsObserver: ContentObserver? = null
    private var batteryReceiver: BroadcastReceiver? = null
    private var batteryCallback: BatteryController.BatteryStateChangeCallback? = null
    private var alarmCallback: NextAlarmController.NextAlarmChangeCallback? = null
    private var zenCallback: ZenModeController.Callback? = null
    private var updateMonitorCallback: KeyguardUpdateMonitorCallback? = null
    private val omniJawsClient by lazy { OmniJawsClient(context) }
    private var omniObserver: OmniJawsClient.OmniJawsObserver? = null
    private var omniQueryJob: Job? = null

    private var rootCard: LinearLayout? = null
    private var battIconView: ImageView? = null
    private var battPctView: TextView? = null
    private var battSubView: TextView? = null
    private var battFillView: View? = null
    private var battTrackView: FrameLayout? = null
    private var rightIconView: ImageView? = null
    private var rightTitleView: TextView? = null
    private var rightSubView: TextView? = null

    private var batteryLevel: Int = 100
    private var batteryPlugged: Boolean = false
    private var batteryCharging: Boolean = false
    private var batteryTempC: Float? = null
    private var batteryEstimate: String? = null
    private var nextAlarmInfo: AlarmManager.AlarmClockInfo? = null
    private var zenMode: Int = Settings.Global.ZEN_MODE_OFF
    private var smartspaceWeatherData: WeatherData? = null
    private var omniWeatherData: WeatherData? = null

    override fun addViews(constraintLayout: ConstraintLayout) {
        if (constraintLayout.findViewById<View>(widgetsViewId) != null) return
        val card = buildGlassWidgetCard(constraintLayout.context).apply {
            id = widgetsViewId
            visibility = View.GONE
        }
        rootCard = card
        constraintLayout.addView(card)
    }

    override fun bindData(constraintLayout: ConstraintLayout) {
        val card = constraintLayout.findViewById<LinearLayout>(widgetsViewId) ?: return
        rootCard = card
        visibilityHandle?.dispose()
        visibilityHandle = null
        if (!legacyBound) {
            legacyBound = true
            acquireCallbacks()
        } else {
            publishUiState()
        }

        visibilityHandle = card.repeatWhenAttached {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    combine(
                        widgetsEnabledFlow,
                        keyguardClockViewModel.currentClock,
                        keyguardClockViewModel.isLargeClockVisible,
                        keyguardInteractor.dozeAmount,
                        axDynamicBarChipViewModel.isKeyguardExpanded,
                    ) { enabled, currentClock, largeClock, doze, axExpanded ->
                        computeVisibilityAlpha(
                            enabled = enabled,
                            isLiquidGlassClock =
                                currentClock?.config?.id == LIQUID_GLASS_CLOCK_ID,
                            isLargeClockVisible = largeClock,
                            doze = doze,
                            axExpanded = axExpanded,
                        )
                    }.collect { targetAlpha ->
                        if (targetAlpha <= 0.01f) {
                            if (card.visibility != View.GONE) {
                                card.visibility = View.GONE
                            }
                        } else {
                            if (card.visibility != View.VISIBLE) {
                                card.visibility = View.VISIBLE
                                publishUiState()
                            }
                            card.alpha = targetAlpha
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    fun acquireCallbacks() {
        callbackRefCount++
        if (callbackRefCount > 1) {
            refreshEnabledSetting()
            publishUiState()
            return
        }

        refreshEnabledSetting()
        registerSettingsObserver()

        val battCb = object : BatteryController.BatteryStateChangeCallback {
            override fun onBatteryLevelChanged(level: Int, pluggedIn: Boolean, charging: Boolean) {
                batteryLevel = level.coerceIn(0, 100)
                batteryPlugged = pluggedIn
                batteryCharging = charging
                batteryController.getEstimatedTimeRemainingString { estimate ->
                    batteryEstimate = estimate
                    publishUiState()
                }
                publishUiState()
            }

            override fun onPowerSaveChanged(isPowerSave: Boolean) {
                publishUiState()
            }
        }
        batteryCallback = battCb
        batteryController.addCallback(battCb)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                intent ?: return
                val tempTenths =
                    intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                if (tempTenths != Int.MIN_VALUE) {
                    batteryTempC = tempTenths / 10f
                    publishUiState()
                }
            }
        }
        batteryReceiver = receiver
        val sticky = context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.let { tempTenths ->
            if (tempTenths != Int.MIN_VALUE) batteryTempC = tempTenths / 10f
        }
        sticky?.let {
            val lvl = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scl = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val plugged = it.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val status = it.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            if (lvl >= 0) {
                batteryLevel = ((lvl * 100f) / scl).roundToInt().coerceIn(0, 100)
                batteryPlugged = plugged
                batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
            }
        }

        val alCb = NextAlarmController.NextAlarmChangeCallback { nextAlarm ->
            nextAlarmInfo = nextAlarm
            publishUiState()
        }
        alarmCallback = alCb
        nextAlarmController.addCallback(alCb)

        val zCb = object : ZenModeController.Callback {
            override fun onZenChanged(zen: Int) {
                zenMode = zen
                publishUiState()
            }
        }
        zenCallback = zCb
        zenModeController.addCallback(zCb)
        zenMode = zenModeController.zen

        val monCb = object : KeyguardUpdateMonitorCallback() {
            override fun onWeatherDataChanged(data: WeatherData) {
                smartspaceWeatherData = data
                publishUiState()
            }
        }
        updateMonitorCallback = monCb
        keyguardUpdateMonitor.registerCallback(monCb)
        smartspaceWeatherData = keyguardUpdateMonitor.lastWeatherData

        val ojCb = object : OmniJawsClient.OmniJawsObserver {
            override fun weatherUpdated() {
                refreshOmniWeather()
            }

            override fun weatherError(errorReason: Int) {
                if (errorReason == OmniJawsClient.EXTRA_ERROR_DISABLED) {
                    applicationScope.launch(context = mainDispatcher) {
                        omniQueryJob?.cancel()
                        omniWeatherData = null
                        publishUiState()
                    }
                }
            }
        }
        omniObserver = ojCb
        omniJawsClient.addObserver(ojCb)
        refreshOmniWeather()

        publishUiState()
    }

    @Synchronized
    fun releaseCallbacks() {
        if (callbackRefCount <= 0) return
        callbackRefCount--
        if (callbackRefCount == 0) {
            unregisterListeners()
        }
    }

    fun openBatterySettings() {
        activityStarter.postStartActivityDismissingKeyguard(
            Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
            0,
        )
    }

    fun openRightSlotTarget() {
        val weatherAction = activeWeather()?.touchAction
        if (zenMode == Settings.Global.ZEN_MODE_OFF && weatherAction != null) {
            weatherAction.invoke(rootCard ?: View(context))
            return
        }
        activityStarter.postStartActivityDismissingKeyguard(
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            0,
        )
    }

    override fun applyConstraints(constraintSet: ConstraintSet) {
        val density = context.resources.displayMetrics.density
        val sideMargin = (24f * density).roundToInt()
        val topGap = (14f * density).roundToInt()
        val bottomGap = (16f * density).roundToInt()
        val maxCardW = (324f * density).roundToInt()

        constraintSet.apply {
            constrainWidth(widgetsViewId, ConstraintSet.MATCH_CONSTRAINT)
            constrainHeight(widgetsViewId, ConstraintSet.WRAP_CONTENT)
            constrainMaxWidth(widgetsViewId, maxCardW)

            connect(widgetsViewId, START, PARENT_ID, START, sideMargin)
            connect(widgetsViewId, END, PARENT_ID, END, sideMargin)
            connect(
                widgetsViewId,
                TOP,
                ClockViewIds.LOCKSCREEN_CLOCK_VIEW_LARGE,
                BOTTOM,
                topGap,
            )
            connect(
                widgetsViewId,
                BOTTOM,
                R.id.device_entry_icon_view,
                TOP,
                bottomGap,
            )
            setVerticalBias(widgetsViewId, 0.25f)
            setVisibilityMode(widgetsViewId, ConstraintSet.VISIBILITY_MODE_IGNORE)
        }
    }

    override fun removeViews(constraintLayout: ConstraintLayout) {
        visibilityHandle?.dispose()
        visibilityHandle = null
        if (legacyBound) {
            legacyBound = false
            releaseCallbacks()
        }
        constraintLayout.removeView(widgetsViewId)
        rootCard = null
        battIconView = null
        battPctView = null
        battSubView = null
        battFillView = null
        battTrackView = null
        rightIconView = null
        rightTitleView = null
        rightSubView = null
    }

    private fun unregisterListeners() {
        settingsObserver?.let {
            context.contentResolver.unregisterContentObserver(it)
            settingsObserver = null
        }
        batteryReceiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (_: IllegalArgumentException) {
            }
            batteryReceiver = null
        }
        batteryCallback?.let {
            batteryController.removeCallback(it)
            batteryCallback = null
        }
        alarmCallback?.let {
            nextAlarmController.removeCallback(it)
            alarmCallback = null
        }
        zenCallback?.let {
            zenModeController.removeCallback(it)
            zenCallback = null
        }
        updateMonitorCallback?.let {
            keyguardUpdateMonitor.removeCallback(it)
            updateMonitorCallback = null
        }
        omniQueryJob?.cancel()
        omniQueryJob = null
        omniObserver?.let {
            omniJawsClient.removeObserver(it)
            omniObserver = null
        }
    }

    private fun registerSettingsObserver() {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                refreshEnabledSetting()
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(SETTING_WIDGETS_ENABLED),
            false,
            observer,
        )
        settingsObserver = observer
    }

    private fun refreshEnabledSetting() {
        widgetsEnabledFlow.value =
            Settings.System.getIntForUser(
                context.contentResolver,
                SETTING_WIDGETS_ENABLED,
                1,
                UserHandle.USER_CURRENT,
            ) == 1
        publishUiState()
    }

    private fun buildGlassWidgetCard(ctx: Context): LinearLayout {
        val density = ctx.resources.displayMetrics.density
        val padH = (16f * density).roundToInt()
        val padV = (11f * density).roundToInt()

        val bg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x32FFFFFF, 0x1AFFFFFF),
        ).apply {
            cornerRadius = 22f * density
            setStroke((1.1f * density).roundToInt().coerceAtLeast(1), 0x58FFFFFF)
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            setPadding(padH, padV, padH, padV)
            clipChildren = false
            clipToPadding = false
        }

        // Left slot: Battery % + Device/Charging label + Pill progress bar
        val leftSlot = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setOnClickListener { openBatterySettings() }
        }

        val battRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val bIcon = ImageView(ctx).apply {
            setImageResource(R.drawable.vd_battery_saver)
            setColorFilter(Color.WHITE)
        }
        val iconSize = (15f * density).roundToInt()
        battRow.addView(bIcon, LinearLayout.LayoutParams(iconSize, iconSize).apply {
            marginEnd = (5f * density).roundToInt()
        })

        val bPct = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
        }
        battRow.addView(bPct)
        leftSlot.addView(battRow)

        val bSub = TextView(ctx).apply {
            setTextColor(0xCCFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        leftSlot.addView(bSub, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = (1f * density).roundToInt()
        })

        val trackBg = GradientDrawable().apply {
            setColor(0x36FFFFFF)
            cornerRadius = 3f * density
        }
        val fillBg = GradientDrawable().apply {
            setColor(0xEBFFFFFF.toInt())
            cornerRadius = 3f * density
        }
        val track = FrameLayout(ctx).apply {
            background = trackBg
        }
        val fill = View(ctx).apply {
            background = fillBg
        }
        track.addView(fill, FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))
        leftSlot.addView(track, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (5f * density).roundToInt().coerceAtLeast(4),
        ).apply {
            topMargin = (6f * density).roundToInt()
        })

        battIconView = bIcon
        battPctView = bPct
        battSubView = bSub
        battTrackView = track
        battFillView = fill

        card.addView(leftSlot, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f))

        // Vertical glass divider
        val divider = View(ctx).apply {
            setBackgroundColor(0x33FFFFFF)
        }
        card.addView(divider, LinearLayout.LayoutParams(
            (1f * density).roundToInt().coerceAtLeast(1),
            (36f * density).roundToInt(),
        ).apply {
            marginStart = (12f * density).roundToInt()
            marginEnd = (12f * density).roundToInt()
        })

        // Right slot: Focus / Next Alarm / Date & Battery Temperature
        val rightSlot = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setOnClickListener { openRightSlotTarget() }
        }

        val rightRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val rIcon = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_alarm)
            setColorFilter(Color.WHITE)
        }
        rightRow.addView(rIcon, LinearLayout.LayoutParams(iconSize, iconSize).apply {
            marginEnd = (5f * density).roundToInt()
        })
        val rTitle = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        rightRow.addView(rTitle)
        rightSlot.addView(rightRow)

        val rSub = TextView(ctx).apply {
            setTextColor(0xCCFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        rightSlot.addView(rSub, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = (2f * density).roundToInt()
        })

        rightIconView = rIcon
        rightTitleView = rTitle
        rightSubView = rSub

        card.addView(rightSlot, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.05f))

        track.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if ((right - left) != (oldRight - oldLeft)) {
                updateBatteryFillWidth()
            }
        }

        return card
    }

    private fun computeVisibilityAlpha(
        enabled: Boolean,
        isLiquidGlassClock: Boolean,
        isLargeClockVisible: Boolean,
        doze: Float,
        axExpanded: Boolean,
    ): Float {
        return if (!enabled || !isLiquidGlassClock || !isLargeClockVisible || axExpanded ||
            doze >= 0.35f) {
            0f
        } else {
            (1f - (doze / 0.35f)).coerceIn(0f, 1f)
        }
    }

    private fun publishUiState() {
        val battIconRes =
            if (batteryCharging || batteryPlugged) {
                R.drawable.battery_unified_attr_charging
            } else {
                R.drawable.vd_battery_saver
            }
        val battSub = when {
            batteryCharging -> context.getString(R.string.liquid_glass_widget_charging)
            batteryPlugged -> context.getString(R.string.liquid_glass_widget_plugged)
            else -> Build.MODEL.ifBlank { context.getString(R.string.liquid_glass_widget_device) }
        }
        val weather = activeWeather()
        val battTempStr = batteryTempC?.let {
            context.getString(R.string.liquid_glass_widget_battery_temp, it.roundToInt())
        }
        val readyLabel = context.getString(R.string.liquid_glass_widget_ready)
        val alarmPattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        val alarmStr = nextAlarmInfo?.let {
            DateFormat.format(alarmPattern, Date(it.triggerTime)).toString()
        }

        val rightIconRes: Int
        val rightTitle: String
        val rightSub: String
        when {
            zenMode != Settings.Global.ZEN_MODE_OFF -> {
                rightIconRes = R.drawable.ic_qs_dnd_on
                rightTitle = context.getString(R.string.liquid_glass_widget_focus)
                rightSub = if (weather != null) {
                    val unit = if (weather.useCelsius) "C" else "F"
                    val cond = weather.description.trim()
                    if (cond.isNotEmpty()) "${weather.temperature}°$unit · $cond"
                    else "${weather.temperature}°$unit"
                } else {
                    listOfNotNull(alarmStr, battTempStr)
                        .joinToString(" · ")
                        .ifEmpty { readyLabel }
                }
            }
            weather != null -> {
                val unit = if (weather.useCelsius) "C" else "F"
                rightIconRes = mapWeatherIcon(weather.state)
                rightTitle = "${weather.temperature}°$unit"
                val cond = weather.description.trim()
                rightSub = listOfNotNull(cond.ifEmpty { null }, alarmStr)
                    .joinToString(" · ")
                    .ifEmpty { readyLabel }
            }
            alarmStr != null -> {
                rightIconRes = R.drawable.ic_alarm
                rightTitle = alarmStr
                rightSub = battTempStr ?: readyLabel
            }
            else -> {
                rightIconRes = R.drawable.vd_battery_saver
                val est = batteryEstimate?.takeIf { it.isNotBlank() }
                rightTitle = battTempStr ?: readyLabel
                rightSub = if (battTempStr != null) {
                    est ?: readyLabel
                } else {
                    est ?: (Build.MODEL.ifBlank { readyLabel })
                }
            }
        }

        val state = LiquidGlassWidgetsUiState(
            enabled = widgetsEnabledFlow.value,
            batteryLevel = batteryLevel,
            batteryIconRes = battIconRes,
            batterySubLabel = battSub,
            rightIconRes = rightIconRes,
            rightTitle = rightTitle,
            rightSubtitle = rightSub,
        )
        _uiState.value = state
        applyStateToLegacyViews(state)
    }

    private fun activeWeather(): WeatherData? = smartspaceWeatherData ?: omniWeatherData

    private fun refreshOmniWeather() {
        omniQueryJob?.cancel()
        omniQueryJob =
            applicationScope.launch(context = bgDispatcher) {
                val mapped =
                    try {
                        omniJawsClient.queryWeather()
                        omniJawsClient.getWeatherInfo()?.toWeatherData()
                    } catch (_: Exception) {
                        null
                    }
                withContext(mainDispatcher) {
                    omniWeatherData = mapped
                    publishUiState()
                }
            }
    }

    private fun OmniJawsClient.WeatherInfo.toWeatherData(): WeatherData? {
        val tempInt = temp?.trim()?.toFloatOrNull()?.roundToInt() ?: return null
        val desc = condition?.takeIf { it.isNotBlank() } ?: city.orEmpty()
        val isCelsius = tempUnits?.endsWith("C") != false
        val clickAction: (View) -> Unit = {
            val intent =
                omniJawsClient.getWeatherActivityIntent()
                    ?: omniJawsClient.getSettingsIntent()
            if (intent != null) {
                activityStarter.postStartActivityDismissingKeyguard(intent, 0)
            }
        }
        return WeatherData(
            description = desc,
            state = mapOmniJawsCondition(conditionCode),
            useCelsius = isCelsius,
            temperature = tempInt,
            touchAction = clickAction,
        )
    }

    private fun mapOmniJawsCondition(code: Int): WeatherData.WeatherStateIcon {
        return when (code) {
            32, 36 -> WeatherData.WeatherStateIcon.SUNNY
            31 -> WeatherData.WeatherStateIcon.CLEAR_NIGHT
            34 -> WeatherData.WeatherStateIcon.MOSTLY_SUNNY
            33 -> WeatherData.WeatherStateIcon.MOSTLY_CLEAR_NIGHT
            28, 30 -> WeatherData.WeatherStateIcon.PARTLY_CLOUDY
            27, 29 -> WeatherData.WeatherStateIcon.PARTLY_CLOUDY_NIGHT
            26, 44 -> WeatherData.WeatherStateIcon.CLOUDY
            in 19..22 -> WeatherData.WeatherStateIcon.HAZE_FOG_DUST_SMOKE
            9 -> WeatherData.WeatherStateIcon.DRIZZLE
            12, 40 -> WeatherData.WeatherStateIcon.HEAVY_RAIN
            11, 39, 45 -> WeatherData.WeatherStateIcon.SHOWERS_RAIN
            3, 4, 37, 38, 47 -> WeatherData.WeatherStateIcon.STRONG_TSTORMS
            in 13..16, in 41..43, 46 -> WeatherData.WeatherStateIcon.SNOW_SHOWERS_SNOW
            in 5..8, 10, 17, 18, 35 -> WeatherData.WeatherStateIcon.SLEET_HAIL
            0 -> WeatherData.WeatherStateIcon.TORNADO
            1, 2 -> WeatherData.WeatherStateIcon.TROPICAL_STORM_HURRICANE
            23, 24 -> WeatherData.WeatherStateIcon.WINDY_BREEZY
            else -> WeatherData.WeatherStateIcon.UNKNOWN_ICON
        }
    }

    private fun mapWeatherIcon(state: WeatherData.WeatherStateIcon): Int {
        return when (state) {
            WeatherData.WeatherStateIcon.SUNNY,
            WeatherData.WeatherStateIcon.CLEAR_NIGHT,
            WeatherData.WeatherStateIcon.MOSTLY_SUNNY,
            WeatherData.WeatherStateIcon.MOSTLY_CLEAR_NIGHT -> R.drawable.sun
            else -> R.drawable.cloud
        }
    }

    private fun applyStateToLegacyViews(state: LiquidGlassWidgetsUiState) {
        battPctView?.text = "${state.batteryLevel}%"
        battSubView?.text = state.batterySubLabel
        battIconView?.setImageResource(state.batteryIconRes)
        updateBatteryFillWidth()
        rightIconView?.setImageResource(state.rightIconRes)
        rightTitleView?.text = state.rightTitle
        rightSubView?.text = state.rightSubtitle
    }

    private fun updateBatteryFillWidth() {
        val track = battTrackView ?: return
        val fill = battFillView ?: return
        val w = track.width
        if (w <= 0) return
        val targetW = ((w * batteryLevel) / 100f).roundToInt().coerceIn((track.height), w)
        val lp = fill.layoutParams
        if (lp.width != targetW) {
            lp.width = targetW
            fill.layoutParams = lp
        }
    }

    companion object {
        private const val SETTING_WIDGETS_ENABLED = "xpe_liquid_glass_widgets"
        private const val LIQUID_GLASS_CLOCK_ID = "LiquidGlassClock"
    }
}
