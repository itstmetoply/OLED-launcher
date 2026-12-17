package de.minimal.oledlauncher

import android.app.Dialog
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
import android.widget.EditText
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
    private lateinit var anchorSubtitle: TextView
    private lateinit var nightHoursSubtitle: TextView
    private lateinit var hiddenAppsTitle: TextView
    private lateinit var pausedAppsTitle: TextView
    private lateinit var focusBlockedTitle: TextView
    private lateinit var swipeLeftSubtitle: TextView
    private lateinit var swipeRightSubtitle: TextView
    private lateinit var clockDoubleTapSubtitle: TextView
    private lateinit var notifAccessSubtitle: TextView

    private val accentSwitches = mutableListOf<OledSwitchView>()
    private val accentSliders = mutableListOf<SeekBar>()
    private val swatchViews = mutableListOf<Pair<Int, View>>()
    private val fontChipViews = mutableListOf<Pair<Int, TextView>>()
    private val clockChipViews = mutableListOf<Pair<Int, TextView>>()
    private val modeChipViews = mutableListOf<Pair<Int, TextView>>()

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
                    recreate()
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

        UiKit.applyOledSystemBars(this, prefs.hideStatusBar)
        setContentView(buildUi())
        refreshDynamicUi()
    }

    override fun onResume() {
        super.onResume()
        if (::notifAccessSubtitle.isInitialized) {
            refreshDynamicUi()
        }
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
            text = "OLED LAUNCHER · AOD NOTIF V5.4"
            setTextColor(UiKit.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = UiKit.monoTypeface(this@SettingsActivity, bold = false)
            letterSpacing = 0.12f
        })

        header.addView(backBtn)
        header.addView(titleCol)
        rootContainer.addView(header)

        // Live-Vorschau-Karte
        val previewCard = createCard().apply {
            setPadding(dp(18), dp(16), dp(18), dp(14))
        }
        previewTitle = TextView(this).apply {
            text = "LIVE-VORSCHAU · UHR IMMER AM HELLSTEN"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = UiKit.monoTypeface(this@SettingsActivity, bold = true)
            letterSpacing = 0.14f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(12))
        }
        previewDotClock = DotClockView(this).apply {
            setCompactScale(0.62f)
            setTime("22:50")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        }
        previewStackedClock = StackedClockView(this).apply {
            setCompactScale(0.56f)
            setTime("22:50")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        }
        previewTextClock = TextView(this).apply {
            text = "22:50"
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(8))
        }
        previewApp1 = TextView(this).apply { text = "Kamera" }
        previewApp2 = TextView(this).apply { text = "Nachrichten" }
        previewCard.addView(previewTitle)
        previewCard.addView(previewDotClock)
        previewCard.addView(previewStackedClock)
        previewCard.addView(previewTextClock)
        previewCard.addView(previewApp1)
        previewCard.addView(previewApp2)
        rootContainer.addView(previewCard)

        // Sektion 1: Modi & Fokus
        rootContainer.addView(createSectionLabel("MODI & FOKUS"))
        val modeCard = createCard()

        val modeBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        modeBox.addView(createRowTitle("Aktiver Modus"))
        modeBox.addView(createRowSubtitle("Alltag, Fokus (eigene Favoriten, ohne Ablenkung) oder Nacht (OLED-Rotlicht). Auch per Doppeltipp auf die Uhr."))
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
        modeCard.addView(modeBox)
        modeCard.addView(createInnerDivider())

        modeCard.addView(
            createToggleRow(
                "Automatischer Nacht-Rotlicht-Zeitplan",
                "Wechselt abends automatisch in gedimmtes Tiefrot – blendfrei im Dunkeln.",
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
        rootContainer.addView(modeCard)

        // Sektion 1b: Benachrichtigungen unter der Uhr
        rootContainer.addView(createSectionLabel("BENACHRICHTIGUNGEN (AOD)"))
        val notifCard = createCard()

        val (notifAccessRow, notifAccessSub) = createActionRow(
            "Benachrichtigungszugriff",
            ""
        ) {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        notifAccessSubtitle = notifAccessSub
        notifCard.addView(notifAccessRow)
        notifCard.addView(createInnerDivider())

        notifCard.addView(
            createToggleRow(
                "Übersicht unter der Uhr anzeigen",
                "Zeigt gefilterte Benachrichtigungen dezent unter Datum & Akku (Tippen öffnet Details).",
                prefs.notifEnabled
            ) { prefs.notifEnabled = it }
        )
        notifCard.addView(createInnerDivider())

        notifCard.addView(
            createToggleRow(
                "1-Zeilen-Textvorschau statt Chips",
                "Aus = kompakte Chips (WhatsApp 2), An = kurze Nachrichtenvorschau direkt unter der Uhr.",
                prefs.notifShowPreview
            ) { prefs.notifShowPreview = it }
        )
        notifCard.addView(createInnerDivider())

        notifCard.addView(
            createToggleRow(
                "Messenger & Anrufe",
                "WhatsApp, Signal, Telegram, SMS, Discord und verpasste Anrufe.",
                prefs.notifCatMessenger
            ) { prefs.notifCatMessenger = it }
        )
        notifCard.addView(createInnerDivider())

        notifCard.addView(
            createToggleRow(
                "Social Media",
                "Instagram, TikTok, Reddit, Snapchat, Facebook, X und YouTube.",
                prefs.notifCatSocial
            ) { prefs.notifCatSocial = it }
        )
        notifCard.addView(createInnerDivider())

        notifCard.addView(
            createToggleRow(
                "E-Mail & Termine",
                "Gmail, Outlook, Mail-Apps und Kalender-Erinnerungen.",
                prefs.notifCatMail
            ) { prefs.notifCatMail = it }
        )
        notifCard.addView(createInnerDivider())

        notifCard.addView(
            createToggleRow(
                "Sonstige Apps",
                "Banking, Pakete, News und alle weiteren Apps.",
                prefs.notifCatOther
            ) { prefs.notifCatOther = it }
        )
        notifCard.addView(createInnerDivider())

        notifCard.addView(
            createToggleRow(
                "Im Fokus-Modus nur Messenger & Termine",
                "Blendet Social Media und sonstige Benachrichtigungen im Fokus-Modus automatisch aus.",
                prefs.notifFocusFilter
            ) { prefs.notifFocusFilter = it }
        )
        notifCard.addView(createInnerDivider())

        val (notifAppsRow, _) = createActionRow(
            "Einzelne Apps erlauben / stummschalten",
            "Überschreibt die Kategorie-Filter gezielt pro App."
        ) { showAppNotifRulesSheet() }
        notifCard.addView(notifAppsRow)
        rootContainer.addView(notifCard)

        // Sektion 2: Always-On Display & Lichtstärke
        rootContainer.addView(createSectionLabel("ALWAYS-ON & LICHTSTÄRKE"))
        val aodCard = createCard()

        aodCard.addView(
            createToggleRow(
                "3D-Trommel & Organische Kurve",
                "Dreht App-Liste und A–Z-Leiste oben und unten weich ins Display hinein statt starrer Linien.",
                prefs.curved3dEnabled
            ) { prefs.curved3dEnabled = it }
        )
        aodCard.addView(createInnerDivider())

        aodCard.addView(
            createToggleRow(
                "Pure-AOD / Zen-Modus",
                "Optional: Blendet im Ruhezustand die A–Z-Liste aus und zeigt nur Uhr & Favoriten.",
                prefs.zenMode
            ) { prefs.zenMode = it }
        )
        aodCard.addView(createInnerDivider())

        aodCard.addView(
            createToggleRow(
                "Statusleiste verstecken",
                "Blendet die obere Systemleiste samt doppelter Uhr komplett aus (Wisch von oben zeigt sie kurz).",
                prefs.hideStatusBar
            ) {
                prefs.hideStatusBar = it
                UiKit.applyOledSystemBars(this, it)
            }
        )
        aodCard.addView(createInnerDivider())

        aodCard.addView(
            createToggleRow(
                "OLED Pixel-Shift (Einbrennschutz)",
                "Verschiebt die helle Uhr jede Minute unmerklich um 2 dp auf einer kleinen Kreisbahn.",
                prefs.pixelShiftEnabled
            ) { prefs.pixelShiftEnabled = it }
        )
        aodCard.addView(createInnerDivider())

        aodCard.addView(
            createSliderRow(
                title = "Umgebungs-Dimmung (alles außer Uhr)",
                subtitle = "Hält die Uhr als hellsten Anker und dimmt App-Liste, Datum und Icons gezielt herunter.",
                min = 25,
                max = 100,
                initial = prefs.ambientDimPercent,
                unit = "%"
            ) { value ->
                prefs.ambientDimPercent = value
                refreshDynamicUi()
            }
        )
        aodCard.addView(createInnerDivider())

        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        clockBox.addView(createRowTitle("Uhr-Stil"))
        clockBox.addView(createRowSubtitle("Große AOD-Uhr, 5×7-Dot-Matrix, Clean oder Kompakt."))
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
        aodCard.addView(clockBox)
        aodCard.addView(createInnerDivider())

        aodCard.addView(
            createToggleRow(
                "Uhr & Datum anzeigen",
                "Zentrierte Uhr, Datum und Akkulinie im oberen Bereich einblenden.",
                prefs.showClock
            ) {
                prefs.showClock = it
                refreshDynamicUi()
            }
        )
        aodCard.addView(createInnerDivider())

        aodCard.addView(
            createToggleRow(
                "Akkustand & Instrumentenlinie",
                "Zeigt Ladestand und hauchdünne Akkulinie unter dem Datum.",
                prefs.showBattery
            ) { prefs.showBattery = it }
        )
        rootContainer.addView(aodCard)

        // Sektion 3: Design & Typografie
        rootContainer.addView(createSectionLabel("DESIGN & TYPOGRAFIE"))
        val styleCard = createCard()

        val accentBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        accentBox.addView(createRowTitle("Akzentfarbe"))
        accentBox.addView(createRowSubtitle("Wirkt auf Schalter, Favoriten, Uhr-Punkt & die A–Z-Magnetwelle."))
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
        styleCard.addView(fontBox)
        styleCard.addView(createInnerDivider())

        styleCard.addView(
            createSliderRow(
                title = "Schriftgröße",
                subtitle = "Textgröße der App-Namen im unteren Daumenbereich.",
                min = 13,
                max = 28,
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
                subtitle = "Größerer Abstand macht das Treffen mit dem Daumen entspannter.",
                min = 4,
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
                "App-Liste zentrieren",
                "Richtet alle App-Namen mittig passend zur zentrierten AOD-Uhr aus.",
                prefs.centerAlign
            ) {
                prefs.centerAlign = it
                refreshDynamicUi()
            }
        )
        styleCard.addView(createInnerDivider())

        styleCard.addView(
            createToggleRow(
                "Taktiles Touch-Licht (GPU)",
                "Optionaler Lichtkegel unter dem Finger (aus = maximal stromsparend).",
                prefs.touchGlowEnabled
            ) { prefs.touchGlowEnabled = it }
        )
        styleCard.addView(createInnerDivider())

        styleCard.addView(
            createToggleRow(
                "Tiefenschärfe-Blur (GPU)",
                "Zeichnet Nachbar-Apps beim Rüberziehen mit dem Finger sowie hinter Menüs weich.",
                prefs.blurEnabled
            ) { prefs.blurEnabled = it }
        )
        rootContainer.addView(styleCard)

        // Sektion 4: Magnet, Gesten & Ergonomie
        rootContainer.addView(createSectionLabel("MAGNET, GESTEN & ERGONOMIE"))
        val navCard = createCard()

        navCard.addView(
            createToggleRow(
                "Linkshänder-Spiegelung",
                "Spiegelt das A–Z-Rad an den linken Rand (Magnet greift ab einem Drittel nach innen).",
                prefs.leftHandedMode
            ) { prefs.leftHandedMode = it }
        )
        navCard.addView(createInnerDivider())

        navCard.addView(
            createToggleRow(
                "Haptisches Feedback",
                "Trockener Klick bei jedem Buchstaben und beim Einrasten des App-Magneten.",
                prefs.hapticFeedback
            ) { prefs.hapticFeedback = it }
        )
        navCard.addView(createInnerDivider())

        navCard.addView(
            createToggleRow(
                "Einzeltreffer sofort starten",
                "Öffnet die App direkt, sobald in der Suche nur noch ein Treffer passt.",
                prefs.autoLaunchSingleResult
            ) { prefs.autoLaunchSingleResult = it }
        )
        navCard.addView(createInnerDivider())

        navCard.addView(
            createToggleRow(
                "Versteckte Apps über Suche findbar",
                "Ausgeblendete Apps bleiben unsichtbar, lassen sich aber per Namen in der Suche öffnen.",
                prefs.searchHiddenApps
            ) { prefs.searchHiddenApps = it }
        )
        navCard.addView(createInnerDivider())

        navCard.addView(
            createToggleRow(
                "Top 8 meistgenutzte Apps oben",
                "Füllt die obersten 8 Zeilen automatisch mit deinen am häufigsten geöffneten Apps.",
                prefs.useDynamicFavorites
            ) { prefs.useDynamicFavorites = it }
        )
        navCard.addView(createInnerDivider())

        val (leftRow, leftSub) = createActionRow("Wisch nach links", "") {
            showActionOrAppPickerSheet("Wisch nach links") { chosenKey ->
                prefs.swipeLeftAction = chosenKey
                refreshDynamicUi()
            }
        }
        swipeLeftSubtitle = leftSub
        navCard.addView(leftRow)
        navCard.addView(createInnerDivider())

        val (rightRow, rightSub) = createActionRow("Wisch nach rechts", "") {
            showActionOrAppPickerSheet("Wisch nach rechts") { chosenKey ->
                prefs.swipeRightAction = chosenKey
                refreshDynamicUi()
            }
        }
        swipeRightSubtitle = rightSub
        navCard.addView(rightRow)
        navCard.addView(createInnerDivider())

        val (clockTapRow, clockTapSub) = createActionRow("Doppeltipp auf die Uhr", "") {
            showActionOrAppPickerSheet("Doppeltipp auf die Uhr") { chosenKey ->
                prefs.clockDoubleTapAction = chosenKey
                refreshDynamicUi()
            }
        }
        clockDoubleTapSubtitle = clockTapSub
        navCard.addView(clockTapRow)
        rootContainer.addView(navCard)

        // Sektion 5: Achtsamkeit, Apps & Backup
        rootContainer.addView(createSectionLabel("ACHTSAMKEIT, APPS & BACKUP"))
        val sysCard = createCard()

        sysCard.addView(
            createSliderRow(
                title = "Dauer der Achtsamkeits-Bremse",
                subtitle = "Atempause vor dem Öffnen markierter Apps (pro App per langem Druck aktivierbar).",
                min = 2,
                max = 10,
                initial = prefs.pauseSeconds,
                unit = "s"
            ) { prefs.pauseSeconds = it }
        )
        sysCard.addView(createInnerDivider())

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
        sysCard.addView(pausedRow)
        sysCard.addView(createInnerDivider())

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
        sysCard.addView(focusRow)
        sysCard.addView(createInnerDivider())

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
        rootContainer.addView(sysCard)

        scrollView.addView(rootContainer)

        ViewCompat.setOnApplyWindowInsetsListener(scrollView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val topSafe = maxOf(bars.top, cutout.top)
            rootContainer.setPadding(dp(18), topSafe + dp(14), dp(18), bars.bottom + dp(36))
            insets
        }

        return scrollView
    }

    private fun refreshDynamicUi() {
        val isNight = prefs.isNightEffective()
        val pal = UiKit.resolvePalette(prefs, isNight, isEco = false)
        val accent = pal.accent

        previewTitle.setTextColor(accent)
        previewDotClock.setColors(pal.clockPrimary, accent)
        previewStackedClock.setColors(pal.clockPrimary, pal.clockSecondary, accent)
        previewTextClock.setTextColor(pal.clockPrimary)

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
                previewTextClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                previewTextClock.typeface = UiKit.monoTypeface(this, bold = true)
            }
            else -> {
                previewStackedClock.visibility = View.GONE
                previewDotClock.visibility = View.GONE
                previewTextClock.visibility = if (prefs.showClock) View.VISIBLE else View.GONE
                previewTextClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 36f)
                previewTextClock.typeface = UiKit.typefaceFor(this, 0, bold = false)
            }
        }

        val padV = dp(prefs.rowPaddingDp)
        previewApp1.setTextColor(pal.favText)
        previewApp2.setTextColor(pal.appText)
        for (tv in listOf(previewApp1, previewApp2)) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.textSizeSp)
            tv.typeface = UiKit.typefaceFor(this, prefs.fontStyle, bold = (tv == previewApp1))
            tv.paint.isFakeBoldText = (tv == previewApp1)
            tv.setPadding(0, padV / 2, 0, padV / 2)
            tv.gravity = if (prefs.centerAlign) Gravity.CENTER_HORIZONTAL else Gravity.START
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

        val startStr = String.format("%02d:00", prefs.nightStartHour)
        val endStr = String.format("%02d:00", prefs.nightEndHour)
        nightHoursSubtitle.text = "Aktiv zwischen $startStr und $endStr Uhr."

        anchorSubtitle.text = prefs.dailyAnchor.ifEmpty { "Leer – antippen für einen kurzen Tages-Hinweis." }

        val allApps = repository.loadAllApps(includeHidden = true).associateBy { it.componentKey }
        fun resolveActionName(key: String?): String {
            if (key.isNullOrBlank()) return "Nicht belegt – antippen zum Auswählen."
            LauncherPrefs.actionLabel(key)?.let { return it }
            return allApps[key]?.label?.let { "App: $it" } ?: "Nicht belegt – antippen zum Auswählen."
        }
        swipeLeftSubtitle.text = resolveActionName(prefs.swipeLeftAction)
        swipeRightSubtitle.text = resolveActionName(prefs.swipeRightAction)
        clockDoubleTapSubtitle.text = resolveActionName(prefs.clockDoubleTapAction)

        val notifOn = OledNotificationService.isAccessEnabled(this)
        notifAccessSubtitle.text = if (notifOn) {
            "Aktiv – Benachrichtigungen werden lokal gelesen."
        } else {
            "Nicht aktiviert – antippen zum Freigeben (bei Sideload erst in App-Info zulassen)."
        }

        hiddenAppsTitle.text = "Dauerhaft ausgeblendete Apps (${prefs.getHiddenApps().size})"
        pausedAppsTitle.text = "Apps mit Achtsamkeits-Bremse (${prefs.getPausedApps().size})"
        focusBlockedTitle.text = "Im Fokus-Modus blockierte Apps (${prefs.getFocusBlockedApps().size})"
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
        for (app in apps) {
            addItem(app.label, UiKit.TEXT_PRIMARY) { onSelected(app.componentKey) }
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
            text = "Antippen wechselt: Standard → Immer zeigen → Stumm"
            setTextColor(UiKit.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, 0, 0, dp(12))
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(380))
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        for (app in apps) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiKit.rippleSelectable(this@SettingsActivity, 10f)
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
