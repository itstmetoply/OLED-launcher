package de.minimal.oledlauncher

import android.content.Context
import android.content.SharedPreferences

class LauncherPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("oled_launcher_prefs", Context.MODE_PRIVATE)

    var showClock: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_CLOCK, value).apply()

    var hapticFeedback: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTIC, value).apply()

    var autoLaunchSingleResult: Boolean
        get() = prefs.getBoolean(KEY_AUTO_LAUNCH, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_LAUNCH, value).apply()

    var textSizeSp: Float
        get() = prefs.getFloat(KEY_TEXT_SIZE, 20f)
        set(value) = prefs.edit().putFloat(KEY_TEXT_SIZE, value.coerceIn(14f, 30f)).apply()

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
        private const val KEY_HAPTIC = "haptic_feedback"
        private const val KEY_AUTO_LAUNCH = "auto_launch_single"
        private const val KEY_TEXT_SIZE = "text_size_sp"
        private const val KEY_FAVORITES = "favorites_ordered"
        private const val KEY_HIDDEN = "hidden_apps"
        private const val KEY_RENAME_PREFIX = "rename_"
    }
}
