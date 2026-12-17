package de.minimal.oledlauncher

import android.app.Dialog
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var repository: AppRepository

    private lateinit var mainColumn: LinearLayout
    private lateinit var topFrame: FrameLayout
    private lateinit var clockContainer: LinearLayout
    private lateinit var timeTextView: TextView
    private lateinit var dotClockView: DotClockView
    private lateinit var stackedClockView: StackedClockView
    private lateinit var metaTextView: TextView
    private lateinit var batteryBarView: BatteryBarView
    private lateinit var anchorTextView: TextView
    private lateinit var searchIconView: LineIconView
    private lateinit var settingsIconView: LineIconView
    private lateinit var searchContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var listView: ListView
    private lateinit var scrubberView: AlphabetScrubberView
    private lateinit var touchGlowView: TouchGlowView

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var allVisibleApps: List<AppEntry> = emptyList()
    private var allAppsIncludingHidden: List<AppEntry> = emptyList()
    private val rows = mutableListOf<ListRow>()
    private val sectionPositions = mutableMapOf<Char, Int>()
    private var currentQuery: String = ""
    private var zenDrawerOpen: Boolean = false

    private var currentBatteryPct: Int = 100
    private var currentBatteryCharging: Boolean = false
    private var pixelShiftStep: Int = 0
    private var palette: LauncherPalette = LauncherPalette(
        Color.WHITE, Color.LTGRAY, Color.WHITE, Color.GRAY, Color.GRAY,
        Color.WHITE, Color.DKGRAY, Color.GRAY, Color.GRAY, Color.DKGRAY,
        Color.DKGRAY, Color.GRAY, Color.DKGRAY
    )

    private var listWaveSigmaPx: Float = 0f
    private var listWavePullPx: Float = 0f
    private var capturedAppEntry: AppEntry? = null
    private var capturedAdapterPos: Int = -1
    private val rowSuctionMap = HashMap<View, Float>()

    private lateinit var adapter: AppListAdapter
    private lateinit var gestureDetector: GestureDetector
    private lateinit var clockGestureDetector: GestureDetector

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateClockAndPalette(shiftPixels = true)
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            reloadApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = LauncherPrefs(this)
        repository = AppRepository(this, prefs)
        listWaveSigmaPx = UiKit.dpF(this, 88f)
        listWavePullPx = UiKit.dpF(this, 26f)

        UiKit.applyOledSystemBars(this, prefs.hideStatusBar)
        setupGestureDetectors()
        setContentView(buildUi())

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    searchContainer.visibility == View.VISIBLE -> closeSearch()
                    isEffectiveZen() && zenDrawerOpen -> closeZenDrawer()
                }
            }
        })

        registerSystemReceivers()
        updateClockAndPalette(shiftPixels = false)
        reloadApps()
        maybeAskDefaultLauncherOnce()
    }

    override fun onResume() {
        super.onResume()
        UiKit.applyOledSystemBars(this, prefs.hideStatusBar)
        zenDrawerOpen = false
        capturedAppEntry = null
        capturedAdapterPos = -1
        rowSuctionMap.clear()
        updateClockAndPalette(shiftPixels = false)
        reloadApps()

        mainColumn.alpha = 0.88f
        mainColumn.animate()
            .alpha(1f)
            .setDuration(150L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(timeReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(packageReceiver) } catch (_: Exception) {}
        executor.shutdownNow()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::touchGlowView.isInitialized) {
            if (prefs.touchGlowEnabled && !isEffectiveEco()) {
                touchGlowView.onGlobalTouch(ev)
            } else {
                touchGlowView.clear()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun isEffectiveEco(): Boolean =
        prefs.autoBatteryEco && currentBatteryPct in 1..15 && !currentBatteryCharging

    private fun isEffectiveZen(): Boolean = prefs.zenMode || isEffectiveEco()

    private fun isEffectiveBlur(): Boolean = prefs.blurEnabled && !isEffectiveEco()

    private fun updateClockAndPalette(shiftPixels: Boolean) {
        val batteryInfo = readBatteryInfo()
        if (batteryInfo != null) {
            currentBatteryPct = batteryInfo.first
            currentBatteryCharging = batteryInfo.second
        }

        val isNight = prefs.isNightEffective()
        val isEco = isEffectiveEco()
        palette = UiKit.resolvePalette(prefs, isNight, isEco)

        applyVisualPreferences(isNight, isEco)

        val now = Date()
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        timeTextView.text = timeStr
        dotClockView.setTime(timeStr)
        stackedClockView.setTime(timeStr)

        val locale = Locale.getDefault()
        val dayName = SimpleDateFormat("EEE", locale).format(now).replace(".", "").uppercase(locale)
        val dayNum = SimpleDateFormat("d", locale).format(now)
        val monthName = SimpleDateFormat("MMM", locale).format(now).replace(".", "").uppercase(locale)
        val datePart = "$dayName $dayNum $monthName"

        val parts = mutableListOf(datePart)
        if (prefs.showBattery && batteryInfo != null) {
            batteryBarView.updateBattery(currentBatteryPct, currentBatteryCharging)
            parts.add(if (currentBatteryCharging) "⚡$currentBatteryPct%" else "$currentBatteryPct%")
        }
        when {
            isEco -> parts.add("ECO")
            prefs.isFocusEffective() -> parts.add("FOKUS")
            isNight -> parts.add("NACHT")
        }
        metaTextView.text = parts.joinToString("  ·  ")

        if (shiftPixels && prefs.pixelShiftEnabled) {
            pixelShiftStep = (pixelShiftStep + 1) % 8
            val angle = pixelShiftStep * (PI / 4.0)
            val radius = UiKit.dpF(this, 2.2f)
            clockContainer.translationX = (cos(angle) * radius).toFloat()
            clockContainer.translationY = (sin(angle) * radius).toFloat()
        } else if (!prefs.pixelShiftEnabled) {
            clockContainer.translationX = 0f
            clockContainer.translationY = 0f
        }
    }

    private fun applyVisualPreferences(isNight: Boolean, isEco: Boolean) {
        clockContainer.visibility = if (prefs.showClock) View.VISIBLE else View.GONE

        val leftHanded = prefs.leftHandedMode
        scrubberView.setLeftHanded(leftHanded)
        scrubberView.applyColors(palette.accent, palette.scrubberRest, palette.scrubberActiveDim)
        val scrubLp = scrubberView.layoutParams as FrameLayout.LayoutParams
        val targetGrav = if (leftHanded) Gravity.START else Gravity.END
        if (scrubLp.gravity != targetGrav) {
            scrubLp.gravity = targetGrav
            scrubberView.layoutParams = scrubLp
        }

        val sidePadLeft = if (leftHanded) dp(34) else 0
        val sidePadRight = if (leftHanded) 0 else dp(34)
        listView.setPadding(sidePadLeft, dp(8), sidePadRight, listView.paddingBottom)

        touchGlowView.setAccentColor(palette.accent)
        if (!prefs.touchGlowEnabled || isEco) touchGlowView.clear()

        dotClockView.setColors(
            palette.clockPrimary,
            palette.accent,
            if (isNight) Color.parseColor("#1A0505") else Color.parseColor("#111111")
        )
        stackedClockView.setColors(palette.clockPrimary, palette.clockSecondary, palette.accent)
        timeTextView.setTextColor(palette.clockPrimary)

        metaTextView.setTextColor(palette.metaText)
        batteryBarView.setStyle(palette.accent, isNight)
        batteryBarView.visibility = if (prefs.showBattery) View.VISIBLE else View.GONE

        val anchor = prefs.dailyAnchor
        if (anchor.isNotEmpty()) {
            anchorTextView.visibility = View.VISIBLE
            anchorTextView.text = anchor
            anchorTextView.setTextColor(palette.anchorText)
        } else {
            anchorTextView.visibility = View.GONE
        }

        searchIconView.setTint(palette.iconTint)
        settingsIconView.setTint(palette.iconTint)

        when (prefs.clockStyle) {
            3 -> {
                stackedClockView.visibility = View.VISIBLE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.GONE
                metaTextView.setPadding(0, dp(10), 0, 0)
            }
            1 -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.VISIBLE
                timeTextView.visibility = View.GONE
                metaTextView.setPadding(0, dp(12), 0, 0)
            }
            2 -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.VISIBLE
                timeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
                timeTextView.typeface = UiKit.monoTypeface(this, bold = true)
                metaTextView.setPadding(0, dp(4), 0, 0)
            }
            else -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.VISIBLE
                timeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 50f)
                timeTextView.typeface = UiKit.typefaceFor(this, 0, bold = false)
                metaTextView.setPadding(0, dp(4), 0, 0)
            }
        }

        adapter.notifyDataSetChanged()
    }

    private fun setupGestureDetectors() {
        val swipeThreshold = UiKit.dpF(this, 60f)
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                val start = e1 ?: return false
                val diffX = e2.x - start.x
                val diffY = e2.y - start.y

                if (abs(diffX) > abs(diffY) && abs(diffX) > swipeThreshold) {
                    val actionKey = if (diffX < 0) prefs.swipeLeftAction else prefs.swipeRightAction
                    if (!actionKey.isNullOrBlank()) {
                        executeConfiguredAction(actionKey)
                        return true
                    }
                } else if (abs(diffY) > swipeThreshold && abs(diffY) > abs(diffX)) {
                    val atTop = listView.firstVisiblePosition == 0 &&
                        (listView.childCount == 0 || listView.getChildAt(0).top >= 0)
                    if (diffY > 0 && atTop && searchContainer.visibility != View.VISIBLE) {
                        openSearch()
                        return true
                    } else if (diffY < 0 && isEffectiveZen() && !zenDrawerOpen) {
                        openZenDrawer()
                        return true
                    }
                }
                return false
            }
        })

        clockGestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isEffectiveZen() && zenDrawerOpen) {
                    closeZenDrawer()
                } else {
                    openClockApp()
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val actionKey = prefs.clockDoubleTapAction
                if (!actionKey.isNullOrBlank()) {
                    executeConfiguredAction(actionKey)
                    return true
                }
                return false
            }

            override fun onLongPress(e: MotionEvent) {
                if (prefs.hapticFeedback) {
                    clockContainer.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
                openSettings()
            }
        })
    }

    private fun executeConfiguredAction(actionKey: String) {
        when (actionKey) {
            LauncherPrefs.ACTION_FLASHLIGHT -> {
                val state = MotionKit.toggleFlashlight(this)
                if (state != null) {
                    if (prefs.hapticFeedback) {
                        mainColumn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    Toast.makeText(this, if (state) "Taschenlampe an" else "Taschenlampe aus", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Taschenlampe nicht verfügbar", Toast.LENGTH_SHORT).show()
                }
            }
            LauncherPrefs.ACTION_CYCLE_MODE -> {
                val nextMode = prefs.cycleMode()
                if (prefs.hapticFeedback) {
                    mainColumn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                updateClockAndPalette(shiftPixels = false)
                rebuildRows(allowAutoLaunch = false)
                Toast.makeText(this, "Modus: ${prefs.modeDisplayName(nextMode)}", Toast.LENGTH_SHORT).show()
            }
            LauncherPrefs.ACTION_SEARCH -> {
                if (searchContainer.visibility == View.VISIBLE) closeSearch() else openSearch()
            }
            LauncherPrefs.ACTION_NOTIFICATIONS -> {
                if (!MotionKit.expandNotifications(this)) {
                    Toast.makeText(this, "Statusleiste per Wisch von oben öffnen", Toast.LENGTH_SHORT).show()
                }
            }
            else -> {
                val target = allAppsIncludingHidden.firstOrNull { it.componentKey == actionKey }
                if (target != null) {
                    launchWithOptionalPause(target)
                }
            }
        }
    }

    private fun buildUi(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(UiKit.BG_OLED)
        }

        mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiKit.BG_OLED)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Zentrierter Always-On Header
        topFrame = FrameLayout(this).apply {
            setPadding(dp(16), dp(34), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        clockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(10), dp(12), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL
            )
            setOnTouchListener { _, ev ->
                clockGestureDetector.onTouchEvent(ev)
                true
            }
        }

        timeTextView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 50f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = false)
            letterSpacing = -0.03f
            gravity = Gravity.CENTER_HORIZONTAL
        }

        dotClockView = DotClockView(this).apply { visibility = View.GONE }
        stackedClockView = StackedClockView(this).apply { visibility = View.GONE }

        metaTextView = TextView(this).apply {
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            letterSpacing = 0.14f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, 0)
            setOnClickListener { showAnchorSheet() }
        }

        batteryBarView = BatteryBarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(7)
            }
        }

        anchorTextView = TextView(this).apply {
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = false)
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            maxLines = 1
            setPadding(dp(12), dp(8), dp(12), dp(2))
            setOnClickListener { showAnchorSheet() }
        }

        clockContainer.addView(timeTextView)
        clockContainer.addView(dotClockView)
        clockContainer.addView(stackedClockView)
        clockContainer.addView(metaTextView)
        clockContainer.addView(batteryBarView)
        clockContainer.addView(anchorTextView)

        val iconsCol = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
        }

        searchIconView = LineIconView(this, IconType.SEARCH, Color.parseColor("#3E3E3E"), 17)
        settingsIconView = LineIconView(this, IconType.SETTINGS, Color.parseColor("#3E3E3E"), 17)

        iconsCol.addView(createFramelessIconButton(searchIconView) {
            if (searchContainer.visibility == View.VISIBLE) closeSearch() else openSearch()
        })
        iconsCol.addView(createFramelessIconButton(settingsIconView) { openSettings() })

        topFrame.addView(clockContainer)
        topFrame.addView(iconsCol)

        // Such-Pille
        searchContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = UiKit.pillDrawable(this@MainActivity, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE, 1f)
            setPadding(dp(16), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(22), dp(2), dp(22), dp(10))
            }
        }

        val searchLeadIcon = LineIconView(this, IconType.SEARCH, UiKit.TEXT_MUTED, 16)

        searchInput = EditText(this).apply {
            hint = "App suchen…"
            setHintTextColor(UiKit.TEXT_MUTED)
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = false)
            background = null
            setPadding(dp(10), dp(10), dp(8), dp(10))
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    currentQuery = s?.toString().orEmpty()
                    rebuildRows(allowAutoLaunch = true)
                }
            })

            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    val firstApp = rows.firstOrNull { it is ListRow.App } as? ListRow.App
                    if (firstApp != null) launchWithOptionalPause(firstApp.entry)
                    true
                } else {
                    false
                }
            }
        }

        val clearButton = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            addView(
                LineIconView(this@MainActivity, IconType.CLOSE, UiKit.TEXT_SECONDARY, 15),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
            setOnClickListener { closeSearch() }
        }

        searchContainer.addView(searchLeadIcon)
        searchContainer.addView(searchInput)
        searchContainer.addView(clearButton)

        // Hauptbereich: Liste links + Magnet-Buchstabenleiste rechts (clipChildren = false für freies Ansaugen)
        val contentArea = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        adapter = AppListAdapter()
        listView = ListView(this).apply {
            setBackgroundColor(UiKit.BG_OLED)
            divider = null
            dividerHeight = 0
            clipToPadding = false
            clipChildren = false
            setPadding(0, dp(8), dp(34), dp(46))
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setSelector(android.R.color.transparent)
            isDrawSelectorOnTop = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            this.adapter = this@MainActivity.adapter

            setOnTouchListener { _, event ->
                gestureDetector.onTouchEvent(event)
                false
            }

            setOnItemClickListener { _, view, position, _ ->
                when (val row = rows.getOrNull(position)) {
                    is ListRow.App -> {
                        if (view != null) {
                            MotionKit.animateTypographicTap(view, palette.capturedText) {
                                launchWithOptionalPause(row.entry)
                            }
                        } else {
                            launchWithOptionalPause(row.entry)
                        }
                    }
                    is ListRow.Hint -> openZenDrawer()
                    else -> {}
                }
            }

            setOnItemLongClickListener { _, _, position, _ ->
                val row = rows.getOrNull(position) as? ListRow.App ?: return@setOnItemLongClickListener false
                showAppOptionsSheet(row.entry)
                true
            }
        }

        val topFade = View(this).apply {
            background = UiKit.fadeEdgeDrawable(topToBottom = true)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(24),
                Gravity.TOP
            )
        }

        val bottomFade = View(this).apply {
            background = UiKit.fadeEdgeDrawable(topToBottom = false)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(46),
                Gravity.BOTTOM
            )
        }

        scrubberView = AlphabetScrubberView(this).apply {
            setPadding(0, dp(8), 0, dp(22))
            layoutParams = FrameLayout.LayoutParams(
                dp(96),
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END
            )
            onSectionSelected = { ch, fingerY ->
                if (isEffectiveZen() && !zenDrawerOpen) {
                    zenDrawerOpen = true
                    rebuildRows(allowAutoLaunch = false)
                }
                val targetPos = sectionPositions[ch]
                if (targetPos != null) {
                    // Ziel-Buchstabe landet genau auf Fingerhöhe, damit man geradeaus nach links ziehen kann
                    val desiredTop = (fingerY - dp(26)).toInt().coerceAtLeast(0)
                    listView.setSelectionFromTop(targetPos, desiredTop)
                    listView.post {
                        applyListWave(
                            scrubberView.currentWaveAmount,
                            scrubberView.currentMagnetAmount,
                            scrubberView.currentFingerScreenX,
                            scrubberView.currentFingerY,
                            scrubberView.isInMagnetMode
                        )
                    }
                    if (prefs.hapticFeedback) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }
            onMagnetModeChanged = { magnetActive ->
                if (prefs.hapticFeedback) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                if (!magnetActive) {
                    capturedAppEntry = null
                    capturedAdapterPos = -1
                }
            }
            onScrubStateChanged = { active, launchCaptured ->
                if (active) {
                    capturedAppEntry = null
                    capturedAdapterPos = -1
                    rowSuctionMap.clear()
                    if (isEffectiveZen() && !zenDrawerOpen) {
                        zenDrawerOpen = true
                        rebuildRows(allowAutoLaunch = false)
                    }
                } else {
                    val toLaunch = if (launchCaptured) capturedAppEntry else null
                    capturedAppEntry = null
                    capturedAdapterPos = -1
                    if (toLaunch != null) {
                        launchWithOptionalPause(toLaunch)
                    }
                }
            }
            onWaveFrame = { waveAmt, magnetAmt, fingerScreenX, fingerY, magnetActive ->
                applyListWave(waveAmt, magnetAmt, fingerScreenX, fingerY, magnetActive)
            }
        }

        contentArea.addView(listView)
        contentArea.addView(topFade)
        contentArea.addView(bottomFade)
        contentArea.addView(scrubberView)

        mainColumn.addView(topFrame)
        mainColumn.addView(searchContainer)
        mainColumn.addView(contentArea)

        touchGlowView = TouchGlowView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        root.addView(mainColumn)
        root.addView(touchGlowView)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val topSafe = maxOf(bars.top, cutout.top)
            topFrame.setPadding(dp(16), topSafe + dp(26), dp(14), dp(14))

            val sidePadLeft = if (prefs.leftHandedMode) dp(34) else 0
            val sidePadRight = if (prefs.leftHandedMode) 0 else dp(34)
            listView.setPadding(sidePadLeft, dp(8), sidePadRight, bars.bottom + dp(46))
            scrubberView.setPadding(0, dp(8), 0, bars.bottom + dp(20))
            (bottomFade.layoutParams as FrameLayout.LayoutParams).height = bars.bottom + dp(46)
            bottomFade.requestLayout()
            insets
        }

        return root
    }

    /**
     * 120Hz-Synchronisation:
     *  - Bis zur Mitte (Phase 1): sanfte Welle an der App-Liste, nichts ist zum Öffnen markiert.
     *  - Ab der Bildschirmmitte (Phase 2): die App-Reihe auf Fingerhöhe (egal ob direkt
     *    berührt oder im freien Schwarz der Reihe) wird weich magnetisch Richtung Finger
     *    angesaugt, leuchtet hell auf und öffnet sich erst beim Loslassen.
     */
    private fun applyListWave(
        waveAmt: Float,
        magnetAmt: Float,
        fingerScreenX: Float,
        fingerY: Float,
        magnetActive: Boolean
    ) {
        val count = listView.childCount
        if (count == 0) return

        val clampedWave = waveAmt.coerceIn(0f, 1.2f)
        val clampedMag = magnetAmt.coerceIn(0f, 1.2f)
        if (clampedWave <= 0.004f && clampedMag <= 0.004f) {
            rowSuctionMap.clear()
            for (i in 0 until count) {
                val child = listView.getChildAt(i) ?: continue
                child.translationX = 0f
                child.scaleX = 1f
                child.scaleY = 1f
                child.alpha = 1f
                restoreBaseTextColor(child)
            }
            return
        }

        val firstPos = listView.firstVisiblePosition
        var bestChildIndex = -1
        var bestAdapterPos = -1
        var bestApp: AppEntry? = null
        var bestDist = Float.MAX_VALUE

        if (magnetActive) {
            for (i in 0 until count) {
                val adapterPos = firstPos + i
                val row = rows.getOrNull(adapterPos) as? ListRow.App ?: continue
                val child = listView.getChildAt(i) ?: continue
                val cy = child.top + child.height * 0.5f
                val dist = abs(cy - fingerY)
                if (dist < bestDist) {
                    bestDist = dist
                    bestChildIndex = i
                    bestAdapterPos = adapterPos
                    bestApp = row.entry
                }
            }
            if (bestAdapterPos != -1 && bestAdapterPos != capturedAdapterPos) {
                capturedAdapterPos = bestAdapterPos
                capturedAppEntry = bestApp
                if (prefs.hapticFeedback) {
                    listView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
        }

        val centered = prefs.centerAlign
        val leftHanded = prefs.leftHandedMode
        val containerW = listView.width.toFloat().coerceAtLeast(1f)
        val thumbClearancePx = dp(28).toFloat()
        val maxPullPx = containerW * 0.46f
        val minPopPx = dp(18).toFloat()
        val wNorm = clampedWave.coerceIn(0f, 1f)
        val mNorm = clampedMag.coerceIn(0f, 1f)

        for (i in 0 until count) {
            val child = listView.getChildAt(i) ?: continue
            val childCenterY = child.top + child.height * 0.5f
            val dy = childCenterY - fingerY
            val gaussian = exp(-(dy * dy) / (2f * listWaveSigmaPx * listWaveSigmaPx))
            val lift = (gaussian * clampedWave).coerceIn(0f, 1.2f)

            val targetSuction = if (magnetActive && i == bestChildIndex) mNorm else 0f
            val prevSuction = rowSuctionMap[child] ?: 0f
            val suction = prevSuction + (targetSuction - prevSuction) * 0.28f
            val cleanSuction = if (abs(targetSuction - suction) < 0.005f) targetSuction else suction
            rowSuctionMap[child] = cleanSuction

            child.pivotX = if (centered) child.width * 0.5f else dp(22).toFloat()
            child.pivotY = child.height * 0.5f

            if (cleanSuction > 0.01f) {
                val tv = child as? TextView
                val textWidth = if (tv != null) tv.paint.measureText(tv.text.toString()) else dp(90).toFloat()
                val textStart = if (centered) {
                    (child.width - textWidth) * 0.5f
                } else {
                    child.paddingLeft.toFloat()
                }
                val textEnd = textStart + textWidth

                val desiredShift = if (leftHanded) {
                    val desiredLeft = fingerScreenX + thumbClearancePx
                    (desiredLeft - textStart).coerceIn(minPopPx, maxPullPx)
                } else {
                    val desiredRight = fingerScreenX - thumbClearancePx
                    (desiredRight - textEnd).coerceIn(minPopPx, maxPullPx)
                }

                val waveShift = lift * listWavePullPx * (if (leftHanded) 0.5f else 1f)
                child.translationX = waveShift * (1f - cleanSuction) + desiredShift * cleanSuction

                val maxScale = if (textWidth > containerW * 0.45f) 1.13f else 1.22f
                val scale = 1f + maxOf(lift * 0.09f, cleanSuction * (maxScale - 1f))
                child.scaleX = scale
                child.scaleY = scale
                child.alpha = (0.35f + 0.65f * cleanSuction).coerceIn(0.35f, 1f)
                blendTextColor(child, palette.capturedText, cleanSuction)
            } else {
                val dir = if (leftHanded) 0.5f else 1f
                val waveShift = lift * listWavePullPx * dir * (1f - mNorm * 0.65f)
                child.translationX = waveShift
                val scale = 1f + lift * 0.09f * (1f - mNorm * 0.7f)
                child.scaleX = scale
                child.scaleY = scale

                val waveFocusAlpha = 0.28f + 0.72f * gaussian
                val magnetDimAlpha = 0.14f + 0.14f * gaussian
                val targetAlpha = waveFocusAlpha * (1f - mNorm) + magnetDimAlpha * mNorm
                child.alpha = (1f - wNorm * (1f - targetAlpha)).coerceIn(0.14f, 1f)
                restoreBaseTextColor(child)
            }
        }
    }

    private fun restoreBaseTextColor(view: View) {
        val tv = view as? TextView ?: return
        val baseColor = tv.tag as? Int ?: return
        tv.setTextColor(baseColor)
    }

    private fun blendTextColor(view: View, targetColor: Int, fraction: Float) {
        val tv = view as? TextView ?: return
        val baseColor = tv.tag as? Int ?: return
        tv.setTextColor(MotionKit.lerpColor(baseColor, targetColor, fraction))
    }

    private fun openZenDrawer() {
        if (zenDrawerOpen) return
        zenDrawerOpen = true
        rebuildRows(allowAutoLaunch = false)
        listView.alpha = 0f
        listView.translationY = dp(18).toFloat()
        listView.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator(2.2f))
            .start()
    }

    private fun closeZenDrawer() {
        if (!zenDrawerOpen) return
        zenDrawerOpen = false
        rebuildRows(allowAutoLaunch = false)
        listView.setSelection(0)
    }

    private fun createFramelessIconButton(iconView: LineIconView, onClick: () -> Unit): View {
        return FrameLayout(this).apply {
            background = null
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                marginStart = dp(2)
            }
            addView(
                iconView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
            setOnClickListener {
                iconView.animate().cancel()
                iconView.animate()
                    .scaleX(0.84f)
                    .scaleY(0.84f)
                    .setDuration(55L)
                    .withEndAction {
                        iconView.animate().scaleX(1f).scaleY(1f).setDuration(85L).start()
                        onClick()
                    }
                    .start()
            }
        }
    }

    private fun showAnchorSheet() {
        var dialogRef: Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        content.addView(TextView(this).apply {
            text = "Tages-Anker"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = true)
        })
        content.addView(TextView(this).apply {
            text = "Ein kurzer Gedanke oder Termin direkt unter deiner Uhr. Leer lassen zum Ausblenden."
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(4), 0, dp(14))
        })

        val input = EditText(this).apply {
            setText(prefs.dailyAnchor)
            hint = "z. B. 18:00 Training"
            setTextColor(UiKit.TEXT_PRIMARY)
            setHintTextColor(UiKit.TEXT_MUTED)
            background = UiKit.cardDrawable(this@MainActivity, 14f, UiKit.SURFACE_ELEVATED, UiKit.BORDER_SUBTLE)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        content.addView(input)

        val saveBtn = TextView(this).apply {
            text = "Speichern"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = true)
            gravity = Gravity.CENTER
            background = UiKit.pillDrawable(this@MainActivity, palette.accent)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            setOnClickListener {
                prefs.dailyAnchor = input.text?.toString().orEmpty()
                dialogRef?.dismiss()
                updateClockAndPalette(shiftPixels = false)
            }
        }
        content.addView(saveBtn)
        dialogRef = UiKit.showBottomSheet(this, content, mainColumn, isEffectiveBlur())
    }

    private fun showMindfulPauseDialog(entry: AppEntry) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        var remaining = prefs.pauseSeconds
        var countdownRunnable: Runnable? = null

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(dp(32), dp(32), dp(32), dp(32))
        }

        val label = TextView(this).apply {
            text = entry.label
            setTextColor(palette.clockPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = true)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(28))
        }

        val breathing = BreathingCircleView(this, palette.accent)

        val statusText = TextView(this).apply {
            text = "Kurz durchatmen · ${remaining}s"
            setTextColor(palette.metaText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            letterSpacing = 0.10f
            gravity = Gravity.CENTER
            setPadding(0, dp(26), 0, dp(30))
        }

        val openBtn = TextView(this).apply {
            text = "Öffnen"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = true)
            gravity = Gravity.CENTER
            background = UiKit.pillDrawable(this@MainActivity, palette.accent)
            setPadding(dp(32), dp(12), dp(32), dp(12))
            alpha = 0f
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            }
            setOnClickListener {
                dialog.dismiss()
                launchNow(entry)
            }
        }

        val cancelBtn = TextView(this).apply {
            text = "Doch nicht"
            setTextColor(palette.metaText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(10), dp(24), dp(10))
            setOnClickListener { dialog.dismiss() }
        }

        root.addView(label)
        root.addView(breathing)
        root.addView(statusText)
        root.addView(openBtn)
        root.addView(cancelBtn)

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            @Suppress("DEPRECATION")
            statusBarColor = Color.BLACK
            @Suppress("DEPRECATION")
            navigationBarColor = Color.BLACK
            WindowCompat.getInsetsController(this, decorView).isAppearanceLightNavigationBars = false
        }

        countdownRunnable = object : Runnable {
            override fun run() {
                remaining--
                if (remaining > 0) {
                    statusText.text = "Kurz durchatmen · ${remaining}s"
                    mainHandler.postDelayed(this, 1000L)
                } else {
                    statusText.text = "Bewusst öffnen?"
                    openBtn.isEnabled = true
                    openBtn.animate().alpha(1f).setDuration(260L).start()
                }
            }
        }
        dialog.setOnDismissListener {
            countdownRunnable?.let { mainHandler.removeCallbacks(it) }
        }

        dialog.show()
        mainHandler.postDelayed(countdownRunnable, 1000L)
    }

    private fun maybeAskDefaultLauncherOnce() {
        if (prefs.askedDefaultLauncher || isDefaultLauncher()) return
        prefs.askedDefaultLauncher = true
        mainHandler.postDelayed({
            if (!isFinishing && !isDestroyed && !isDefaultLauncher()) {
                showDefaultLauncherSheet()
            }
        }, 550L)
    }

    private fun isDefaultLauncher(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return rm.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val res = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return res?.activityInfo?.packageName == packageName
    }

    private fun requestDefaultLauncher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                    return
                } catch (_: Exception) {
                }
            }
        }
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun showDefaultLauncherSheet() {
        var dialogRef: Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val badgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        badgeRow.addView(LineIconView(this, IconType.HOME, palette.accent, 20))
        badgeRow.addView(TextView(this).apply {
            text = "STANDARD-LAUNCHER"
            setTextColor(palette.accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
            letterSpacing = 0.12f
            setPadding(dp(8), 0, 0, 0)
        })

        val title = TextView(this).apply {
            text = "Als Startbildschirm festlegen?"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = true)
            setPadding(0, 0, 0, dp(6))
        }

        val subtitle = TextView(this).apply {
            text = "So landest du beim Druck auf Home immer direkt in deinem OLED-Launcher. Du kannst das später jederzeit in den Einstellungen ändern."
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(0, 0, 0, dp(20))
        }

        val primaryBtn = TextView(this).apply {
            text = "Jetzt festlegen"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = true)
            gravity = Gravity.CENTER
            background = UiKit.pillDrawable(this@MainActivity, palette.accent)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            setOnClickListener {
                dialogRef?.dismiss()
                requestDefaultLauncher()
            }
        }

        val laterBtn = TextView(this).apply {
            text = "Später"
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            background = UiKit.rippleSelectable(this@MainActivity, 999f, UiKit.SURFACE_ELEVATED, UiKit.BORDER_SUBTLE)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { dialogRef?.dismiss() }
        }

        content.addView(badgeRow)
        content.addView(title)
        content.addView(subtitle)
        content.addView(primaryBtn)
        content.addView(laterBtn)

        dialogRef = UiKit.showBottomSheet(this, content, mainColumn, isEffectiveBlur())
    }

    private fun registerSystemReceivers() {
        val timeFilter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(timeReceiver, timeFilter, Context.RECEIVER_NOT_EXPORTED)
            registerReceiver(packageReceiver, pkgFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(timeReceiver, timeFilter)
            @Suppress("DEPRECATION")
            registerReceiver(packageReceiver, pkgFilter)
        }
    }

    private fun readBatteryInfo(): Pair<Int, Boolean>? {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        if (level < 0 || scale <= 0) return null
        val pct = (level * 100) / scale
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    private fun reloadApps() {
        executor.execute {
            val loadedAll = repository.loadAllApps(includeHidden = true)
            val hidden = prefs.getHiddenApps()
            val visible = loadedAll.filterNot { hidden.contains(it.componentKey) }
            mainHandler.post {
                allAppsIncludingHidden = loadedAll
                allVisibleApps = visible
                rebuildRows(allowAutoLaunch = false)
            }
        }
    }

    private fun rebuildRows(allowAutoLaunch: Boolean) {
        rows.clear()
        sectionPositions.clear()

        val focusActive = prefs.isFocusEffective()
        val focusBlocked = if (focusActive) prefs.getFocusBlockedApps() else emptySet()

        val query = currentQuery.trim()
        if (query.isNotEmpty()) {
            val searchPool = if (prefs.searchHiddenApps) allAppsIncludingHidden else allVisibleApps
            val filtered = searchPool.filter { app ->
                !focusBlocked.contains(app.componentKey) && (
                    app.label.contains(query, ignoreCase = true) ||
                        app.originalLabel.contains(query, ignoreCase = true)
                    )
            }
            for (app in filtered) {
                rows.add(ListRow.App(app, isFavoriteSection = false))
            }
            scrubberView.visibility = View.GONE
            adapter.notifyDataSetChanged()

            if (allowAutoLaunch && prefs.autoLaunchSingleResult && filtered.size == 1) {
                launchWithOptionalPause(filtered.first())
            }
            return
        }

        scrubberView.visibility = View.VISIBLE

        val activeApps = if (focusActive) {
            allVisibleApps.filterNot { focusBlocked.contains(it.componentKey) }
        } else {
            allVisibleApps
        }
        val appByKey = activeApps.associateBy { it.componentKey }

        val favKeys = when {
            focusActive && prefs.getFocusFavorites().isNotEmpty() -> prefs.getFocusFavorites()
            prefs.useDynamicFavorites && prefs.getTopUsedApps(5).isNotEmpty() -> prefs.getTopUsedApps(5)
            else -> prefs.getFavorites()
        }
        val favorites = favKeys.mapNotNull { appByKey[it] }
        val favHeaderTitle = when {
            focusActive -> "FOKUS"
            prefs.useDynamicFavorites -> "HÄUFIG"
            else -> "FAVORITEN"
        }

        val allSections = mutableListOf<Char>()
        if (favorites.isNotEmpty()) allSections.add('★')
        var prevSec: Char? = null
        for (app in activeApps) {
            val sec = app.indexChar
            if (sec != prevSec) {
                allSections.add(sec)
                prevSec = sec
            }
        }
        scrubberView.setSections(allSections)

        val sideHint = if (prefs.leftHandedMode) "LINKS" else "RECHTS"
        if (isEffectiveZen() && !zenDrawerOpen) {
            if (favorites.isNotEmpty()) {
                sectionPositions['★'] = rows.size
                rows.add(ListRow.Header(favHeaderTitle, '★', isFavoriteHeader = true))
                for (fav in favorites) {
                    rows.add(ListRow.App(fav, isFavoriteSection = true))
                }
                rows.add(ListRow.Hint("$sideHint ZIEHEN · AB MITTE = MAGNET"))
            } else {
                rows.add(ListRow.Hint("$sideHint ZIEHEN FÜR ALLE APPS  ·  ANTIPPEN ZUM ÖFFNEN"))
            }
            adapter.notifyDataSetChanged()
            return
        }

        if (favorites.isNotEmpty()) {
            sectionPositions['★'] = rows.size
            rows.add(ListRow.Header(favHeaderTitle, '★', isFavoriteHeader = true))
            for (fav in favorites) {
                rows.add(ListRow.App(fav, isFavoriteSection = true))
            }
            rows.add(ListRow.Divider)
        }

        var lastSection: Char? = null
        for (app in activeApps) {
            val sec = app.indexChar
            if (sec != lastSection) {
                sectionPositions[sec] = rows.size
                rows.add(ListRow.Header(sec.toString(), sec, isFavoriteHeader = false))
                lastSection = sec
            }
            rows.add(ListRow.App(app, isFavoriteSection = false))
        }

        adapter.notifyDataSetChanged()
    }

    private fun launchWithOptionalPause(entry: AppEntry) {
        if (searchContainer.visibility == View.VISIBLE) closeSearch()
        if (prefs.isPausedApp(entry.componentKey)) {
            showMindfulPauseDialog(entry)
        } else {
            launchNow(entry)
        }
    }

    private fun launchNow(entry: AppEntry) {
        prefs.recordAppLaunch(entry.componentKey)
        if (!repository.launchApp(entry)) {
            Toast.makeText(this, "App konnte nicht gestartet werden", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSearch() {
        searchContainer.animate().cancel()
        searchContainer.visibility = View.VISIBLE
        searchContainer.alpha = 0f
        searchContainer.translationY = -dp(10).toFloat()
        searchContainer.scaleX = 0.96f
        searchContainer.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .setDuration(190L)
            .setInterpolator(DecelerateInterpolator(2.2f))
            .start()

        searchInput.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeSearch() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.setText("")
        currentQuery = ""
        searchContainer.animate().cancel()
        searchContainer.animate()
            .alpha(0f)
            .translationY(-dp(8).toFloat())
            .setDuration(140L)
            .withEndAction {
                searchContainer.visibility = View.GONE
                searchContainer.translationY = 0f
            }
            .start()
        rebuildRows(allowAutoLaunch = false)
    }

    private fun openClockApp() {
        try { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) } catch (_: Exception) {}
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun showAppOptionsSheet(entry: AppEntry) {
        var dialogRef: Dialog? = null
        val focusMode = prefs.isFocusEffective()
        val isFav = if (focusMode) prefs.isFocusFavorite(entry.componentKey) else prefs.isFavorite(entry.componentKey)
        val isPaused = prefs.isPausedApp(entry.componentKey)
        val isFocusBlocked = prefs.isFocusBlocked(entry.componentKey)
        val count = prefs.getLaunchCount(entry.componentKey)

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        content.addView(TextView(this).apply {
            text = entry.label
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = true)
        })
        content.addView(TextView(this).apply {
            text = if (count > 0) "${entry.packageName}  ·  ${count}× geöffnet" else entry.packageName
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            setPadding(0, dp(2), 0, dp(12))
        })
        content.addView(View(this).apply {
            setBackgroundColor(UiKit.DIVIDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                bottomMargin = dp(6)
            }
        })

        fun addAction(icon: IconType, label: String, tint: Int = UiKit.TEXT_PRIMARY, onClick: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiKit.rippleSelectable(this@MainActivity, 12f)
                setPadding(dp(8), dp(11), dp(8), dp(11))
                setOnClickListener {
                    dialogRef?.dismiss()
                    onClick()
                }
            }
            row.addView(LineIconView(this, icon, tint, 18))
            row.addView(TextView(this).apply {
                text = label
                setTextColor(tint)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = false)
                setPadding(dp(14), 0, 0, 0)
            })
            content.addView(row)
        }

        val favLabel = when {
            focusMode && isFav -> "Aus Fokus-Favoriten entfernen"
            focusMode -> "Zu Fokus-Favoriten hinzufügen"
            isFav -> "Aus Favoriten entfernen"
            else -> "Zu Favoriten hinzufügen"
        }
        addAction(
            if (isFav) IconType.STAR_FILLED else IconType.STAR,
            favLabel,
            if (isFav) palette.accent else UiKit.TEXT_PRIMARY
        ) {
            if (focusMode) prefs.toggleFocusFavorite(entry.componentKey) else prefs.toggleFavorite(entry.componentKey)
            rebuildRows(allowAutoLaunch = false)
        }

        addAction(
            IconType.PAUSE,
            if (isPaused) "Achtsamkeits-Bremse aus" else "Achtsamkeits-Bremse (${prefs.pauseSeconds}s)",
            if (isPaused) palette.accent else UiKit.TEXT_PRIMARY
        ) {
            val on = prefs.togglePausedApp(entry.componentKey)
            Toast.makeText(
                this,
                if (on) "Bremse für ${entry.label} aktiv" else "Bremse entfernt",
                Toast.LENGTH_SHORT
            ).show()
        }

        addAction(
            IconType.FOCUS,
            if (isFocusBlocked) "Im Fokus-Modus wieder zeigen" else "Im Fokus-Modus ausblenden",
            if (isFocusBlocked) palette.accent else UiKit.TEXT_PRIMARY
        ) {
            val blocked = prefs.toggleFocusBlocked(entry.componentKey)
            rebuildRows(allowAutoLaunch = false)
            Toast.makeText(
                this,
                if (blocked) "Im Fokus-Modus verborgen" else "Im Fokus-Modus sichtbar",
                Toast.LENGTH_SHORT
            ).show()
        }

        addAction(IconType.EDIT, "Umbenennen") { showRenameSheet(entry) }
        addAction(IconType.HIDE, "Dauerhaft ausblenden") {
            prefs.hideApp(entry.componentKey)
            reloadApps()
        }
        addAction(IconType.INFO, "App-Info") {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${entry.packageName}")))
            } catch (_: Exception) {}
        }
        addAction(IconType.TRASH, "Deinstallieren", UiKit.DANGER) {
            try {
                startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${entry.packageName}")))
            } catch (_: Exception) {}
        }

        dialogRef = UiKit.showBottomSheet(this, content, mainColumn, isEffectiveBlur())
    }

    private fun showRenameSheet(entry: AppEntry) {
        var dialogRef: Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        content.addView(TextView(this).apply {
            text = "App umbenennen"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = true)
        })
        content.addView(TextView(this).apply {
            text = "Leer lassen für den Originalnamen (${entry.originalLabel})"
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(4), 0, dp(14))
        })

        val input = EditText(this).apply {
            setText(entry.label)
            hint = entry.originalLabel
            setTextColor(UiKit.TEXT_PRIMARY)
            setHintTextColor(UiKit.TEXT_MUTED)
            background = UiKit.cardDrawable(this@MainActivity, 14f, UiKit.SURFACE_ELEVATED, UiKit.BORDER_SUBTLE)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        content.addView(input)

        val saveBtn = TextView(this).apply {
            text = "Speichern"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = true)
            gravity = Gravity.CENTER
            background = UiKit.pillDrawable(this@MainActivity, palette.accent)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            setOnClickListener {
                prefs.setCustomLabel(entry.componentKey, input.text?.toString())
                dialogRef?.dismiss()
                reloadApps()
            }
        }
        content.addView(saveBtn)
        dialogRef = UiKit.showBottomSheet(this, content, mainColumn, isEffectiveBlur())
    }

    private fun dp(value: Int): Int = UiKit.dp(this, value)

    private sealed class ListRow {
        data class Header(val title: String, val sectionChar: Char, val isFavoriteHeader: Boolean) : ListRow()
        object Divider : ListRow()
        data class App(val entry: AppEntry, val isFavoriteSection: Boolean) : ListRow()
        data class Hint(val text: String) : ListRow()
    }

    private inner class AppListAdapter : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getViewTypeCount(): Int = 4
        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is ListRow.Header -> 0
            is ListRow.Divider -> 1
            is ListRow.App -> 2
            is ListRow.Hint -> 3
        }

        override fun isEnabled(position: Int): Boolean =
            rows[position] is ListRow.App || rows[position] is ListRow.Hint

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = when (val row = rows[position]) {
                is ListRow.Header -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        background = null
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                        typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
                        letterSpacing = 0.16f
                        setPadding(dp(22), dp(12), dp(14), dp(3))
                    }
                    val col = if (row.isFavoriteHeader) palette.accent else palette.headerText
                    tv.text = row.title
                    tv.setTextColor(col)
                    tv.tag = col
                    tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
                    tv
                }
                is ListRow.Divider -> {
                    val box = (convertView as? FrameLayout) ?: FrameLayout(this@MainActivity).apply {
                        background = null
                        setPadding(dp(22), dp(8), dp(14), dp(5))
                        addView(View(this@MainActivity).apply {
                            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                        })
                    }
                    box.getChildAt(0)?.setBackgroundColor(palette.divider)
                    box
                }
                is ListRow.App -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        background = null
                    }
                    val padV = dp(prefs.rowPaddingDp)
                    val col = if (row.isFavoriteSection) palette.favText else palette.appText
                    tv.setPadding(dp(22), padV, dp(14), padV)
                    tv.text = row.entry.label
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.textSizeSp)
                    tv.typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = row.isFavoriteSection)
                    tv.letterSpacing = if (prefs.fontStyle == 0) -0.01f else 0f
                    tv.setTextColor(col)
                    tv.tag = col
                    tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
                    tv
                }
                is ListRow.Hint -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        background = null
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
                        letterSpacing = 0.10f
                        setPadding(dp(22), dp(24), dp(22), dp(14))
                    }
                    tv.text = row.text
                    tv.setTextColor(palette.metaText)
                    tv.tag = palette.metaText
                    tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
                    tv
                }
            }
            view.translationX = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            view.alpha = 1f
            rowSuctionMap.remove(view)
            return view
        }
    }
}
