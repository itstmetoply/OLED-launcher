package de.minimal.oledlauncher

import android.app.Dialog
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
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
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Choreographer
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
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
    private lateinit var notifContainer: LinearLayout
    private lateinit var iconsCol: LinearLayout
    private lateinit var searchIconView: LineIconView
    private lateinit var settingsIconView: LineIconView
    private lateinit var letterLoupeView: LetterLoupeView
    private lateinit var launcherLayer: FrameLayout
    private lateinit var focusDeckView: LinearLayout
    private lateinit var deckTimerDisplay: TextView
    private lateinit var deckTimerControls: LinearLayout
    private lateinit var deckTimerPauseBtn: TextView
    private lateinit var deckNoteInput: EditText
    private lateinit var deckNoteClearBtn: TextView
    private lateinit var deckAppsGrid: LinearLayout
    private lateinit var deckFlashBtn: LinearLayout
    private lateinit var deckFlashLabel: TextView
    private lateinit var deckFlashIcon: LineIconView
    private lateinit var deckWakeIcon: LineIconView
    private lateinit var deckHeaderHint: TextView
    private val deckTimerChips = mutableListOf<Pair<Int, TextView>>()
    private lateinit var searchContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var listView: ListView
    private lateinit var scrubberView: AlphabetScrubberView
    private lateinit var touchGlowView: TouchGlowView
    private lateinit var topStatusScrim: View
    private lateinit var bottomNavScrim: View

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var allVisibleApps: List<AppEntry> = emptyList()
    private var allAppsIncludingHidden: List<AppEntry> = emptyList()
    private val rows = mutableListOf<ListRow>()
    private val sectionPositions = mutableMapOf<Char, Int>()
    private val sectionAppPositions = mutableMapOf<Char, MutableList<Int>>()
    private var lastScrubbedAdapterPos: Int = -1
    private var lastScrubHapticMs: Long = 0L
    private var currentQuery: String = ""
    private var zenDrawerOpen: Boolean = false

    private var headerTapCount: Int = 0
    private var lastHeaderTapTime: Long = 0L

    // Fokus- & Utility-Deck + 3-Phasen-Header-Swipe
    private var focusDeckOpen: Boolean = false
    private var stayAwakeActive: Boolean = false
    private var headerSwipeTracking: Boolean = false
    private var headerSwipeDownX: Float = 0f
    private var headerSwipeDownY: Float = 0f
    private var headerSwipeSnapped: Boolean = false
    private var headerSwipeConsumed: Boolean = false
    private var suppressNoteWatcher: Boolean = false
    private var timerLoopRunning: Boolean = false
    private val timerTickRunnable = object : Runnable {
        override fun run() {
            if (!timerLoopRunning || isFinishing || isDestroyed) return
            updateTimerUi(fromTick = true)
            if (isTimerRunningNow()) {
                mainHandler.postDelayed(this, 500L)
            } else {
                timerLoopRunning = false
            }
        }
    }
    private val notifListener: () -> Unit = { updateNotificationSummary() }
    private var activeNotifPackages: Set<String> = emptySet()
    private var lastNavBarBottomPx: Int = 0
    private var isImeOpen: Boolean = false

    private var currentBatteryPct: Int = 100
    private var currentBatteryCharging: Boolean = false
    private var pixelShiftStep: Int = 0
    private var palette: LauncherPalette = LauncherPalette(
        Color.WHITE, Color.LTGRAY, Color.WHITE, Color.GRAY, Color.GRAY,
        Color.WHITE, Color.DKGRAY, Color.GRAY, Color.GRAY, Color.DKGRAY,
        Color.DKGRAY, Color.GRAY, Color.DKGRAY
    )

    // 120Hz Wellen-, Magnet- & 3D-Trommel-Zustand
    private var listWaveSigmaPx: Float = 0f
    private var listWavePullPx: Float = 0f
    private var drumArcDepthPx: Float = 0f
    private var capturedAppEntry: AppEntry? = null
    private var capturedAdapterPos: Int = -1
    private var magnetAnchorY: Float = 0f
    private var magnetLastX: Float = 0f
    private var magnetLastY: Float = 0f
    private val rowSuctionMap = HashMap<View, Float>()
    private val rowBlurCache = HashMap<View, Float>()
    private var clockBlurRadius: Float = 0f

    // Organisches Scroll-Schwammig-Nachfedern
    private val scrollSwaySpring = SpringValue(0f, stiffness = 175f, dampingRatio = 0.62f)
    private var lastScrollChildTop: Int = 0
    private var lastScrollFirstPos: Int = -1
    private var swayLoopRunning: Boolean = false
    private var lastSwayNanos: Long = 0L

    private var activeWaveAmt: Float = 0f
    private var activeMagnetAmt: Float = 0f
    private var activeProximity: Float = 0f
    private var activeFingerScreenX: Float = 0f
    private var activeFingerY: Float = 0f
    private var activeMagnetLocked: Boolean = false

    private lateinit var adapter: AppListAdapter
    private lateinit var gestureDetector: GestureDetector
    private lateinit var clockGestureDetector: GestureDetector

    private val swayFrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val dt = if (lastSwayNanos == 0L) 0.008f else (frameTimeNanos - lastSwayNanos) / 1_000_000_000f
            lastSwayNanos = frameTimeNanos
            val active = scrollSwaySpring.step(dt)
            applyListTransforms()
            if (active) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                swayLoopRunning = false
                lastSwayNanos = 0L
            }
        }
    }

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
        listWaveSigmaPx = UiKit.dpF(this, 96f)
        listWavePullPx = UiKit.dpF(this, 34f)
        drumArcDepthPx = UiKit.dpF(this, 18f)

        UiKit.applyOledSystemBars(this, prefs.hideStatusBar, prefs.hideNavBar, adjustNothing = true)
        setupGestureDetectors()
        setContentView(buildUi())

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    searchContainer.visibility == View.VISIBLE -> closeSearch()
                    focusDeckOpen -> setFocusDeckOpen(false, animate = true)
                    isEffectiveZen() && zenDrawerOpen -> closeZenDrawer()
                }
            }
        })

        registerSystemReceivers()
        OledNotificationService.addListener(notifListener)
        updateClockAndPalette(shiftPixels = false)
        updateNotificationSummary()
        reloadApps()
        maybeAskDefaultLauncherOnce()
    }

    override fun onResume() {
        super.onResume()
        UiKit.applyOledSystemBars(this, prefs.hideStatusBar, prefs.hideNavBar, adjustNothing = true)
        zenDrawerOpen = false
        capturedAppEntry = null
        capturedAdapterPos = -1
        activeWaveAmt = 0f
        activeMagnetAmt = 0f
        activeProximity = 0f
        activeMagnetLocked = false
        lastScrubbedAdapterPos = -1
        rowSuctionMap.clear()
        clearAllRowBlurs()
        setClockDepthBlur(0f)
        MotionKit.clearBlur(mainColumn)
        scrubberView.resetGesture()
        letterLoupeView.alpha = 0f
        letterLoupeView.visibility = View.GONE
        syncImeAndScrubberVisibility()

        OledNotificationService.addListener(notifListener)
        OledNotificationService.forceRefresh(this)
        scrubberView.setDeadzoneDp(prefs.swipeDeadzoneDp)
        updateClockAndPalette(shiftPixels = false)
        updateNotificationSummary()
        syncDeckNoteFromPrefs()
        updateTimerUi(fromTick = false)
        ensureTimerLoopIfNeeded()
        updateFlashlightButtonStyle()
        reloadApps()

        mainColumn.alpha = 0.90f
        mainColumn.animate()
            .alpha(1f)
            .setDuration(140L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::prefs.isInitialized) {
            UiKit.applyOledSystemBars(this, prefs.hideStatusBar, prefs.hideNavBar, adjustNothing = true)
            syncImeAndScrubberVisibility()
            applyListTransforms()
        }
    }

    override fun onPause() {
        super.onPause()
        OledNotificationService.removeListener(notifListener)
        if (::scrubberView.isInitialized) scrubberView.resetGesture()
        if (::letterLoupeView.isInitialized) {
            letterLoupeView.alpha = 0f
            letterLoupeView.visibility = View.GONE
        }
        activeWaveAmt = 0f
        activeMagnetAmt = 0f
        activeProximity = 0f
        activeMagnetLocked = false
        lastScrubbedAdapterPos = -1
        clearAllRowBlurs()
        setClockDepthBlur(0f)
        if (::mainColumn.isInitialized) MotionKit.clearBlur(mainColumn)
        timerLoopRunning = false
        mainHandler.removeCallbacks(timerTickRunnable)
        setStayAwake(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        swayLoopRunning = false
        timerLoopRunning = false
        mainHandler.removeCallbacks(timerTickRunnable)
        Choreographer.getInstance().removeFrameCallback(swayFrameCallback)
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

    private fun startSwayLoop() {
        if (!swayLoopRunning) {
            swayLoopRunning = true
            lastSwayNanos = 0L
            Choreographer.getInstance().postFrameCallback(swayFrameCallback)
        }
    }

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
        val remTimerMs = getRemainingTimerMs()
        if (remTimerMs > 0L) {
            parts.add(formatDurationMmSs(remTimerMs))
        }
        when {
            isEco -> parts.add("ECO")
            prefs.isFocusEffective() -> parts.add("FOKUS")
            isNight -> parts.add("NACHT")
        }
        metaTextView.text = parts.joinToString("  ·  ")

        // Akku-Schutz für Wachhalten: unter 15% ohne Ladekabel automatisch aus
        if (stayAwakeActive && currentBatteryPct <= 15 && !currentBatteryCharging) {
            setStayAwake(false)
        }

        val deckClockOffsetY = if (focusDeckOpen) dp(10).toFloat() else 0f
        if (shiftPixels && prefs.pixelShiftEnabled) {
            pixelShiftStep = (pixelShiftStep + 1) % 8
            val angle = pixelShiftStep * (PI / 4.0)
            val radius = UiKit.dpF(this, 2.2f)
            clockContainer.translationX = (cos(angle) * radius).toFloat()
            clockContainer.translationY = deckClockOffsetY + (sin(angle) * radius).toFloat()
        } else if (!prefs.pixelShiftEnabled) {
            clockContainer.translationX = 0f
            clockContainer.translationY = deckClockOffsetY
        }
        updateNotificationSummary()
    }

    private fun applyVisualPreferences(isNight: Boolean, isEco: Boolean) {
        clockContainer.visibility = if (prefs.showClock) View.VISIBLE else View.GONE

        val leftHanded = prefs.leftHandedMode
        scrubberView.setLeftHanded(leftHanded)
        scrubberView.setCurved3d(prefs.curved3dEnabled)
        scrubberView.applyColors(palette.accent, palette.scrubberRest, palette.scrubberActiveDim)
        val scrubLp = scrubberView.layoutParams as FrameLayout.LayoutParams
        val targetGrav = if (leftHanded) Gravity.START else Gravity.END
        if (scrubLp.gravity != targetGrav) {
            scrubLp.gravity = targetGrav
            scrubberView.layoutParams = scrubLp
        }

        val iconsLp = iconsCol.layoutParams as FrameLayout.LayoutParams
        val targetIconGrav = Gravity.TOP or (if (leftHanded) Gravity.START else Gravity.END)
        if (iconsLp.gravity != targetIconGrav) {
            iconsLp.gravity = targetIconGrav
            iconsCol.layoutParams = iconsLp
        }

        letterLoupeView.setAccentColor(palette.accent)
        scrubberView.setDeadzoneDp(prefs.swipeDeadzoneDp)
        updateFocusDeckTheme()

        val sidePadLeft = if (leftHanded) dp(42) else 0
        val sidePadRight = if (leftHanded) 0 else dp(42)
        listView.setPadding(sidePadLeft, dp(14), sidePadRight, listView.paddingBottom)
        val scrubBottom = if (prefs.hideNavBar) dp(68) else lastNavBarBottomPx + dp(84)
        scrubberView.setPadding(0, dp(10), 0, scrubBottom)

        touchGlowView.setAccentColor(palette.accent)
        if (!prefs.touchGlowEnabled || isEco) touchGlowView.clear()

        dotClockView.setColors(
            palette.clockPrimary,
            palette.accent,
            if (isNight) Color.parseColor("#1A0505") else Color.parseColor("#0F0F0F")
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
                metaTextView.setPadding(dp(12), dp(6), dp(12), 0)
            }
            1 -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.VISIBLE
                timeTextView.visibility = View.GONE
                metaTextView.setPadding(dp(12), dp(8), dp(12), 0)
            }
            2 -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.VISIBLE
                timeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
                timeTextView.typeface = UiKit.monoTypeface(this, bold = true)
                metaTextView.setPadding(0, dp(4), 0, 0)
            }
            else -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.VISIBLE
                timeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 62f)
                timeTextView.typeface = UiKit.typefaceFor(this, 0, bold = false)
                metaTextView.setPadding(0, dp(4), 0, 0)
            }
        }

        adapter.notifyDataSetChanged()
        if (::deckAppsGrid.isInitialized) {
            refreshFocusDeckApps()
        }
        listView.post { applyListTransforms() }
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
            LauncherPrefs.ACTION_FOCUS_DECK -> {
                setFocusDeckOpen(!focusDeckOpen, animate = true)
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

        // Großer, zentrierter Always-On Header
        topFrame = FrameLayout(this).apply {
            setPadding(dp(16), dp(14), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        clockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL
            )
            setOnTouchListener { _, ev ->
                handleClockHeaderTouch(ev)
            }
        }

        timeTextView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 62f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = false)
            letterSpacing = -0.035f
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }

        dotClockView = DotClockView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        stackedClockView = StackedClockView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }

        metaTextView = TextView(this).apply {
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            letterSpacing = 0.12f
            isSingleLine = true
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(8), dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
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
            setPadding(dp(12), dp(6), dp(12), dp(2))
            setOnClickListener { showAnchorSheet() }
        }

        clockContainer.addView(timeTextView)
        clockContainer.addView(dotClockView)
        clockContainer.addView(stackedClockView)
        clockContainer.addView(metaTextView)
        notifContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        clockContainer.addView(batteryBarView)
        clockContainer.addView(anchorTextView)
        clockContainer.addView(notifContainer)

        iconsCol = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
        }

        searchIconView = LineIconView(this, IconType.SEARCH, Color.parseColor("#353535"), 17)
        settingsIconView = LineIconView(this, IconType.SETTINGS, Color.parseColor("#353535"), 17)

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

        // Hauptbereich: 3D-gekrümmte App-Trommel + gekrümmtes Magnet-Buchstabenrad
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
            setPadding(0, dp(14), dp(38), dp(52))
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

        listView.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) {
                    scrollSwaySpring.target = 0f
                    startSwayLoop()
                }
            }

            override fun onScroll(
                view: AbsListView?,
                firstVisibleItem: Int,
                visibleItemCount: Int,
                totalItemCount: Int
            ) {
                val firstChild = listView.getChildAt(0)
                if (firstChild != null && prefs.curved3dEnabled) {
                    val topNow = firstChild.top
                    if (lastScrollFirstPos == firstVisibleItem) {
                        val dy = (topNow - lastScrollChildTop).toFloat()
                        if (abs(dy) > 0.5f) {
                            scrollSwaySpring.velocity =
                                (scrollSwaySpring.velocity + dy * 1.6f).coerceIn(-120f, 120f)
                            scrollSwaySpring.target = 0f
                            startSwayLoop()
                        }
                    }
                    lastScrollFirstPos = firstVisibleItem
                    lastScrollChildTop = topNow
                }
                applyListTransforms()
            }
        })

        val topFade = View(this).apply {
            background = UiKit.fadeEdgeDrawable(topToBottom = true)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(34),
                Gravity.TOP
            )
        }

        val bottomFade = View(this).apply {
            background = UiKit.fadeEdgeDrawable(topToBottom = false)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56),
                Gravity.BOTTOM
            )
        }

        scrubberView = AlphabetScrubberView(this).apply {
            setPadding(0, dp(10), 0, dp(22))
            layoutParams = FrameLayout.LayoutParams(
                dp(106),
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END
            )
            onSectionPositionChanged = { ch, subFraction, fingerY, isNewSection ->
                letterLoupeView.setLetter(ch)
                letterLoupeView.setProgress(subFraction)
                if (isEffectiveZen() && !zenDrawerOpen) {
                    zenDrawerOpen = true
                    rebuildRows(allowAutoLaunch = false)
                }
                val appList = sectionAppPositions[ch]
                val targetPos = if (!appList.isNullOrEmpty()) {
                    val subIdx = (subFraction * appList.size).toInt().coerceIn(0, appList.lastIndex)
                    appList[subIdx]
                } else {
                    sectionPositions[ch]
                }
                if (targetPos != null && targetPos != lastScrubbedAdapterPos) {
                    lastScrubbedAdapterPos = targetPos
                    val appHalfH = dp(prefs.rowPaddingDp) +
                        (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, prefs.textSizeSp, resources.displayMetrics) * 0.55f).toInt()
                    val desiredAppCenterY = fingerY.toInt() - dp(10)
                    val offsetInList = desiredAppCenterY - appHalfH - listView.paddingTop
                    listView.setSelectionFromTop(targetPos, offsetInList)
                    listView.post { applyListTransforms() }

                    val nowMs = android.os.SystemClock.uptimeMillis()
                    if (prefs.hapticFeedback && (isNewSection || nowMs - lastScrubHapticMs >= 70L)) {
                        lastScrubHapticMs = nowMs
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }
            onMagnetModeChanged = { magnetActive ->
                if (prefs.hapticFeedback) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                if (magnetActive) {
                    val lockedRow = rows.getOrNull(lastScrubbedAdapterPos) as? ListRow.App
                    if (lockedRow != null) {
                        capturedAdapterPos = lastScrubbedAdapterPos
                        capturedAppEntry = lockedRow.entry
                    } else {
                        capturedAdapterPos = -1
                        capturedAppEntry = null
                    }
                    magnetAnchorY = scrubberView.currentFingerY
                    magnetLastX = scrubberView.currentFingerScreenX
                    magnetLastY = scrubberView.currentFingerY
                } else {
                    capturedAppEntry = null
                    capturedAdapterPos = -1
                            }
            }
            onScrubStateChanged = { active, launchCaptured ->
                if (active) {
                    capturedAppEntry = null
                    capturedAdapterPos = -1
                    lastScrubbedAdapterPos = -1
                    rowSuctionMap.clear()
                    if (isEffectiveZen() && !zenDrawerOpen) {
                        zenDrawerOpen = true
                        rebuildRows(allowAutoLaunch = false)
                    }
                } else {
                    val toLaunch = if (launchCaptured) capturedAppEntry else null
                    capturedAppEntry = null
                    capturedAdapterPos = -1
                    lastScrubbedAdapterPos = -1
                    if (toLaunch != null) {
                        launchWithOptionalPause(toLaunch)
                    }
                }
            }
            onWaveFrame = { waveAmt, magnetAmt, proximity, fingerScreenX, fingerY, magnetActive ->
                activeWaveAmt = waveAmt
                activeMagnetAmt = magnetAmt
                activeProximity = proximity
                activeFingerScreenX = fingerScreenX
                activeFingerY = fingerY
                activeMagnetLocked = magnetActive
                applyListTransforms()
            }
        }

        letterLoupeView = LetterLoupeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            )
        }

        launcherLayer = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        launcherLayer.addView(listView)
        launcherLayer.addView(topFade)
        launcherLayer.addView(bottomFade)
        launcherLayer.addView(scrubberView)
        launcherLayer.addView(letterLoupeView)

        focusDeckView = buildFocusDeckView()
        contentArea.addView(launcherLayer)
        contentArea.addView(focusDeckView)

        mainColumn.addView(topFrame)
        mainColumn.addView(searchContainer)
        mainColumn.addView(contentArea)

        touchGlowView = TouchGlowView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        topStatusScrim = View(this).apply {
            setBackgroundColor(Color.BLACK)
            elevation = dp(12).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44),
                Gravity.TOP
            )
        }

        bottomNavScrim = View(this).apply {
            setBackgroundColor(Color.BLACK)
            elevation = dp(12).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                Gravity.BOTTOM
            )
        }

        root.addView(mainColumn)
        root.addView(touchGlowView)
        root.addView(topStatusScrim)
        root.addView(bottomNavScrim)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val navBarIgnoring = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars())
            val statusBarIgnoring = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())

            val topSafe = maxOf(bars.top, cutout.top)
            val scrimTopH = maxOf(topSafe, statusBarIgnoring.top)
            topFrame.setPadding(dp(16), topSafe + dp(6), dp(14), dp(8))
            (topStatusScrim.layoutParams as FrameLayout.LayoutParams).height = scrimTopH
            topStatusScrim.requestLayout()

            val effectiveNavBottom = if (prefs.hideNavBar) 0 else maxOf(bars.bottom, navBarIgnoring.bottom)
            lastNavBarBottomPx = effectiveNavBottom
            (bottomNavScrim.layoutParams as FrameLayout.LayoutParams).height =
                if (ime.bottom > 0 || prefs.hideNavBar) 0 else effectiveNavBottom
            bottomNavScrim.requestLayout()

            isImeOpen = insets.isVisible(WindowInsetsCompat.Type.ime()) || ime.bottom > 0
            val bottomSafe = maxOf(effectiveNavBottom, ime.bottom)
            val sidePadLeft = if (prefs.leftHandedMode) dp(42) else 0
            val sidePadRight = if (prefs.leftHandedMode) 0 else dp(42)
            listView.setPadding(sidePadLeft, dp(14), sidePadRight, bottomSafe + dp(52))
            if (::focusDeckView.isInitialized) {
                focusDeckView.setPadding(dp(18), dp(6), dp(18), bottomSafe + dp(18))
            }

            val scrubBottom = if (prefs.hideNavBar) dp(68) else effectiveNavBottom + dp(84)
            scrubberView.setPadding(0, dp(10), 0, scrubBottom)
            scrubberView.visibility = if (isImeOpen || currentQuery.isNotBlank()) View.GONE else View.VISIBLE

            (bottomFade.layoutParams as FrameLayout.LayoutParams).height = effectiveNavBottom + dp(56)
            bottomFade.requestLayout()

            // HyperOS-Schutz: Status- & Nav-Bar-Hintergrund bei jedem Insets-Event (besonders Tastatur!) hart auf #000000 halten
            UiKit.enforceBlackSystemBarViews(this)
            val needRehideStatus = prefs.hideStatusBar && (insets.isVisible(WindowInsetsCompat.Type.statusBars()) || isImeOpen)
            val needRehideNav = prefs.hideNavBar && !isImeOpen && insets.isVisible(WindowInsetsCompat.Type.navigationBars())
            if (needRehideStatus || needRehideNav) {
                UiKit.applyOledSystemBars(this, prefs.hideStatusBar, prefs.hideNavBar, adjustNothing = true)
            }

            listView.post { applyListTransforms() }
            insets
        }

        return root
    }

    /**
     * Einheitliche 120Hz-Transform-Engine für alle sichtbaren App-Zeilen:
     *  1. 3D-Trommel („ins Display drehen“) + organische Bogenlinie & weiches Scroll-Nachfedern
     *  2. Stufenloses Wachstum & GPU-Tiefenschärfe-Blur, je weiter der Finger nach links zieht
     *  3. Früher, kräftiger Magnet (ab 33% nach innen), der die Ziel-App gestochen scharf
     *     zum Finger saugt und alles drumherum weich in die Tiefe verschwimmen lässt.
     */
    private fun applyListTransforms() {
        if (!::listView.isInitialized || !::clockContainer.isInitialized) return
        val count = listView.childCount
        val listH = listView.height.toFloat().coerceAtLeast(1f)
        val containerW = listView.width.toFloat().coerceAtLeast(1f)

        val waveAmt = activeWaveAmt.coerceIn(0f, 1.25f)
        val magAmt = activeMagnetAmt.coerceIn(0f, 1.25f)
        val prox = activeProximity.coerceIn(0f, 1f)
        val wNorm = waveAmt.coerceIn(0f, 1f)
        val mNorm = magAmt.coerceIn(0f, 1f)
        val leftHanded = prefs.leftHandedMode

        // 0) Buchstaben-Lupe im Kreis bei 120Hz mitführen (blendet im Magnetmodus weich aus)
        updateLetterLoupe(wNorm, mNorm, containerW, listH, leftHanded)

        if (count == 0) {
            setClockDepthBlur(0f)
            return
        }

        val listCenterY = listH * 0.5f
        val halfH = (listH * 0.5f).coerceAtLeast(1f)
        val density = resources.displayMetrics.density
        val cameraDist = 4600f * density

        val curved = prefs.curved3dEnabled
        val centered = prefs.centerAlign
        val rightAligned = leftHanded && !centered
        val blurAllowed = isEffectiveBlur() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val sway = (scrollSwaySpring.value * 0.14f).coerceIn(-10f, 10f)

        val interacting = wNorm > 0.004f || mNorm > 0.004f || prox > 0.004f

        val targetClockBlur = if (blurAllowed && interacting) {
            ((prox - 0.18f).coerceAtLeast(0f) * 14f).coerceIn(0f, 9f)
        } else {
            0f
        }
        setClockDepthBlur(targetClockBlur)

        // Zielhöhe leicht über dem Finger-Punkt (-10dp)
        val focusY = activeFingerY - dp(10).toFloat()

        val firstPos = listView.firstVisiblePosition
        val lastVisPos = firstPos + count - 1
        var bestChildIndex = -1

        if (activeMagnetLocked) {
            // 1) Falls noch keine gültige sichtbare App verriegelt ist, genau einmal sauber einrasten
            val isLockedVisible = capturedAdapterPos in firstPos..lastVisPos &&
                rows.getOrNull(capturedAdapterPos) is ListRow.App

            if (!isLockedVisible) {
                val scrubbedApp = rows.getOrNull(lastScrubbedAdapterPos) as? ListRow.App
                if (scrubbedApp != null && lastScrubbedAdapterPos in firstPos..lastVisPos) {
                    capturedAdapterPos = lastScrubbedAdapterPos
                    capturedAppEntry = scrubbedApp.entry
                    magnetAnchorY = activeFingerY
                } else {
                    var nearestPos = -1
                    var nearestApp: AppEntry? = null
                    var nearestDist = Float.MAX_VALUE
                    for (i in 0 until count) {
                        val adapterPos = firstPos + i
                        val row = rows.getOrNull(adapterPos) as? ListRow.App ?: continue
                        val child = listView.getChildAt(i) ?: continue
                        val cy = child.top + child.height * 0.5f
                        val dist = abs(cy - focusY)
                        if (dist < nearestDist) {
                            nearestDist = dist
                            nearestPos = adapterPos
                            nearestApp = row.entry
                        }
                    }
                    if (nearestPos != -1) {
                        capturedAdapterPos = nearestPos
                        capturedAppEntry = nearestApp
                        magnetAnchorY = activeFingerY
                    }
                }
            } else {
                // 2) Ruhige Hysterese im Magneten: horizontales Weiterziehen nach links verstellt NICHTS
                val frameDx = abs(activeFingerScreenX - magnetLastX)
                val frameDy = abs(activeFingerY - magnetLastY)
                magnetLastX = activeFingerScreenX
                magnetLastY = activeFingerY

                // Bei überwiegend seitlicher Bewegung kleinen Daumen-Bogen weich schlucken
                if (frameDx > frameDy * 1.30f && frameDx > dp(1).toFloat()) {
                    magnetAnchorY += (activeFingerY - magnetAnchorY) * 0.30f
                }

                val stepThresholdPx = when (prefs.magnetSensitivity) {
                    2 -> dp(22).toFloat() // Direkt
                    1 -> dp(36).toFloat() // Mittel
                    else -> dp(52).toFloat() // Ruhig (Standard)
                }

                val dyFromAnchor = activeFingerY - magnetAnchorY
                if (abs(dyFromAnchor) >= stepThresholdPx) {
                    val dir = if (dyFromAnchor > 0f) 1 else -1
                    var nextPos = capturedAdapterPos + dir
                    var foundPos = -1
                    var foundApp: AppEntry? = null
                    while (nextPos in firstPos..lastVisPos) {
                        val candidate = rows.getOrNull(nextPos) as? ListRow.App
                        if (candidate != null) {
                            foundPos = nextPos
                            foundApp = candidate.entry
                            break
                        }
                        nextPos += dir
                    }
                    if (foundPos != -1 && foundPos != capturedAdapterPos) {
                        capturedAdapterPos = foundPos
                        capturedAppEntry = foundApp
                        lastScrubbedAdapterPos = foundPos
                        magnetAnchorY = activeFingerY
                        if (prefs.hapticFeedback) {
                            listView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                    } else {
                        magnetAnchorY = activeFingerY
                    }
                }
            }

            if (capturedAdapterPos in firstPos..lastVisPos) {
                bestChildIndex = capturedAdapterPos - firstPos
            }
        } else if (!interacting) {
            rowSuctionMap.clear()
            } else {
            }

        // Aktuell anvisierte Zeile für deutliche Vorschau schon am Rand (vor dem Magneten)
        val previewChildIndex = if (!activeMagnetLocked && lastScrubbedAdapterPos in firstPos..lastVisPos) {
            lastScrubbedAdapterPos - firstPos
        } else {
            -1
        }


        // Großzügiger Daumen-Sicherheitsabstand, damit der Name NIEMALS unter dem Finger landet
        val thumbSafeClearancePx = dp(52).toFloat()
        val arcLiftPx = dp(54).toFloat()
        val maxPullPx = containerW * 0.42f
        val minPopPx = dp(14).toFloat()
        val waveDir = if (leftHanded) -1f else 1f

        for (i in 0 until count) {
            val child = listView.getChildAt(i) ?: continue
            val childCenterY = child.top + child.height * 0.5f
            val normY = ((childCenterY - listCenterY) / halfH).coerceIn(-1.15f, 1.15f)
            val clampedNormY = normY.coerceIn(-1f, 1f)
            val depthCos = cos(clampedNormY * 1.05f).coerceIn(0.45f, 1f)

            val baseRotX: Float
            val baseArcX: Float
            val baseDepthScale: Float
            val baseDepthAlpha: Float
            if (curved) {
                baseRotX = (clampedNormY * 21f + sway).coerceIn(-28f, 28f)
                val curveSign = if (leftHanded) -1f else 1f
                baseArcX = curveSign * ((depthCos - 0.50f) * drumArcDepthPx * 1.85f) + (sway * 0.45f)
                baseDepthScale = 0.87f + 0.13f * depthCos
                baseDepthAlpha = 0.40f + 0.60f * depthCos
            } else {
                baseRotX = 0f
                baseArcX = 0f
                baseDepthScale = 1f
                baseDepthAlpha = 1f
            }

            child.cameraDistance = cameraDist
            child.pivotX = when {
                centered -> child.width * 0.5f
                rightAligned -> (child.width - dp(24)).toFloat().coerceAtLeast(0f)
                else -> dp(24).toFloat()
            }
            child.pivotY = child.height * 0.5f

            if (!interacting) {
                child.rotationX = baseRotX
                child.translationX = baseArcX
                child.translationY = 0f
                child.scaleX = baseDepthScale
                child.scaleY = baseDepthScale
                child.alpha = baseDepthAlpha
                restoreBaseTextColor(child)
                setRowBlur(child, 0f)
                continue
            }

            val dy = childCenterY - focusY
            val gaussian = exp(-(dy * dy) / (2f * listWaveSigmaPx * listWaveSigmaPx))
            val lift = (gaussian * waveAmt).coerceIn(0f, 1.25f)

            val targetSuction = if (activeMagnetLocked && i == bestChildIndex) mNorm else 0f
            val prevSuction = rowSuctionMap[child] ?: 0f
            val suction = prevSuction + (targetSuction - prevSuction) * 0.30f
            val cleanSuction = if (abs(targetSuction - suction) < 0.005f) targetSuction else suction
            rowSuctionMap[child] = cleanSuction

            val proximityBoost = (prox * 1.25f).coerceIn(0f, 1f)
            val waveScaleAdd = lift * (0.12f + 0.14f * proximityBoost)

            if (cleanSuction > 0.01f) {
                val tv = child as? TextView
                val textWidth = if (tv != null) tv.paint.measureText(tv.text.toString()) else dp(96).toFloat()
                val textStart = when {
                    centered -> (child.width - textWidth) * 0.5f
                    rightAligned -> child.width - child.paddingRight - textWidth
                    else -> child.paddingLeft.toFloat()
                }
                val textEnd = textStart + textWidth

                val desiredShiftX = if (leftHanded) {
                    val safeRightOfThumb = activeFingerScreenX + thumbSafeClearancePx
                    if (textStart > safeRightOfThumb) {
                        (safeRightOfThumb - textStart).coerceIn(-maxPullPx, -minPopPx)
                    } else {
                        -minPopPx
                    }
                } else {
                    val safeLeftOfThumb = activeFingerScreenX - thumbSafeClearancePx
                    if (textEnd < safeLeftOfThumb) {
                        (safeLeftOfThumb - textEnd).coerceIn(minPopPx, maxPullPx)
                    } else {
                        minPopPx
                    }
                }

                val waveShift = baseArcX + lift * listWavePullPx * waveDir * 1.10f
                child.translationX = waveShift * (1f - cleanSuction) + desiredShiftX * cleanSuction

                // Vertikaler Bogen „außen rum“: schwebt deutlich ÜBER dem Daumen (oder darunter, falls ganz oben)
                val arcDirY = if (child.top < dp(72)) 1f else -1f
                child.translationY = arcDirY * arcLiftPx * cleanSuction

                child.rotationX = baseRotX * (1f - cleanSuction)
                val targetCapScale = (if (textWidth > containerW * 0.44f) 1.18f else 1.28f) + (prox * 0.08f)
                val capScale = baseDepthScale * (1f - cleanSuction) + targetCapScale * cleanSuction
                val finalScale = maxOf(baseDepthScale + waveScaleAdd, capScale)
                child.scaleX = finalScale
                child.scaleY = finalScale

                child.alpha = (baseDepthAlpha * (1f - cleanSuction) + 1f * cleanSuction).coerceIn(0.55f, 1f)
                blendTextColor(child, palette.capturedText, cleanSuction)
                setRowBlur(child, 0f)

            } else {
                val isPreviewTarget = (i == previewChildIndex) && wNorm > 0.05f
                val waveShift = lift * listWavePullPx * waveDir * (1f - mNorm * 0.58f) +
                    if (isPreviewTarget) waveDir * dp(10).toFloat() * wNorm else 0f
                child.translationX = baseArcX + waveShift

                val partY = if (bestChildIndex != -1 && mNorm > 0.02f) {
                    val rowGap = i - bestChildIndex
                    when {
                        rowGap < 0 -> -dp(14).toFloat() * mNorm * gaussian
                        rowGap > 0 -> dp(12).toFloat() * mNorm * gaussian
                        else -> 0f
                    }
                } else {
                    0f
                }
                child.translationY = partY

                child.rotationX = if (isPreviewTarget) {
                    baseRotX * (1f - 0.85f * wNorm)
                } else {
                    baseRotX * (1f - lift * 0.45f)
                }

                val previewScaleBoost = if (isPreviewTarget) 0.08f * wNorm else 0f
                val scale = baseDepthScale + waveScaleAdd * (1f - mNorm * 0.65f) + previewScaleBoost
                child.scaleX = scale
                child.scaleY = scale

                if (isPreviewTarget) {
                    child.alpha = 1f
                    blendTextColor(child, palette.capturedText, (0.90f * wNorm).coerceIn(0f, 1f))
                    setRowBlur(child, 0f)
                } else {
                    val waveFocusAlpha = if (previewChildIndex != -1) {
                        0.18f + 0.42f * gaussian
                    } else {
                        0.26f + 0.74f * gaussian
                    }
                    val magnetDimAlpha = 0.14f + 0.16f * gaussian
                    val targetFocusAlpha = waveFocusAlpha * (1f - mNorm) + magnetDimAlpha * mNorm
                    child.alpha = (baseDepthAlpha * (1f - wNorm) + targetFocusAlpha * wNorm).coerceIn(0.13f, 1f)
                    restoreBaseTextColor(child)

                    val blurStrength = if (blurAllowed) {
                        val distFactor = (1f - gaussian * 0.85f).coerceIn(0.15f, 1f)
                        val proxFactor = ((prox - 0.10f) * 1.45f).coerceIn(0f, 1f)
                        val rawBlur = (proxFactor * 10f * distFactor) + (mNorm * 8.5f * (0.45f + 0.55f * distFactor))
                        rawBlur.coerceIn(0f, 16f)
                    } else {
                        0f
                    }
                    setRowBlur(child, blurStrength)
                }
            }
        }
    }

    private fun updateLetterLoupe(
        wNorm: Float,
        mNorm: Float,
        containerW: Float,
        listH: Float,
        leftHanded: Boolean
    ) {
        if (!::letterLoupeView.isInitialized) return
        val loupeVis = (wNorm * (1f - mNorm * 1.35f)).coerceIn(0f, 1f)
        val ch = scrubberView.currentSectionChar
        if (ch != null) letterLoupeView.setLetter(ch)
        letterLoupeView.setProgress(scrubberView.currentSubFraction)

        if (loupeVis <= 0.02f) {
            if (letterLoupeView.visibility != View.GONE) {
                letterLoupeView.alpha = 0f
                letterLoupeView.visibility = View.GONE
            }
            return
        }

        if (letterLoupeView.visibility != View.VISIBLE) {
            letterLoupeView.visibility = View.VISIBLE
        }

        val loupeW = if (letterLoupeView.width > 0) letterLoupeView.width.toFloat() else dp(74).toFloat()
        val loupeH = if (letterLoupeView.height > 0) letterLoupeView.height.toFloat() else dp(74).toFloat()
        val marginFromEdge = dp(92).toFloat()

        val targetX = if (leftHanded) {
            marginFromEdge.coerceAtMost((containerW - loupeW - dp(16)).coerceAtLeast(0f))
        } else {
            (containerW - marginFromEdge - loupeW).coerceAtLeast(dp(16).toFloat())
        }
        val targetY = (activeFingerY - loupeH * 0.5f - dp(22))
            .coerceIn(dp(8).toFloat(), (listH - loupeH - dp(24)).coerceAtLeast(dp(8).toFloat()))

        letterLoupeView.translationX = targetX
        letterLoupeView.translationY = targetY
        val sc = 0.72f + 0.28f * loupeVis
        letterLoupeView.scaleX = sc
        letterLoupeView.scaleY = sc
        letterLoupeView.alpha = loupeVis
    }

    private fun setRowBlur(view: View, radius: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val quantized = if (radius < 0.7f) 0f else ((radius * 2f).toInt() / 2f)
        val prev = rowBlurCache[view] ?: 0f
        if (prev == quantized) return
        rowBlurCache[view] = quantized
        try {
            if (quantized <= 0f) {
                view.setRenderEffect(null)
            } else {
                view.setRenderEffect(RenderEffect.createBlurEffect(quantized, quantized, Shader.TileMode.CLAMP))
            }
        } catch (_: Throwable) {
        }
    }

    private fun clearAllRowBlurs() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            for (v in rowBlurCache.keys) {
                try { v.setRenderEffect(null) } catch (_: Throwable) {}
            }
        }
        rowBlurCache.clear()
    }

    private fun setClockDepthBlur(radius: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !::clockContainer.isInitialized) return
        val quantized = if (radius < 0.7f) 0f else ((radius * 2f).toInt() / 2f)
        if (quantized == clockBlurRadius) return
        clockBlurRadius = quantized
        try {
            if (quantized <= 0f) {
                clockContainer.setRenderEffect(null)
            } else {
                clockContainer.setRenderEffect(RenderEffect.createBlurEffect(quantized, quantized, Shader.TileMode.CLAMP))
            }
        } catch (_: Throwable) {
        }
    }

    private fun syncImeAndScrubberVisibility() {
        if (!::mainColumn.isInitialized || !::scrubberView.isInitialized) return
        val rootInsets = ViewCompat.getRootWindowInsets(mainColumn)
        if (rootInsets != null) {
            isImeOpen = rootInsets.isVisible(WindowInsetsCompat.Type.ime()) ||
                rootInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom > 0
        }
        scrubberView.visibility = if (!isImeOpen && currentQuery.isBlank()) View.VISIBLE else View.GONE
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

    private fun updateNotificationSummary() {
        if (!::notifContainer.isInitialized) return
        notifContainer.removeAllViews()

        if (!prefs.notifEnabled || !OledNotificationService.isAccessEnabled(this)) {
            notifContainer.visibility = View.GONE
            if (activeNotifPackages.isNotEmpty()) {
                activeNotifPackages = emptySet()
                if (::adapter.isInitialized) adapter.notifyDataSetChanged()
            }
            return
        }

        val focusMode = prefs.isFocusEffective()
        val visible = OledNotificationService.getActiveNotifications()
            .filter { prefs.shouldShowNotification(it, focusMode) }

        val newPkgSet = visible.map { it.packageName }.toSet()
        if (newPkgSet != activeNotifPackages) {
            activeNotifPackages = newPkgSet
            if (::adapter.isInitialized) adapter.notifyDataSetChanged()
        }

        if (visible.isEmpty()) {
            notifContainer.visibility = View.GONE
            return
        }

        notifContainer.visibility = View.VISIBLE

        if (prefs.notifShowPreview) {
            val previewItems = visible.take(2)
            for (item in previewItems) {
                val snippet = buildString {
                    append(item.appLabel)
                    val body = when {
                        item.title.isNotEmpty() && item.text.isNotEmpty() -> "${item.title}: ${item.text}"
                        item.title.isNotEmpty() -> item.title
                        else -> item.text
                    }
                    if (body.isNotEmpty()) {
                        append(" · ")
                        append(body)
                    }
                }
                notifContainer.addView(TextView(this).apply {
                    text = snippet
                    setTextColor(palette.anchorText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = false)
                    isSingleLine = true
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    maxWidth = dp(290)
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                    setOnClickListener { showNotificationDetailSheet(item.packageName) }
                    setOnLongClickListener {
                        openNotificationDirectly(item.packageName, item.contentIntent)
                        true
                    }
                })
            }
            if (visible.size > 2) {
                notifContainer.addView(TextView(this).apply {
                    text = "+${visible.size - 2} weitere"
                    setTextColor(palette.metaText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
                    letterSpacing = 0.08f
                    setPadding(dp(6), dp(2), dp(6), dp(2))
                    setOnClickListener { showNotificationDetailSheet(null) }
                })
            }
        } else {
            // Kompakte AOD-Chips: App-Name + Anzahl (antippen zeigt einzelne Benachrichtigungen)
            val grouped = linkedMapOf<String, MutableList<NotifItem>>()
            for (item in visible) {
                grouped.getOrPut(item.packageName) { mutableListOf() }.add(item)
            }
            val chipRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val entries = grouped.entries.take(3)
            entries.forEachIndexed { idx, (pkg, items) ->
                val appName = items.first().appLabel
                val labelText = if (items.size > 1) "$appName ${items.size}" else appName
                chipRow.addView(TextView(this).apply {
                    text = labelText
                    setTextColor(palette.anchorText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
                    letterSpacing = 0.06f
                    setPadding(dp(6), dp(4), dp(6), dp(4))
                    setOnClickListener { showNotificationDetailSheet(pkg) }
                    setOnLongClickListener {
                        openNotificationDirectly(pkg, items.firstOrNull()?.contentIntent)
                        true
                    }
                })
                if (idx < entries.lastIndex) {
                    chipRow.addView(TextView(this).apply {
                        text = "·"
                        setTextColor(palette.metaText)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    })
                }
            }
            if (grouped.size > 3) {
                chipRow.addView(TextView(this).apply {
                    text = " +${grouped.size - 3}"
                    setTextColor(palette.metaText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                    setOnClickListener { showNotificationDetailSheet(null) }
                })
            }
            notifContainer.addView(chipRow)
        }
    }

    private fun openNotificationDirectly(pkg: String, contentIntent: android.app.PendingIntent?) {
        if (prefs.hapticFeedback) {
            notifContainer.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        try {
            if (contentIntent != null) {
                contentIntent.send()
                return
            }
        } catch (_: Exception) {
        }
        try {
            val launch = packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) startActivity(launch)
        } catch (_: Exception) {
        }
    }

    private fun showNotificationDetailSheet(filterPackage: String?) {
        val focusMode = prefs.isFocusEffective()
        val items = OledNotificationService.getActiveNotifications()
            .filter { prefs.shouldShowNotification(it, focusMode) }
            .filter { filterPackage == null || it.packageName == filterPackage }

        if (items.isEmpty()) {
            Toast.makeText(this, "Keine aktiven Benachrichtigungen", Toast.LENGTH_SHORT).show()
            return
        }

        var dialogRef: Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val headerTitle = if (filterPackage != null) items.first().appLabel else "Benachrichtigungen (${items.size})"
        val hdrRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        hdrRow.addView(TextView(this).apply {
            text = headerTitle
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = true)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (items.size > 1) {
            hdrRow.addView(TextView(this).apply {
                text = "Alle löschen"
                setTextColor(UiKit.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
                setPadding(dp(8), dp(6), dp(2), dp(6))
                setOnClickListener {
                    OledNotificationService.dismissAll(items.map { it.key })
                    dialogRef?.dismiss()
                    mainHandler.postDelayed({ updateNotificationSummary() }, 200L)
                }
            })
        }
        content.addView(hdrRow)

        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

        for (item in items) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = UiKit.cardDrawable(this@MainActivity, 14f, UiKit.SURFACE_ELEVATED, UiKit.BORDER_SUBTLE)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topRow.addView(TextView(this).apply {
                text = if (filterPackage == null) "${item.appLabel} · ${item.title}".trim(' ', '·') else item.title.ifEmpty { item.appLabel }
                setTextColor(UiKit.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = true)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            topRow.addView(TextView(this).apply {
                text = timeFmt.format(Date(item.postTime))
                setTextColor(UiKit.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            })
            card.addView(topRow)

            if (item.text.isNotEmpty()) {
                card.addView(TextView(this).apply {
                    text = item.text
                    setTextColor(UiKit.TEXT_SECONDARY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    maxLines = 4
                    setPadding(0, dp(4), 0, dp(8))
                })
            }

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            btnRow.addView(TextView(this).apply {
                text = "Löschen"
                setTextColor(UiKit.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener {
                    OledNotificationService.dismiss(item.key)
                    dialogRef?.dismiss()
                    mainHandler.postDelayed({ updateNotificationSummary() }, 180L)
                }
            })
            btnRow.addView(TextView(this).apply {
                text = "Öffnen"
                setTextColor(palette.accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
                setPadding(dp(12), dp(6), dp(4), dp(6))
                setOnClickListener {
                    dialogRef?.dismiss()
                    try {
                        if (item.contentIntent != null) {
                            item.contentIntent.send()
                        } else {
                            val launch = packageManager.getLaunchIntentForPackage(item.packageName)
                            if (launch != null) startActivity(launch)
                        }
                    } catch (_: Exception) {
                        val launch = packageManager.getLaunchIntentForPackage(item.packageName)
                        if (launch != null) startActivity(launch)
                    }
                }
            })
            card.addView(btnRow)
            list.addView(card)
        }

        scroll.addView(list)
        content.addView(scroll)
        dialogRef = UiKit.showBottomSheet(this, content, mainColumn, isEffectiveBlur())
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
                if (loadedAll.isNotEmpty() || allAppsIncludingHidden.isEmpty()) {
                    allAppsIncludingHidden = loadedAll
                    allVisibleApps = visible
                }
                rebuildRows(allowAutoLaunch = false)
            }
        }
    }

    private fun rebuildRows(allowAutoLaunch: Boolean) {
        rows.clear()
        sectionPositions.clear()
        sectionAppPositions.clear()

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
            listView.post { applyListTransforms() }

            if (allowAutoLaunch && prefs.autoLaunchSingleResult && filtered.size == 1) {
                launchWithOptionalPause(filtered.first())
            }
            return
        }

        scrubberView.visibility = if (isImeOpen) View.GONE else View.VISIBLE

        val activeApps = if (focusActive) {
            allVisibleApps.filterNot { focusBlocked.contains(it.componentKey) }
        } else {
            allVisibleApps
        }
        val appByKey = activeApps.associateBy { it.componentKey }

        val favKeys = when {
            focusActive && prefs.getFocusFavorites().isNotEmpty() -> prefs.getFocusFavorites()
            prefs.useDynamicFavorites -> {
                val top8 = prefs.getTopUsedApps(8).filter { appByKey.containsKey(it) }.toMutableList()
                if (top8.size < 8) {
                    for (manualFav in prefs.getFavorites()) {
                        if (top8.size >= 8) break
                        if (appByKey.containsKey(manualFav) && !top8.contains(manualFav)) {
                            top8.add(manualFav)
                        }
                    }
                }
                top8
            }
            else -> prefs.getFavorites()
        }
        val favorites = favKeys.mapNotNull { appByKey[it] }
        val favHeaderTitle = when {
            focusActive -> "FOKUS"
            prefs.useDynamicFavorites -> "TOP 8"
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
                val favPosList = sectionAppPositions.getOrPut('★') { mutableListOf() }
                for (fav in favorites) {
                    favPosList.add(rows.size)
                    rows.add(ListRow.App(fav, isFavoriteSection = true))
                }
                rows.add(ListRow.Hint("$sideHint ZIEHEN · NACH INNEN = MAGNET"))
            } else {
                rows.add(ListRow.Hint("$sideHint ZIEHEN FÜR ALLE APPS  ·  ANTIPPEN ZUM ÖFFNEN"))
            }
            adapter.notifyDataSetChanged()
            listView.post { applyListTransforms() }
            return
        }

        if (favorites.isNotEmpty()) {
            sectionPositions['★'] = rows.size
            rows.add(ListRow.Header(favHeaderTitle, '★', isFavoriteHeader = true))
            val favPosList = sectionAppPositions.getOrPut('★') { mutableListOf() }
            for (fav in favorites) {
                favPosList.add(rows.size)
                rows.add(ListRow.App(fav, isFavoriteSection = true))
            }
            rows.add(ListRow.Spacer)
        }

        var lastSection: Char? = null
        for (app in activeApps) {
            val sec = app.indexChar
            if (sec != lastSection) {
                sectionPositions[sec] = rows.size
                rows.add(ListRow.Header(sec.toString(), sec, isFavoriteHeader = false))
                lastSection = sec
            }
            sectionAppPositions.getOrPut(sec) { mutableListOf() }.add(rows.size)
            rows.add(ListRow.App(app, isFavoriteSection = false))
        }

        adapter.notifyDataSetChanged()
        listView.post { applyListTransforms() }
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
        for (delayMs in longArrayOf(0L, 80L, 220L, 450L)) {
            mainHandler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    UiKit.applyOledSystemBars(this, prefs.hideStatusBar, prefs.hideNavBar, adjustNothing = true)
                }
            }, delayMs)
        }
    }

    private fun closeSearch() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.setText("")
        currentQuery = ""
        isImeOpen = false
        scrubberView.resetGesture()
        searchContainer.animate().cancel()
        searchContainer.animate()
            .alpha(0f)
            .translationY(-dp(8).toFloat())
            .setDuration(140L)
            .withEndAction {
                searchContainer.visibility = View.GONE
                searchContainer.translationY = 0f
                syncImeAndScrubberVisibility()
            }
            .start()
        rebuildRows(allowAutoLaunch = false)
        mainHandler.postDelayed({
            if (!isFinishing && !isDestroyed) {
                syncImeAndScrubberVisibility()
                applyListTransforms()
            }
        }, 200L)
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

    // -----------------------------------------------------------------------
    // 3-PHASEN HEADER-SWIPE & FOKUS- / UTILITY-DECK (KEIN FAKE-AOD)
    // -----------------------------------------------------------------------
    private fun handleClockHeaderTouch(ev: MotionEvent): Boolean {
        val deadzonePx = UiKit.dpF(this, prefs.swipeDeadzoneDp.toFloat())
        val snapPx = UiKit.dpF(this, 112f).coerceAtLeast(deadzonePx + UiKit.dpF(this, 48f))

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val now = android.os.SystemClock.uptimeMillis()
                headerTapCount = if (now - lastHeaderTapTime <= 550L) headerTapCount + 1 else 1
                lastHeaderTapTime = now
                if (headerTapCount >= 3) {
                    headerTapCount = 0
                    headerSwipeTracking = false
                    if (prefs.hapticFeedback) {
                        clockContainer.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    openSettings()
                    return true
                }
                headerSwipeTracking = true
                headerSwipeDownX = ev.rawX
                headerSwipeDownY = ev.rawY
                headerSwipeSnapped = false
                headerSwipeConsumed = false
                clockGestureDetector.onTouchEvent(ev)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!headerSwipeTracking) {
                    clockGestureDetector.onTouchEvent(ev)
                    return true
                }
                val dx = ev.rawX - headerSwipeDownX
                val dy = ev.rawY - headerSwipeDownY
                // Wisch nach links (oder von oben rechts nach innen/unten) öffnet das Deck; Wisch nach rechts/oben schließt es
                val rawIntentPx = if (!focusDeckOpen) {
                    maxOf(-dx, dy * 0.85f).coerceAtLeast(0f)
                } else {
                    maxOf(dx, -dy * 0.85f).coerceAtLeast(0f)
                }

                val curve = MotionKit.evaluateThreePhaseCurve(
                    rawDistancePx = rawIntentPx,
                    deadzonePx = deadzonePx,
                    snapDistancePx = snapPx
                )

                if (curve.phase > 0) {
                    headerSwipeConsumed = true
                    headerTapCount = 0
                    val previewOpenFraction = if (!focusDeckOpen) {
                        curve.dampedProgress
                    } else {
                        1f - curve.dampedProgress
                    }
                    applyFocusDeckTransition(previewOpenFraction)

                    if (curve.snapped && !headerSwipeSnapped) {
                        headerSwipeSnapped = true
                        if (prefs.hapticFeedback) {
                            clockContainer.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                    } else if (!curve.snapped && headerSwipeSnapped && rawIntentPx < snapPx - dp(18)) {
                        headerSwipeSnapped = false
                    }
                    return true
                }
                clockGestureDetector.onTouchEvent(ev)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasConsumed = headerSwipeConsumed
                val shouldToggle = (ev.actionMasked == MotionEvent.ACTION_UP) && headerSwipeSnapped
                headerSwipeTracking = false
                headerSwipeConsumed = false
                headerSwipeSnapped = false

                if (wasConsumed) {
                    val targetOpen = if (shouldToggle) !focusDeckOpen else focusDeckOpen
                    setFocusDeckOpen(targetOpen, animate = true)
                    return true
                }
                clockGestureDetector.onTouchEvent(ev)
                return true
            }
        }
        clockGestureDetector.onTouchEvent(ev)
        return true
    }

    private fun applyFocusDeckTransition(openFraction: Float) {
        val f = openFraction.coerceIn(0f, 1f)
        // Uhr bleibt kompakt OBEN verankert (nur minimal abgesenkt & sanft skaliert – kein Fake-AOD in der Mitte)
        val clockShiftY = dp(10).toFloat() * f
        val clockScale = 1f - 0.06f * f
        clockContainer.translationY = clockShiftY
        clockContainer.scaleX = clockScale
        clockContainer.scaleY = clockScale

        launcherLayer.visibility = if (f < 0.99f) View.VISIBLE else View.GONE
        launcherLayer.alpha = (1f - f * 1.15f).coerceIn(0f, 1f)
        launcherLayer.translationX = -dp(26).toFloat() * f

        focusDeckView.visibility = if (f > 0.01f) View.VISIBLE else View.GONE
        focusDeckView.alpha = ((f - 0.08f) / 0.92f).coerceIn(0f, 1f)
        focusDeckView.translationX = dp(28).toFloat() * (1f - f)
    }

    private fun setFocusDeckOpen(open: Boolean, animate: Boolean) {
        if (open && searchContainer.visibility == View.VISIBLE) {
            closeSearch()
        }
        if (!open && ::deckNoteInput.isInitialized && deckNoteInput.hasFocus()) {
            deckNoteInput.clearFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(deckNoteInput.windowToken, 0)
        }
        focusDeckOpen = open
        if (!open) {
            setStayAwake(false)
        } else {
            refreshFocusDeckApps()
            syncDeckNoteFromPrefs()
            updateTimerUi(fromTick = false)
            updateFlashlightButtonStyle()
        }

        val targetF = if (open) 1f else 0f
        if (!animate) {
            applyFocusDeckTransition(targetF)
            return
        }

        val startF = if (focusDeckView.visibility == View.VISIBLE) focusDeckView.alpha else (if (open) 0f else 1f)
        android.animation.ValueAnimator.ofFloat(startF, targetF).apply {
            duration = 210L
            interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener { anim ->
                applyFocusDeckTransition(anim.animatedValue as Float)
            }
            start()
        }
    }

    private fun buildFocusDeckView(): LinearLayout {
        val deck = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            alpha = 0f
            setPadding(dp(18), dp(6), dp(18), dp(24))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // 1) Kompakte Deck-Kopfzeile: optionaler Wachhalte-Knopf oben links + Titel + Schließen
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }

        deckWakeIcon = LineIconView(this, IconType.EYE, UiKit.TEXT_MUTED, 17)
        val wakeBtn = FrameLayout(this).apply {
            background = UiKit.rippleSelectable(this@MainActivity, 999f, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) }
            addView(
                deckWakeIcon,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
            setOnClickListener {
                setStayAwake(!stayAwakeActive)
                if (prefs.hapticFeedback) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                Toast.makeText(
                    this@MainActivity,
                    if (stayAwakeActive) "Display bleibt im Fokus-Deck wach" else "Automatisches Abschalten aktiv",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        deckHeaderHint = TextView(this).apply {
            text = "FOKUS-DECK · LOKAL"
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
            letterSpacing = 0.14f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeDeckBtn = FrameLayout(this).apply {
            background = UiKit.rippleSelectable(this@MainActivity, 999f, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            addView(
                LineIconView(this@MainActivity, IconType.CLOSE, UiKit.TEXT_SECONDARY, 15),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
            setOnClickListener { setFocusDeckOpen(false, animate = true) }
        }

        headerRow.addView(wakeBtn)
        headerRow.addView(deckHeaderHint)
        headerRow.addView(closeDeckBtn)
        deck.addView(headerRow)

        // 2) Offline 1-Tap-Timer Karte (1 / 3 / 5 / 15 / 25 Min.)
        val timerCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.cardDrawable(this@MainActivity, 16f, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val timerTopRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        timerTopRow.addView(TextView(this).apply {
            text = "1-TAP TIMER"
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
            letterSpacing = 0.14f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        deckTimerDisplay = TextView(this).apply {
            text = "Bereit"
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
        }
        timerTopRow.addView(deckTimerDisplay)
        timerCard.addView(timerTopRow)

        val presetsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        deckTimerChips.clear()
        val presets = intArrayOf(1, 3, 5, 15, 25)
        presets.forEachIndexed { idx, mins ->
            val chip = TextView(this).apply {
                text = "${mins}m"
                setTextColor(UiKit.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
                gravity = Gravity.CENTER
                background = UiKit.pillDrawable(this@MainActivity, UiKit.SURFACE_ELEVATED, UiKit.BORDER_SUBTLE)
                setPadding(dp(6), dp(8), dp(6), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < presets.lastIndex) marginEnd = dp(6)
                }
                setOnClickListener { startOfflineTimer(mins) }
            }
            deckTimerChips.add(mins to chip)
            presetsRow.addView(chip)
        }
        timerCard.addView(presetsRow)

        deckTimerControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        deckTimerPauseBtn = TextView(this).apply {
            text = "Pause"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
            background = UiKit.pillDrawable(this@MainActivity, UiKit.SURFACE_ELEVATED, UiKit.BORDER_SUBTLE)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
            setOnClickListener { togglePauseOfflineTimer() }
        }
        val stopBtn = TextView(this).apply {
            text = "Stopp"
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            background = UiKit.pillDrawable(this@MainActivity, UiKit.SURFACE_ELEVATED, UiKit.BORDER_SUBTLE)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { stopOfflineTimer() }
        }
        deckTimerControls.addView(deckTimerPauseBtn)
        deckTimerControls.addView(stopBtn)
        timerCard.addView(deckTimerControls)
        deck.addView(timerCard)

        // 3) Kurzes Offline-Notizfeld (lokal gespeichert)
        val noteCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.cardDrawable(this@MainActivity, 16f, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        val noteTopRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
        }
        noteTopRow.addView(TextView(this).apply {
            text = "NOTIZ"
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
            letterSpacing = 0.14f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        deckNoteClearBtn = TextView(this).apply {
            text = "Leeren"
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            visibility = View.GONE
            setPadding(dp(8), dp(2), dp(2), dp(2))
            setOnClickListener {
                deckNoteInput.setText("")
                prefs.quickNote = ""
            }
        }
        noteTopRow.addView(deckNoteClearBtn)
        noteCard.addView(noteTopRow)

        deckNoteInput = EditText(this).apply {
            hint = "Kurzer Gedanke, Einkauf oder Fokus-Punkt…"
            setTextColor(UiKit.TEXT_PRIMARY)
            setHintTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = false)
            background = null
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            setPadding(0, dp(2), 0, dp(2))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (suppressNoteWatcher) return
                    val content = s?.toString().orEmpty()
                    prefs.quickNote = content
                    deckNoteClearBtn.visibility = if (content.isNotEmpty()) View.VISIBLE else View.GONE
                }
            })
        }
        noteCard.addView(deckNoteInput)
        deck.addView(noteCard)

        // Flexibler Leerraum, damit Fokus-Apps & Schnell-Buttons exakt in Daumenreichweite unten sitzen
        deck.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        })

        // 4) Unten in Daumenreichweite: 4–6 angepinnte Fokus-Apps
        val appsHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(8))
        }
        appsHeaderRow.addView(TextView(this).apply {
            text = "FOKUS-APPS"
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
            letterSpacing = 0.14f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        appsHeaderRow.addView(TextView(this).apply {
            text = "Anpassen"
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            setPadding(dp(8), dp(4), dp(2), dp(4))
            setOnClickListener { showFocusDeckAppsPickerSheet() }
        })
        deck.addView(appsHeaderRow)

        deckAppsGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        deck.addView(deckAppsGrid)

        // 5) Ganz unten: Schnell-Buttons für Blitzsuche & Taschenlampe
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val searchBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = UiKit.rippleSelectable(this@MainActivity, 14f, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
            addView(LineIconView(this@MainActivity, IconType.SEARCH, UiKit.TEXT_PRIMARY, 16))
            addView(TextView(this@MainActivity).apply {
                text = "Blitzsuche"
                setTextColor(UiKit.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = true)
                setPadding(dp(8), 0, 0, 0)
            })
            setOnClickListener {
                setFocusDeckOpen(false, animate = false)
                openSearch()
            }
        }

        deckFlashIcon = LineIconView(this, IconType.FLASH, UiKit.TEXT_PRIMARY, 16)
        deckFlashLabel = TextView(this).apply {
            text = "Taschenlampe"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = true)
            setPadding(dp(8), 0, 0, 0)
        }
        deckFlashBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = UiKit.rippleSelectable(this@MainActivity, 14f, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(deckFlashIcon)
            addView(deckFlashLabel)
            setOnClickListener {
                val state = MotionKit.toggleFlashlight(this@MainActivity)
                if (state != null) {
                    if (prefs.hapticFeedback) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    updateFlashlightButtonStyle()
                } else {
                    Toast.makeText(this@MainActivity, "Taschenlampe nicht verfügbar", Toast.LENGTH_SHORT).show()
                }
            }
        }

        quickRow.addView(searchBtn)
        quickRow.addView(deckFlashBtn)
        deck.addView(quickRow)

        return deck
    }

    private fun refreshFocusDeckApps() {
        if (!::deckAppsGrid.isInitialized) return
        deckAppsGrid.removeAllViews()

        val appByKey = allAppsIncludingHidden.associateBy { it.componentKey }
        val pinned = prefs.getFocusFavorites().mapNotNull { appByKey[it] }.toMutableList()
        if (pinned.isEmpty()) {
            val fallbackKeys = if (prefs.useDynamicFavorites) {
                prefs.getTopUsedApps(6) + prefs.getFavorites()
            } else {
                prefs.getFavorites() + prefs.getTopUsedApps(6)
            }
            for (k in fallbackKeys.distinct()) {
                if (pinned.size >= 6) break
                appByKey[k]?.let { pinned.add(it) }
            }
            if (pinned.size < 4) {
                for (app in allVisibleApps) {
                    if (pinned.size >= 6) break
                    if (pinned.none { it.componentKey == app.componentKey }) {
                        pinned.add(app)
                    }
                }
            }
        }

        val displayApps = pinned.take(6)
        if (displayApps.isEmpty()) return

        var idx = 0
        while (idx < displayApps.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(7) }
            }
            for (col in 0 until 2) {
                val entry = displayApps.getOrNull(idx + col)
                if (entry != null) {
                    val cell = TextView(this).apply {
                        text = entry.label
                        setTextColor(palette.favText)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = true)
                        isSingleLine = true
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        gravity = Gravity.CENTER_VERTICAL or Gravity.START
                        background = UiKit.rippleSelectable(this@MainActivity, 13f, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE)
                        setPadding(dp(14), dp(12), dp(12), dp(12))
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (col == 0) marginEnd = dp(7)
                        }
                        setOnClickListener {
                            setFocusDeckOpen(false, animate = false)
                            launchWithOptionalPause(entry)
                        }
                        setOnLongClickListener {
                            showFocusDeckAppsPickerSheet()
                            true
                        }
                    }
                    row.addView(cell)
                } else {
                    row.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    })
                }
            }
            deckAppsGrid.addView(row)
            idx += 2
        }
    }

    private fun showFocusDeckAppsPickerSheet() {
        val apps = allAppsIncludingHidden
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = "Fokus-Deck Apps (max. 6)"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = true)
            setPadding(0, 0, 0, dp(4))
        })
        content.addView(TextView(this).apply {
            text = "Wähle bis zu 6 Apps für direkten Einhand-Zugriff im Fokus-Deck."
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, 0, 0, dp(12))
        })

        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(380))
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        for (app in apps) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiKit.rippleSelectable(this@MainActivity, 10f)
                setPadding(dp(10), dp(11), dp(10), dp(11))
            }
            val nameTv = TextView(this).apply {
                text = app.label
                setTextColor(UiKit.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val badgeTv = TextView(this).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
            }
            fun updateBadge() {
                val pinned = prefs.isFocusFavorite(app.componentKey)
                badgeTv.text = if (pinned) "GEPINNT" else ""
                badgeTv.setTextColor(palette.accent)
            }
            updateBadge()
            row.setOnClickListener {
                val currentlyPinned = prefs.isFocusFavorite(app.componentKey)
                if (!currentlyPinned && prefs.getFocusFavorites().size >= 6) {
                    Toast.makeText(this@MainActivity, "Maximal 6 Fokus-Apps möglich", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                prefs.toggleFocusFavorite(app.componentKey)
                updateBadge()
                refreshFocusDeckApps()
            }
            row.addView(nameTv)
            row.addView(badgeTv)
            list.addView(row)
        }

        scroll.addView(list)
        content.addView(scroll)
        UiKit.showBottomSheet(this, content, mainColumn, isEffectiveBlur())
    }

    private fun syncDeckNoteFromPrefs() {
        if (!::deckNoteInput.isInitialized) return
        val saved = prefs.quickNote
        if (deckNoteInput.text?.toString() != saved) {
            suppressNoteWatcher = true
            deckNoteInput.setText(saved)
            deckNoteInput.setSelection(saved.length)
            suppressNoteWatcher = false
        }
        deckNoteClearBtn.visibility = if (saved.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun setStayAwake(enabled: Boolean) {
        stayAwakeActive = enabled
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (::deckWakeIcon.isInitialized) {
            deckWakeIcon.setTint(if (enabled) palette.accent else UiKit.TEXT_MUTED)
        }
    }

    private fun updateFlashlightButtonStyle() {
        if (!::deckFlashBtn.isInitialized) return
        val on = MotionKit.isFlashlightOn
        val fg = if (on) Color.BLACK else UiKit.TEXT_PRIMARY
        val bg = if (on) palette.accent else UiKit.SURFACE_CARD
        val border = if (on) palette.accent else UiKit.BORDER_SUBTLE
        deckFlashBtn.background = UiKit.rippleSelectable(this, 14f, bg, border)
        deckFlashIcon.setTint(fg)
        deckFlashLabel.setTextColor(fg)
        deckFlashLabel.text = if (on) "Licht an" else "Taschenlampe"
    }

    private fun updateFocusDeckTheme() {
        if (!::deckWakeIcon.isInitialized) return
        deckWakeIcon.setTint(if (stayAwakeActive) palette.accent else UiKit.TEXT_MUTED)
        updateFlashlightButtonStyle()
        if (::deckAppsGrid.isInitialized) refreshFocusDeckApps()
    }

    // --- Offline 1-Tap Timer ---
    private fun startOfflineTimer(minutes: Int) {
        val totalMs = minutes * 60_000L
        prefs.timerTotalMs = totalMs
        prefs.timerPausedRemainMs = 0L
        prefs.timerEndEpochMs = System.currentTimeMillis() + totalMs
        if (prefs.hapticFeedback) {
            clockContainer.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        updateTimerUi(fromTick = false)
        ensureTimerLoopIfNeeded()
    }

    private fun togglePauseOfflineTimer() {
        val endMs = prefs.timerEndEpochMs
        val pausedMs = prefs.timerPausedRemainMs
        if (endMs > 0L) {
            val rem = (endMs - System.currentTimeMillis()).coerceAtLeast(0L)
            prefs.timerEndEpochMs = 0L
            prefs.timerPausedRemainMs = rem
        } else if (pausedMs > 0L) {
            prefs.timerEndEpochMs = System.currentTimeMillis() + pausedMs
            prefs.timerPausedRemainMs = 0L
        }
        updateTimerUi(fromTick = false)
        ensureTimerLoopIfNeeded()
    }

    private fun stopOfflineTimer() {
        prefs.clearTimer()
        timerLoopRunning = false
        mainHandler.removeCallbacks(timerTickRunnable)
        batteryBarView.updateTimerProgress(false, 0f)
        updateTimerUi(fromTick = false)
        updateClockAndPalette(shiftPixels = false)
    }

    private fun isTimerRunningNow(): Boolean = prefs.timerEndEpochMs > System.currentTimeMillis()

    private fun getRemainingTimerMs(): Long {
        val endMs = prefs.timerEndEpochMs
        if (endMs > 0L) {
            return (endMs - System.currentTimeMillis()).coerceAtLeast(0L)
        }
        return prefs.timerPausedRemainMs.coerceAtLeast(0L)
    }

    private fun ensureTimerLoopIfNeeded() {
        if (isTimerRunningNow() && !timerLoopRunning) {
            timerLoopRunning = true
            mainHandler.post(timerTickRunnable)
        }
    }

    private fun updateTimerUi(fromTick: Boolean) {
        val endMs = prefs.timerEndEpochMs
        val pausedMs = prefs.timerPausedRemainMs
        val totalMs = prefs.timerTotalMs

        if (endMs > 0L && System.currentTimeMillis() >= endMs) {
            // Timer abgelaufen!
            prefs.clearTimer()
            batteryBarView.updateTimerProgress(false, 0f)
            if (fromTick) {
                if (prefs.hapticFeedback) {
                    clockContainer.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
                Toast.makeText(this, "Timer beendet", Toast.LENGTH_LONG).show()
            }
            if (::deckTimerDisplay.isInitialized) {
                deckTimerDisplay.text = "Fertig"
                deckTimerDisplay.setTextColor(palette.accent)
                deckTimerControls.visibility = View.GONE
            }
            updateClockAndPalette(shiftPixels = false)
            return
        }

        val remainMs = getRemainingTimerMs()
        val hasActiveTimer = remainMs > 0L && totalMs > 0L

        if (hasActiveTimer) {
            val frac = (remainMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
            batteryBarView.updateTimerProgress(true, frac)
            if (::deckTimerDisplay.isInitialized) {
                val label = formatDurationMmSs(remainMs)
                deckTimerDisplay.text = if (endMs > 0L) label else "$label · PAUSE"
                deckTimerDisplay.setTextColor(palette.accent)
                deckTimerControls.visibility = View.VISIBLE
                deckTimerPauseBtn.text = if (endMs > 0L) "Pause" else "Weiter"
            }
            // Aktualisiere auch die Header-Meta-Zeile live im Sekundentakt
            val currentText = metaTextView.text?.toString().orEmpty()
            val formatted = formatDurationMmSs(remainMs)
            if (!currentText.contains(formatted)) {
                updateClockAndPalette(shiftPixels = false)
            }
        } else {
            batteryBarView.updateTimerProgress(false, 0f)
            if (::deckTimerDisplay.isInitialized) {
                deckTimerDisplay.text = "Bereit"
                deckTimerDisplay.setTextColor(UiKit.TEXT_SECONDARY)
                deckTimerControls.visibility = View.GONE
            }
        }
    }

    private fun formatDurationMmSs(ms: Long): String {
        val totalSec = ((ms + 999L) / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
    }

    private fun dp(value: Int): Int = UiKit.dp(this, value)

    private sealed class ListRow {
        data class Header(val title: String, val sectionChar: Char, val isFavoriteHeader: Boolean) : ListRow()
        object Spacer : ListRow()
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
            is ListRow.Spacer -> 1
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
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                        typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
                        letterSpacing = 0.16f
                    }
                    val col = if (row.isFavoriteHeader) palette.accent else palette.headerText
                    val leftHand = prefs.leftHandedMode
                    tv.setPadding(if (leftHand) dp(14) else dp(24), dp(14), if (leftHand) dp(24) else dp(14), dp(3))
                    tv.text = row.title
                    tv.setTextColor(col)
                    tv.tag = col
                    tv.gravity = when {
                        prefs.centerAlign -> Gravity.CENTER_HORIZONTAL
                        leftHand -> Gravity.END
                        else -> Gravity.START
                    }
                    tv
                }
                is ListRow.Spacer -> {
                    convertView ?: View(this@MainActivity).apply {
                        background = null
                        layoutParams = AbsListView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(14)
                        )
                    }
                }
                is ListRow.App -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        background = null
                    }
                    val padV = dp(prefs.rowPaddingDp)
                    val leftHand = prefs.leftHandedMode
                    val col = if (row.isFavoriteSection) palette.favText else palette.appText
                    tv.setPadding(if (leftHand) dp(14) else dp(24), padV, if (leftHand) dp(24) else dp(14), padV)
                    val hasNotifDot = prefs.notifEnabled &&
                        prefs.notifShowDotOnApps &&
                        activeNotifPackages.contains(row.entry.packageName)
                    if (hasNotifDot) {
                        val ssb = SpannableStringBuilder()
                        if (leftHand) {
                            ssb.append("●  ")
                            ssb.setSpan(ForegroundColorSpan(palette.accent), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            ssb.setSpan(RelativeSizeSpan(0.48f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            ssb.append(row.entry.label)
                        } else {
                            ssb.append(row.entry.label)
                            val dotStart = ssb.length + 2
                            ssb.append("  ●")
                            ssb.setSpan(ForegroundColorSpan(palette.accent), dotStart, dotStart + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            ssb.setSpan(RelativeSizeSpan(0.48f), dotStart, dotStart + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                        tv.text = ssb
                    } else {
                        tv.text = row.entry.label
                    }
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.textSizeSp)
                    tv.typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = row.isFavoriteSection)
                    tv.paint.isFakeBoldText = row.isFavoriteSection
                    tv.letterSpacing = if (prefs.fontStyle == 0) -0.01f else 0f
                    tv.setTextColor(col)
                    tv.tag = col
                    tv.gravity = when {
                        prefs.centerAlign -> Gravity.CENTER_HORIZONTAL
                        leftHand -> Gravity.END
                        else -> Gravity.START
                    }
                    tv
                }
                is ListRow.Hint -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        background = null
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
                        letterSpacing = 0.10f
                        setPadding(dp(24), dp(24), dp(24), dp(14))
                    }
                    tv.text = row.text
                    tv.setTextColor(palette.metaText)
                    tv.tag = palette.metaText
                    tv.gravity = when {
                        prefs.centerAlign -> Gravity.CENTER_HORIZONTAL
                        prefs.leftHandedMode -> Gravity.END
                        else -> Gravity.START
                    }
                    tv
                }
            }
            view.background = null
            view.foreground = null
            view.isSelected = false
            view.isActivated = false
            (view as? TextView)?.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
            view.rotationX = 0f
            view.translationX = 0f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            view.alpha = 1f
            rowSuctionMap.remove(view)
            rowBlurCache.remove(view)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try { view.setRenderEffect(null) } catch (_: Throwable) {}
            }
            return view
        }
    }
}
