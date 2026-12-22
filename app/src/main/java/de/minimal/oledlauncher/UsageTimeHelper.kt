package de.minimal.oledlauncher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.util.Calendar

/**
 * Rein lokaler Bildschirmzeit-Ausleser über Androids UsageStatsManager.
 * Benötigt keine Internet-Berechtigung – nur einmalig „Nutzungsdatenzugriff“ in Android.
 */
object UsageTimeHelper {

    const val RANGE_TODAY = 0
    const val RANGE_7_DAYS = 1

    private const val EVENT_RESUMED = 1          // ACTIVITY_RESUMED / MOVE_TO_FOREGROUND
    private const val EVENT_PAUSED = 2           // ACTIVITY_PAUSED / MOVE_TO_BACKGROUND
    private const val EVENT_SCREEN_OFF = 16      // SCREEN_NON_INTERACTIVE
    private const val EVENT_KEYGUARD_SHOWN = 17  // KEYGUARD_SHOWN
    private const val EVENT_STOPPED = 23         // ACTIVITY_STOPPED
    private const val EVENT_SHUTDOWN = 26        // DEVICE_SHUTDOWN
    private const val MAX_SINGLE_SESSION_MS = 4L * 3_600_000L

    fun hasUsageAccess(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            if (mode == AppOpsManager.MODE_ALLOWED) {
                true
            } else if (mode == AppOpsManager.MODE_DEFAULT) {
                val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                    ?: return false
                val now = System.currentTimeMillis()
                val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 86_400_000L, now)
                !stats.isNullOrEmpty()
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Gibt pro PackageName die Vordergrund-Bildschirmzeit in Millisekunden zurück.
     * Für „Heute“ nutzen wir queryEvents() ab lokaler Mitternacht (exakter als UTC-Daily-Buckets).
     */
    fun loadAppUsageMs(context: Context, rangeMode: Int): Map<String, Long> {
        if (!hasUsageAccess(context)) return emptyMap()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()

        val now = System.currentTimeMillis()
        val ownPkg = context.packageName

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (rangeMode == RANGE_7_DAYS) {
            cal.add(Calendar.DAY_OF_YEAR, -6)
        }
        val startMs = cal.timeInMillis

        if (rangeMode == RANGE_TODAY) {
            val fromEvents = queryEventsToday(usm, startMs, now, ownPkg)
            if (fromEvents.isNotEmpty()) return fromEvents
        }

        return queryAggregated(usm, startMs, now, ownPkg)
    }

    private fun queryEventsToday(
        usm: UsageStatsManager,
        startMs: Long,
        endMs: Long,
        ownPkg: String
    ): Map<String, Long> {
        return try {
            val events = usm.queryEvents(startMs, endMs) ?: return emptyMap()
            val totals = HashMap<String, Long>()
            val activeStarts = HashMap<String, Long>()
            val ev = UsageEvents.Event()

            while (events.hasNextEvent()) {
                events.getNextEvent(ev)
                val ts = ev.timeStamp
                val type = ev.eventType

                if (type == EVENT_SCREEN_OFF || type == EVENT_KEYGUARD_SHOWN || type == EVENT_SHUTDOWN) {
                    if (activeStarts.isNotEmpty()) {
                        for ((pkg, startTs) in activeStarts) {
                            val dur = (ts - startTs).coerceIn(0L, MAX_SINGLE_SESSION_MS)
                            if (dur > 0L) {
                                totals[pkg] = (totals[pkg] ?: 0L) + dur
                            }
                        }
                        activeStarts.clear()
                    }
                    continue
                }

                val pkg = ev.packageName ?: continue
                if (pkg == ownPkg || pkg == "android" || pkg == "com.android.systemui") continue

                when (type) {
                    EVENT_RESUMED -> {
                        if (!activeStarts.containsKey(pkg)) {
                            activeStarts[pkg] = ts
                        }
                    }
                    EVENT_PAUSED, EVENT_STOPPED -> {
                        val startTs = activeStarts.remove(pkg)
                        if (startTs != null) {
                            val dur = (ts - startTs).coerceIn(0L, MAX_SINGLE_SESSION_MS)
                            if (dur > 0L) {
                                totals[pkg] = (totals[pkg] ?: 0L) + dur
                            }
                        }
                    }
                }
            }

            // Laufende Sitzungen (die nicht gerade unser Launcher sind) vorsichtig bis jetzt schließen
            for ((pkg, startTs) in activeStarts) {
                val dur = (endMs - startTs).coerceIn(0L, 15L * 60_000L)
                if (dur > 0L) {
                    totals[pkg] = (totals[pkg] ?: 0L) + dur
                }
            }
            totals
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun queryAggregated(
        usm: UsageStatsManager,
        startMs: Long,
        endMs: Long,
        ownPkg: String
    ): Map<String, Long> {
        return try {
            val aggregated = usm.queryAndAggregateUsageStats(startMs, endMs) ?: return emptyMap()
            val totals = HashMap<String, Long>(aggregated.size)
            for ((pkg, stat) in aggregated) {
                if (pkg == ownPkg || pkg == "android" || pkg == "com.android.systemui") continue
                val ms = stat.totalTimeInForeground
                if (ms > 0L) {
                    totals[pkg] = ms
                }
            }
            totals
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun formatDurationShort(ms: Long, minMinutes: Int = 1): String {
        val totalMinutes = (ms / 60_000L).toInt()
        if (totalMinutes < minMinutes.coerceAtLeast(1)) return ""
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours <= 0 -> "${mins}m"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}m"
        }
    }

    fun formatTotalSummary(usageMap: Map<String, Long>): String {
        var sum = 0L
        for (v in usageMap.values) sum += v
        val totalMinutes = (sum / 60_000L).toInt()
        if (totalMinutes <= 0) return "0m"
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours <= 0 -> "${mins}m"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}m"
        }
    }
}
