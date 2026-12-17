package de.minimal.oledlauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import java.text.Collator
import java.util.Locale

data class AppEntry(
    val label: String,
    val originalLabel: String,
    val packageName: String,
    val className: String,
    val userHandle: UserHandle
) {
    val componentKey: String
        get() = "$packageName/$className"

    val indexChar: Char
        get() {
            val first = label.trim().firstOrNull()?.uppercaseChar() ?: '#'
            return when (first) {
                'Ä' -> 'A'
                'Ö' -> 'O'
                'Ü' -> 'U'
                in 'A'..'Z' -> first
                else -> '#'
            }
        }
}

class AppRepository(
    private val context: Context,
    private val prefs: LauncherPrefs
) {
    private val collator: Collator = Collator.getInstance(Locale.getDefault()).apply {
        strength = Collator.PRIMARY
    }

    fun loadAllApps(includeHidden: Boolean = false): List<AppEntry> {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
        val hidden = if (includeHidden) emptySet() else prefs.getHiddenApps()
        val myPackage = context.packageName
        val result = mutableListOf<AppEntry>()

        if (launcherApps != null) {
            val profiles = launcherApps.profiles.ifEmpty { listOf(Process.myUserHandle()) }
            for (profile in profiles) {
                val activities = try {
                    launcherApps.getActivityList(null, profile)
                } catch (_: Exception) {
                    emptyList()
                }
                for (info in activities) {
                    val pkg = info.applicationInfo.packageName
                    if (pkg == myPackage) continue
                    val cls = info.componentName.className
                    val key = "$pkg/$cls"
                    if (!includeHidden && hidden.contains(key)) continue
                    val origLabel = info.label?.toString()?.trim().orEmpty().ifEmpty { pkg }
                    val displayLabel = prefs.getCustomLabel(key) ?: origLabel
                    result.add(
                        AppEntry(
                            label = displayLabel,
                            originalLabel = origLabel,
                            packageName = pkg,
                            className = cls,
                            userHandle = profile
                        )
                    )
                }
            }
        } else {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            val myUser = Process.myUserHandle()
            for (ri in resolved) {
                val pkg = ri.activityInfo.packageName
                if (pkg == myPackage) continue
                val cls = ri.activityInfo.name
                val key = "$pkg/$cls"
                if (!includeHidden && hidden.contains(key)) continue
                val origLabel = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                val displayLabel = prefs.getCustomLabel(key) ?: origLabel
                result.add(
                    AppEntry(
                        label = displayLabel,
                        originalLabel = origLabel,
                        packageName = pkg,
                        className = cls,
                        userHandle = myUser
                    )
                )
            }
        }

        return result
            .distinctBy { it.componentKey }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    fun launchApp(entry: AppEntry): Boolean {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
        val component = ComponentName(entry.packageName, entry.className)
        return try {
            if (launcherApps != null) {
                launcherApps.startMainActivity(component, entry.userHandle, null, null)
                true
            } else {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    this.component = component
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                context.startActivity(intent)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
