package de.minimal.oledlauncher

import android.app.role.RoleManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var repository: AppRepository

    private lateinit var scrollView: ScrollView
    private lateinit var rootContainer: LinearLayout
    private lateinit var previewTitle: TextView
    private lateinit var previewDotClock: DotClockView
    private lateinit var previewStackedClock: StackedClockView
    private lateinit var previewTextClock: TextView
    private lateinit var previewApp1: TextView
    private lateinit var previewApp2: TextView
    private lateinit var hiddenAppsTitle: TextView
    private lateinit var swipeLeftSubtitle: TextView
    private lateinit var swipeRightSubtitle: TextView

    private val accentSwitches = mutableListOf<OledSwitchView>()
    private val accentSliders = mutableListOf<SeekBar>()
    private val swatchViews = mutableListOf<Pair<Int, View>>()
    private val fontChipViews = mutableListOf<Pair<Int, TextView>>()
    private val clockChipViews = mutableListOf<Pair<Int, TextView>>()

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LauncherPrefs(this)
        repository = AppRepository(this, prefs)

        UiKit.applyOledSystemBars(this, prefs.hideStatusBar)
        setContentView(buildUi())
        refreshDynamicUi()
    }

    private fun buildUi(): View {
        scrollView = ScrollView(this).apply {
            setBackgroundColor(UiKit.BG_OLED)
            clipToPadding = false
            isVerticalScrollBarEnabled = false
        }

        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiKit.BG_OLED)
            setPadding(dp(18), dp(14), dp(18), dp(42))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Kopfzeile
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(18))
        }

        val backBtn = FrameLayout(this).apply {
            background = UiKit.rippleSelectable(this@SettingsActivity, 999f, UiKit.SURFACE_CARD, UiKit.BORDER_SUBTLE)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(14) }
            addView(
                LineIconView(this@SettingsActivity, IconType.BACK, UiKit.TEXT_PRIMARY, 18),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
            setOnClickListener { finish() }
        }

        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "Einstellungen"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = false)
        })
        titleCol.addView(TextView(this).apply {
            text = "OLED LAUNCHER · AOD V4"
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = UiKit.monoTypeface(this@SettingsActivity, bold = false)
            letterSpacing = 0.12f
        })

        header.addView(backBtn)
        header.addView(titleCol)
        rootContainer.addView(header)

        // Live-Vorschau-Karte
        val previewCard = createCard().apply {
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        previewTitle = TextView(this).apply {
            text = "LIVE-VORSCHAU"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = UiKit.monoTypeface(this@SettingsActivity, bold = true)
            letterSpacing = 0.14f
            setPadding(0, 0, 0, dp(10))
        }
        previewDotClock = DotClockView(this).apply {
            setCompactScale(0.72f)
            setTime("21:48")
            setPadding(0, 0, 0, dp(10))
        }
        previewStackedClock = StackedClockView(this).apply {
            setCompactScale(0.68f)
            setTime("21:48")
            setPadding(0, 0, 0, dp(10))
        }
        previewTextClock = TextView(this).apply {
            text = "21:48"
            setTextColor(UiKit.TEXT_PRIMARY)
            setPadding(0, 0, 0, dp(8))
        }
        previewApp1 = TextView(this).apply {
            text = "Kamera"
            setTextColor(UiKit.TEXT_PRIMARY)
        }
        previewApp2 = TextView(this).apply {
            text = "Nachrichten"
            setTextColor(UiKit.TEXT_APP_AOD)
        }
        previewCard.addView(previewTitle)
        previewCard.addView(previewDotClock)
        previewCard.addView(previewStackedClock)
        previewCard.addView(previewTextClock)
        previewCard.addView(previewApp1)
        previewCard.addView(previewApp2)
        rootContainer.addView(previewCard)

        // Sektion 1: Always-On Display & Startbildschirm
        rootContainer.addView(createSectionLabel("ALWAYS-ON & STARTBILDSCHIRM"))
        val homeCard = createCard()
        homeCard.addView(
            createToggleRow(
                "Pure-AOD / Zen-Modus",
                "Zeigt im Ruhezustand nur Uhr und Favoriten. Die volle Liste erscheint beim Ziehen an der A–Z-Welle oder per Wisch nach oben.",
                prefs.zenMode
            ) { prefs.zenMode = it }
        )
        homeCard.addView(createInnerDivider())
        homeCard.addView(
            createToggleRow(
                "Uhr & Datum anzeigen",
                "Uhrzeit und sauberes Datum oben im Header einblenden.",
                prefs.showClock
            ) {
                prefs.showClock = it
                refreshDynamicUi()
            }
        )
        homeCard.addView(createInnerDivider())

        // Uhr-Stil Chips
        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        clockBox.addView(createRowTitle("Uhr-Stil"))
        clockBox.addView(createRowSubtitle("Gestapelte AOD-Uhr, 5×7-Dot-Matrix, Clean oder Kompakt."))
        val clockChipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(2))
        }
        for ((id, label) in UiKit.CLOCK_OPTIONS) {
            val chip = TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = UiKit.monoTypeface(this@SettingsActivity, bold = false)
                setPadding(dp(11), dp(8), dp(11), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    prefs.clockStyle = id
                    refreshDynamicUi()
                }
            }
            clockChipViews.add(id to chip)
            clockChipRow.addView(chip)
        }
        clockBox.addView(clockChipRow)
        homeCard.addView(clockBox)
        homeCard.addView(createInnerDivider())

        homeCard.addView(
            createToggleRow(
                "Akkustand & Instrumentenlinie",
                "Zeigt Ladestand und eine hauchdünne Akkulinie unter dem Datum.",
                prefs.showBattery
            ) { prefs.showBattery = it }
        )
        homeCard.addView(createInnerDivider())
        homeCard.addView(
            createToggleRow(
                "Statusleiste ausblenden",
                "Verhindert die doppelte Uhr ganz oben (per Wisch kurz einblendbar).",
                prefs.hideStatusBar
            ) {
                prefs.hideStatusBar = it
                UiKit.applyOledSystemBars(this, it)
            }
        )
        homeCard.addView(createInnerDivider())
        homeCard.addView(
            createToggleRow(
                "App-Liste zentrieren",
                "Richtet alle App-Namen mittig statt linksbündig aus.",
                prefs.centerAlign
            ) {
                prefs.centerAlign = it
                refreshDynamicUi()
            }
        )
        rootContainer.addView(homeCard)

        // Sektion 2: Design, Physik & Typografie
        rootContainer.addView(createSectionLabel("DESIGN, PHYSIK & TYPOGRAFIE"))
        val styleCard = createCard()

        val accentBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        accentBox.addView(createRowTitle("Akzentfarbe"))
        accentBox.addView(createRowSubtitle("Farbe für aktive Schalter, Favoriten, Uhr-Punkt & A–Z-Welle."))
        val swatchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(2))
        }
        for ((_, colorInt) in UiKit.ACCENT_OPTIONS) {
            val outer = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(12) }
                setOnClickListener {
                    prefs.accentColor = colorInt
                    refreshDynamicUi()
                }
            }
            val dot = View(this).apply {
                background = UiKit.circleDrawable(this@SettingsActivity, colorInt)
                layoutParams = FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER)
            }
            outer.addView(dot)
            swatchViews.add(colorInt to outer)
            swatchRow.addView(outer)
        }
        accentBox.addView(swatchRow)
        styleCard.addView(accentBox)
        styleCard.addView(createInnerDivider())

        val fontBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        fontBox.addView(createRowTitle("Schriftstil"))
        fontBox.addView(createRowSubtitle("Space Grotesk (Clean), JetBrains Mono oder Editorial Serif."))
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(2))
        }
        for ((id, label) in UiKit.FONT_OPTIONS) {
            val chip = TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = UiKit.typefaceFor(this@SettingsActivity, id)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    prefs.fontStyle = id
                    refreshDynamicUi()
                }
            }
            fontChipViews.add(id to chip)
            chipRow.addView(chip)
        }
        fontBox.addView(chipRow)
        styleCard.addView(fontBox)
        styleCard.addView(createInnerDivider())

        styleCard.addView(
            createSliderRow(
                title = "Schriftgröße",
                subtitle = "Textgröße der App-Namen auf dem Startbildschirm.",
                min = 14,
                max = 30,
                initial = prefs.textSizeSp.toInt(),
                unit = "sp"
            ) { value ->
                prefs.textSizeSp = value.toFloat()
                refreshDynamicUi()
            }
        )
        styleCard.addView(createInnerDivider())

        styleCard.addView(
            createSliderRow(
                title = "Zeilenabstand",
                subtitle = "Mehr Luft zwischen den Einträgen für entspannte Einhand-Bedienung.",
                min = 5,
                max = 18,
                initial = prefs.rowPaddingDp,
                unit = "dp"
            ) { value ->
                prefs.rowPaddingDp = value
                refreshDynamicUi()
            }
        )
        styleCard.addView(createInnerDivider())

        styleCard.addView(
            createToggleRow(
                "Taktiles Touch-Licht (GPU)",
                "Optionaler Lichtkegel unter dem Finger (aus = maximal stromsparendes OLED-Schwarz).",
                prefs.touchGlowEnabled
            ) { prefs.touchGlowEnabled = it }
        )
        styleCard.addView(createInnerDivider())

        styleCard.addView(
            createToggleRow(
                "Live-Hintergrund-Blur",
                "Zeichnet die App-Liste weich, sobald ein Menü von unten aufgeht.",
                prefs.blurEnabled
            ) { prefs.blurEnabled = it }
        )
        rootContainer.addView(styleCard)

        // Sektion 3: Navigation & Gesten
        rootContainer.addView(createSectionLabel("NAVIGATION & GESTEN"))
        val navCard = createCard()
        navCard.addView(
            createToggleRow(
                "Haptisches Feedback (A–Z)",
                "Feiner Vibrations-Klick beim Gleiten über die 120Hz-Buchstabenwelle.",
                prefs.hapticFeedback
            ) { prefs.hapticFeedback = it }
        )
        navCard.addView(createInnerDivider())
        navCard.addView(
            createToggleRow(
                "Einzeltreffer sofort starten",
                "Öffnet die App direkt, sobald nur noch ein Suchergebnis übrig bleibt.",
                prefs.autoLaunchSingleResult
            ) { prefs.autoLaunchSingleResult = it }
        )
        navCard.addView(createInnerDivider())

        val (leftRow, leftSub) = createActionRow("Wisch nach links", "") {
            showAppPickerSheet("App für Wisch nach links") { chosenKey ->
                prefs.swipeLeftApp = chosenKey
                refreshDynamicUi()
            }
        }
        swipeLeftSubtitle = leftSub
        navCard.addView(leftRow)
        navCard.addView(createInnerDivider())

        val (rightRow, rightSub) = createActionRow("Wisch nach rechts", "") {
            showAppPickerSheet("App für Wisch nach rechts") { chosenKey ->
                prefs.swipeRightApp = chosenKey
                refreshDynamicUi()
            }
        }
        swipeRightSubtitle = rightSub
        navCard.addView(rightRow)
        rootContainer.addView(navCard)

        // Sektion 4: Apps & System
        rootContainer.addView(createSectionLabel("APPS & SYSTEM"))
        val sysCard = createCard()
        val (hiddenRow, _, hiddenTitle) = createActionRowWithTitle(
            "Ausgeblendete Apps",
            "Versteckte Apps anzeigen und per Tipp wieder einblenden."
        ) { showHiddenAppsSheet() }
        hiddenAppsTitle = hiddenTitle
        sysCard.addView(hiddenRow)
        sysCard.addView(createInnerDivider())

        val (homeActionRow, _) = createActionRow(
            "Als Standard-Launcher festlegen",
            "Aktiviert diesen Launcher dauerhaft für die Home-Taste."
        ) { requestDefaultLauncher() }
        sysCard.addView(homeActionRow)
        rootContainer.addView(sysCard)

        scrollView.addView(rootContainer)

        ViewCompat.setOnApplyWindowInsetsListener(scrollView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            rootContainer.setPadding(dp(18), bars.top + dp(14), dp(18), bars.bottom + dp(36))
            insets
        }

        return scrollView
    }

    private fun refreshDynamicUi() {
        val accent = prefs.accentColor

        previewTitle.setTextColor(accent)
        previewDotClock.setAccentColor(accent)
        previewStackedClock.setAccentColor(accent)
        when (prefs.clockStyle) {
            3 -> {
                previewStackedClock.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
                previewDotClock.visibility = View.GONE
                previewTextClock.visibility = View.GONE
            }
            1 -> {
                previewStackedClock.visibility = View.GONE
                previewDotClock.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
                previewTextClock.visibility = View.GONE
            }
            2 -> {
                previewStackedClock.visibility = View.GONE
                previewDotClock.visibility = View.GONE
                previewTextClock.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
                previewTextClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                previewTextClock.typeface = UiKit.monoTypeface(this, bold = true)
            }
            else -> {
                previewStackedClock.visibility = View.GONE
                previewDotClock.visibility = View.GONE
                previewTextClock.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
                previewTextClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
                previewTextClock.typeface = UiKit.typefaceFor(this, 0, bold = false)
            }
        }

        val padV = dp(prefs.rowPaddingDp)
        for (tv in listOf(previewApp1, previewApp2)) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.textSizeSp)
            tv.typeface = UiKit.typefaceFor(this, prefs.fontStyle, bold = (tv == previewApp1))
            tv.setPadding(0, padV / 2, 0, padV / 2)
            tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
        }

        for (sw in accentSwitches) sw.accentColor = accent
        for (sb in accentSliders) {
            sb.thumbTintList = ColorStateList.valueOf(accent)
            sb.progressTintList = ColorStateList.valueOf(accent)
        }
        for ((colorInt, view) in swatchViews) {
            view.background = if (colorInt == accent) {
                UiKit.circleDrawable(this, Color.TRANSPARENT, accent, 2f)
            } else {
                null
            }
        }
        for ((id, chip) in fontChipViews) {
            val selected = id == prefs.fontStyle
            chip.background = UiKit.pillDrawable(
                this,
                if (selected) accent else UiKit.SURFACE_ELEVATED,
                if (selected) accent else UiKit.BORDER_SUBTLE
            )
            chip.setTextColor(if (selected) Color.BLACK else UiKit.TEXT_SECONDARY)
        }
        for ((id, chip) in clockChipViews) {
            val selected = id == prefs.clockStyle
            chip.background = UiKit.pillDrawable(
                this,
                if (selected) accent else UiKit.SURFACE_ELEVATED,
                if (selected) accent else UiKit.BORDER_SUBTLE
            )
            chip.setTextColor(if (selected) Color.BLACK else UiKit.TEXT_SECONDARY)
        }

        val allApps = repository.loadAllApps(includeHidden = true).associateBy { it.componentKey }
        val leftApp = prefs.swipeLeftApp?.let { allApps[it]?.label }
        val rightApp = prefs.swipeRightApp?.let { allApps[it]?.label }
        swipeLeftSubtitle.text = leftApp?.let { "Startet: $it" } ?: "Nicht belegt – antippen zum Auswählen."
        swipeRightSubtitle.text = rightApp?.let { "Startet: $it" } ?: "Nicht belegt – antippen zum Auswählen."

        val hiddenCount = prefs.getHiddenApps().size
        hiddenAppsTitle.text = "Ausgeblendete Apps ($hiddenCount)"
    }

    private fun createSectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(UiKit.TEXT_MUTED)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        typeface = UiKit.monoTypeface(this@SettingsActivity, bold = true)
        letterSpacing = 0.14f
        setPadding(dp(6), dp(22), dp(6), dp(8))
    }

    private fun createCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = UiKit.cardDrawable(this@SettingsActivity, 18f)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun createInnerDivider(): View = View(this).apply {
        setBackgroundColor(UiKit.DIVIDER)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            setMargins(dp(16), 0, dp(16), 0)
        }
    }

    private fun createRowTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(UiKit.TEXT_PRIMARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
        typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = true)
    }

    private fun createRowSubtitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(UiKit.TEXT_SECONDARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        setPadding(0, dp(3), 0, 0)
    }

    private fun createToggleRow(
        title: String,
        subtitle: String,
        initial: Boolean,
        onChanged: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(14)
            }
        }
        textCol.addView(createRowTitle(title))
        textCol.addView(createRowSubtitle(subtitle))

        val sw = OledSwitchView(this).apply {
            setCheckedImmediate(initial)
            accentColor = prefs.accentColor
            onCheckedChange = onChanged
        }
        accentSwitches.add(sw)

        row.setOnClickListener { sw.performClick() }
        row.addView(textCol)
        row.addView(sw)
        return row
    }

    private fun createSliderRow(
        title: String,
        subtitle: String,
        min: Int,
        max: Int,
        initial: Int,
        unit: String,
        onChanged: (Int) -> Unit
    ): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(12))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = createRowTitle(title).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueView = TextView(this).apply {
            text = "$initial $unit"
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = UiKit.monoTypeface(this@SettingsActivity, bold = true)
        }
        top.addView(titleView)
        top.addView(valueView)

        val slider = SeekBar(this).apply {
            this.max = max - min
            progress = (initial - min).coerceIn(0, max - min)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#2A2A2A"))
            setPadding(0, dp(10), 0, dp(4))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = min + progress
                    valueView.text = "$v $unit"
                    onChanged(v)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        accentSliders.add(slider)

        box.addView(top)
        box.addView(createRowSubtitle(subtitle))
        box.addView(slider)
        return box
    }

    private fun createActionRow(title: String, subtitle: String, onClick: () -> Unit): Pair<View, TextView> {
        val (row, sub, _) = createActionRowWithTitle(title, subtitle, onClick)
        return row to sub
    }

    private fun createActionRowWithTitle(
        title: String,
        subtitle: String,
        onClick: () -> Unit
    ): Triple<View, TextView, TextView> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiKit.rippleSelectable(this@SettingsActivity, 14f)
            setPadding(dp(16), dp(14), dp(14), dp(14))
            setOnClickListener { onClick() }
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
        }
        val titleTv = createRowTitle(title)
        val subTv = createRowSubtitle(subtitle)
        textCol.addView(titleTv)
        textCol.addView(subTv)

        row.addView(textCol)
        row.addView(LineIconView(this, IconType.CHEVRON, UiKit.TEXT_MUTED, 16))
        return Triple(row, subTv, titleTv)
    }

    private fun showAppPickerSheet(title: String, onSelected: (String?) -> Unit) {
        var dialogRef: android.app.Dialog? = null
        val apps = repository.loadAllApps(includeHidden = true)

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = title
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = true)
            setPadding(0, 0, 0, dp(12))
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360))
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun addItem(label: String, color: Int, onClick: () -> Unit) {
            list.addView(TextView(this).apply {
                text = label
                setTextColor(color)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                background = UiKit.rippleSelectable(this@SettingsActivity, 10f)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                setOnClickListener {
                    dialogRef?.dismiss()
                    onClick()
                }
            })
        }

        addItem("Nicht belegt (deaktivieren)", UiKit.TEXT_SECONDARY) { onSelected(null) }
        for (app in apps) {
            addItem(app.label, UiKit.TEXT_PRIMARY) { onSelected(app.componentKey) }
        }

        scroll.addView(list)
        content.addView(scroll)
        dialogRef = UiKit.showBottomSheet(this, content, scrollView, prefs.blurEnabled)
    }

    private fun showHiddenAppsSheet() {
        val hiddenKeys = prefs.getHiddenApps()
        if (hiddenKeys.isEmpty()) {
            Toast.makeText(this, "Keine ausgeblendeten Apps", Toast.LENGTH_SHORT).show()
            return
        }
        val hiddenEntries = repository.loadAllApps(includeHidden = true)
            .filter { hiddenKeys.contains(it.componentKey) }
        if (hiddenEntries.isEmpty()) {
            Toast.makeText(this, "Keine ausgeblendeten Apps gefunden", Toast.LENGTH_SHORT).show()
            return
        }

        var dialogRef: android.app.Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = "Antippen zum Einblenden"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = true)
            setPadding(0, 0, 0, dp(12))
        })

        for (entry in hiddenEntries) {
            content.addView(TextView(this).apply {
                text = entry.label
                setTextColor(UiKit.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                background = UiKit.rippleSelectable(this@SettingsActivity, 10f)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                setOnClickListener {
                    prefs.unhideApp(entry.componentKey)
                    dialogRef?.dismiss()
                    refreshDynamicUi()
                    Toast.makeText(this@SettingsActivity, "${entry.label} wieder sichtbar", Toast.LENGTH_SHORT).show()
                }
            })
        }
        dialogRef = UiKit.showBottomSheet(this, content, scrollView, prefs.blurEnabled)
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

    private fun dp(value: Int): Int = UiKit.dp(this, value)
}
