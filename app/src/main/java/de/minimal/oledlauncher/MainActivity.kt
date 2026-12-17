package de.minimal.oledlauncher

import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var repository: AppRepository

    private lateinit var clockContainer: LinearLayout
    private lateinit var timeTextView: TextView
    private lateinit var metaTextView: TextView
    private lateinit var searchContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var listView: ListView
    private lateinit var scrubberView: AlphabetScrubberView
    private lateinit var overlayLetterView: TextView

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var allApps: List<AppEntry> = emptyList()
    private val rows = mutableListOf<ListRow>()
    private val sectionPositions = mutableMapOf<Char, Int>()
    private var currentQuery: String = ""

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

        setupGestureDetector()
        setContentView(buildUi())

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (searchContainer.visibility == View.VISIBLE) {
                    closeSearch()
                }
            }
        })

        registerSystemReceivers()
        reloadApps()
        maybeAskDefaultLauncherOnce()
    }

    override fun onResume() {
        super.onResume()
        clockContainer.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
        scrubberView.setAccentColor(prefs.accentColor)
        overlayLetterView.setTextColor(prefs.accentColor)
        overlayLetterView.background = UiKit.circleDrawable(this, UiKit.SURFACE_CARD, prefs.accentColor, 1.5f)
        updateClock()
        reloadApps()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(timeReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(packageReceiver) } catch (_: Exception) {}
        executor.shutdownNow()
    }

    private fun setupGestureDetector() {
        val swipeThreshold = UiKit.dpF(this, 64f)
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
                } else if (diffY > swipeThreshold && abs(diffY) > abs(diffX)) {
                    val atTop = listView.firstVisiblePosition == 0 &&
                        (listView.childCount == 0 || listView.getChildAt(0).top >= 0)
                    if (atTop && searchContainer.visibility != View.VISIBLE) {
                        openSearch()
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
            fitsSystemWindows = true
        }

        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiKit.BG_OLED)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(18), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        clockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { openClockApp() }
            setOnLongClickListener {
                openSettings()
                true
            }
        }

        timeTextView = TextView(this).apply {
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = -0.02f
        }

        metaTextView = TextView(this).apply {
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            letterSpacing = 0.08f
            setPadding(dp(2), dp(2), 0, 0)
        }

        clockContainer.addView(timeTextView)
        clockContainer.addView(metaTextView)

        val searchButton = createHeaderIconButton(IconType.SEARCH) {
            if (searchContainer.visibility == View.VISIBLE) closeSearch() else openSearch()
        }
        val settingsButton = createHeaderIconButton(IconType.SETTINGS) { openSettings() }

        topBar.addView(clockContainer)
        topBar.addView(searchButton)
        topBar.addView(settingsButton)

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
            background = UiKit.rippleSelectable(this@MainActivity, 999f)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            addView(
                LineIconView(this@MainActivity, IconType.CLOSE, UiKit.TEXT_SECONDARY, 16),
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

        val contentArea = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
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
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setSelector(android.R.color.transparent)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            this.adapter = this@MainActivity.adapter

            setOnTouchListener { _, event ->
                gestureDetector.onTouchEvent(event)
                false
            }

            setOnItemClickListener { _, _, position, _ ->
                val row = rows.getOrNull(position) as? ListRow.App ?: return@setOnItemClickListener
                launchAndReset(row.entry)
            }

            setOnItemLongClickListener { _, _, position, _ ->
                val row = rows.getOrNull(position) as? ListRow.App ?: return@setOnItemLongClickListener false
                showAppOptionsSheet(row.entry)
                true
            }
        }

        scrubberView = AlphabetScrubberView(this).apply {
            setAccentColor(prefs.accentColor)
            setPadding(0, dp(8), dp(2), dp(16))
            layoutParams = LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.MATCH_PARENT)
            onSectionSelected = { ch ->
                overlayLetterView.text = ch.toString()
                val targetPos = sectionPositions[ch]
                if (targetPos != null) {
                    listView.setSelection(targetPos)
                    if (prefs.hapticFeedback) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }
            onScrubStateChanged = { active ->
                overlayLetterView.visibility = if (active) View.VISIBLE else View.GONE
            }
        }

        contentArea.addView(listView)
        contentArea.addView(scrubberView)

        mainColumn.addView(topBar)
        mainColumn.addView(searchContainer)
        mainColumn.addView(contentArea)

        overlayLetterView = TextView(this).apply {
            setTextColor(prefs.accentColor)
            background = UiKit.circleDrawable(this@MainActivity, UiKit.SURFACE_CARD, prefs.accentColor, 1.5f)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(dp(78), dp(78), Gravity.CENTER)
        }

        root.addView(mainColumn)
        root.addView(overlayLetterView)
        return root
    }

    private fun createHeaderIconButton(icon: IconType, onClick: () -> Unit): View =
        FrameLayout(this).apply {
            background = UiKit.rippleSelectable(this@MainActivity, 999f, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginStart = dp(8)
            }
            addView(
                LineIconView(this@MainActivity, icon, UiKit.TEXT_SECONDARY, 18),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
            setOnClickListener { onClick() }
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
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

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
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.12f
            setPadding(dp(8), 0, 0, 0)
        })

        val title = TextView(this).apply {
            text = "Als Startbildschirm festlegen?"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = UiKit.typefaceFor(prefs.fontStyle, bold = true)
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
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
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

        dialogRef = UiKit.showBottomSheet(this, content)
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
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFormat = SimpleDateFormat("EEE, d. MMM", Locale.getDefault())
        timeTextView.text = timeFormat.format(now)

        val datePart = dateFormat.format(now).uppercase(Locale.getDefault())
        val batteryPart = if (prefs.showBattery) getBatteryText() else ""
        metaTextView.text = if (batteryPart.isNotEmpty()) "$datePart  •  $batteryPart" else datePart
    }

    private fun getBatteryText(): String {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        if (level < 0 || scale <= 0) return ""
        val pct = (level * 100) / scale
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return if (charging) "⚡$pct%" else "$pct%"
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
        val availableSections = mutableListOf<Char>()

        if (favorites.isNotEmpty()) {
            sectionPositions['★'] = rows.size
            availableSections.add('★')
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
                availableSections.add(sec)
                rows.add(ListRow.Header(sec.toString(), sec, isFavoriteHeader = false))
                lastSection = sec
            }
            rows.add(ListRow.App(app, isFavoriteSection = false))
        }

        scrubberView.setSections(availableSections)
        adapter.notifyDataSetChanged()
    }

    private fun launchAndReset(entry: AppEntry) {
        if (searchContainer.visibility == View.VISIBLE) closeSearch()
        if (!repository.launchApp(entry)) {
            Toast.makeText(this, "App konnte nicht gestartet werden", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSearch() {
        searchContainer.visibility = View.VISIBLE
        searchInput.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeSearch() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.setText("")
        currentQuery = ""
        searchContainer.visibility = View.GONE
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
            typeface = UiKit.typefaceFor(prefs.fontStyle, bold = true)
        })
        content.addView(TextView(this).apply {
            text = entry.packageName
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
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

        dialogRef = UiKit.showBottomSheet(this, content)
    }

    private fun showRenameSheet(entry: AppEntry) {
        var dialogRef: android.app.Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        content.addView(TextView(this).apply {
            text = "App umbenennen"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = UiKit.typefaceFor(prefs.fontStyle, bold = true)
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
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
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
        dialogRef = UiKit.showBottomSheet(this, content)
    }

    private fun dp(value: Int): Int = UiKit.dp(this, value)

    private sealed class ListRow {
        data class Header(val title: String, val sectionChar: Char, val isFavoriteHeader: Boolean) : ListRow()
        object Divider : ListRow()
        data class App(val entry: AppEntry, val isFavoriteSection: Boolean) : ListRow()
    }

    private inner class AppListAdapter : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getViewTypeCount(): Int = 3
        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is ListRow.Header -> 0
            is ListRow.Divider -> 1
            is ListRow.App -> 2
        }

        override fun isEnabled(position: Int): Boolean = rows[position] is ListRow.App

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            return when (val row = rows[position]) {
                is ListRow.Header -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                        letterSpacing = 0.14f
                        setPadding(dp(22), dp(14), dp(12), dp(6))
                    }
                    tv.text = row.title
                    tv.setTextColor(if (row.isFavoriteHeader) prefs.accentColor else UiKit.TEXT_MUTED)
                    tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
                    tv
                }
                is ListRow.Divider -> {
                    convertView ?: FrameLayout(this@MainActivity).apply {
                        setPadding(dp(22), dp(10), dp(12), dp(6))
                        addView(View(this@MainActivity).apply {
                            setBackgroundColor(UiKit.DIVIDER)
                            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                        })
                    }
                }
                is ListRow.App -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        background = UiKit.rippleSelectable(this@MainActivity, 10f)
                    }
                    val padV = dp(prefs.rowPaddingDp)
                    tv.setPadding(dp(22), padV, dp(12), padV)
                    tv.text = row.entry.label
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.textSizeSp)
                    tv.typeface = UiKit.typefaceFor(prefs.fontStyle, bold = row.isFavoriteSection)
                    tv.setTextColor(
                        if (row.isFavoriteSection) UiKit.TEXT_PRIMARY else Color.parseColor("#DCDCDC")
                    )
                    tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
                    tv
                }
            }
        }
    }
}
