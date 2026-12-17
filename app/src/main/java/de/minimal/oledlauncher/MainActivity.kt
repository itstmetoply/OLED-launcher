package de.minimal.oledlauncher

import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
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
import androidx.core.view.WindowInsetsCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.exp

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var repository: AppRepository

    private lateinit var mainColumn: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var clockContainer: LinearLayout
    private lateinit var timeTextView: TextView
    private lateinit var dotClockView: DotClockView
    private lateinit var stackedClockView: StackedClockView
    private lateinit var metaTextView: TextView
    private lateinit var batteryBarView: BatteryBarView
    private lateinit var searchContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var listView: ListView
    private lateinit var scrubberView: AlphabetScrubberView
    private lateinit var overlayLetterView: TextView
    private lateinit var touchGlowView: TouchGlowView

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var allApps: List<AppEntry> = emptyList()
    private val rows = mutableListOf<ListRow>()
    private val sectionPositions = mutableMapOf<Char, Int>()
    private var currentQuery: String = ""
    private var zenDrawerOpen: Boolean = false

    private var listWaveSigmaPx: Float = 0f
    private var listWavePullPx: Float = 0f

    private lateinit var adapter: AppListAdapter
    private lateinit var gestureDetector: GestureDetector

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateClock()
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
        listWavePullPx = UiKit.dpF(this, 42f)

        UiKit.applyOledSystemBars(this, prefs.hideStatusBar)
        setupGestureDetector()
        setContentView(buildUi())

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    searchContainer.visibility == View.VISIBLE -> closeSearch()
                    prefs.zenMode && zenDrawerOpen -> closeZenDrawer()
                }
            }
        })

        registerSystemReceivers()
        reloadApps()
        maybeAskDefaultLauncherOnce()
    }

    override fun onResume() {
        super.onResume()
        UiKit.applyOledSystemBars(this, prefs.hideStatusBar)
        zenDrawerOpen = false
        applyVisualPreferences()
        updateClock()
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
            if (prefs.touchGlowEnabled) {
                touchGlowView.onGlobalTouch(ev)
            } else {
                touchGlowView.clear()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun applyVisualPreferences() {
        val accent = prefs.accentColor
        clockContainer.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
        scrubberView.setAccentColor(accent)
        touchGlowView.setAccentColor(accent)
        if (!prefs.touchGlowEnabled) touchGlowView.clear()
        dotClockView.setAccentColor(accent)
        stackedClockView.setAccentColor(accent)
        batteryBarView.setAccentColor(accent)
        batteryBarView.visibility = if (prefs.showBattery) View.VISIBLE else View.GONE

        overlayLetterView.setTextColor(accent)
        overlayLetterView.background = UiKit.circleDrawable(this, Color.parseColor("#080808"), accent, 1.3f)
        overlayLetterView.typeface = UiKit.monoTypeface(this, bold = true)

        when (prefs.clockStyle) {
            3 -> {
                stackedClockView.visibility = View.VISIBLE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.GONE
                metaTextView.setPadding(dp(2), dp(8), 0, 0)
            }
            1 -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.VISIBLE
                timeTextView.visibility = View.GONE
                metaTextView.setPadding(dp(2), dp(8), 0, 0)
            }
            2 -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.VISIBLE
                timeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                timeTextView.typeface = UiKit.monoTypeface(this, bold = true)
                metaTextView.setPadding(dp(1), dp(2), 0, 0)
            }
            else -> {
                stackedClockView.visibility = View.GONE
                dotClockView.visibility = View.GONE
                timeTextView.visibility = View.VISIBLE
                timeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
                timeTextView.typeface = UiKit.typefaceFor(this, 0, bold = false)
                metaTextView.setPadding(dp(2), dp(2), 0, 0)
            }
        }
    }

    private fun setupGestureDetector() {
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
                    val key = if (diffX < 0) prefs.swipeLeftApp else prefs.swipeRightApp
                    if (!key.isNullOrBlank()) {
                        val target = allApps.firstOrNull { it.componentKey == key }
                        if (target != null) {
                            launchAndReset(target)
                            return true
                        }
                    }
                } else if (abs(diffY) > swipeThreshold && abs(diffY) > abs(diffX)) {
                    val atTop = listView.firstVisiblePosition == 0 &&
                        (listView.childCount == 0 || listView.getChildAt(0).top >= 0)
                    if (diffY > 0 && atTop && searchContainer.visibility != View.VISIBLE) {
                        openSearch()
                        return true
                    } else if (diffY < 0 && prefs.zenMode && !zenDrawerOpen) {
                        openZenDrawer()
                        return true
                    }
                }
                return false
            }
        })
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

        // Kopfzeile: AOD-Uhr + Datum + dünne Akkulinie links, schwebende Linien-Icons rechts
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(dp(22), dp(22), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        clockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (prefs.zenMode && zenDrawerOpen) {
                    closeZenDrawer()
                } else {
                    openClockApp()
                }
            }
            setOnLongClickListener {
                openSettings()
                true
            }
        }

        timeTextView = TextView(this).apply {
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
            typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = false)
            letterSpacing = -0.03f
        }

        dotClockView = DotClockView(this).apply {
            visibility = View.GONE
        }

        stackedClockView = StackedClockView(this).apply {
            visibility = View.GONE
        }

        metaTextView = TextView(this).apply {
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            letterSpacing = 0.12f
            setPadding(dp(2), dp(6), 0, 0)
        }

        batteryBarView = BatteryBarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
                marginStart = dp(2)
            }
        }

        clockContainer.addView(timeTextView)
        clockContainer.addView(dotClockView)
        clockContainer.addView(stackedClockView)
        clockContainer.addView(metaTextView)
        clockContainer.addView(batteryBarView)

        val iconsCol = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, 0)
        }

        val searchButton = createFramelessIconButton(IconType.SEARCH) {
            if (searchContainer.visibility == View.VISIBLE) closeSearch() else openSearch()
        }
        val settingsButton = createFramelessIconButton(IconType.SETTINGS) { openSettings() }

        iconsCol.addView(searchButton)
        iconsCol.addView(settingsButton)

        topBar.addView(clockContainer)
        topBar.addView(iconsCol)

        // Abgerundete Such-Pille (erscheint nur bei Suche)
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
                setMargins(dp(20), dp(2), dp(20), dp(10))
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
                    if (firstApp != null) launchAndReset(firstApp.entry)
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

        // Hauptbereich: App-Liste (ohne Tap-Kasten!) + OLED-Fades + synchrone 120Hz-Welle
        val contentArea = FrameLayout(this).apply {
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
            setPadding(0, dp(10), dp(34), dp(44))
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
                            MotionKit.animateTypographicTap(view, prefs.accentColor) {
                                launchAndReset(row.entry)
                            }
                        } else {
                            launchAndReset(row.entry)
                        }
                    }
                    is ListRow.Hint -> {
                        openZenDrawer()
                    }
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
                dp(48),
                Gravity.BOTTOM
            )
        }

        scrubberView = AlphabetScrubberView(this).apply {
            setAccentColor(prefs.accentColor)
            setPadding(0, dp(10), 0, dp(20))
            layoutParams = FrameLayout.LayoutParams(
                dp(96),
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END
            )
            onSectionSelected = { ch ->
                if (prefs.zenMode && !zenDrawerOpen) {
                    zenDrawerOpen = true
                    rebuildRows(allowAutoLaunch = false)
                }
                overlayLetterView.text = ch.toString()
                val targetPos = sectionPositions[ch]
                if (targetPos != null) {
                    listView.setSelection(targetPos)
                    listView.post {
                        applyListWave(scrubberView.currentWaveAmount, scrubberView.currentFingerY)
                    }
                    if (prefs.hapticFeedback) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }
            onScrubStateChanged = { active ->
                if (active && prefs.zenMode && !zenDrawerOpen) {
                    zenDrawerOpen = true
                    rebuildRows(allowAutoLaunch = false)
                }
                animateLetterOverlay(active)
            }
            onWaveFrame = { waveAmt, fingerY ->
                applyListWave(waveAmt, fingerY)
            }
        }

        contentArea.addView(listView)
        contentArea.addView(topFade)
        contentArea.addView(bottomFade)
        contentArea.addView(scrubberView)

        mainColumn.addView(topBar)
        mainColumn.addView(searchContainer)
        mainColumn.addView(contentArea)

        // Schwebende runde Buchstaben-Blase beim Scrubben
        overlayLetterView = TextView(this).apply {
            setTextColor(prefs.accentColor)
            background = UiKit.circleDrawable(this@MainActivity, Color.parseColor("#080808"), prefs.accentColor, 1.3f)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
            gravity = Gravity.CENTER
            visibility = View.GONE
            alpha = 0f
            scaleX = 0.78f
            scaleY = 0.78f
            layoutParams = FrameLayout.LayoutParams(dp(70), dp(70), Gravity.CENTER)
        }

        touchGlowView = TouchGlowView(this).apply {
            setAccentColor(prefs.accentColor)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        root.addView(mainColumn)
        root.addView(touchGlowView)
        root.addView(overlayLetterView)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topBar.setPadding(dp(22), bars.top + dp(20), dp(14), dp(14))
            listView.setPadding(0, dp(10), dp(34), bars.bottom + dp(44))
            scrubberView.setPadding(0, dp(10), 0, bars.bottom + dp(18))
            (bottomFade.layoutParams as FrameLayout.LayoutParams).height = bars.bottom + dp(48)
            bottomFade.requestLayout()
            insets
        }

        return root
    }

    /**
     * Zieht die sichtbaren App-Namen synchron mit der 120Hz-Welle der A-Z-Leiste
     * und dimmt nicht fokussierte Einträge weich ab (AOD-Spotlight).
     */
    private fun applyListWave(waveAmt: Float, fingerY: Float) {
        val count = listView.childCount
        if (count == 0) return

        val clampedWave = waveAmt.coerceIn(0f, 1.2f)
        if (clampedWave <= 0.004f) {
            for (i in 0 until count) {
                val child = listView.getChildAt(i) ?: continue
                child.translationX = 0f
                child.scaleX = 1f
                child.scaleY = 1f
                child.alpha = 1f
            }
            return
        }

        val centered = prefs.centerAlign
        val leftPivotX = dp(22).toFloat()
        val wNorm = clampedWave.coerceIn(0f, 1f)

        for (i in 0 until count) {
            val child = listView.getChildAt(i) ?: continue
            val childCenterY = child.top + child.height * 0.5f
            val dy = childCenterY - fingerY
            val gaussian = exp(-(dy * dy) / (2f * listWaveSigmaPx * listWaveSigmaPx))
            val lift = (gaussian * clampedWave).coerceIn(0f, 1.2f)

            child.pivotX = if (centered) child.width * 0.5f else leftPivotX
            child.pivotY = child.height * 0.5f

            child.translationX = if (centered) {
                -lift * (listWavePullPx * 0.65f)
            } else {
                lift * listWavePullPx
            }

            val scale = 1f + lift * 0.14f
            child.scaleX = scale
            child.scaleY = scale

            val focusAlpha = 0.22f + 0.78f * gaussian
            child.alpha = (1f - wNorm * (1f - focusAlpha)).coerceIn(0.20f, 1f)
        }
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

    private fun animateLetterOverlay(show: Boolean) {
        overlayLetterView.animate().cancel()
        if (show) {
            overlayLetterView.visibility = View.VISIBLE
            overlayLetterView.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(120L)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        } else {
            overlayLetterView.animate()
                .alpha(0f)
                .scaleX(0.78f)
                .scaleY(0.78f)
                .setDuration(130L)
                .withEndAction { overlayLetterView.visibility = View.GONE }
                .start()
        }
    }

    /**
     * Rahmenlose, im OLED-Schwarz schwebende Icons ohne Kreis und ohne Kasten-Ripple.
     */
    private fun createFramelessIconButton(icon: IconType, onClick: () -> Unit): View {
        val iconView = LineIconView(this, icon, Color.parseColor("#545454"), 18)
        return FrameLayout(this).apply {
            background = null
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginStart = dp(4)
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
                    .setDuration(60L)
                    .withEndAction {
                        iconView.animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
                        onClick()
                    }
                    .start()
            }
        }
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
        var dialogRef: android.app.Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val badgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        badgeRow.addView(LineIconView(this, IconType.HOME, prefs.accentColor, 20))
        badgeRow.addView(TextView(this).apply {
            text = "STANDARD-LAUNCHER"
            setTextColor(prefs.accentColor)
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
            background = UiKit.pillDrawable(this@MainActivity, prefs.accentColor)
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

        dialogRef = UiKit.showBottomSheet(this, content, mainColumn, prefs.blurEnabled)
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

    private fun updateClock() {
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

        val batteryInfo = readBatteryInfo()
        if (prefs.showBattery && batteryInfo != null) {
            val (pct, charging) = batteryInfo
            batteryBarView.updateBattery(pct, charging)
            val bText = if (charging) "⚡$pct%" else "$pct%"
            metaTextView.text = "$datePart  ·  $bText"
        } else {
            metaTextView.text = datePart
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
            val loaded = repository.loadAllApps(includeHidden = false)
            mainHandler.post {
                allApps = loaded
                rebuildRows(allowAutoLaunch = false)
            }
        }
    }

    private fun rebuildRows(allowAutoLaunch: Boolean) {
        rows.clear()
        sectionPositions.clear()

        val query = currentQuery.trim()
        if (query.isNotEmpty()) {
            val filtered = allApps.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.originalLabel.contains(query, ignoreCase = true)
            }
            for (app in filtered) {
                rows.add(ListRow.App(app, isFavoriteSection = false))
            }
            scrubberView.visibility = View.GONE
            adapter.notifyDataSetChanged()

            if (allowAutoLaunch && prefs.autoLaunchSingleResult && filtered.size == 1) {
                launchAndReset(filtered.first())
            }
            return
        }

        scrubberView.visibility = View.VISIBLE

        val appByKey = allApps.associateBy { it.componentKey }
        val favorites = prefs.getFavorites().mapNotNull { appByKey[it] }

        // Verfügbare Sektionen für die A-Z-Leiste immer aus allen Apps berechnen
        val allSections = mutableListOf<Char>()
        if (favorites.isNotEmpty()) allSections.add('★')
        var prevSec: Char? = null
        for (app in allApps) {
            val sec = app.indexChar
            if (sec != prevSec) {
                allSections.add(sec)
                prevSec = sec
            }
        }
        scrubberView.setSections(allSections)

        // Pure-AOD / Zen-Modus im Ruhezustand: nur Favoriten (+ dezenter Hinweis)
        if (prefs.zenMode && !zenDrawerOpen) {
            if (favorites.isNotEmpty()) {
                sectionPositions['★'] = rows.size
                rows.add(ListRow.Header("FAVORITEN", '★', isFavoriteHeader = true))
                for (fav in favorites) {
                    rows.add(ListRow.App(fav, isFavoriteSection = true))
                }
                rows.add(ListRow.Hint("RECHTS ZIEHEN FÜR A–Z"))
            } else {
                rows.add(ListRow.Hint("RECHTS ZIEHEN FÜR ALLE APPS  ·  LANG DRÜCKEN FÜR FAVORITEN"))
            }
            adapter.notifyDataSetChanged()
            return
        }

        if (favorites.isNotEmpty()) {
            sectionPositions['★'] = rows.size
            rows.add(ListRow.Header("FAVORITEN", '★', isFavoriteHeader = true))
            for (fav in favorites) {
                rows.add(ListRow.App(fav, isFavoriteSection = true))
            }
            rows.add(ListRow.Divider)
        }

        var lastSection: Char? = null
        for (app in allApps) {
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

    private fun launchAndReset(entry: AppEntry) {
        if (searchContainer.visibility == View.VISIBLE) closeSearch()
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
        var dialogRef: android.app.Dialog? = null
        val isFav = prefs.isFavorite(entry.componentKey)

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        content.addView(TextView(this).apply {
            text = entry.label
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = true)
        })
        content.addView(TextView(this).apply {
            text = entry.packageName
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
            setPadding(0, dp(2), 0, dp(14))
        })
        content.addView(View(this).apply {
            setBackgroundColor(UiKit.DIVIDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                bottomMargin = dp(8)
            }
        })

        fun addAction(icon: IconType, label: String, tint: Int = UiKit.TEXT_PRIMARY, onClick: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiKit.rippleSelectable(this@MainActivity, 12f)
                setPadding(dp(8), dp(13), dp(8), dp(13))
                setOnClickListener {
                    dialogRef?.dismiss()
                    onClick()
                }
            }
            row.addView(LineIconView(this, icon, tint, 19))
            row.addView(TextView(this).apply {
                text = label
                setTextColor(tint)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = UiKit.typefaceFor(this@MainActivity, 0, bold = false)
                setPadding(dp(14), 0, 0, 0)
            })
            content.addView(row)
        }

        addAction(
            if (isFav) IconType.STAR_FILLED else IconType.STAR,
            if (isFav) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen",
            if (isFav) prefs.accentColor else UiKit.TEXT_PRIMARY
        ) {
            prefs.toggleFavorite(entry.componentKey)
            rebuildRows(allowAutoLaunch = false)
        }
        addAction(IconType.EDIT, "Umbenennen") { showRenameSheet(entry) }
        addAction(IconType.HIDE, "Ausblenden") {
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

        dialogRef = UiKit.showBottomSheet(this, content, mainColumn, prefs.blurEnabled)
    }

    private fun showRenameSheet(entry: AppEntry) {
        var dialogRef: android.app.Dialog? = null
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
            background = UiKit.pillDrawable(this@MainActivity, prefs.accentColor)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            setOnClickListener {
                prefs.setCustomLabel(entry.componentKey, input.text?.toString())
                dialogRef?.dismiss()
                reloadApps()
            }
        }
        content.addView(saveBtn)
        dialogRef = UiKit.showBottomSheet(this, content, mainColumn, prefs.blurEnabled)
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
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        typeface = UiKit.monoTypeface(this@MainActivity, bold = true)
                        letterSpacing = 0.16f
                        setPadding(dp(22), dp(18), dp(12), dp(6))
                    }
                    tv.text = row.title
                    tv.setTextColor(if (row.isFavoriteHeader) prefs.accentColor else UiKit.TEXT_MUTED)
                    tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
                    tv
                }
                is ListRow.Divider -> {
                    convertView ?: FrameLayout(this@MainActivity).apply {
                        background = null
                        setPadding(dp(22), dp(12), dp(12), dp(6))
                        addView(View(this@MainActivity).apply {
                            setBackgroundColor(UiKit.DIVIDER)
                            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                        })
                    }
                }
                is ListRow.App -> {
                    // Kein Hintergrund, kein Ripple-Kasten – 100% reines OLED-Schwarz
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        background = null
                    }
                    val padV = dp(prefs.rowPaddingDp)
                    tv.setPadding(dp(22), padV, dp(12), padV)
                    tv.text = row.entry.label
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.textSizeSp)
                    tv.typeface = UiKit.typefaceFor(this@MainActivity, prefs.fontStyle, bold = row.isFavoriteSection)
                    tv.letterSpacing = if (prefs.fontStyle == 0) -0.01f else 0f
                    tv.setTextColor(
                        if (row.isFavoriteSection) UiKit.TEXT_PRIMARY else UiKit.TEXT_APP_AOD
                    )
                    tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
                    tv
                }
                is ListRow.Hint -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        background = null
                        setTextColor(Color.parseColor("#353535"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        typeface = UiKit.monoTypeface(this@MainActivity, bold = false)
                        letterSpacing = 0.10f
                        setPadding(dp(22), dp(26), dp(22), dp(16))
                    }
                    tv.text = row.text
                    tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
                    tv
                }
            }
            // Recycelte Views sauber zurücksetzen
            view.translationX = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            view.alpha = 1f
            return view
        }
    }
}
