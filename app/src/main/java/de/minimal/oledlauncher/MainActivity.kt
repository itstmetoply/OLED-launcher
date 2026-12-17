package de.minimal.oledlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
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
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var repository: AppRepository

    private lateinit var clockContainer: LinearLayout
    private lateinit var timeTextView: TextView
    private lateinit var dateTextView: TextView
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
    }

    override fun onResume() {
        super.onResume()
        clockContainer.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
        updateClock()
        reloadApps()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(timeReceiver)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(packageReceiver)
        } catch (_: Exception) {
        }
        executor.shutdownNow()
    }

    private fun buildUi(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            fitsSystemWindows = true
        }

        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Kopfzeile: Uhr links, Suche & Einstellungen rechts
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(18), dp(12), dp(12))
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
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 38f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }

        dateTextView = TextView(this).apply {
            setTextColor(Color.parseColor("#888888"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        clockContainer.addView(timeTextView)
        clockContainer.addView(dateTextView)

        val searchButton = TextView(this).apply {
            text = "⌕"
            setTextColor(Color.parseColor("#AAAAAA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                if (searchContainer.visibility == View.VISIBLE) {
                    closeSearch()
                } else {
                    openSearch()
                }
            }
        }

        val settingsButton = TextView(this).apply {
            text = "⚙"
            setTextColor(Color.parseColor("#888888"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { openSettings() }
        }

        topBar.addView(clockContainer)
        topBar.addView(searchButton)
        topBar.addView(settingsButton)

        // Suchleiste (standardmäßig eingeklappt)
        searchContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(20), dp(4), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        searchInput = EditText(this).apply {
            hint = "App suchen…"
            setHintTextColor(Color.parseColor("#555555"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setBackgroundColor(Color.parseColor("#111111"))
            setPadding(dp(14), dp(10), dp(14), dp(10))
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
                    if (firstApp != null) {
                        launchAndReset(firstApp.entry)
                    }
                    true
                } else {
                    false
                }
            }
        }

        val clearButton = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#888888"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(14), dp(8), dp(8), dp(8))
            setOnClickListener { closeSearch() }
        }

        searchContainer.addView(searchInput)
        searchContainer.addView(clearButton)

        // Inhaltsbereich: App-Liste + Buchstabenleiste rechts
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
            setBackgroundColor(Color.BLACK)
            divider = null
            dividerHeight = 0
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setSelector(android.R.color.transparent)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            this.adapter = this@MainActivity.adapter

            setOnItemClickListener { _, _, position, _ ->
                val row = rows.getOrNull(position) as? ListRow.App ?: return@setOnItemClickListener
                launchAndReset(row.entry)
            }

            setOnItemLongClickListener { _, _, position, _ ->
                val row = rows.getOrNull(position) as? ListRow.App ?: return@setOnItemLongClickListener false
                showAppOptionsDialog(row.entry)
                true
            }
        }

        scrubberView = AlphabetScrubberView(this).apply {
            setPadding(0, dp(8), 0, dp(16))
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

        // Großes Buchstaben-Overlay beim Ziehen über die A-Z-Leiste
        overlayLetterView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#CC0A0A0A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER)
        }

        root.addView(mainColumn)
        root.addView(overlayLetterView)
        return root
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
        dateTextView.text = dateFormat.format(now)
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
            rows.add(ListRow.Header("★", '★'))
            for (fav in favorites) {
                rows.add(ListRow.App(fav, isFavoriteSection = true))
            }
        }

        var lastSection: Char? = null
        for (app in allApps) {
            val sec = app.indexChar
            if (sec != lastSection) {
                sectionPositions[sec] = rows.size
                availableSections.add(sec)
                rows.add(ListRow.Header(sec.toString(), sec))
                lastSection = sec
            }
            rows.add(ListRow.App(app, isFavoriteSection = false))
        }

        scrubberView.setSections(availableSections)
        adapter.notifyDataSetChanged()
    }

    private fun launchAndReset(entry: AppEntry) {
        if (searchContainer.visibility == View.VISIBLE) {
            closeSearch()
        }
        val ok = repository.launchApp(entry)
        if (!ok) {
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
        try {
            startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        } catch (_: Exception) {
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun showAppOptionsDialog(entry: AppEntry) {
        val isFav = prefs.isFavorite(entry.componentKey)
        val items = arrayOf(
            if (isFav) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen",
            "Umbenennen",
            "Ausblenden",
            "App-Info",
            "Deinstallieren"
        )

        AlertDialog.Builder(this)
            .setTitle(entry.label)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        prefs.toggleFavorite(entry.componentKey)
                        rebuildRows(allowAutoLaunch = false)
                    }
                    1 -> showRenameDialog(entry)
                    2 -> {
                        prefs.hideApp(entry.componentKey)
                        reloadApps()
                    }
                    3 -> {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:${entry.packageName}")
                        }
                        try {
                            startActivity(intent)
                        } catch (_: Exception) {
                        }
                    }
                    4 -> {
                        val intent = Intent(Intent.ACTION_DELETE).apply {
                            data = Uri.parse("package:${entry.packageName}")
                        }
                        try {
                            startActivity(intent)
                        } catch (_: Exception) {
                        }
                    }
                }
            }
            .show()
    }

    private fun showRenameDialog(entry: AppEntry) {
        val input = EditText(this).apply {
            setText(entry.label)
            hint = entry.originalLabel
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#666666"))
            setPadding(dp(20), dp(14), dp(20), dp(14))
            isSingleLine = true
        }

        AlertDialog.Builder(this)
            .setTitle("App umbenennen")
            .setMessage("Leer lassen für Originalnamen (${entry.originalLabel})")
            .setView(input)
            .setPositiveButton("Speichern") { _, _ ->
                prefs.setCustomLabel(entry.componentKey, input.text?.toString())
                reloadApps()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    private sealed class ListRow {
        data class Header(val title: String, val sectionChar: Char) : ListRow()
        data class App(val entry: AppEntry, val isFavoriteSection: Boolean) : ListRow()
    }

    private inner class AppListAdapter : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getViewTypeCount(): Int = 2
        override fun getItemViewType(position: Int): Int =
            if (rows[position] is ListRow.Header) 0 else 1

        override fun isEnabled(position: Int): Boolean = rows[position] is ListRow.App

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = rows[position]
            return when (row) {
                is ListRow.Header -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        setTextColor(Color.parseColor("#555555"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        setPadding(dp(22), dp(14), dp(12), dp(4))
                    }
                    tv.text = row.title
                    tv
                }
                is ListRow.App -> {
                    val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                        setPadding(dp(22), dp(9), dp(12), dp(9))
                    }
                    tv.text = row.entry.label
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.textSizeSp)
                    tv.setTextColor(
                        if (row.isFavoriteSection) Color.WHITE else Color.parseColor("#E6E6E6")
                    )
                    tv
                }
            }
        }
    }
}

