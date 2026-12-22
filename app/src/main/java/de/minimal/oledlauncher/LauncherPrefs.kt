package de.minimal.oledlauncher

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

class LauncherPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("oled_launcher_prefs", Context.MODE_PRIVATE)

    // --- Always-On & Darstellung ---
    var showClock: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_CLOCK, value).apply()

    // 0 = Clean Typo, 1 = Dot-Matrix, 2 = Kompakt, 3 = AOD Gestapelt
    var clockStyle: Int
        get() = prefs.getInt(KEY_CLOCK_STYLE, 3)
        set(value) = prefs.edit().putInt(KEY_CLOCK_STYLE, value.coerceIn(0, 3)).apply()

    var zenMode: Boolean
        get() = prefs.getBoolean(KEY_ZEN_MODE_V6, false)
        set(value) = prefs.edit().putBoolean(KEY_ZEN_MODE_V6, value).apply()

    var curved3dEnabled: Boolean
        get() = prefs.getBoolean(KEY_CURVED_3D, true)
        set(value) = prefs.edit().putBoolean(KEY_CURVED_3D, value).apply()

    var showBattery: Boolean
        get() = prefs.getBoolean(KEY_SHOW_BATTERY, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_BATTERY, value).apply()

    var hideStatusBar: Boolean
        get() = prefs.getBoolean(KEY_HIDE_STATUS_BAR_V5, true)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_STATUS_BAR_V5, value).apply()

    // Optional: Navigations-Tasten unten ausblenden (per Wisch von unten kurz einblendbar)
    var hideNavBar: Boolean
        get() = prefs.getBoolean(KEY_HIDE_NAV_BAR, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_NAV_BAR, value).apply()

    var pixelShiftEnabled: Boolean
        get() = prefs.getBoolean(KEY_PIXEL_SHIFT, true)
        set(value) = prefs.edit().putBoolean(KEY_PIXEL_SHIFT, value).apply()

    // Helligkeit aller Elemente außer der Uhr (25..100, Standard 52% für AOD-Kontrast)
    var ambientDimPercent: Int
        get() = prefs.getInt(KEY_AMBIENT_DIM, 52).coerceIn(25, 100)
        set(value) = prefs.edit().putInt(KEY_AMBIENT_DIM, value.coerceIn(25, 100)).apply()

    var centerAlign: Boolean
        get() = prefs.getBoolean(KEY_CENTER_ALIGN, false)
        set(value) = prefs.edit().putBoolean(KEY_CENTER_ALIGN, value).apply()

    var leftHandedMode: Boolean
        get() = prefs.getBoolean(KEY_LEFT_HANDED, false)
        set(value) = prefs.edit().putBoolean(KEY_LEFT_HANDED, value).apply()

    // 0 = Ruhig (Standard), 1 = Mittel, 2 = Direkt
    var magnetSensitivity: Int
        get() = prefs.getInt(KEY_MAGNET_SENSITIVITY, 0).coerceIn(0, 2)
        set(value) = prefs.edit().putInt(KEY_MAGNET_SENSITIVITY, value.coerceIn(0, 2)).apply()

    // Deadzone („Luft“) in dp bevor Dämpfung & Einrasten beginnen (Standard: 34 dp)
    var swipeDeadzoneDp: Int
        get() = prefs.getInt(KEY_SWIPE_DEADZONE_DP, 34).coerceIn(20, 56)
        set(value) = prefs.edit().putInt(KEY_SWIPE_DEADZONE_DP, value.coerceIn(20, 56)).apply()

    // Pure Always-On (Stufe 2): Helligkeit automatisch sanft herunterdimmen
    var aodAutoDim: Boolean
        get() = prefs.getBoolean(KEY_AOD_AUTO_DIM, true)
        set(value) = prefs.edit().putBoolean(KEY_AOD_AUTO_DIM, value).apply()

    // Android 14/15 Freeze-Watchdog (erkennt blockiertes ViewRootImpl.performDraw & heilt automatisch)
    var freezeWatchdogEnabled: Boolean
        get() = prefs.getBoolean(KEY_FREEZE_WATCHDOG, true)
        set(value) = prefs.edit().putBoolean(KEY_FREEZE_WATCHDOG, value).apply()

    // Optionaler harter Refresh bei jeder Rückkehr aus einer anderen App auf den Home-Screen
    var refreshOnHomeReturn: Boolean
        get() = prefs.getBoolean(KEY_REFRESH_ON_HOME, false)
        set(value) = prefs.edit().putBoolean(KEY_REFRESH_ON_HOME, value).apply()

    var lastProcessHealEpochMs: Long
        get() = prefs.getLong(KEY_LAST_PROCESS_HEAL_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_PROCESS_HEAL_MS, value).apply()

    // Bildschirmzeit neben App-Namen (rein lokal über UsageStatsManager)
    var showScreenTime: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SCREEN_TIME, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_SCREEN_TIME, value).apply()

    // 0 = Heute (ab 00:00), 1 = 7 Tage
    var screenTimeRange: Int
        get() = prefs.getInt(KEY_SCREEN_TIME_RANGE, UsageTimeHelper.RANGE_TODAY).coerceIn(0, 1)
        set(value) = prefs.edit().putInt(KEY_SCREEN_TIME_RANGE, value.coerceIn(0, 1)).apply()

    // Erst anzeigen ab X Minuten (Standard: 1 Min., damit 0m nicht stört)
    var screenTimeMinMinutes: Int
        get() = prefs.getInt(KEY_SCREEN_TIME_MIN_MIN, 1).coerceIn(1, 30)
        set(value) = prefs.edit().putInt(KEY_SCREEN_TIME_MIN_MIN, value.coerceIn(1, 30)).apply()

    // Fokus-Deck: Lokales Offline-Notizfeld
    var quickNote: String
        get() = prefs.getString(KEY_QUICK_NOTE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_QUICK_NOTE, value).apply()

    // Fokus-Deck: Lokaler 1-Tap-Timer (überlebt App-Wechsel)
    var timerEndEpochMs: Long
        get() = prefs.getLong(KEY_TIMER_END_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_TIMER_END_MS, value).apply()

    var timerTotalMs: Long
        get() = prefs.getLong(KEY_TIMER_TOTAL_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_TIMER_TOTAL_MS, value).apply()

    var timerPausedRemainMs: Long
        get() = prefs.getLong(KEY_TIMER_PAUSED_REMAIN_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_TIMER_PAUSED_REMAIN_MS, value).apply()

    fun clearTimer() {
        prefs.edit()
            .putLong(KEY_TIMER_END_MS, 0L)
            .putLong(KEY_TIMER_TOTAL_MS, 0L)
            .putLong(KEY_TIMER_PAUSED_REMAIN_MS, 0L)
            .apply()
    }

    var touchGlowEnabled: Boolean
        get() = prefs.getBoolean(KEY_TOUCH_GLOW, false)
        set(value) = prefs.edit().putBoolean(KEY_TOUCH_GLOW, value).apply()

    var blurEnabled: Boolean
        get() = prefs.getBoolean(KEY_BLUR_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_BLUR_ENABLED, value).apply()

    var hapticFeedback: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTIC, value).apply()

    var autoLaunchSingleResult: Boolean
        get() = prefs.getBoolean(KEY_AUTO_LAUNCH, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_LAUNCH, value).apply()

    var searchHiddenApps: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_HIDDEN, true)
        set(value) = prefs.edit().putBoolean(KEY_SEARCH_HIDDEN, value).apply()

    // Ab v5.3 standardmäßig AN: oberste 8 Zeilen = 8 am häufigsten genutzte Apps
    var useDynamicFavorites: Boolean
        get() = prefs.getBoolean(KEY_DYNAMIC_FAVS_V8, true)
        set(value) = prefs.edit().putBoolean(KEY_DYNAMIC_FAVS_V8, value).apply()

    // Ab v5.2 etwas kräftiger & leichter zu treffen (Standard 18sp, 8dp)
    var textSizeSp: Float
        get() = prefs.getFloat(KEY_TEXT_SIZE_V7, 18f)
        set(value) = prefs.edit().putFloat(KEY_TEXT_SIZE_V7, value.coerceIn(13f, 28f)).apply()

    var rowPaddingDp: Int
        get() = prefs.getInt(KEY_ROW_PADDING_V7, 8)
        set(value) = prefs.edit().putInt(KEY_ROW_PADDING_V7, value.coerceIn(4, 18)).apply()

    // 0 = Space Grotesk (Medium), 1 = JetBrains Mono (Tech), 2 = Editorial Serif
    var fontStyle: Int
        get() = prefs.getInt(KEY_FONT_STYLE, 0)
        set(value) = prefs.edit().putInt(KEY_FONT_STYLE, value.coerceIn(0, 2)).apply()

    var accentColor: Int
        get() = prefs.getInt(KEY_ACCENT_COLOR, Color.WHITE)
        set(value) = prefs.edit().putInt(KEY_ACCENT_COLOR, value).apply()

    // --- Modi, Zeitplan, Akku-Eco, Bremse & Tages-Anker ---
    var activeMode: Int
        get() = prefs.getInt(KEY_ACTIVE_MODE, MODE_NORMAL).coerceIn(0, 2)
        set(value) = prefs.edit().putInt(KEY_ACTIVE_MODE, value.coerceIn(0, 2)).apply()

    var autoNightEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_NIGHT, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_NIGHT, value).apply()

    var nightStartHour: Int
        get() = prefs.getInt(KEY_NIGHT_START, 22).coerceIn(0, 23)
        set(value) = prefs.edit().putInt(KEY_NIGHT_START, value.coerceIn(0, 23)).apply()

    var nightEndHour: Int
        get() = prefs.getInt(KEY_NIGHT_END, 6).coerceIn(0, 23)
        set(value) = prefs.edit().putInt(KEY_NIGHT_END, value.coerceIn(0, 23)).apply()

    var autoBatteryEco: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ECO, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_ECO, value).apply()

    var pauseSeconds: Int
        get() = prefs.getInt(KEY_PAUSE_SECONDS, 4).coerceIn(2, 10)
        set(value) = prefs.edit().putInt(KEY_PAUSE_SECONDS, value.coerceIn(2, 10)).apply()

    var dailyAnchor: String
        get() = prefs.getString(KEY_DAILY_ANCHOR, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DAILY_ANCHOR, value.trim()).apply()

    // --- Gesten ---
    var swipeLeftAction: String?
        get() = prefs.getString(KEY_SWIPE_LEFT, null)
        set(value) = prefs.edit().putString(KEY_SWIPE_LEFT, value).apply()

    var swipeRightAction: String?
        get() = prefs.getString(KEY_SWIPE_RIGHT, null)
        set(value) = prefs.edit().putString(KEY_SWIPE_RIGHT, value).apply()

    var clockDoubleTapAction: String?
        get() = prefs.getString(KEY_CLOCK_DOUBLE_TAP, ACTION_CYCLE_MODE)
        set(value) = prefs.edit().putString(KEY_CLOCK_DOUBLE_TAP, value).apply()


    // --- Benachrichtigungen (AOD) ---
    var notifEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_ENABLED, value).apply()

    var notifShowPreview: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_PREVIEW, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_PREVIEW, value).apply()

    var notifShowDotOnApps: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_DOT_APPS, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_DOT_APPS, value).apply()

    var notifCatMessenger: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_CAT_MESSENGER, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_CAT_MESSENGER, value).apply()

    var notifCatSocial: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_CAT_SOCIAL, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_CAT_SOCIAL, value).apply()

    var notifCatMail: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_CAT_MAIL, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_CAT_MAIL, value).apply()

    var notifCatOther: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_CAT_OTHER, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_CAT_OTHER, value).apply()

    var notifFocusFilter: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_FOCUS_FILTER, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_FOCUS_FILTER, value).apply()

    fun getNotifAllowedApps(): Set<String> =
        prefs.getStringSet(KEY_NOTIF_ALLOWED, emptySet())?.toSet() ?: emptySet()

    fun getNotifMutedApps(): Set<String> =
        prefs.getStringSet(KEY_NOTIF_MUTED, emptySet())?.toSet() ?: emptySet()

    // 0 = Standard (Kategorie), 1 = Immer zeigen, 2 = Stumm
    fun getAppNotifRule(packageName: String): Int = when {
        getNotifAllowedApps().contains(packageName) -> 1
        getNotifMutedApps().contains(packageName) -> 2
        else -> 0
    }

    fun cycleAppNotifRule(packageName: String): Int {
        val next = (getAppNotifRule(packageName) + 1) % 3
        val allowed = getNotifAllowedApps().toMutableSet()
        val muted = getNotifMutedApps().toMutableSet()
        allowed.remove(packageName)
        muted.remove(packageName)
        if (next == 1) allowed.add(packageName)
        if (next == 2) muted.add(packageName)
        prefs.edit()
            .putStringSet(KEY_NOTIF_ALLOWED, allowed)
            .putStringSet(KEY_NOTIF_MUTED, muted)
            .apply()
        return next
    }

    fun shouldShowNotification(item: NotifItem, focusMode: Boolean): Boolean {
        if (!notifEnabled) return false
        val rule = getAppNotifRule(item.packageName)
        if (rule == 2) return false
        if (rule == 1) return true
        if (focusMode && notifFocusFilter) {
            return item.category == NotifCategory.MESSENGER || item.category == NotifCategory.MAIL_CALENDAR
        }
        return when (item.category) {
            NotifCategory.MESSENGER -> notifCatMessenger
            NotifCategory.SOCIAL -> notifCatSocial
            NotifCategory.MAIL_CALENDAR -> notifCatMail
            NotifCategory.OTHER -> notifCatOther
        }
    }

    var askedDefaultLauncher: Boolean
        get() = prefs.getBoolean(KEY_ASKED_DEFAULT, false)
        set(value) = prefs.edit().putBoolean(KEY_ASKED_DEFAULT, value).apply()

    // --- Modus-Helfer ---
    fun isNightEffective(): Boolean {
        if (activeMode == MODE_NIGHT) return true
        if (!autoNightEnabled) return false
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val start = nightStartHour
        val end = nightEndHour
        return if (start == end) {
            false
        } else if (start > end) {
            hour >= start || hour < end
        } else {
            hour in start until end
        }
    }

    fun isFocusEffective(): Boolean = activeMode == MODE_FOCUS

    fun cycleMode(): Int {
        val next = (activeMode + 1) % 3
        activeMode = next
        return next
    }

    fun modeDisplayName(mode: Int = activeMode): String = when (mode) {
        MODE_FOCUS -> "Fokus"
        MODE_NIGHT -> "Nacht"
        else -> "Alltag"
    }

    // --- Favoriten ---
    fun getFavorites(): List<String> = readOrderedList(KEY_FAVORITES)
    fun isFavorite(componentKey: String): Boolean = getFavorites().contains(componentKey)
    fun toggleFavorite(componentKey: String): Boolean = toggleOrderedList(KEY_FAVORITES, componentKey)

    fun getFocusFavorites(): List<String> = readOrderedList(KEY_FOCUS_FAVORITES)
    fun isFocusFavorite(componentKey: String): Boolean = getFocusFavorites().contains(componentKey)
    fun toggleFocusFavorite(componentKey: String): Boolean = toggleOrderedList(KEY_FOCUS_FAVORITES, componentKey)

    private fun readOrderedList(key: String): List<String> {
        val raw = prefs.getString(key, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("\n").filter { it.isNotBlank() }
    }

    private fun toggleOrderedList(key: String, componentKey: String): Boolean {
        val list = readOrderedList(key).toMutableList()
        val added = if (list.contains(componentKey)) {
            list.remove(componentKey)
            false
        } else {
            list.add(componentKey)
            true
        }
        prefs.edit().putString(key, list.joinToString("\n")).apply()
        return added
    }

    // --- Ausgeblendete Apps ---
    fun getHiddenApps(): Set<String> =
        prefs.getStringSet(KEY_HIDDEN, emptySet())?.toSet() ?: emptySet()

    fun isHidden(componentKey: String): Boolean = getHiddenApps().contains(componentKey)

    fun hideApp(componentKey: String) {
        val updated = getHiddenApps().toMutableSet()
        updated.add(componentKey)
        val favs = getFavorites().filterNot { it == componentKey }
        prefs.edit()
            .putStringSet(KEY_HIDDEN, updated)
            .putString(KEY_FAVORITES, favs.joinToString("\n"))
            .apply()
    }

    fun unhideApp(componentKey: String) {
        val updated = getHiddenApps().toMutableSet()
        updated.remove(componentKey)
        prefs.edit().putStringSet(KEY_HIDDEN, updated).apply()
    }

    // --- Fokus-Modus blockierte Apps ---
    fun getFocusBlockedApps(): Set<String> =
        prefs.getStringSet(KEY_FOCUS_BLOCKED, emptySet())?.toSet() ?: emptySet()

    fun isFocusBlocked(componentKey: String): Boolean = getFocusBlockedApps().contains(componentKey)

    fun toggleFocusBlocked(componentKey: String): Boolean {
        val updated = getFocusBlockedApps().toMutableSet()
        val added = if (updated.contains(componentKey)) {
            updated.remove(componentKey)
            false
        } else {
            updated.add(componentKey)
            true
        }
        prefs.edit().putStringSet(KEY_FOCUS_BLOCKED, updated).apply()
        return added
    }

    // --- Achtsamkeits-Bremse ---
    fun getPausedApps(): Set<String> =
        prefs.getStringSet(KEY_PAUSED_APPS, emptySet())?.toSet() ?: emptySet()

    fun isPausedApp(componentKey: String): Boolean = getPausedApps().contains(componentKey)

    fun togglePausedApp(componentKey: String): Boolean {
        val updated = getPausedApps().toMutableSet()
        val added = if (updated.contains(componentKey)) {
            updated.remove(componentKey)
            false
        } else {
            updated.add(componentKey)
            true
        }
        prefs.edit().putStringSet(KEY_PAUSED_APPS, updated).apply()
        return added
    }

    // --- Umbenennungen ---
    fun getCustomLabel(componentKey: String): String? =
        prefs.getString(KEY_RENAME_PREFIX + componentKey, null)

    fun setCustomLabel(componentKey: String, newLabel: String?) {
        val editor = prefs.edit()
        if (newLabel.isNullOrBlank()) {
            editor.remove(KEY_RENAME_PREFIX + componentKey)
        } else {
            editor.putString(KEY_RENAME_PREFIX + componentKey, newLabel.trim())
        }
        editor.apply()
    }

    // --- Lokaler Nutzungszähler ---
    fun recordAppLaunch(componentKey: String) {
        val count = getLaunchCount(componentKey) + 1
        prefs.edit().putInt(KEY_USAGE_PREFIX + componentKey, count).apply()
    }

    fun getLaunchCount(componentKey: String): Int =
        prefs.getInt(KEY_USAGE_PREFIX + componentKey, 0)

    fun getTopUsedApps(limit: Int = 8): List<String> {
        return prefs.all.entries
            .filter { it.key.startsWith(KEY_USAGE_PREFIX) && (it.value as? Int ?: 0) > 0 }
            .sortedByDescending { it.value as Int }
            .take(limit)
            .map { it.key.removePrefix(KEY_USAGE_PREFIX) }
    }

    // --- JSON-Backup ---
    fun exportToJson(): String {
        val root = JSONObject()
        root.put("version", 12)
        root.put("showClock", showClock)
        root.put("clockStyle", clockStyle)
        root.put("zenMode", zenMode)
        root.put("curved3dEnabled", curved3dEnabled)
        root.put("showBattery", showBattery)
        root.put("hideStatusBar", hideStatusBar)
        root.put("hideNavBar", hideNavBar)
        root.put("notifEnabled", notifEnabled)
        root.put("notifShowPreview", notifShowPreview)
        root.put("notifShowDotOnApps", notifShowDotOnApps)
        root.put("notifCatMessenger", notifCatMessenger)
        root.put("notifCatSocial", notifCatSocial)
        root.put("notifCatMail", notifCatMail)
        root.put("notifCatOther", notifCatOther)
        root.put("notifFocusFilter", notifFocusFilter)
        root.put("pixelShiftEnabled", pixelShiftEnabled)
        root.put("ambientDimPercent", ambientDimPercent)
        root.put("centerAlign", centerAlign)
        root.put("leftHandedMode", leftHandedMode)
        root.put("magnetSensitivity", magnetSensitivity)
        root.put("swipeDeadzoneDp", swipeDeadzoneDp)
        root.put("aodAutoDim", aodAutoDim)
        root.put("freezeWatchdogEnabled", freezeWatchdogEnabled)
        root.put("refreshOnHomeReturn", refreshOnHomeReturn)
        root.put("showScreenTime", showScreenTime)
        root.put("screenTimeRange", screenTimeRange)
        root.put("screenTimeMinMinutes", screenTimeMinMinutes)
        root.put("quickNote", quickNote)
        root.put("touchGlowEnabled", touchGlowEnabled)
        root.put("blurEnabled", blurEnabled)
        root.put("hapticFeedback", hapticFeedback)
        root.put("autoLaunchSingleResult", autoLaunchSingleResult)
        root.put("searchHiddenApps", searchHiddenApps)
        root.put("useDynamicFavorites", useDynamicFavorites)
        root.put("textSizeSp", textSizeSp.toDouble())
        root.put("rowPaddingDp", rowPaddingDp)
        root.put("fontStyle", fontStyle)
        root.put("accentColor", accentColor)
        root.put("activeMode", activeMode)
        root.put("autoNightEnabled", autoNightEnabled)
        root.put("nightStartHour", nightStartHour)
        root.put("nightEndHour", nightEndHour)
        root.put("autoBatteryEco", autoBatteryEco)
        root.put("pauseSeconds", pauseSeconds)
        root.put("dailyAnchor", dailyAnchor)
        root.put("swipeLeftAction", swipeLeftAction ?: JSONObject.NULL)
        root.put("swipeRightAction", swipeRightAction ?: JSONObject.NULL)
        root.put("clockDoubleTapAction", clockDoubleTapAction ?: JSONObject.NULL)

        root.put("favorites", JSONArray(getFavorites()))
        root.put("focusFavorites", JSONArray(getFocusFavorites()))
        root.put("hiddenApps", JSONArray(getHiddenApps().toList()))
        root.put("focusBlockedApps", JSONArray(getFocusBlockedApps().toList()))
        root.put("pausedApps", JSONArray(getPausedApps().toList()))
        root.put("notifAllowedApps", JSONArray(getNotifAllowedApps().toList()))
        root.put("notifMutedApps", JSONArray(getNotifMutedApps().toList()))

        val renames = JSONObject()
        val usage = JSONObject()
        for ((k, v) in prefs.all) {
            if (k.startsWith(KEY_RENAME_PREFIX) && v is String) {
                renames.put(k.removePrefix(KEY_RENAME_PREFIX), v)
            } else if (k.startsWith(KEY_USAGE_PREFIX) && v is Int) {
                usage.put(k.removePrefix(KEY_USAGE_PREFIX), v)
            }
        }
        root.put("customLabels", renames)
        root.put("usageCounts", usage)
        return root.toString(2)
    }

    fun importFromJson(raw: String): Boolean {
        return try {
            val root = JSONObject(raw)
            val editor = prefs.edit()

            for (k in prefs.all.keys) {
                if (k.startsWith(KEY_RENAME_PREFIX) || k.startsWith(KEY_USAGE_PREFIX)) {
                    editor.remove(k)
                }
            }

            if (root.has("showClock")) editor.putBoolean(KEY_SHOW_CLOCK, root.getBoolean("showClock"))
            if (root.has("clockStyle")) editor.putInt(KEY_CLOCK_STYLE, root.getInt("clockStyle").coerceIn(0, 3))
            if (root.has("zenMode")) editor.putBoolean(KEY_ZEN_MODE_V6, root.getBoolean("zenMode"))
            if (root.has("curved3dEnabled")) editor.putBoolean(KEY_CURVED_3D, root.getBoolean("curved3dEnabled"))
            if (root.has("showBattery")) editor.putBoolean(KEY_SHOW_BATTERY, root.getBoolean("showBattery"))
            if (root.has("hideStatusBar")) editor.putBoolean(KEY_HIDE_STATUS_BAR_V5, root.getBoolean("hideStatusBar"))
            if (root.has("hideNavBar")) editor.putBoolean(KEY_HIDE_NAV_BAR, root.getBoolean("hideNavBar"))
            if (root.has("notifEnabled")) editor.putBoolean(KEY_NOTIF_ENABLED, root.getBoolean("notifEnabled"))
            if (root.has("notifShowPreview")) editor.putBoolean(KEY_NOTIF_PREVIEW, root.getBoolean("notifShowPreview"))
            if (root.has("notifShowDotOnApps")) editor.putBoolean(KEY_NOTIF_DOT_APPS, root.getBoolean("notifShowDotOnApps"))
            if (root.has("notifCatMessenger")) editor.putBoolean(KEY_NOTIF_CAT_MESSENGER, root.getBoolean("notifCatMessenger"))
            if (root.has("notifCatSocial")) editor.putBoolean(KEY_NOTIF_CAT_SOCIAL, root.getBoolean("notifCatSocial"))
            if (root.has("notifCatMail")) editor.putBoolean(KEY_NOTIF_CAT_MAIL, root.getBoolean("notifCatMail"))
            if (root.has("notifCatOther")) editor.putBoolean(KEY_NOTIF_CAT_OTHER, root.getBoolean("notifCatOther"))
            if (root.has("notifFocusFilter")) editor.putBoolean(KEY_NOTIF_FOCUS_FILTER, root.getBoolean("notifFocusFilter"))
            if (root.has("pixelShiftEnabled")) editor.putBoolean(KEY_PIXEL_SHIFT, root.getBoolean("pixelShiftEnabled"))
            if (root.has("ambientDimPercent")) editor.putInt(KEY_AMBIENT_DIM, root.getInt("ambientDimPercent").coerceIn(25, 100))
            if (root.has("centerAlign")) editor.putBoolean(KEY_CENTER_ALIGN, root.getBoolean("centerAlign"))
            if (root.has("leftHandedMode")) editor.putBoolean(KEY_LEFT_HANDED, root.getBoolean("leftHandedMode"))
            if (root.has("magnetSensitivity")) editor.putInt(KEY_MAGNET_SENSITIVITY, root.getInt("magnetSensitivity").coerceIn(0, 2))
            if (root.has("swipeDeadzoneDp")) editor.putInt(KEY_SWIPE_DEADZONE_DP, root.getInt("swipeDeadzoneDp").coerceIn(20, 56))
            if (root.has("aodAutoDim")) editor.putBoolean(KEY_AOD_AUTO_DIM, root.getBoolean("aodAutoDim"))
            if (root.has("freezeWatchdogEnabled")) editor.putBoolean(KEY_FREEZE_WATCHDOG, root.getBoolean("freezeWatchdogEnabled"))
            if (root.has("refreshOnHomeReturn")) editor.putBoolean(KEY_REFRESH_ON_HOME, root.getBoolean("refreshOnHomeReturn"))
            if (root.has("showScreenTime")) editor.putBoolean(KEY_SHOW_SCREEN_TIME, root.getBoolean("showScreenTime"))
            if (root.has("screenTimeRange")) editor.putInt(KEY_SCREEN_TIME_RANGE, root.getInt("screenTimeRange").coerceIn(0, 1))
            if (root.has("screenTimeMinMinutes")) editor.putInt(KEY_SCREEN_TIME_MIN_MIN, root.getInt("screenTimeMinMinutes").coerceIn(1, 30))
            if (root.has("quickNote")) editor.putString(KEY_QUICK_NOTE, root.getString("quickNote"))
            if (root.has("touchGlowEnabled")) editor.putBoolean(KEY_TOUCH_GLOW, root.getBoolean("touchGlowEnabled"))
            if (root.has("blurEnabled")) editor.putBoolean(KEY_BLUR_ENABLED, root.getBoolean("blurEnabled"))
            if (root.has("hapticFeedback")) editor.putBoolean(KEY_HAPTIC, root.getBoolean("hapticFeedback"))
            if (root.has("autoLaunchSingleResult")) editor.putBoolean(KEY_AUTO_LAUNCH, root.getBoolean("autoLaunchSingleResult"))
            if (root.has("searchHiddenApps")) editor.putBoolean(KEY_SEARCH_HIDDEN, root.getBoolean("searchHiddenApps"))
            if (root.has("useDynamicFavorites")) editor.putBoolean(KEY_DYNAMIC_FAVS_V8, root.getBoolean("useDynamicFavorites"))
            if (root.has("textSizeSp")) editor.putFloat(KEY_TEXT_SIZE_V7, root.getDouble("textSizeSp").toFloat().coerceIn(13f, 28f))
            if (root.has("rowPaddingDp")) editor.putInt(KEY_ROW_PADDING_V7, root.getInt("rowPaddingDp").coerceIn(4, 18))
            if (root.has("fontStyle")) editor.putInt(KEY_FONT_STYLE, root.getInt("fontStyle").coerceIn(0, 2))
            if (root.has("accentColor")) editor.putInt(KEY_ACCENT_COLOR, root.getInt("accentColor"))
            if (root.has("activeMode")) editor.putInt(KEY_ACTIVE_MODE, root.getInt("activeMode").coerceIn(0, 2))
            if (root.has("autoNightEnabled")) editor.putBoolean(KEY_AUTO_NIGHT, root.getBoolean("autoNightEnabled"))
            if (root.has("nightStartHour")) editor.putInt(KEY_NIGHT_START, root.getInt("nightStartHour").coerceIn(0, 23))
            if (root.has("nightEndHour")) editor.putInt(KEY_NIGHT_END, root.getInt("nightEndHour").coerceIn(0, 23))
            if (root.has("autoBatteryEco")) editor.putBoolean(KEY_AUTO_ECO, root.getBoolean("autoBatteryEco"))
            if (root.has("pauseSeconds")) editor.putInt(KEY_PAUSE_SECONDS, root.getInt("pauseSeconds").coerceIn(2, 10))
            if (root.has("dailyAnchor")) editor.putString(KEY_DAILY_ANCHOR, root.optString("dailyAnchor", ""))

            fun optNullable(name: String): String? =
                if (!root.has(name) || root.isNull(name)) null else root.optString(name, null)

            if (root.has("swipeLeftAction")) editor.putString(KEY_SWIPE_LEFT, optNullable("swipeLeftAction"))
            if (root.has("swipeRightAction")) editor.putString(KEY_SWIPE_RIGHT, optNullable("swipeRightAction"))
            if (root.has("clockDoubleTapAction")) editor.putString(KEY_CLOCK_DOUBLE_TAP, optNullable("clockDoubleTapAction"))

            fun readArray(name: String): List<String> {
                val arr = root.optJSONArray(name) ?: return emptyList()
                val out = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "")
                    if (v.isNotBlank()) out.add(v)
                }
                return out
            }

            if (root.has("favorites")) editor.putString(KEY_FAVORITES, readArray("favorites").joinToString("\n"))
            if (root.has("focusFavorites")) editor.putString(KEY_FOCUS_FAVORITES, readArray("focusFavorites").joinToString("\n"))
            if (root.has("hiddenApps")) editor.putStringSet(KEY_HIDDEN, readArray("hiddenApps").toSet())
            if (root.has("focusBlockedApps")) editor.putStringSet(KEY_FOCUS_BLOCKED, readArray("focusBlockedApps").toSet())
            if (root.has("pausedApps")) editor.putStringSet(KEY_PAUSED_APPS, readArray("pausedApps").toSet())
            if (root.has("notifAllowedApps")) editor.putStringSet(KEY_NOTIF_ALLOWED, readArray("notifAllowedApps").toSet())
            if (root.has("notifMutedApps")) editor.putStringSet(KEY_NOTIF_MUTED, readArray("notifMutedApps").toSet())

            val renames = root.optJSONObject("customLabels")
            if (renames != null) {
                val it = renames.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    val v = renames.optString(k, "")
                    if (v.isNotBlank()) editor.putString(KEY_RENAME_PREFIX + k, v)
                }
            }

            val usage = root.optJSONObject("usageCounts")
            if (usage != null) {
                val it = usage.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    val v = usage.optInt(k, 0)
                    if (v > 0) editor.putInt(KEY_USAGE_PREFIX + k, v)
                }
            }

            editor.apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val MODE_NORMAL = 0
        const val MODE_FOCUS = 1
        const val MODE_NIGHT = 2

        const val ACTION_FLASHLIGHT = "__action_flashlight__"
        const val ACTION_CYCLE_MODE = "__action_cycle_mode__"
        const val ACTION_SEARCH = "__action_search__"
        const val ACTION_FOCUS_DECK = "__action_focus_deck__"
        const val ACTION_PURE_AOD = "__action_pure_aod__"

        val BUILTIN_ACTIONS: List<Pair<String, String>> = listOf(
            ACTION_FLASHLIGHT to "Aktion: Taschenlampe an/aus",
            ACTION_CYCLE_MODE to "Aktion: Modus wechseln (Alltag / Fokus / Nacht)",
            ACTION_SEARCH to "Aktion: App-Suche öffnen",
            ACTION_PURE_AOD to "Aktion: Pure Always-On öffnen",
            ACTION_FOCUS_DECK to "Aktion: Fokus- & Utility-Deck öffnen"
        )

        fun actionLabel(key: String?): String? =
            BUILTIN_ACTIONS.firstOrNull { it.first == key }?.second

        private const val KEY_SHOW_CLOCK = "show_clock"
        private const val KEY_CLOCK_STYLE = "clock_style"
        private const val KEY_ZEN_MODE_V6 = "zen_aod_mode_v6"
        private const val KEY_CURVED_3D = "curved_3d_drum"
        private const val KEY_SHOW_BATTERY = "show_battery"
        private const val KEY_HIDE_STATUS_BAR_V5 = "hide_status_bar_v5"
        private const val KEY_PIXEL_SHIFT = "pixel_shift_enabled"
        private const val KEY_AMBIENT_DIM = "ambient_dim_percent"
        private const val KEY_CENTER_ALIGN = "center_align"
        private const val KEY_LEFT_HANDED = "left_handed_mode"
        private const val KEY_TOUCH_GLOW = "touch_glow_enabled_v4"
        private const val KEY_BLUR_ENABLED = "blur_enabled"
        private const val KEY_HAPTIC = "haptic_feedback"
        private const val KEY_AUTO_LAUNCH = "auto_launch_single"
        private const val KEY_SEARCH_HIDDEN = "search_hidden_apps"
        private const val KEY_DYNAMIC_FAVS_V8 = "use_dynamic_favorites_v8"
        private const val KEY_TEXT_SIZE_V7 = "text_size_sp_v7"
        private const val KEY_ROW_PADDING_V7 = "row_padding_dp_v7"
        private const val KEY_FONT_STYLE = "font_style"
        private const val KEY_ACCENT_COLOR = "accent_color"
        private const val KEY_ACTIVE_MODE = "active_mode"
        private const val KEY_AUTO_NIGHT = "auto_night_enabled"
        private const val KEY_NIGHT_START = "night_start_hour"
        private const val KEY_NIGHT_END = "night_end_hour"
        private const val KEY_AUTO_ECO = "auto_battery_eco"
        private const val KEY_PAUSE_SECONDS = "pause_seconds"
        private const val KEY_DAILY_ANCHOR = "daily_anchor"
        private const val KEY_SWIPE_LEFT = "swipe_left_app"
        private const val KEY_SWIPE_RIGHT = "swipe_right_app"
        private const val KEY_CLOCK_DOUBLE_TAP = "clock_double_tap_action"
        private const val KEY_ASKED_DEFAULT = "asked_default_launcher"
        private const val KEY_FAVORITES = "favorites_ordered"
        private const val KEY_FOCUS_FAVORITES = "focus_favorites_ordered"
        private const val KEY_HIDDEN = "hidden_apps"
        private const val KEY_FOCUS_BLOCKED = "focus_blocked_apps"
        private const val KEY_PAUSED_APPS = "paused_apps"
        private const val KEY_RENAME_PREFIX = "rename_"
        private const val KEY_USAGE_PREFIX = "usage_"
        private const val KEY_NOTIF_ENABLED = "notif_enabled"
        private const val KEY_NOTIF_PREVIEW = "notif_preview"
        private const val KEY_NOTIF_CAT_MESSENGER = "notif_cat_messenger"
        private const val KEY_NOTIF_CAT_SOCIAL = "notif_cat_social"
        private const val KEY_NOTIF_CAT_MAIL = "notif_cat_mail"
        private const val KEY_NOTIF_CAT_OTHER = "notif_cat_other"
        private const val KEY_NOTIF_FOCUS_FILTER = "notif_focus_filter"
        private const val KEY_NOTIF_ALLOWED = "notif_allowed_apps"
        private const val KEY_NOTIF_MUTED = "notif_muted_apps"
        private const val KEY_HIDE_NAV_BAR = "hide_nav_bar"
        private const val KEY_NOTIF_DOT_APPS = "notif_dot_on_apps"
        private const val KEY_MAGNET_SENSITIVITY = "magnet_sensitivity"
        private const val KEY_SWIPE_DEADZONE_DP = "swipe_deadzone_dp"
        private const val KEY_AOD_AUTO_DIM = "aod_auto_dim"
        private const val KEY_FREEZE_WATCHDOG = "freeze_watchdog_enabled"
        private const val KEY_REFRESH_ON_HOME = "refresh_on_home_return"
        private const val KEY_LAST_PROCESS_HEAL_MS = "last_process_heal_epoch_ms"
        private const val KEY_SHOW_SCREEN_TIME = "show_screen_time"
        private const val KEY_SCREEN_TIME_RANGE = "screen_time_range"
        private const val KEY_SCREEN_TIME_MIN_MIN = "screen_time_min_minutes"
        private const val KEY_QUICK_NOTE = "focus_quick_note"
        private const val KEY_TIMER_END_MS = "focus_timer_end_ms"
        private const val KEY_TIMER_TOTAL_MS = "focus_timer_total_ms"
        private const val KEY_TIMER_PAUSED_REMAIN_MS = "focus_timer_paused_remain_ms"
    }
}
