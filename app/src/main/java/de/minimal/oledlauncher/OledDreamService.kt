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
 * Nativer Android-Bildschirmschoner (DreamService) für den Lademodus:
 * Rein lokales #000000 OLED-Layout mit Uhr, Datum, Akkulinie und Pixel-Shift.
 */
class OledDreamService : DreamService() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var container: LinearLayout
    private lateinit var stackedClock: StackedClockView
    private lateinit var dotClock: DotClockView
    private lateinit var textClock: TextView
    private lateinit var metaView: TextView
    private lateinit var batteryBar: BatteryBarView

    private var shiftStep: Int = 0
    private var receiverRegistered: Boolean = false

    private val tickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateContent(shiftPixels = true)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false

        prefs = LauncherPrefs(this)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        stackedClock = StackedClockView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }

        dotClock = DotClockView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }

        textClock = TextView(this).apply {
            visibility = View.GONE
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 62f)
            typeface = UiKit.typefaceFor(this@OledDreamService, 0, bold = false)
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }

        metaView = TextView(this).apply {
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = UiKit.monoTypeface(this@OledDreamService, bold = false)
            letterSpacing = 0.12f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, UiKit.dp(this@OledDreamService, 10), 0, 0)
        }

        batteryBar = BatteryBarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = UiKit.dp(this@OledDreamService, 8)
            }
        }

        container.addView(stackedClock)
        container.addView(dotClock)
        container.addView(textClock)
        container.addView(metaView)
        container.addView(batteryBar)
        root.addView(container)
        setContentView(root)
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
        updateContent(shiftPixels = false)
    }

    override fun onDreamingStopped() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(tickReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        super.onDreamingStopped()
    }

    private fun updateContent(shiftPixels: Boolean) {
        if (!::prefs.isInitialized || !::container.isInitialized) return
        val isNight = prefs.isNightEffective()
        val palette = UiKit.resolvePalette(prefs, isNight, isEco = true)

        val now = Date()
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        stackedClock.setTime(timeStr)
        dotClock.setTime(timeStr)
        textClock.text = timeStr

        stackedClock.setColors(palette.clockPrimary, palette.clockSecondary, palette.accent)
        dotClock.setColors(palette.clockPrimary, palette.accent)
        textClock.setTextColor(palette.clockPrimary)
        metaView.setTextColor(palette.metaText)
        batteryBar.setStyle(palette.accent, isNight)

        when (prefs.clockStyle) {
            3 -> {
                stackedClock.visibility = View.VISIBLE
                dotClock.visibility = View.GONE
                textClock.visibility = View.GONE
            }
            1 -> {
                stackedClock.visibility = View.GONE
                dotClock.visibility = View.VISIBLE
                textClock.visibility = View.GONE
            }
            else -> {
                stackedClock.visibility = View.GONE
                dotClock.visibility = View.GONE
                textClock.visibility = View.VISIBLE
            }
        }

        val locale = Locale.getDefault()
        val dayName = SimpleDateFormat("EEE", locale).format(now).replace(".", "").uppercase(locale)
        val dayNum = SimpleDateFormat("d", locale).format(now)
        val monthName = SimpleDateFormat("MMM", locale).format(now).replace(".", "").uppercase(locale)
        val parts = mutableListOf("$dayName $dayNum $monthName")

        val batIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        if (level >= 0 && scale > 0) {
            val pct = (level * 100) / scale
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            batteryBar.updateBattery(pct, charging)
            parts.add(if (charging) "⚡$pct%" else "$pct%")
        }
        metaView.text = parts.joinToString("  ·  ")

        if (shiftPixels) {
            shiftStep = (shiftStep + 1) % 12
            val angle = shiftStep * (2.0 * PI / 12.0)
            val radius = UiKit.dpF(this, 8f)
            container.translationX = (cos(angle) * radius).toFloat()
            container.translationY = (sin(angle) * radius).toFloat()
        }
    }
}
