package de.minimal.oledlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.BatteryManager
import android.os.Build
import android.service.dreams.DreamService
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Nativer Android-Bildschirmschoner im exakten Stil deines OLED-Launchers:
 * Läuft über dem Sperrbildschirm beim Laden auf reinem #000000 mit gedimmter
 * AOD-Helligkeit und minütlichem Pixel-Shift gegen Einbrennen.
 */
class OledDreamService : DreamService() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var clockBlock: LinearLayout
    private lateinit var timeTextView: TextView
    private lateinit var dotClockView: DotClockView
    private lateinit var stackedClockView: StackedClockView
    private lateinit var metaTextView: TextView
    private lateinit var batteryBarView: BatteryBarView
    private lateinit var notifTextView: TextView

    private var shiftStep: Int = 0
    private var receiverRegistered: Boolean = false
    private val notifListener: () -> Unit = { updateNotifLine() }

    private val tickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateDisplay(shiftPixels = true)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false

        prefs = LauncherPrefs(this)
        setContentView(buildDreamUi())
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(tickReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(tickReceiver, filter)
            }
            receiverRegistered = true
        } catch (_: Exception) {
        }
        OledNotificationService.addListener(notifListener)
        updateDisplay(shiftPixels = false)
    }

    override fun onDreamingStopped() {
        OledNotificationService.removeListener(notifListener)
        if (receiverRegistered) {
            try { unregisterReceiver(tickReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        super.onDreamingStopped()
    }

    private fun buildDreamUi(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        clockBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        timeTextView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 76f)
            typeface = UiKit.typefaceFor(this@OledDreamService, 0, bold = false)
            letterSpacing = -0.035f
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }

        dotClockView = DotClockView(this).apply {
            setCompactScale(1.18f)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }

        stackedClockView = StackedClockView(this).apply {
            setCompactScale(1.22f)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }

        metaTextView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = UiKit.monoTypeface(this@OledDreamService, bold = false)
            letterSpacing = 0.14f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(UiKit.dp(this@OledDreamService, 16), UiKit.dp(this@OledDreamService, 12), UiKit.dp(this@OledDreamService, 16), 0)
        }

        batteryBarView = BatteryBarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = UiKit.dp(this@OledDreamService, 8)
            }
        }

        notifTextView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = UiKit.monoTypeface(this@OledDreamService, bold = false)
            letterSpacing = 0.08f
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            setPadding(UiKit.dp(this@OledDreamService, 20), UiKit.dp(this@OledDreamService, 16), UiKit.dp(this@OledDreamService, 20), 0)
        }

        clockBlock.addView(timeTextView)
        clockBlock.addView(dotClockView)
        clockBlock.addView(stackedClockView)
        clockBlock.addView(metaTextView)
        clockBlock.addView(batteryBarView)
        clockBlock.addView(notifTextView)
        root.addView(clockBlock)
        return root
    }

    private fun updateDisplay(shiftPixels: Boolean) {
        val isNight = prefs.isNightEffective()
        val pal = UiKit.resolvePalette(prefs, isNight, isEco = true)

        dotClockView.setColors(pal.clockPrimary, pal.accent, if (isNight) Color.parseColor("#160404") else Color.parseColor("#0D0D0D"))
        stackedClockView.setColors(pal.clockPrimary, pal.clockSecondary, pal.accent)
        timeTextView.setTextColor(pal.clockPrimary)
        metaTextView.setTextColor(pal.metaText)
        notifTextView.setTextColor(pal.anchorText)
        batteryBarView.setStyle(pal.accent, isNight)
        batteryBarView.visibility = if (prefs.showBattery) View.VISIBLE else View.GONE

        when (prefs.clockStyle) {
            3 -> {
                stackedClockView.visibility = View.VISIBLE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.GONE
            }
            1 -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.VISIBLE
                timeTextView.visibility = View.GONE
            }
            2 -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.VISIBLE
                timeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
                timeTextView.typeface = UiKit.monoTypeface(this, bold = true)
            }
            else -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.VISIBLE
                timeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 76f)
                timeTextView.typeface = UiKit.typefaceFor(this, 0, bold = false)
            }
        }

        val now = Date()
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        timeTextView.text = timeStr
        dotClockView.setTime(timeStr)
        stackedClockView.setTime(timeStr)

        val locale = Locale.getDefault()
        val dayName = SimpleDateFormat("EEE", locale).format(now).replace(".", "").uppercase(locale)
        val dayNum = SimpleDateFormat("d", locale).format(now)
        val monthName = SimpleDateFormat("MMM", locale).format(now).replace(".", "").uppercase(locale)
        val parts = mutableListOf("$dayName $dayNum $monthName")

        val batIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        if (prefs.showBattery && level >= 0 && scale > 0) {
            val pct = (level * 100) / scale
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            batteryBarView.updateBattery(pct, charging)
            parts.add(if (charging) "⚡$pct%" else "$pct%")
        }
        metaTextView.text = parts.joinToString("  ·  ")

        updateNotifLine()

        if (shiftPixels && prefs.pixelShiftEnabled) {
            shiftStep = (shiftStep + 1) % 8
            val angle = shiftStep * (PI / 4.0)
            val radius = UiKit.dpF(this, 3.0f)
            clockBlock.translationX = (cos(angle) * radius).toFloat()
            clockBlock.translationY = (sin(angle) * radius).toFloat()
        }
    }

    private fun updateNotifLine() {
        if (!::notifTextView.isInitialized) return
        if (!prefs.notifEnabled || !OledNotificationService.isAccessEnabled(this)) {
            notifTextView.visibility = View.GONE
            return
        }
        val visible = OledNotificationService.getActiveNotifications()
            .filter { prefs.shouldShowNotification(it, prefs.isFocusEffective()) }
        if (visible.isEmpty()) {
            notifTextView.visibility = View.GONE
            return
        }
        val grouped = linkedMapOf<String, Int>()
        for (item in visible) {
            grouped[item.appLabel] = (grouped[item.appLabel] ?: 0) + 1
        }
        val summary = grouped.entries.take(3).joinToString("  ·  ") { (name, count) ->
            if (count > 1) "$name $count" else name
        }
        notifTextView.text = summary
        notifTextView.visibility = View.VISIBLE
    }
}
