package de.minimal.oledlauncher

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

class LauncherPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("oled_launcher_prefs", Context.MODE_PRIVATE)

    var showClock: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_CLOCK, value).apply()

    // 0 = Clean Typo, 1 = Dot-Matrix, 2 = Kompakt, 3 = AOD Gestapelt
    var clockStyle: Int
        get() = prefs.getInt(KEY_CLOCK_STYLE, 3)
        set(value) = prefs.edit().putInt(KEY_CLOCK_STYLE, value.coerceIn(0, 3)).apply()

    var zenMode: Boolean
        get() = prefs.getBoolean(KEY_ZEN_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_ZEN_MODE, value).apply()

    var showBattery: Boolean
        get() = prefs.getBoolean(KEY_SHOW_BATTERY, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_BATTERY, value).apply()

    var hideStatusBar: Boolean
        get() = prefs.getBoolean(KEY_HIDE_STATUS_BAR, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_STATUS_BAR, value).apply()

    var centerAlign: Boolean
        get() = prefs.getBoolean(KEY_CENTER_ALIGN, false)
        set(value) = prefs.edit().putBoolean(KEY_CENTER_ALIGN, value).apply()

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

    var textSizeSp: Float
        get() = prefs.getFloat(KEY_TEXT_SIZE, 20f)
        set(value) = prefs.edit().putFloat(KEY_TEXT_SIZE, value.coerceIn(14f, 30f)).apply()

    var rowPaddingDp: Int
        get() = prefs.getInt(KEY_ROW_PADDING, 10)
        set(value) = prefs.edit().putInt(KEY_ROW_PADDING, value.coerceIn(5, 18)).apply()

    // 0 = Space Grotesk (Clean), 1 = JetBrains Mono (Tech), 2 = Editorial Serif
    var fontStyle: Int
        get() = prefs.getInt(KEY_FONT_STYLE, 0)
        set(value) = prefs.edit().putInt(KEY_FONT_STYLE, value.coerceIn(0, 2)).apply()

    var accentColor: Int
        get() = prefs.getInt(KEY_ACCENT_COLOR, Color.WHITE)
        set(value) = prefs.edit().putInt(KEY_ACCENT_COLOR, value).apply()

    var swipeLeftApp: String?
        get() = prefs.getString(KEY_SWIPE_LEFT, null)
        set(value) = prefs.edit().putString(KEY_SWIPE_LEFT, value).apply()

    var swipeRightApp: String?
        get() = prefs.getString(KEY_SWIPE_RIGHT, null)
        set(value) = prefs.edit().putString(KEY_SWIPE_RIGHT, value).apply()

    var askedDefaultLauncher: Boolean
        get() = prefs.getBoolean(KEY_ASKED_DEFAULT, false)
        set(value) = prefs.edit().putBoolean(KEY_ASKED_DEFAULT, value).apply()

    fun getFavorites(): List<String> {
        val raw = prefs.getString(KEY_FAVORITES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("\n").filter { it.isNotBlank() }
    }

    fun isFavorite(componentKey: String): Boolean = getFavorites().contains(componentKey)

    fun toggleFavorite(componentKey: String): Boolean {
        val list = getFavorites().toMutableList()
        val added = if (list.contains(componentKey)) {
            list.remove(componentKey)
            false
        } else {
            list.add(componentKey)
            true
        }
        prefs.edit().putString(KEY_FAVORITES, list.joinToString("\n")).apply()
        return added
    }

    fun getHiddenApps(): Set<String> =
        prefs.getStringSet(KEY_HIDDEN, emptySet())?.toSet() ?: emptySet()

    fun isHidden(componentKey: String): Boolean = getHiddenApps().contains(componentKey)

    fun hideApp(componentKey: String) {
        val updated = getHiddenApps().toMutableSet()
        updated.add(componentKey)
        prefs.edit().putStringSet(KEY_HIDDEN, updated).apply()
        val favs = getFavorites().filterNot { it == componentKey }
        prefs.edit().putString(KEY_FAVORITES, favs.joinToString("\n")).apply()
    }

    fun unhideApp(componentKey: String) {
        val updated = getHiddenApps().toMutableSet()
        updated.remove(componentKey)
        prefs.edit().putStringSet(KEY_HIDDEN, updated).apply()
    }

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

    companion object {
        private const val KEY_SHOW_CLOCK = "show_clock"
        private const val KEY_CLOCK_STYLE = "clock_style"
        private const val KEY_ZEN_MODE = "zen_aod_mode"
        private const val KEY_SHOW_BATTERY = "show_battery"
        private const val KEY_HIDE_STATUS_BAR = "hide_status_bar"
        private const val KEY_CENTER_ALIGN = "center_align"
        private const val KEY_TOUCH_GLOW = "touch_glow_enabled_v4"
        private const val KEY_BLUR_ENABLED = "blur_enabled"
        private const val KEY_HAPTIC = "haptic_feedback"
        private const val KEY_AUTO_LAUNCH = "auto_launch_single"
        private const val KEY_TEXT_SIZE = "text_size_sp"
        private const val KEY_ROW_PADDING = "row_padding_dp"
        private const val KEY_FONT_STYLE = "font_style"
        private const val KEY_ACCENT_COLOR = "accent_color"
        private const val KEY_SWIPE_LEFT = "swipe_left_app"
        private const val KEY_SWIPE_RIGHT = "swipe_right_app"
        private const val KEY_ASKED_DEFAULT = "asked_default_launcher"
        private const val KEY_FAVORITES = "favorites_ordered"
        private const val KEY_HIDDEN = "hidden_apps"
        private const val KEY_RENAME_PREFIX = "rename_"
    }
}
