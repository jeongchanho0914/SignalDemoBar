package com.chanho.signaldemobar.overlay

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.chanho.signaldemobar.engine.SystemStatusHelper
import com.chanho.signaldemobar.model.IconTint
import com.chanho.signaldemobar.model.NetworkType
import com.chanho.signaldemobar.model.SignalConfig
import com.chanho.signaldemobar.model.SignalMode
import com.chanho.signaldemobar.model.SignalPrefs
import kotlin.random.Random

class StatusBarOverlayService : AccessibilityService() {

    companion object {
        const val ACTION_REFRESH_OVERLAY = "com.chanho.signaldemobar.ACTION_REFRESH_OVERLAY"

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, StatusBarOverlayService::class.java).flattenToString()
            val shortExpected = "${context.packageName}/.${StatusBarOverlayService::class.java.simpleName}"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = splitter.next()
                if (component.equals(expected, ignoreCase = true) ||
                    component.equals(shortExpected, ignoreCase = true)
                ) {
                    return true
                }
            }
            return false
        }

        fun requestRefresh(context: Context) {
            context.sendBroadcast(Intent(ACTION_REFRESH_OVERLAY).setPackage(context.packageName))
        }
    }

    private var windowManager: WindowManager? = null
    private var connectivityManager: ConnectivityManager? = null
    private var overlayView: TransparentOneUiClusterView? = null
    private var prefs: SharedPreferences? = null

    private val handler = Handler(Looper.getMainLooper())
    private var currentConfig: SignalConfig = SignalConfig()
    private var displayedLevel: Int = 4
    private var arrowUpActive: Boolean = true
    private var arrowDownActive: Boolean = false
    private var isScreenInteractive: Boolean = true
    private var isShadeExpanded: Boolean = false
    private var isWifiConnected: Boolean = false
    private var ringerMode: Int = AudioManager.RINGER_MODE_NORMAL
    private var isPowerSaveMode: Boolean = false
    private var batteryPercent: Int = 50
    private var autoFgColor: Int = Color.parseColor("#F2ECE1")
    private var autoDimColor: Int = Color.parseColor("#52F2ECE1")
    private var lastSampleTimeMs: Long = 0L
    private val tmpBounds = Rect()

    private val sampleTintRunnable = Runnable {
        sampleStatusBarTint()
    }

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handler.post {
                if (!isWifiConnected) {
                    isWifiConnected = true
                    pushViewState()
                }
            }
        }

        override fun onLost(network: Network) {
            handler.post {
                val nowWifi = queryWifiConnected()
                if (nowWifi != isWifiConnected) {
                    isWifiConnected = nowWifi
                    pushViewState()
                }
            }
        }
    }

    private val autoSignalRunnable = object : Runnable {
        override fun run() {
            if (!currentConfig.isActive ||
                currentConfig.signalMode != SignalMode.AUTO ||
                !isScreenInteractive
            ) {
                return
            }

            val range = currentConfig.autoRange
            displayedLevel = pickNextRealisticLevel(displayedLevel, range.minLevel, range.maxLevel)
            arrowUpActive = Random.nextFloat() < 0.65f
            arrowDownActive = Random.nextFloat() < 0.75f
            pushViewState()

            val speed = currentConfig.autoSpeed
            val delay = Random.nextLong(speed.minDelayMs, speed.maxDelayMs + 1L)
            handler.postDelayed(this, delay)
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        syncOverlay()
    }

    private val refreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            syncOverlay()
        }
    }

    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    handler.removeCallbacks(autoSignalRunnable)
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                    refreshSystemStates()
                    syncOverlay()
                    scheduleTintSample(200L)
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    if (lvl >= 0) {
                        val nextPct = (lvl * 100) / scale
                        val oldDigits = batteryDigitBucket(batteryPercent)
                        val newDigits = batteryDigitBucket(nextPct)
                        batteryPercent = nextPct
                        if (oldDigits != newDigits) {
                            updateWindowPositionForBattery()
                        }
                    }
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION,
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,
                WifiManager.WIFI_STATE_CHANGED_ACTION,
                WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                    if (intent.action == WifiManager.WIFI_STATE_CHANGED_ACTION) {
                        val state = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                        if (state == WifiManager.WIFI_STATE_DISABLED || state == WifiManager.WIFI_STATE_DISABLING) {
                            isWifiConnected = false
                            pushViewState()
                            return
                        }
                    }
                    refreshSystemStates()
                    pushViewState()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        isScreenInteractive = pm?.isInteractive ?: true
        refreshSystemStates()

        try {
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            connectivityManager?.registerNetworkCallback(req, wifiCallback)
        } catch (_: Exception) {
        }

        prefs = getSharedPreferences(SignalPrefs.PREF_NAME, MODE_PRIVATE).apply {
            registerOnSharedPreferenceChangeListener(prefListener)
        }
        ContextCompat.registerReceiver(
            this,
            refreshReceiver,
            IntentFilter(ACTION_REFRESH_OVERLAY),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            this,
            systemStateReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            },
            ContextCompat.RECEIVER_EXPORTED
        )
        syncOverlay()
        scheduleTintSample(250L)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshSystemStates()
        syncOverlay()
        scheduleTintSample(250L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!currentConfig.isActive) return
        val type = event?.eventType ?: 0
        val pkg = event?.packageName?.toString()
        // Fast-path filter: only inspect content changes from SystemUI so normal apps use 0% CPU
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && pkg != "com.android.systemui") {
            return
        }
        val expanded = detectNotificationShadeExpanded(event)
        if (expanded != isShadeExpanded) {
            isShadeExpanded = expanded
            overlayView?.animateShadeOffset(if (expanded) getStatusBarHeightPx().toFloat() else 0f)
            scheduleTintSample(200L)
        } else if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            scheduleTintSample(350L)
        }
    }

    override fun onInterrupt() {
        handler.removeCallbacks(autoSignalRunnable)
        handler.removeCallbacks(sampleTintRunnable)
        removeOverlay()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(autoSignalRunnable)
        handler.removeCallbacks(sampleTintRunnable)
        try {
            connectivityManager?.unregisterNetworkCallback(wifiCallback)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(refreshReceiver)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(systemStateReceiver)
        } catch (_: Exception) {
        }
        prefs?.unregisterOnSharedPreferenceChangeListener(prefListener)
        SystemStatusHelper.setManagedIconsHidden(this, false)
        removeOverlay()
    }

    private fun refreshSystemStates() {
        isWifiConnected = queryWifiConnected()
        val am = getSystemService(AUDIO_SERVICE) as? AudioManager
        ringerMode = am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        isPowerSaveMode = pm?.isPowerSaveMode == true
        val bm = getSystemService(BATTERY_SERVICE) as? BatteryManager
        val cap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (cap in 0..100) {
            batteryPercent = cap
        }
    }

    private fun batteryDigitBucket(pct: Int): Int = when {
        pct >= 100 -> 3
        pct < 10 -> 1
        else -> 2
    }

    private fun updateWindowPositionForBattery() {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        try {
            wm.updateViewLayout(view, buildLayoutParams(currentConfig))
        } catch (_: Exception) {
        }
    }

    private fun queryWifiConnected(): Boolean {
        val cm = connectivityManager ?: return false
        return try {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } catch (_: Exception) {
            false
        }
    }

    private fun scheduleTintSample(delayMs: Long) {
        if (!currentConfig.isActive || !isScreenInteractive) return
        handler.removeCallbacks(sampleTintRunnable)
        val now = System.currentTimeMillis()
        val minWait = (1050L - (now - lastSampleTimeMs)).coerceAtLeast(delayMs)
        handler.postDelayed(sampleTintRunnable, minWait)
    }

    private fun sampleStatusBarTint() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (!currentConfig.isActive || !isScreenInteractive) return
        lastSampleTimeMs = System.currentTimeMillis()

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        val buffer = result.hardwareBuffer
                        try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace) ?: return
                            val swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                            hwBitmap.recycle()
                            if (swBitmap == null) return
                            try {
                                val statusH = getStatusBarHeightPx()
                                val sampleY = (if (isShadeExpanded) statusH + 10 else 10)
                                    .coerceIn(2, swBitmap.height - 1)
                                val sampleX = (swBitmap.width - 28).coerceIn(0, swBitmap.width - 1)
                                val pixel = swBitmap.getPixel(sampleX, sampleY)
                                val luminance = (0.299f * Color.red(pixel) +
                                    0.587f * Color.green(pixel) +
                                    0.114f * Color.blue(pixel)) / 255f
                                if (luminance > 0.60f) {
                                    autoFgColor = Color.parseColor("#1C1C1C")
                                    autoDimColor = Color.parseColor("#441C1C1C")
                                } else {
                                    autoFgColor = Color.parseColor("#F2ECE1")
                                    autoDimColor = Color.parseColor("#52F2ECE1")
                                }
                                pushViewState()
                            } finally {
                                swBitmap.recycle()
                            }
                        } catch (_: Exception) {
                        } finally {
                            buffer.close()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                    }
                }
            )
        } catch (_: Exception) {
        }
    }

    private fun detectNotificationShadeExpanded(event: AccessibilityEvent?): Boolean {
        val km = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isKeyguardLocked == true) return false

        val statusBarH = getStatusBarHeightPx()
        val triggerHeight = statusBarH + 12
        val winList = try {
            windows
        } catch (_: Exception) {
            null
        }

        if (winList != null) {
            for (win in winList) {
                if (win.type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                    win.getBoundsInScreen(tmpBounds)
                    if (tmpBounds.top <= 4 && tmpBounds.height() > triggerHeight) {
                        val pkg = try {
                            win.root?.packageName?.toString()
                        } catch (_: Exception) {
                            null
                        }
                        val title = win.title?.toString().orEmpty()
                        if (pkg == "com.android.systemui" ||
                            title.contains("알림", ignoreCase = true) ||
                            title.contains("빠른 설정", ignoreCase = true) ||
                            title.contains("Notification", ignoreCase = true) ||
                            title.contains("Shade", ignoreCase = true) ||
                            title.contains("Quick", ignoreCase = true)
                        ) {
                            return true
                        }
                    }
                }
            }
            return false
        }

        val pkg = event?.packageName?.toString()
        val cls = event?.className?.toString().orEmpty()
        if (pkg == "com.android.systemui" &&
            (cls.contains("Shade", ignoreCase = true) || cls.contains("Quick", ignoreCase = true))
        ) {
            return true
        }
        return false
    }

    private fun pushViewState() {
        val fg = if (currentConfig.iconTint == IconTint.DARK) {
            currentConfig.iconTint.color
        } else {
            autoFgColor
        }
        val dim = if (currentConfig.iconTint == IconTint.DARK) {
            currentConfig.iconTint.dimColor
        } else {
            autoDimColor
        }
        overlayView?.updateState(
            config = currentConfig,
            level = displayedLevel,
            upActive = arrowUpActive,
            downActive = arrowDownActive,
            wifiConnected = isWifiConnected,
            ringerMode = ringerMode,
            powerSave = isPowerSaveMode,
            fgColor = fg,
            dimColor = dim
        )
    }

    private fun syncOverlay() {
        val wm = windowManager ?: return
        val config = SignalPrefs.load(this)
        currentConfig = config
        handler.removeCallbacks(autoSignalRunnable)

        if (!config.isActive) {
            SystemStatusHelper.setManagedIconsHidden(this, false)
            removeOverlay()
            return
        }

        SystemStatusHelper.setManagedIconsHidden(this, true)
        refreshSystemStates()

        if (config.signalMode == SignalMode.FIXED) {
            displayedLevel = config.fixedLevel.coerceIn(1, 4)
            arrowUpActive = true
            arrowDownActive = true
        } else {
            displayedLevel = displayedLevel.coerceIn(
                config.autoRange.minLevel,
                config.autoRange.maxLevel
            )
        }

        val params = buildLayoutParams(config)
        val statusBarH = getStatusBarHeightPx()
        val existing = overlayView
        if (existing == null) {
            val view = TransparentOneUiClusterView(this).apply {
                setStatusBarHeight(statusBarH)
                animateShadeOffset(if (isShadeExpanded) statusBarH.toFloat() else 0f, immediate = true)
            }
            overlayView = view
            pushViewState()
            try {
                wm.addView(view, params)
            } catch (_: Exception) {
                overlayView = null
            }
            scheduleTintSample(150L)
        } else {
            existing.setStatusBarHeight(statusBarH)
            pushViewState()
            try {
                wm.updateViewLayout(existing, params)
            } catch (_: Exception) {
            }
        }

        if (config.signalMode == SignalMode.AUTO && isScreenInteractive) {
            val speed = config.autoSpeed
            val delay = Random.nextLong(speed.minDelayMs, speed.maxDelayMs + 1L)
            handler.postDelayed(autoSignalRunnable, delay)
        }
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        try {
            windowManager?.removeViewImmediate(view)
        } catch (_: Exception) {
        }
        overlayView = null
    }

    private fun buildLayoutParams(config: SignalConfig): WindowManager.LayoutParams {
        val statusBarHeightPx = getStatusBarHeightPx()
        // Anchored immediately to the left of the native battery percentage:
        // Dynamically adjusts for 1-digit (<10%), 2-digit (10-99%), and 3-digit (100%) width!
        val widthPx = dpToPx(110)
        val batteryExtraDp = when (batteryDigitBucket(batteryPercent)) {
            3 -> 7.0f
            1 -> -5.5f
            else -> 0f
        }
        val rightDp = (54.0f + batteryExtraDp + config.offsetRightDp.toFloat()).coerceIn(20f, 125f)

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        return WindowManager.LayoutParams(
            widthPx,
            statusBarHeightPx * 2,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dpToPxFloat(rightDp).toInt()
            y = config.offsetTopPx
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun getStatusBarHeightPx(): Int {
        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        if (resId > 0) {
            val h = resources.getDimensionPixelSize(resId)
            if (h > 0) return h
        }
        return dpToPx(24)
    }

    private fun dpToPx(dp: Int): Int = dpToPxFloat(dp.toFloat()).toInt()

    private fun dpToPxFloat(dp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            resources.displayMetrics
        )
    }

    private fun pickNextRealisticLevel(current: Int, minLvl: Int, maxLvl: Int): Int {
        if (minLvl >= maxLvl) return maxLvl
        val roll = Random.nextFloat()
        val candidate = when {
            roll < 0.45f -> (current + 1).coerceAtMost(maxLvl)
            roll < 0.85f -> (current - 1).coerceAtLeast(minLvl)
            else -> Random.nextInt(minLvl, maxLvl + 1)
        }
        return if (candidate == current && maxLvl > minLvl) {
            if (current < maxLvl) current + 1 else current - 1
        } else {
            candidate
        }
    }
}

/**
 * 100% transparent Samsung One UI 6.1 right-side status icon cluster anchored directly to the left
 * of the battery percentage:
 *   [PowerSaver?] [Mute/Vibrate?] [Wi-Fi?] [5G/LTE + 4-bar Signal]  (-> native [89% 🔋])
 * Zero background box, zero color mismatch, instant sync with Wi-Fi / Mute / PowerSaver.
 */
private class TransparentOneUiClusterView(context: Context) : View(context) {
    private var config: SignalConfig = SignalConfig()
    private var level: Int = 4
    private var upActive: Boolean = true
    private var downActive: Boolean = false
    private var wifiConnected: Boolean = false
    private var ringerMode: Int = AudioManager.RINGER_MODE_NORMAL
    private var powerSave: Boolean = false
    private var fgColor: Int = Color.parseColor("#F2ECE1")
    private var dimColor: Int = Color.parseColor("#52F2ECE1")
    private var statusBarHeightPx: Float = 66f
    private var shadeOffsetY: Float = 0f
    private var shadeAnimator: ValueAnimator? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val clearStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val path = Path()

    fun setStatusBarHeight(heightPx: Int) {
        statusBarHeightPx = heightPx.toFloat().coerceAtLeast(24f)
    }

    fun animateShadeOffset(targetY: Float, immediate: Boolean = false) {
        shadeAnimator?.cancel()
        if (immediate || shadeOffsetY == targetY) {
            shadeOffsetY = targetY
            invalidate()
            return
        }
        shadeAnimator = ValueAnimator.ofFloat(shadeOffsetY, targetY).apply {
            duration = 100L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                shadeOffsetY = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun updateState(
        config: SignalConfig,
        level: Int,
        upActive: Boolean,
        downActive: Boolean,
        wifiConnected: Boolean,
        ringerMode: Int,
        powerSave: Boolean,
        fgColor: Int,
        dimColor: Int
    ) {
        this.config = config
        this.level = level.coerceIn(1, 4)
        this.upActive = upActive
        this.downActive = downActive
        this.wifiConnected = wifiConnected
        this.ringerMode = ringerMode
        this.powerSave = powerSave
        this.fgColor = fgColor
        this.dimColor = dimColor
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val totalW = width.toFloat()
        val h = statusBarHeightPx
        if (totalW <= 0f || h <= 0f) return

        canvas.save()
        canvas.translate(0f, shadeOffsetY)

        // Exact One UI 6.1 vertical icon geometry (y=20..52 on 66px status bar)
        val iconH = h * 0.50f
        val iconCenterY = h * 0.545f
        val iconTop = iconCenterY - iconH * 0.5f
        val iconBottom = iconCenterY + iconH * 0.5f
        val iconGap = iconH * 0.34f

        // Cursor moves from RIGHT edge (immediately left of battery %) toward LEFT
        var cursorRight = totalW - iconH * 0.06f

        // 1. Mobile Signal (ALWAYS immediately to the left of battery %)
        cursorRight = drawSignalCluster(canvas, cursorRight, iconTop, iconBottom, iconH)

        // 2. Wi-Fi icon (immediately to the left of Signal when Wi-Fi is connected)
        if (wifiConnected) {
            cursorRight -= iconGap
            cursorRight = drawWifiIcon(canvas, cursorRight, iconTop, iconBottom, iconH)
        }

        // 3. Mute / Vibrate icon (when Silent or Vibrate)
        if (ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            cursorRight -= iconGap
            cursorRight = drawRingerIcon(
                canvas,
                cursorRight,
                iconTop,
                iconBottom,
                iconH,
                isSilent = ringerMode == AudioManager.RINGER_MODE_SILENT
            )
        }

        // 4. Power Saver icon (when battery saver is ON)
        if (powerSave) {
            cursorRight -= iconGap
            drawPowerSaverIcon(canvas, cursorRight, iconTop, iconBottom, iconH)
        }

        canvas.restore()
    }

    private fun drawSignalCluster(
        canvas: Canvas,
        rightX: Float,
        iconTop: Float,
        iconBottom: Float,
        iconH: Float
    ): Float {
        // 4 slim ascending rounded One UI bars
        val barCount = 4
        val barWidth = iconH * 0.145f
        val barGap = iconH * 0.105f
        val barsW = barCount * barWidth + (barCount - 1) * barGap
        val barsLeft = rightX - barsW
        val barRadius = barWidth * 0.48f

        val barFractions = floatArrayOf(0.32f, 0.54f, 0.76f, 1.0f)
        for (i in 0 until barCount) {
            val bh = iconH * barFractions[i]
            val left = barsLeft + i * (barWidth + barGap)
            fillPaint.color = if (i < level) fgColor else dimColor
            rect.set(left, iconBottom - bh, left + barWidth, iconBottom)
            canvas.drawRoundRect(rect, barRadius, barRadius, fillPaint)
        }

        // 5G / LTE badge + tiny up/down arrows to the left of the bars
        val badgeW = if (config.networkType == NetworkType.LTE) iconH * 0.78f else iconH * 0.66f
        val badgeRight = barsLeft - iconH * 0.10f
        val badgeLeft = badgeRight - badgeW
        val badgeCx = (badgeLeft + badgeRight) * 0.5f

        textPaint.color = fgColor
        textPaint.textSize = if (config.networkType == NetworkType.LTE) iconH * 0.43f else iconH * 0.49f
        textPaint.textScaleX = if (config.networkType == NetworkType.LTE) 0.80f else 0.90f
        val fm = textPaint.fontMetrics
        val badgeCy = iconTop + iconH * 0.29f
        canvas.drawText(config.networkType.label, badgeCx, badgeCy - (fm.ascent + fm.descent) * 0.5f, textPaint)

        // Subtle Samsung-style slender ↓↑ arrows underneath 5G / LTE
        val arrowTop = iconTop + iconH * 0.62f
        val arrowBottom = iconBottom - iconH * 0.03f
        drawSlimDataArrows(
            canvas = canvas,
            centerX = badgeCx,
            topY = arrowTop,
            bottomY = arrowBottom,
            downColor = if (downActive) fgColor else dimColor,
            upColor = if (upActive) fgColor else dimColor
        )

        return badgeLeft
    }

    private fun drawSlimDataArrows(
        canvas: Canvas,
        centerX: Float,
        topY: Float,
        bottomY: Float,
        downColor: Int,
        upColor: Int
    ) {
        val h = (bottomY - topY).coerceAtLeast(6f)
        val strokeW = (h * 0.17f).coerceAtLeast(1.8f)
        val head = h * 0.34f
        val spread = h * 0.44f

        strokePaint.strokeWidth = strokeW

        // Left: down arrow (↓)
        val dx = centerX - spread
        strokePaint.color = downColor
        canvas.drawLine(dx, topY + strokeW * 0.5f, dx, bottomY - strokeW * 0.5f, strokePaint)
        canvas.drawLine(dx - head, bottomY - head - strokeW * 0.3f, dx, bottomY - strokeW * 0.4f, strokePaint)
        canvas.drawLine(dx + head, bottomY - head - strokeW * 0.3f, dx, bottomY - strokeW * 0.4f, strokePaint)

        // Right: up arrow (↑)
        val ux = centerX + spread
        strokePaint.color = upColor
        canvas.drawLine(ux, topY + strokeW * 0.5f, ux, bottomY - strokeW * 0.5f, strokePaint)
        canvas.drawLine(ux - head, topY + head + strokeW * 0.3f, ux, topY + strokeW * 0.4f, strokePaint)
        canvas.drawLine(ux + head, topY + head + strokeW * 0.3f, ux, topY + strokeW * 0.4f, strokePaint)
    }

    private fun drawWifiIcon(
        canvas: Canvas,
        rightX: Float,
        iconTop: Float,
        iconBottom: Float,
        iconH: Float
    ): Float {
        // Exact Samsung One UI Wi-Fi: 3 crisp arcs + dot + delicate ↓↑ arrows at bottom-right
        val w = iconH * 1.24f
        val leftX = rightX - w
        val cx = leftX + w * 0.44f
        val dotCy = iconBottom - iconH * 0.14f

        fillPaint.color = fgColor
        canvas.drawCircle(cx, dotCy, iconH * 0.085f, fillPaint)

        strokePaint.color = fgColor
        strokePaint.strokeWidth = iconH * 0.115f
        val radii = floatArrayOf(iconH * 0.29f, iconH * 0.53f, iconH * 0.77f)
        for (r in radii) {
            rect.set(cx - r, dotCy - r, cx + r, dotCy + r)
            canvas.drawArc(rect, -135f, 90f, false, strokePaint)
        }

        // Delicate Samsung ↓↑ arrows in bottom-right corner
        drawSlimDataArrows(
            canvas = canvas,
            centerX = rightX - iconH * 0.24f,
            topY = iconTop + iconH * 0.54f,
            bottomY = iconBottom - iconH * 0.01f,
            downColor = dimColor,
            upColor = dimColor
        )
        return leftX
    }

    private fun drawRingerIcon(
        canvas: Canvas,
        rightX: Float,
        iconTop: Float,
        iconBottom: Float,
        iconH: Float,
        isSilent: Boolean
    ): Float {
        val w = iconH * 0.88f
        val leftX = rightX - w
        val cy = (iconTop + iconBottom) * 0.5f

        if (isSilent) {
            // Exact Samsung One UI Mute: solid speaker + clean cutout gap + crisp diagonal slash
            val layer = canvas.saveLayer(leftX - 4f, iconTop - 4f, rightX + 4f, iconBottom + 4f, null)

            fillPaint.color = fgColor
            // Rounded speaker base
            rect.set(leftX + w * 0.08f, cy - iconH * 0.19f, leftX + w * 0.40f, cy + iconH * 0.19f)
            canvas.drawRoundRect(rect, iconH * 0.07f, iconH * 0.07f, fillPaint)
            // Speaker cone
            path.reset()
            path.moveTo(leftX + w * 0.28f, cy - iconH * 0.18f)
            path.lineTo(leftX + w * 0.68f, iconTop + iconH * 0.08f)
            path.lineTo(leftX + w * 0.68f, iconBottom - iconH * 0.08f)
            path.lineTo(leftX + w * 0.28f, cy + iconH * 0.18f)
            path.close()
            canvas.drawPath(path, fillPaint)

            // Clear strip next to slash for authentic One UI crisp separation
            clearStrokePaint.strokeWidth = iconH * 0.17f
            canvas.drawLine(
                leftX + w * 0.18f,
                iconTop + iconH * 0.06f,
                rightX - w * 0.04f,
                iconBottom - iconH * 0.14f,
                clearStrokePaint
            )

            // Diagonal mute slash
            strokePaint.color = fgColor
            strokePaint.strokeWidth = iconH * 0.115f
            canvas.drawLine(
                leftX + w * 0.12f,
                iconTop + iconH * 0.10f,
                rightX - w * 0.08f,
                iconBottom - iconH * 0.08f,
                strokePaint
            )
            canvas.restoreToCount(layer)
        } else {
            // Vibrate: solid rounded phone + crisp side waves
            fillPaint.color = fgColor
            rect.set(leftX + w * 0.28f, iconTop + iconH * 0.10f, rightX - w * 0.28f, iconBottom - iconH * 0.10f)
            canvas.drawRoundRect(rect, iconH * 0.09f, iconH * 0.09f, fillPaint)

            strokePaint.color = fgColor
            strokePaint.strokeWidth = iconH * 0.095f
            canvas.drawLine(leftX + w * 0.10f, cy - iconH * 0.22f, leftX + w * 0.10f, cy + iconH * 0.22f, strokePaint)
            canvas.drawLine(rightX - w * 0.10f, cy - iconH * 0.22f, rightX - w * 0.10f, cy + iconH * 0.22f, strokePaint)
        }
        return leftX
    }

    private fun drawPowerSaverIcon(
        canvas: Canvas,
        rightX: Float,
        iconTop: Float,
        iconBottom: Float,
        iconH: Float
    ): Float {
        // Exact Samsung One UI Power Saver: solid filled battery with transparent leaf cutout inside!
        val w = iconH * 0.66f
        val leftX = rightX - w
        val cx = (leftX + rightX) * 0.5f

        val layer = canvas.saveLayer(leftX - 2f, iconTop - 2f, rightX + 2f, iconBottom + 2f, null)

        // Solid battery cap
        fillPaint.color = fgColor
        val capW = w * 0.44f
        val capH = iconH * 0.11f
        rect.set(cx - capW * 0.5f, iconTop + iconH * 0.03f, cx + capW * 0.5f, iconTop + iconH * 0.03f + capH)
        canvas.drawRoundRect(rect, 2f, 2f, fillPaint)

        // Solid battery body
        val bodyTop = iconTop + iconH * 0.13f
        val bodyBottom = iconBottom - iconH * 0.03f
        rect.set(leftX + iconH * 0.03f, bodyTop, rightX - iconH * 0.03f, bodyBottom)
        canvas.drawRoundRect(rect, iconH * 0.11f, iconH * 0.11f, fillPaint)

        // Transparent leaf cutout in the center (exact One UI leaf silhouette!)
        val leafCx = cx
        val leafCy = (bodyTop + bodyBottom) * 0.52f
        val lw = w * 0.34f
        val lh = (bodyBottom - bodyTop) * 0.30f
        path.reset()
        path.moveTo(leafCx - lw * 0.75f, leafCy + lh * 0.65f)
        path.quadTo(leafCx - lw * 0.85f, leafCy - lh * 0.75f, leafCx + lw * 0.85f, leafCy - lh * 0.75f)
        path.quadTo(leafCx + lw * 0.75f, leafCy + lh * 0.75f, leafCx - lw * 0.75f, leafCy + lh * 0.65f)
        path.close()
        canvas.drawPath(path, clearPaint)

        // Tiny stem line extending bottom-left from leaf
        clearStrokePaint.strokeWidth = iconH * 0.075f
        canvas.drawLine(
            leafCx - lw * 0.95f,
            leafCy + lh * 0.85f,
            leafCx + lw * 0.10f,
            leafCy - lh * 0.10f,
            clearStrokePaint
        )

        canvas.restoreToCount(layer)
        return leftX
    }
}
