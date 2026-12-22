package de.minimal.oledlauncher

import android.app.Dialog
import android.app.role.RoleManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class SettingsActivity : AppCompatActivity() {

    private enum class Page(val title: String, val subtitle: String) {
        HUB("Einstellungen", "OLED LAUNCHER · V6.4"),
        AOD("Always-On & Uhr", "UHR · LICHTSTÄRKE · 3D-TROMMEL"),
        DESIGN("Design & Typografie", "FARBEN · SCHRIFT · EFFEKTE"),
        CONTROL("Bedienung & Linkshänder", "EINHAND · MAGNET · GESTEN"),
        NOTIF("Benachrichtigungen", "AOD-ÜBERSICHT · FILTER"),
        MODES("Modi & Achtsamkeit", "NACHT · FOKUS · BREMSE"),
        SYSTEM("Apps & System", "VERSTECKTE APPS · BACKUP")
    }

    private lateinit var prefs: LauncherPrefs
    private lateinit var repository: AppRepository

    private lateinit var scrollView: ScrollView
    private lateinit var rootContainer: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var headerSubtitle: TextView
    private lateinit var pageContent: LinearLayout

    private var currentPage: Page = Page.HUB
    private var topSafePx: Int = 0
    private var bottomSafePx: Int = 0

    private var previewTitle: TextView? = null
    private var previewDotClock: DotClockView? = null
    private var previewStackedClock: StackedClockView? = null
    private var previewTextClock: TextView? = null
    private var previewApp1: TextView? = null
    private var previewApp2: TextView? = null

    private var anchorSubtitle: TextView? = null
    private var nightHoursSubtitle: TextView? = null
    private var hiddenAppsTitle: TextView? = null
    private var pausedAppsTitle: TextView? = null
    private var focusBlockedTitle: TextView? = null
    private var swipeLeftSubtitle: TextView? = null
    private var swipeRightSubtitle: TextView? = null
    private var clockDoubleTapSubtitle: TextView? = null
    private var notifStatusTitle: TextView? = null
    private var notifStatusSubtitle: TextView? = null
    private var usageStatusTitle: TextView? = null
    private var usageStatusSubtitle: TextView? = null

    private val accentSwitches = mutableListOf<OledSwitchView>()
    private val accentSliders = mutableListOf<SeekBar>()
    private val swatchViews = mutableListOf<Pair<Int, View>>()
    private val fontChipViews = mutableListOf<Pair<Int, TextView>>()
    private val clockChipViews = mutableListOf<Pair<Int, TextView>>()
    private val modeChipViews = mutableListOf<Pair<Int, TextView>>()
    private val magnetChipViews = mutableListOf<Pair<Int, TextView>>()
    private val screenTimeRangeChips = mutableListOf<Pair<Int, TextView>>()

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(prefs.exportToJson().toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Backup als JSON gespeichert", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this, "Export fehlgeschlagen", Toast.LENGTH_SHORT).show()
            }
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val raw = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                if (raw != null && prefs.importFromJson(raw)) {
                    Toast.makeText(this, "Backup wiederhergestellt", Toast.LENGTH_SHORT).show()
                    renderPage(Page.HUB, animate = false)
                } else {
                    Toast.makeText(this, "Ungültige Backup-Datei", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Import fehlgeschlagen", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LauncherPrefs(this)
        repository = AppRepository(this, prefs)

        UiKit.applyOledSystemBars(this, prefs.hideStatusBar, prefs.hideNavBar)
        setContentView(buildShell())

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentPage != Page.HUB) {
                    renderPage(Page.HUB, animate = true)
                } else {
                    finish()
                }
            }
        })

        renderPage(Page.HUB, animate = false)
    }

    override fun onResume() {
        super.onResume()
        UiKit.applyOledSystemBars(this, prefs.hideStatusBar, prefs.hideNavBar)
        if (::pageContent.isInitialized) {
            if (currentPage == Page.HUB || currentPage == Page.NOTIF || currentPage == Page.MODES) {
                renderPage(currentPage, animate = false)
            } else {
                refreshDynamicUi()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::prefs.isInitialized) {
            UiKit.applyOledSystemBars(this, prefs.hideStatusBar, prefs.hideNavBar)
        }
    }

    private fun buildShell(): View {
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

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(16))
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
            setOnClickListener {
                if (currentPage != Page.HUB) {
                    renderPage(Page.HUB, animate = true)
                } else {
                    finish()
                }
            }
        }

        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headerTitle = TextView(this).apply {
            text = Page.HUB.title
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = false)
        }
        headerSubtitle = TextView(this).apply {
            text = Page.HUB.subtitle
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = UiKit.monoTypeface(this@SettingsActivity, bold = false)
            letterSpacing = 0.12f
        }
        titleCol.addView(headerTitle)
        titleCol.addView(headerSubtitle)

        header.addView(backBtn)
        header.addView(titleCol)

        pageContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        rootContainer.addView(header)
        rootContainer.addView(pageContent)
        scrollView.addView(rootContainer)

        ViewCompat.setOnApplyWindowInsetsListener(scrollView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            topSafePx = maxOf(bars.top, cutout.top)
            bottomSafePx = bars.bottom
            rootContainer.setPadding(dp(18), topSafePx + dp(14), dp(18), bottomSafePx + dp(36))
            insets
        }

        return scrollView
    }

    private fun clearPageRefs() {
        previewTitle = null
        previewDotClock = null
        previewStackedClock = null
        previewTextClock = null
        previewApp1 = null
        previewApp2 = null
        anchorSubtitle = null
        nightHoursSubtitle = null
        hiddenAppsTitle = null
        pausedAppsTitle = null
        focusBlockedTitle = null
        swipeLeftSubtitle = null
        swipeRightSubtitle = null
        clockDoubleTapSubtitle = null
        notifStatusTitle = null
        notifStatusSubtitle = null
        usageStatusTitle = null
        usageStatusSubtitle = null
        accentSwitches.clear()
        accentSliders.clear()
        swatchViews.clear()
        fontChipViews.clear()
        clockChipViews.clear()
        modeChipViews.clear()
        magnetChipViews.clear()
        screenTimeRangeChips.clear()
    }

    private fun renderPage(page: Page, animate: Boolean) {
        currentPage = page
        headerTitle.text = page.title
        headerSubtitle.text = page.subtitle

        clearPageRefs()
        pageContent.removeAllViews()

        when (page) {
            Page.HUB -> buildHubPage(pageContent)
            Page.AOD -> buildAodPage(pageContent)
            Page.DESIGN -> buildDesignPage(pageContent)
            Page.CONTROL -> buildControlPage(pageContent)
            Page.NOTIF -> buildNotifPage(pageContent)
            Page.MODES -> buildModesPage(pageContent)
            Page.SYSTEM -> buildSystemPage(pageContent)
        }

        refreshDynamicUi()
        scrollView.scrollTo(0, 0)

        if (animate) {
            pageContent.alpha = 0f
            pageContent.translationY = dp(10).toFloat()
            pageContent.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(170L)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }
    }

    private fun buildHubPage(container: LinearLayout) {
        container.addView(buildPreviewCard())

        container.addView(createSectionLabel("SCHNELLZUGRIFF"))
        val quickCard = createCard()

        val modeBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        modeBox.addView(createRowTitle("Aktiver Modus"))
        modeBox.addView(createRowSubtitle("Alltag, Fokus oder blendfreies Nacht-Rotlicht (auch per Doppeltipp auf die Uhr)."))
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(2))
        }
        for ((id, label) in UiKit.MODE_OPTIONS) {
            val chip = TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = UiKit.monoTypeface(this@SettingsActivity, bold = false)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    prefs.activeMode = id
                    refreshDynamicUi()
                }
            }
            modeChipViews.add(id to chip)
            modeRow.addView(chip)
        }
        modeBox.addView(modeRow)
        quickCard.addView(modeBox)
        quickCard.addView(createInnerDivider())

        quickCard.addView(
            createToggleRow(
                "Linkshänder-Modus",
                "Spiegelt A–Z-Rad nach links, App-Namen nach rechts & dreht Magnet und Lupe sauber um.",
                prefs.leftHandedMode
            ) {
                prefs.leftHandedMode = it
                refreshDynamicUi()
            }
        )
        container.addView(quickCard)

        container.addView(createSectionLabel("KATEGORIEN"))
        val catCard = createCard()

        val clockName = UiKit.CLOCK_OPTIONS.firstOrNull { it.first == prefs.clockStyle }?.second ?: "AOD"
        val aodSummary = "Uhr: $clockName · Dimmung ${prefs.ambientDimPercent}% · Tasten ${if (prefs.hideNavBar) "Aus" else "An"}"
        catCard.addView(createCategoryRow(IconType.CLOCK, "Always-On & Uhr", aodSummary) {
            renderPage(Page.AOD, animate = true)
        })
        catCard.addView(createInnerDivider())

        val fontName = UiKit.FONT_OPTIONS.firstOrNull { it.first == prefs.fontStyle }?.second ?: "Space"
        val designSummary = "$fontName · ${prefs.textSizeSp.toInt()}sp · Blur ${if (prefs.blurEnabled) "An" else "Aus"}"
        catCard.addView(createCategoryRow(IconType.PALETTE, "Design & Typografie", designSummary) {
            renderPage(Page.DESIGN, animate = true)
        })
        catCard.addView(createInnerDivider())

        val handStr = if (prefs.leftHandedMode) "Linkshänder" else "Rechtshänder"
        val sensStr = UiKit.MAGNET_SENSITIVITY_OPTIONS.firstOrNull { it.first == prefs.magnetSensitivity }?.second ?: "Ruhig"
        val ctrlSummary = "$handStr · Luft ${prefs.swipeDeadzoneDp}dp · Magnet $sensStr"
        catCard.addView(createCategoryRow(IconType.HAND, "Bedienung & Gesten", ctrlSummary) {
            renderPage(Page.CONTROL, animate = true)
        })
        catCard.addView(createInnerDivider())

        val rawNotifs = OledNotificationService.lastRawCount
        val visNotifs = OledNotificationService.getActiveNotifications()
            .count { prefs.shouldShowNotification(it, prefs.isFocusEffective()) }
        val notifSummary = when {
            !OledNotificationService.isServiceDeclared(this) -> "Manifest fehlt – antippen zum Prüfen"
            !OledNotificationService.isAccessEnabled(this) -> "Zugriff noch nicht freigegeben"
            !OledNotificationService.isConnected -> "Zugriff an · Neu verbinden…"
            prefs.notifEnabled -> "Verbunden · $rawNotifs aktiv / $visNotifs sichtbar"
            else -> "Verbunden · Übersicht pausiert"
        }
        catCard.addView(createCategoryRow(IconType.BELL, "Benachrichtigungen", notifSummary) {
            renderPage(Page.NOTIF, animate = true)
        })
        catCard.addView(createInnerDivider())

        val stStatus = when {
            !prefs.showScreenTime -> "Aus"
            UsageTimeHelper.hasUsageAccess(this) -> "An"
            else -> "Zugriff fehlt"
        }
        val modeSummary = "${prefs.modeDisplayName()} · Bildschirmzeit $stStatus · Bremse ${prefs.pauseSeconds}s"
        catCard.addView(createCategoryRow(IconType.MOON, "Modi & Achtsamkeit", modeSummary) {
            renderPage(Page.MODES, animate = true)
        })
        catCard.addView(createInnerDivider())

        val sysSummary = "${prefs.getHiddenApps().size} versteckt · JSON-Backup · Standard-Launcher"
        catCard.addView(createCategoryRow(IconType.APPS, "Apps & System", sysSummary) {
            renderPage(Page.SYSTEM, animate = true)
        })

        container.addView(catCard)
    }

    private fun buildAodPage(container: LinearLayout) {
        container.addView(buildPreviewCard())
        container.addView(createSectionLabel("UHR & DARSTELLUNG"))
        val card = createCard()

        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        clockBox.addView(createRowTitle("Uhr-Stil"))
        clockBox.addView(createRowSubtitle("Große gestapelte AOD-Uhr, 5×7-Dot-Matrix, Clean oder Kompakt."))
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
        card.addView(clockBox)
        card.addView(createInnerDivider())

        card.addView(
            createSliderRow(
                title = "Umgebungs-Dimmung (alles außer Uhr)",
                subtitle = "Hält die Uhr als hellsten Anker und dimmt App-Liste, Datum und Icons gezielt ab.",
                min = 25,
                max = 100,
                initial = prefs.ambientDimPercent,
                unit = "%"
            ) { value ->
                prefs.ambientDimPercent = value
                refreshDynamicUi()
            }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "3D-Trommel & Organische Kurve",
                "Dreht App-Liste und A–Z-Rad oben und unten weich ins Display hinein.",
                prefs.curved3dEnabled
            ) { prefs.curved3dEnabled = it }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "Statusleiste verstecken",
                "Blendet die obere Systemleiste samt doppelter Uhr aus (Wisch von oben zeigt sie kurz).",
                prefs.hideStatusBar
            ) {
                prefs.hideStatusBar = it
                UiKit.applyOledSystemBars(this, it, prefs.hideNavBar)
            }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "Navigations-Tasten unten ausblenden",
                "Versteckt Zurück/Home/Übersicht für echtes OLED-Vollbild (Wisch von unten zeigt sie kurz).",
                prefs.hideNavBar
            ) {
                prefs.hideNavBar = it
                UiKit.applyOledSystemBars(this, prefs.hideStatusBar, it)
            }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "OLED Pixel-Shift (Einbrennschutz)",
                "Verschiebt die helle Uhr jede Minute unmerklich um 2 dp auf einer Kreisbahn.",
                prefs.pixelShiftEnabled
            ) { prefs.pixelShiftEnabled = it }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "Pure-AOD / Zen-Modus",
                "Zeigt im Ruhezustand nur Uhr und Favoriten. Die volle Liste erscheint per A–Z-Rad.",
                prefs.zenMode
            ) { prefs.zenMode = it }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "Uhr & Datum anzeigen",
                "Zentrierte Uhr und Datumszeile oben einblenden.",
                prefs.showClock
            ) {
                prefs.showClock = it
                refreshDynamicUi()
            }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "Akkustand & Instrumentenlinie",
                "Zeigt Ladestand und hauchdünne Akkulinie unter dem Datum (wird bei laufendem Timer zum Fortschrittsbalken).",
                prefs.showBattery
            ) { prefs.showBattery = it }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "Pure Always-On automatisch dimmen",
                "Regelt auf Stufe 2 (1. Uhr-Swipe) die Helligkeit sanft herunter; Doppeltipp hält wach.",
                prefs.aodAutoDim
            ) { prefs.aodAutoDim = it }
        )
        card.addView(createInnerDivider())

        val (dreamRow, _) = createActionRow(
            "Android-Bildschirmschoner (Lademodus)",
            "Aktiviert „OLED Launcher Uhr“ als nativen Bildschirmschoner beim Laden (DreamService)."
        ) {
            try {
                startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            }
        }
        card.addView(dreamRow)
        container.addView(card)
    }

    private fun buildDesignPage(container: LinearLayout) {
        container.addView(buildPreviewCard())
        container.addView(createSectionLabel("FARBE, SCHRIFT & TIEFE"))
        val card = createCard()

        val accentBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        accentBox.addView(createRowTitle("Akzentfarbe"))
        accentBox.addView(createRowSubtitle("Für Schalter, Favoriten, Uhr-Punkt, Lupe und A–Z-Rad."))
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
        card.addView(accentBox)
        card.addView(createInnerDivider())

        val fontBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        fontBox.addView(createRowTitle("Schriftstil"))
        fontBox.addView(createRowSubtitle("Space Grotesk (Medium), JetBrains Mono oder Editorial Serif."))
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
        card.addView(fontBox)
        card.addView(createInnerDivider())

        card.addView(
            createSliderRow(
                title = "Schriftgröße",
                subtitle = "Textgröße der App-Namen.",
                min = 13,
                max = 28,
                initial = prefs.textSizeSp.toInt(),
                unit = "sp"
            ) { value ->
                prefs.textSizeSp = value.toFloat()
                refreshDynamicUi()
            }
        )
        card.addView(createInnerDivider())

        card.addView(
            createSliderRow(
                title = "Zeilenabstand",
                subtitle = "Mehr Abstand macht das Treffen mit dem Daumen entspannter.",
                min = 4,
                max = 18,
                initial = prefs.rowPaddingDp,
                unit = "dp"
            ) { value ->
                prefs.rowPaddingDp = value
                refreshDynamicUi()
            }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "App-Liste zentrieren",
                "Richtet alle App-Namen mittig aus (sonst automatisch gegenüber der A–Z-Leiste).",
                prefs.centerAlign
            ) {
                prefs.centerAlign = it
                refreshDynamicUi()
            }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "Tiefenschärfe-Blur (GPU)",
                "Zeichnet Nachbar-Apps beim Rüberziehen sowie den Hintergrund hinter Menüs weich.",
                prefs.blurEnabled
            ) { prefs.blurEnabled = it }
        )
        card.addView(createInnerDivider())

        card.addView(
            createToggleRow(
                "Taktiles Touch-Licht (GPU)",
                "Optionaler Lichtkegel unter dem Finger (aus = maximal stromsparend).",
                prefs.touchGlowEnabled
            ) { prefs.touchGlowEnabled = it }
        )
        container.addView(card)
    }

    private fun buildControlPage(container: LinearLayout) {
        container.addView(createSectionLabel("EINHAND & MAGNET"))
        val handCard = createCard()

        handCard.addView(
            createToggleRow(
                "Linkshänder-Modus (Vollspiegelung)",
                "A–Z-Rad & Header-Icons links, App-Namen rechtsbündig, Lupe und Magnet nach rechts/oben gespiegelt.",
                prefs.leftHandedMode
            ) { prefs.leftHandedMode = it }
        )
        handCard.addView(createInnerDivider())

        val sensBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        sensBox.addView(createRowTitle("Magnet-Sensitivität"))
        sensBox.addView(createRowSubtitle("Bestimmt, wie ruhig die eingerastete App beim Rüberziehen bleibt (Ruhig = kaum versehentliches Wechseln)."))
        val sensRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(2))
        }
        for ((id, label) in UiKit.MAGNET_SENSITIVITY_OPTIONS) {
            val chip = TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = UiKit.monoTypeface(this@SettingsActivity, bold = false)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    prefs.magnetSensitivity = id
                    refreshDynamicUi()
                }
            }
            magnetChipViews.add(id to chip)
            sensRow.addView(chip)
        }
        sensBox.addView(sensRow)
        handCard.addView(sensBox)
        handCard.addView(createInnerDivider())

        handCard.addView(
            createSliderRow(
                title = "Swipe-Luft (Deadzone)",
                subtitle = "Freier Spielraum vor Dämpfung & Einrasten für A–Z-Magnet und Uhr-Swipe (Standard: 34 dp).",
                min = 20,
                max = 56,
                initial = prefs.swipeDeadzoneDp,
                unit = "dp"
            ) { prefs.swipeDeadzoneDp = it }
        )
        handCard.addView(createInnerDivider())

        handCard.addView(
            createToggleRow(
                "Haptisches Feedback",
                "Trockener Klick bei jedem Buchstaben und beim Einrasten des App-Magneten.",
                prefs.hapticFeedback
            ) { prefs.hapticFeedback = it }
        )
        handCard.addView(createInnerDivider())

        handCard.addView(
            createToggleRow(
                "Top 8 meistgenutzte Apps oben",
                "Füllt die obersten 8 Zeilen automatisch mit deinen am häufigsten geöffneten Apps.",
                prefs.useDynamicFavorites
            ) { prefs.useDynamicFavorites = it }
        )
        container.addView(handCard)

        container.addView(createSectionLabel("SUCHE & GESTEN"))
        val gestCard = createCard()

        gestCard.addView(
            createToggleRow(
                "Einzeltreffer sofort starten",
                "Öffnet die App direkt, sobald in der Suche nur noch ein Treffer passt.",
                prefs.autoLaunchSingleResult
            ) { prefs.autoLaunchSingleResult = it }
        )
        gestCard.addView(createInnerDivider())

        gestCard.addView(
            createToggleRow(
                "Versteckte Apps über Suche findbar",
                "Ausgeblendete Apps bleiben unsichtbar, lassen sich aber per Namen in der Suche öffnen.",
                prefs.searchHiddenApps
            ) { prefs.searchHiddenApps = it }
        )
        gestCard.addView(createInnerDivider())

        val (leftRow, leftSub) = createActionRow("Wisch nach links", "") {
            showActionOrAppPickerSheet("Wisch nach links") { chosenKey ->
                prefs.swipeLeftAction = chosenKey
                refreshDynamicUi()
            }
        }
        swipeLeftSubtitle = leftSub
        gestCard.addView(leftRow)
        gestCard.addView(createInnerDivider())

        val (rightRow, rightSub) = createActionRow("Wisch nach rechts", "") {
            showActionOrAppPickerSheet("Wisch nach rechts") { chosenKey ->
                prefs.swipeRightAction = chosenKey
                refreshDynamicUi()
            }
        }
        swipeRightSubtitle = rightSub
        gestCard.addView(rightRow)
        gestCard.addView(createInnerDivider())

        val (clockTapRow, clockTapSub) = createActionRow("Doppeltipp auf die Uhr", "") {
            showActionOrAppPickerSheet("Doppeltipp auf die Uhr") { chosenKey ->
                prefs.clockDoubleTapAction = chosenKey
                refreshDynamicUi()
            }
        }
        clockDoubleTapSubtitle = clockTapSub
        gestCard.addView(clockTapRow)
        container.addView(gestCard)
    }

    private fun buildNotifPage(container: LinearLayout) {
        container.addView(createSectionLabel("EINRICHTUNG & BERECHTIGUNG"))
        val setupCard = createCard()

        val (statusRow, statusSub, statusTitle) = createActionRowWithTitle(
            "Status",
            ""
        ) {
            if (OledNotificationService.isAccessEnabled(this)) {
                OledNotificationService.forceRefresh(this)
                Toast.makeText(this, "Benachrichtigungen werden neu geladen…", Toast.LENGTH_SHORT).show()
                scrollView.postDelayed({ refreshDynamicUi() }, 500L)
            } else {
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
        }
        notifStatusTitle = statusTitle
        notifStatusSubtitle = statusSub
        setupCard.addView(statusRow)
        setupCard.addView(createInnerDivider())

        val (rebindRow, _) = createActionRow(
            "Verbindung neu starten",
            "Erzwingt ein Neuverbinden des Dienstes (nützlich nach Updates unter HyperOS)."
        ) {
            if (!OledNotificationService.isAccessEnabled(this)) {
                Toast.makeText(this, "Bitte zuerst Schritt 2 aktivieren", Toast.LENGTH_SHORT).show()
            } else {
                val ok = OledNotificationService.tryRebind(this)
                OledNotificationService.forceRefresh(this)
                Toast.makeText(
                    this,
                    if (ok) "Neuverbindung angefordert…" else "Konnte nicht neu verbinden",
                    Toast.LENGTH_SHORT
                ).show()
                scrollView.postDelayed({ refreshDynamicUi() }, 650L)
            }
        }
        setupCard.addView(rebindRow)
        setupCard.addView(createInnerDivider())

        val (appInfoRow, _) = createActionRow(
            "Schritt 1: App-Info öffnen (Sideload & Akku)",
            "Eingeschränkte Einstellungen zulassen, Autostart aktivieren & Energiesparen auf „Keine Beschränkung“ setzen."
        ) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        setupCard.addView(appInfoRow)
        setupCard.addView(createInnerDivider())

        val (listenerRow, _) = createActionRow(
            "Schritt 2: Benachrichtigungszugriff öffnen",
            "In der Systemliste OLED Launcher aktivieren (oder einmal kurz Aus und wieder An schalten)."
        ) {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        setupCard.addView(listenerRow)
        container.addView(setupCard)

        container.addView(createSectionLabel("DARSTELLUNG & FILTER"))
        val filterCard = createCard()

        filterCard.addView(
            createToggleRow(
                "Übersicht unter der Uhr anzeigen",
                "Zeigt aktive Benachrichtigungen dezent unter Datum & Akku (Tippen öffnet Einzelansicht).",
                prefs.notifEnabled
            ) { prefs.notifEnabled = it }
        )
        filterCard.addView(createInnerDivider())

        filterCard.addView(
            createToggleRow(
                "1-Zeilen-Textvorschau statt Chips",
                "Aus = kompakte Chips (WhatsApp 2), An = kurze Nachrichtenvorschau direkt unter der Uhr.",
                prefs.notifShowPreview
            ) { prefs.notifShowPreview = it }
        )
        filterCard.addView(createInnerDivider())

        filterCard.addView(
            createToggleRow(
                "Punkt neben App-Namen anzeigen",
                "Markiert Apps mit aktiven Benachrichtigungen dezent in der App-Liste.",
                prefs.notifShowDotOnApps
            ) { prefs.notifShowDotOnApps = it }
        )
        filterCard.addView(createInnerDivider())

        filterCard.addView(
            createToggleRow(
                "Messenger & Anrufe",
                "WhatsApp, Signal, Telegram, SMS, Discord und verpasste Anrufe.",
                prefs.notifCatMessenger
            ) { prefs.notifCatMessenger = it }
        )
        filterCard.addView(createInnerDivider())

        filterCard.addView(
            createToggleRow(
                "Social Media",
                "Instagram, TikTok, Reddit, Snapchat, Facebook, X und YouTube.",
                prefs.notifCatSocial
            ) { prefs.notifCatSocial = it }
        )
        filterCard.addView(createInnerDivider())

        filterCard.addView(
            createToggleRow(
                "E-Mail & Termine",
                "Gmail, Outlook, Mail-Apps und Kalender-Erinnerungen.",
                prefs.notifCatMail
            ) { prefs.notifCatMail = it }
        )
        filterCard.addView(createInnerDivider())

        filterCard.addView(
            createToggleRow(
                "Sonstige Apps",
                "Banking, Pakete, News und alle weiteren Apps.",
                prefs.notifCatOther
            ) { prefs.notifCatOther = it }
        )
        filterCard.addView(createInnerDivider())

        filterCard.addView(
            createToggleRow(
                "Im Fokus-Modus nur Messenger & Termine",
                "Blendet Social Media und sonstige Benachrichtigungen im Fokus-Modus aus.",
                prefs.notifFocusFilter
            ) { prefs.notifFocusFilter = it }
        )
        filterCard.addView(createInnerDivider())

        val (appsRow, _) = createActionRow(
            "Einzelne Apps erlauben / stummschalten",
            "Setzt pro App gezielt AUTO, IMMER oder STUMM."
        ) { showAppNotifRulesSheet() }
        filterCard.addView(appsRow)
        container.addView(filterCard)
    }

    private fun buildModesPage(container: LinearLayout) {
        container.addView(createSectionLabel("BILDSCHIRMZEIT (OFFLINE)"))
        val usageCard = createCard()

        val (usageRow, usageSub, usageTitle) = createActionRowWithTitle(
            "Nutzungsdatenzugriff",
            ""
        ) {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        usageStatusTitle = usageTitle
        usageStatusSubtitle = usageSub
        usageCard.addView(usageRow)
        usageCard.addView(createInnerDivider())

        if (!UsageTimeHelper.hasUsageAccess(this)) {
            val (usageAppInfoRow, _) = createActionRow(
                "Falls ausgegraut: App-Info öffnen",
                "Auf HyperOS/Android 13+ hier einmalig „Eingeschränkte Einstellungen zulassen“ aktivieren."
            ) {
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
            usageCard.addView(usageAppInfoRow)
            usageCard.addView(createInnerDivider())
        }

        usageCard.addView(
            createToggleRow(
                "Bildschirmzeit neben App-Namen",
                "Zeigt Stunden & Minuten dezent direkt neben jeder App (z. B. 42m oder 1h 15m).",
                prefs.showScreenTime
            ) {
                prefs.showScreenTime = it
                refreshDynamicUi()
            }
        )
        usageCard.addView(createInnerDivider())

        val rangeBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        rangeBox.addView(createRowTitle("Zeitraum"))
        rangeBox.addView(createRowSubtitle("Heute (ab 00:00 Uhr) oder die letzten 7 Tage zusammen."))
        val rangeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(2))
        }
        for ((id, label) in UiKit.SCREEN_TIME_RANGE_OPTIONS) {
            val chip = TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = UiKit.monoTypeface(this@SettingsActivity, bold = false)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    prefs.screenTimeRange = id
                    refreshDynamicUi()
                }
            }
            screenTimeRangeChips.add(id to chip)
            rangeRow.addView(chip)
        }
        rangeBox.addView(rangeRow)
        usageCard.addView(rangeBox)
        usageCard.addView(createInnerDivider())

        usageCard.addView(
            createSliderRow(
                title = "Erst anzeigen ab",
                subtitle = "Blendet winzige Zeiten darunter aus, damit die Liste ruhig bleibt.",
                min = 1,
                max = 30,
                initial = prefs.screenTimeMinMinutes,
                unit = "min"
            ) { prefs.screenTimeMinMinutes = it }
        )
        container.addView(usageCard)

        container.addView(createSectionLabel("NACHT, AKKU & ANKER"))
        val modeCard = createCard()

        modeCard.addView(
            createToggleRow(
                "Automatischer Nacht-Rotlicht-Zeitplan",
                "Wechselt abends automatisch in blendfreies OLED-Tiefrot.",
                prefs.autoNightEnabled
            ) {
                prefs.autoNightEnabled = it
                refreshDynamicUi()
            }
        )
        modeCard.addView(createInnerDivider())

        val (nightHoursRow, nightHoursSub) = createActionRow("Nacht-Zeitfenster", "") {
            showNightHoursSheet()
        }
        nightHoursSubtitle = nightHoursSub
        modeCard.addView(nightHoursRow)
        modeCard.addView(createInnerDivider())

        modeCard.addView(
            createToggleRow(
                "Automatisches Akku-Notprogramm (≤ 15%)",
                "Aktiviert bei niedrigem Akku automatisch Zen-Modus, extra Dimmung & schaltet Blur ab.",
                prefs.autoBatteryEco
            ) { prefs.autoBatteryEco = it }
        )
        modeCard.addView(createInnerDivider())

        val (anchorRow, anchorSub) = createActionRow("Tages-Anker unter der Uhr", "") {
            showAnchorSheet()
        }
        anchorSubtitle = anchorSub
        modeCard.addView(anchorRow)
        container.addView(modeCard)

        container.addView(createSectionLabel("ACHTSAMKEITS-BREMSE & FOKUS"))
        val mindCard = createCard()

        mindCard.addView(
            createSliderRow(
                title = "Dauer der Achtsamkeits-Bremse",
                subtitle = "Atempause vor dem Öffnen markierter Apps (per langem Druck aktivierbar).",
                min = 2,
                max = 10,
                initial = prefs.pauseSeconds,
                unit = "s"
            ) { prefs.pauseSeconds = it }
        )
        mindCard.addView(createInnerDivider())

        val (pausedRow, _, pausedTitle) = createActionRowWithTitle(
            "Apps mit Achtsamkeits-Bremse",
            "Antippen, um die Bremse für einzelne Apps wieder zu entfernen."
        ) {
            showAppSetManageSheet(
                title = "Achtsamkeits-Bremse entfernen",
                emptyMessage = "Keine Apps mit Bremse – per langem Druck auf eine App aktivieren.",
                keys = prefs.getPausedApps()
            ) { key -> prefs.togglePausedApp(key) }
        }
        pausedAppsTitle = pausedTitle
        mindCard.addView(pausedRow)
        mindCard.addView(createInnerDivider())

        val (focusRow, _, focusTitle) = createActionRowWithTitle(
            "Im Fokus-Modus blockierte Apps",
            "Ablenkungs-Apps, die im Fokus-Modus verschwinden."
        ) {
            showAppSetManageSheet(
                title = "Im Fokus-Modus wieder zeigen",
                emptyMessage = "Keine blockierten Fokus-Apps – per langem Druck festlegen.",
                keys = prefs.getFocusBlockedApps()
            ) { key -> prefs.toggleFocusBlocked(key) }
        }
        focusBlockedTitle = focusTitle
        mindCard.addView(focusRow)
        container.addView(mindCard)
    }

    private fun buildSystemPage(container: LinearLayout) {
        container.addView(createSectionLabel("APPS, BACKUP & STANDARD"))
        val sysCard = createCard()

        val (hiddenRow, _, hiddenTitle) = createActionRowWithTitle(
            "Dauerhaft ausgeblendete Apps",
            "Versteckte Apps anzeigen und per Tipp wieder einblenden."
        ) {
            showAppSetManageSheet(
                title = "Antippen zum Einblenden",
                emptyMessage = "Keine ausgeblendeten Apps",
                keys = prefs.getHiddenApps()
            ) { key -> prefs.unhideApp(key) }
        }
        hiddenAppsTitle = hiddenTitle
        sysCard.addView(hiddenRow)
        sysCard.addView(createInnerDivider())

        val (exportRow, _) = createActionRow(
            "Einstellungen exportieren (JSON)",
            "Sichert Favoriten, Modi, Umbenennungen & Optionen lokal auf dem Gerät."
        ) { exportBackupLauncher.launch("oled-launcher-backup.json") }
        sysCard.addView(exportRow)
        sysCard.addView(createInnerDivider())

        val (importRow, _) = createActionRow(
            "Einstellungen importieren (JSON)",
            "Stellt dein komplettes Setup aus einer gesicherten JSON-Datei wieder her."
        ) { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
        sysCard.addView(importRow)
        sysCard.addView(createInnerDivider())

        val (homeActionRow, _) = createActionRow(
            "Als Standard-Launcher festlegen",
            "Aktiviert diesen Launcher dauerhaft für die Home-Taste."
        ) { requestDefaultLauncher() }
        sysCard.addView(homeActionRow)
        sysCard.addView(createInnerDivider())

        sysCard.addView(
            createToggleRow(
                "Anti-Freeze-Watchdog (Android 14/15)",
                "Erkennt den Android-„screen_off“-Render-Freeze automatisch in ~200 ms und baut das Fenster unmerklich neu auf.",
                prefs.freezeWatchdogEnabled
            ) { prefs.freezeWatchdogEnabled = it }
        )
        sysCard.addView(createInnerDivider())

        sysCard.addView(
            createToggleRow(
                "Harter Refresh bei jeder Home-Rückkehr",
                "Erzwingt nach App-Wechseln immer ein frisches Fenster (nur nötig, falls der Watchdog allein nicht reicht).",
                prefs.refreshOnHomeReturn
            ) { prefs.refreshOnHomeReturn = it }
        )
        sysCard.addView(createInnerDivider())

        val (reloadLauncherRow, _) = createActionRow(
            "Launcher-Fenster jetzt neu laden",
            "Erzeugt sofort ein frisches Startbildschirm-Fenster."
        ) {
            val restart = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }
            startActivity(restart)
            finish()
        }
        sysCard.addView(reloadLauncherRow)
        container.addView(sysCard)
    }

    private fun buildPreviewCard(): View {
        val previewCard = createCard().apply {
            setPadding(dp(18), dp(14), dp(18), dp(12))
        }
        val title = TextView(this).apply {
            text = "LIVE-VORSCHAU · UHR IMMER AM HELLSTEN"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = UiKit.monoTypeface(this@SettingsActivity, bold = true)
            letterSpacing = 0.14f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        val dotClock = DotClockView(this).apply {
            setCompactScale(0.56f)
            setTime("22:50")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(8)
            }
        }
        val stackedClock = StackedClockView(this).apply {
            setCompactScale(0.50f)
            setTime("22:50")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(8)
            }
        }
        val textClock = TextView(this).apply {
            text = "22:50"
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        val app1 = TextView(this).apply { text = "Kamera" }
        val app2 = TextView(this).apply { text = "Nachrichten" }

        previewTitle = title
        previewDotClock = dotClock
        previewStackedClock = stackedClock
        previewTextClock = textClock
        previewApp1 = app1
        previewApp2 = app2

        previewCard.addView(title)
        previewCard.addView(dotClock)
        previewCard.addView(stackedClock)
        previewCard.addView(textClock)
        previewCard.addView(app1)
        previewCard.addView(app2)
        return previewCard
    }

    private fun refreshDynamicUi() {
        val isNight = prefs.isNightEffective()
        val pal = UiKit.resolvePalette(prefs, isNight, isEco = false)
        val accent = pal.accent

        previewTitle?.setTextColor(accent)
        previewDotClock?.setColors(pal.clockPrimary, accent)
        previewStackedClock?.setColors(pal.clockPrimary, pal.clockSecondary, accent)
        previewTextClock?.setTextColor(pal.clockPrimary)

        when (prefs.clockStyle) {
            3 -> {
                previewStackedClock?.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
                previewDotClock?.visibility = View.GONE
                previewTextClock?.visibility = View.GONE
            }
            1 -> {
                previewStackedClock?.visibility = View.GONE
                previewDotClock?.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
                previewTextClock?.visibility = View.GONE
            }
            2 -> {
                previewStackedClock?.visibility = View.GONE
                previewDotClock?.visibility = View.GONE
                previewTextClock?.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
                previewTextClock?.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                previewTextClock?.typeface = UiKit.monoTypeface(this, bold = true)
            }
            else -> {
                previewStackedClock?.visibility = View.GONE
                previewDotClock?.visibility = View.GONE
                previewTextClock?.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
                previewTextClock?.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
                previewTextClock?.typeface = UiKit.typefaceFor(this, 0, bold = false)
            }
        }

        val padV = dp(prefs.rowPaddingDp)
        val appGrav = when {
            prefs.centerAlign -> Gravity.CENTER_HORIZONTAL
            prefs.leftHandedMode -> Gravity.END
            else -> Gravity.START
        }
        previewApp1?.setTextColor(pal.favText)
        previewApp2?.setTextColor(pal.appText)
        for (tv in listOfNotNull(previewApp1, previewApp2)) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.textSizeSp)
            tv.typeface = UiKit.typefaceFor(this, prefs.fontStyle, bold = (tv == previewApp1))
            tv.paint.isFakeBoldText = (tv == previewApp1)
            tv.setPadding(0, padV / 2, 0, padV / 2)
            tv.gravity = appGrav
        }

        for (sw in accentSwitches) sw.accentColor = accent
        for (sb in accentSliders) {
            sb.thumbTintList = ColorStateList.valueOf(accent)
            sb.progressTintList = ColorStateList.valueOf(accent)
        }
        for ((colorInt, view) in swatchViews) {
            view.background = if (colorInt == prefs.accentColor) {
                UiKit.circleDrawable(this, Color.TRANSPARENT, prefs.accentColor, 2f)
            } else {
                null
            }
        }
        updateChips(fontChipViews, prefs.fontStyle, accent)
        updateChips(clockChipViews, prefs.clockStyle, accent)
        updateChips(modeChipViews, prefs.activeMode, accent)
        updateChips(magnetChipViews, prefs.magnetSensitivity, accent)
        updateChips(screenTimeRangeChips, prefs.screenTimeRange, accent)

        if (usageStatusTitle != null && usageStatusSubtitle != null) {
            val granted = UsageTimeHelper.hasUsageAccess(this)
            if (granted) {
                val map = UsageTimeHelper.loadAppUsageMs(this, prefs.screenTimeRange)
                val totalStr = UsageTimeHelper.formatTotalSummary(map)
                val rangeName = if (prefs.screenTimeRange == UsageTimeHelper.RANGE_7_DAYS) "7 Tage" else "Heute"
                usageStatusTitle?.text = "Nutzungsdatenzugriff aktiv"
                usageStatusSubtitle?.text = "$rangeName gesamt: $totalStr (rein lokal ausgelesen)."
            } else {
                usageStatusTitle?.text = "Nutzungsdatenzugriff noch aus"
                usageStatusSubtitle?.text = "Antippen und in der Systemliste für OLED Launcher freigeben."
            }
        }

        nightHoursSubtitle?.let {
            val startStr = String.format("%02d:00", prefs.nightStartHour)
            val endStr = String.format("%02d:00", prefs.nightEndHour)
            it.text = "Aktiv zwischen $startStr und $endStr Uhr."
        }

        anchorSubtitle?.text = prefs.dailyAnchor.ifEmpty { "Leer – antippen für einen kurzen Tages-Hinweis." }

        if (swipeLeftSubtitle != null || swipeRightSubtitle != null || clockDoubleTapSubtitle != null) {
            val allApps = repository.loadAllApps(includeHidden = true).associateBy { it.componentKey }
            fun resolveActionName(key: String?): String {
                if (key.isNullOrBlank()) return "Nicht belegt – antippen zum Auswählen."
                LauncherPrefs.actionLabel(key)?.let { return it }
                return allApps[key]?.label?.let { "App: $it" } ?: "Nicht belegt – antippen zum Auswählen."
            }
            swipeLeftSubtitle?.text = resolveActionName(prefs.swipeLeftAction)
            swipeRightSubtitle?.text = resolveActionName(prefs.swipeRightAction)
            clockDoubleTapSubtitle?.text = resolveActionName(prefs.clockDoubleTapAction)
        }

        if (notifStatusTitle != null && notifStatusSubtitle != null) {
            val declared = OledNotificationService.isServiceDeclared(this)
            val enabled = OledNotificationService.isAccessEnabled(this)
            val connected = OledNotificationService.isConnected
            val rawCount = OledNotificationService.lastRawCount
            val visCount = OledNotificationService.getActiveNotifications()
                .count { prefs.shouldShowNotification(it, prefs.isFocusEffective()) }
            when {
                !declared -> {
                    notifStatusTitle?.text = "Dienst fehlt im Manifest"
                    notifStatusSubtitle?.text = "AndroidManifest.xml wurde noch nicht in app/src/main/ aktualisiert – bitte ersetzen und APK neu bauen."
                }
                !enabled -> {
                    notifStatusTitle?.text = "Bereit – Zugriff noch deaktiviert"
                    notifStatusSubtitle?.text = "Erst Schritt 1 (App-Info → Eingeschränkte Einstellungen zulassen), dann Schritt 2 antippen."
                }
                !connected -> {
                    notifStatusTitle?.text = "Zugriff an – Dienst noch nicht verbunden"
                    notifStatusSubtitle?.text = "Tippe auf „Verbindung neu starten“ oder schalte OLED Launcher in Schritt 2 kurz Aus & wieder An."
                }
                else -> {
                    notifStatusTitle?.text = "Verbunden · $rawCount aktiv / $visCount sichtbar"
                    notifStatusSubtitle?.text = if (rawCount > 0 && visCount == 0) {
                        "Durch Filter ausgeblendet – prüfe unten „Sonstige Apps“ oder die Einzel-App-Regeln."
                    } else {
                        "Live-Anzeige unter der Uhr aktiv. Tippe zum manuellen Aktualisieren."
                    }
                }
            }
        }

        hiddenAppsTitle?.text = "Dauerhaft ausgeblendete Apps (${prefs.getHiddenApps().size})"
        pausedAppsTitle?.text = "Apps mit Achtsamkeits-Bremse (${prefs.getPausedApps().size})"
        focusBlockedTitle?.text = "Im Fokus-Modus blockierte Apps (${prefs.getFocusBlockedApps().size})"
    }

    private fun updateChips(chips: List<Pair<Int, TextView>>, selectedId: Int, accent: Int) {
        for ((id, chip) in chips) {
            val selected = id == selectedId
            chip.background = UiKit.pillDrawable(
                this,
                if (selected) accent else UiKit.SURFACE_ELEVATED,
                if (selected) accent else UiKit.BORDER_SUBTLE
            )
            chip.setTextColor(if (selected) Color.BLACK else UiKit.TEXT_SECONDARY)
        }
    }

    private fun createCategoryRow(icon: IconType, title: String, subtitle: String, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiKit.rippleSelectable(this@SettingsActivity, 14f)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setOnClickListener { onClick() }
        }
        val iconBadge = FrameLayout(this).apply {
            background = UiKit.circleDrawable(this@SettingsActivity, UiKit.SURFACE_ELEVATED, UiKit.BORDER_SUBTLE, 1f)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(14) }
            addView(
                LineIconView(this@SettingsActivity, icon, UiKit.TEXT_PRIMARY, 18),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        textCol.addView(createRowTitle(title))
        textCol.addView(createRowSubtitle(subtitle))

        row.addView(iconBadge)
        row.addView(textCol)
        row.addView(LineIconView(this, IconType.CHEVRON, UiKit.TEXT_MUTED, 16))
        return row
    }

    private fun createSectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(UiKit.TEXT_MUTED)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        typeface = UiKit.monoTypeface(this@SettingsActivity, bold = true)
        letterSpacing = 0.14f
        setPadding(dp(6), dp(20), dp(6), dp(8))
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

    private fun showNightHoursSheet() {
        var dialogRef: Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = "Nacht-Zeitfenster"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = true)
            setPadding(0, 0, 0, dp(10))
        })

        content.addView(
            createSliderRow("Start-Stunde", "Ab wann das rote Nachtlicht startet.", 0, 23, prefs.nightStartHour, "Uhr") {
                prefs.nightStartHour = it
                refreshDynamicUi()
            }
        )
        content.addView(
            createSliderRow("End-Stunde", "Bis wann das Nachtlicht aktiv bleibt.", 0, 23, prefs.nightEndHour, "Uhr") {
                prefs.nightEndHour = it
                refreshDynamicUi()
            }
        )

        content.addView(TextView(this).apply {
            text = "Fertig"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = true)
            gravity = Gravity.CENTER
            background = UiKit.pillDrawable(this@SettingsActivity, prefs.accentColor)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { dialogRef?.dismiss() }
        })

        dialogRef = UiKit.showBottomSheet(this, content, scrollView, prefs.blurEnabled)
    }

    private fun showAnchorSheet() {
        var dialogRef: Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = "Tages-Anker"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = true)
        })
        content.addView(TextView(this).apply {
            text = "Erscheint als eine dezente Zeile unter der Uhr. Leer lassen zum Ausblenden."
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(4), 0, dp(14))
        })
        val input = EditText(this).apply {
            setText(prefs.dailyAnchor)
            hint = "z. B. Fokus bis 16 Uhr"
            setTextColor(UiKit.TEXT_PRIMARY)
            setHintTextColor(UiKit.TEXT_MUTED)
            background = UiKit.cardDrawable(this@SettingsActivity, 14f, UiKit.SURFACE_ELEVATED, UiKit.BORDER_SUBTLE)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        content.addView(input)
        content.addView(TextView(this).apply {
            text = "Speichern"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = true)
            gravity = Gravity.CENTER
            background = UiKit.pillDrawable(this@SettingsActivity, prefs.accentColor)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener {
                prefs.dailyAnchor = input.text?.toString().orEmpty()
                dialogRef?.dismiss()
                refreshDynamicUi()
            }
        })
        dialogRef = UiKit.showBottomSheet(this, content, scrollView, prefs.blurEnabled)
    }

    private fun showActionOrAppPickerSheet(title: String, onSelected: (String?) -> Unit) {
        var dialogRef: Dialog? = null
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(380))
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun addItem(label: String, color: Int, onClick: () -> Unit) {
            list.addView(TextView(this).apply {
                text = label
                setTextColor(color)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                background = UiKit.rippleSelectable(this@SettingsActivity, 10f)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                setOnClickListener {
                    dialogRef?.dismiss()
                    onClick()
                }
            })
        }

        addItem("Nicht belegt (deaktivieren)", UiKit.TEXT_SECONDARY) { onSelected(null) }
        for ((actionKey, actionTitle) in LauncherPrefs.BUILTIN_ACTIONS) {
            addItem(actionTitle, prefs.accentColor) { onSelected(actionKey) }
        }
        list.addView(createInnerDivider())
        val dupCounts = apps.groupingBy { it.label.lowercase() }.eachCount()
        for (app in apps) {
            val isDup = (dupCounts[app.label.lowercase()] ?: 0) > 1
            val display = if (isDup) "${app.label}  (${app.packageName.substringAfterLast('.')})" else app.label
            addItem(display, UiKit.TEXT_PRIMARY) { onSelected(app.componentKey) }
        }

        scroll.addView(list)
        content.addView(scroll)
        dialogRef = UiKit.showBottomSheet(this, content, scrollView, prefs.blurEnabled)
    }

    private fun showAppSetManageSheet(
        title: String,
        emptyMessage: String,
        keys: Set<String>,
        onRemove: (String) -> Unit
    ) {
        if (keys.isEmpty()) {
            Toast.makeText(this, emptyMessage, Toast.LENGTH_SHORT).show()
            return
        }
        val entries = repository.loadAllApps(includeHidden = true)
            .filter { keys.contains(it.componentKey) }
        if (entries.isEmpty()) {
            Toast.makeText(this, emptyMessage, Toast.LENGTH_SHORT).show()
            return
        }

        var dialogRef: Dialog? = null
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = title
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = true)
            setPadding(0, 0, 0, dp(12))
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        for (entry in entries) {
            list.addView(TextView(this).apply {
                text = entry.label
                setTextColor(UiKit.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                background = UiKit.rippleSelectable(this@SettingsActivity, 10f)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                setOnClickListener {
                    onRemove(entry.componentKey)
                    dialogRef?.dismiss()
                    refreshDynamicUi()
                    Toast.makeText(this@SettingsActivity, "${entry.label} aktualisiert", Toast.LENGTH_SHORT).show()
                }
            })
        }
        scroll.addView(list)
        content.addView(scroll)
        dialogRef = UiKit.showBottomSheet(this, content, scrollView, prefs.blurEnabled)
    }

    private fun showAppNotifRulesSheet() {
        val apps = repository.loadAllApps(includeHidden = true)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = "Benachrichtigungen pro App"
            setTextColor(UiKit.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = UiKit.typefaceFor(this@SettingsActivity, 0, bold = true)
            setPadding(0, 0, 0, dp(4))
        })
        content.addView(TextView(this).apply {
            text = "Antippen wechselt: AUTO → IMMER → STUMM"
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, 0, 0, dp(12))
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(380))
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val notifDupCounts = apps.groupingBy { it.label.lowercase() }.eachCount()
        for (app in apps) {
            val isDupApp = (notifDupCounts[app.label.lowercase()] ?: 0) > 1
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiKit.rippleSelectable(this@SettingsActivity, 10f)
                setPadding(dp(10), dp(11), dp(10), dp(11))
            }
            val nameTv = TextView(this).apply {
                text = if (isDupApp) "${app.label} (${app.packageName.substringAfterLast('.')})" else app.label
                setTextColor(UiKit.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val badgeTv = TextView(this).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = UiKit.monoTypeface(this@SettingsActivity, bold = true)
            }
            fun updateBadge(rule: Int) {
                when (rule) {
                    1 -> {
                        badgeTv.text = "IMMER"
                        badgeTv.setTextColor(prefs.accentColor)
                    }
                    2 -> {
                        badgeTv.text = "STUMM"
                        badgeTv.setTextColor(UiKit.DANGER)
                    }
                    else -> {
                        badgeTv.text = "AUTO"
                        badgeTv.setTextColor(UiKit.TEXT_MUTED)
                    }
                }
            }
            updateBadge(prefs.getAppNotifRule(app.packageName))
            row.setOnClickListener {
                val next = prefs.cycleAppNotifRule(app.packageName)
                updateBadge(next)
            }
            row.addView(nameTv)
            row.addView(badgeTv)
            list.addView(row)
        }

        scroll.addView(list)
        content.addView(scroll)
        UiKit.showBottomSheet(this, content, scrollView, prefs.blurEnabled)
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
