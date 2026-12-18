package de.minimal.oledlauncher

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArraySet

enum class NotifCategory {
    MESSENGER,
    SOCIAL,
    MAIL_CALENDAR,
    OTHER
}

data class NotifItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val category: NotifCategory,
    val contentIntent: PendingIntent?
)

class OledNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        serviceRef = WeakReference(this)
        refreshSnapshot()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        serviceRef = null
        snapshot = emptyList()
        notifyListeners()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshSnapshot()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshSnapshot()
    }

    private fun refreshSnapshot() {
        val active = try {
            activeNotifications ?: emptyArray()
        } catch (_: Exception) {
            emptyArray()
        }

        val pm = packageManager
        val list = mutableListOf<NotifItem>()

        for (sbn in active) {
            val pkg = sbn.packageName ?: continue
            if (pkg == packageName || pkg == "android" || pkg == "com.android.systemui") continue

            val n = sbn.notification ?: continue
            val flags = n.flags
            if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) continue
            if ((flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) continue
            if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue

            val extras = n.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = (
                extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras?.getCharSequence(Notification.EXTRA_TEXT)
                    ?: extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)
                )?.toString()?.trim().orEmpty()

            if (title.isEmpty() && text.isEmpty()) continue

            val appLabel = try {
                val ai = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                pkg.substringAfterLast('.')
            }

            val cat = classifyNotification(pkg, n.category)
            list.add(
                NotifItem(
                    key = sbn.key,
                    packageName = pkg,
                    appLabel = appLabel,
                    title = title,
                    text = text,
                    postTime = sbn.postTime,
                    category = cat,
                    contentIntent = n.contentIntent
                )
            )
        }

        list.sortByDescending { it.postTime }
        snapshot = list
        notifyListeners()
    }

    private fun classifyNotification(pkg: String, androidCat: String?): NotifCategory {
        val lower = pkg.lowercase()
        when (androidCat) {
            Notification.CATEGORY_MESSAGE,
            Notification.CATEGORY_CALL,
            Notification.CATEGORY_MISSED_CALL -> return NotifCategory.MESSENGER
            Notification.CATEGORY_SOCIAL -> return NotifCategory.SOCIAL
            Notification.CATEGORY_EMAIL,
            Notification.CATEGORY_EVENT,
            Notification.CATEGORY_REMINDER -> return NotifCategory.MAIL_CALENDAR
        }

        if (MESSENGER_HINTS.any { lower.contains(it) }) return NotifCategory.MESSENGER
        if (SOCIAL_HINTS.any { lower.contains(it) }) return NotifCategory.SOCIAL
        if (MAIL_CAL_HINTS.any { lower.contains(it) }) return NotifCategory.MAIL_CALENDAR
        return NotifCategory.OTHER
    }

    companion object {
        private val mainHandler = Handler(Looper.getMainLooper())
        private val listeners = CopyOnWriteArraySet<() -> Unit>()

        @Volatile
        private var serviceRef: WeakReference<OledNotificationService>? = null

        @Volatile
        private var snapshot: List<NotifItem> = emptyList()

        private val MESSENGER_HINTS = listOf(
            "whatsapp", "telegram", "signal", "threema", "discord",
            "orca", "messaging", "mms", "dialer", "phone", "viber", "skype", "slack", "teams", "element"
        )
        private val SOCIAL_HINTS = listOf(
            "instagram", "tiktok", "musically", "reddit", "snapchat",
            "facebook.katana", "twitter", "barcelona", "threads", "bluesky", "bereal", "pinterest", "linkedin", "youtube"
        )
        private val MAIL_CAL_HINTS = listOf(
            "gm", "mail", "outlook", "calendar", "kalender", "proton", "k9", "thunderbird", "spark", "gmx", "webde"
        )

        fun getActiveNotifications(): List<NotifItem> = snapshot

        fun addListener(listener: () -> Unit) {
            listeners.add(listener)
        }

        fun removeListener(listener: () -> Unit) {
            listeners.remove(listener)
        }

        fun dismiss(key: String) {
            try {
                serviceRef?.get()?.cancelNotification(key)
            } catch (_: Exception) {
            }
        }

        fun dismissAll(keys: Collection<String>) {
            val svc = serviceRef?.get() ?: return
            for (k in keys) {
                try {
                    svc.cancelNotification(k)
                } catch (_: Exception) {
                }
            }
        }

        fun isServiceDeclared(context: Context): Boolean {
            return try {
                val intent = android.content.Intent("android.service.notification.NotificationListenerService")
                intent.setPackage(context.packageName)
                val resolved = context.packageManager.queryIntentServices(intent, 0)
                resolved.isNotEmpty()
            } catch (_: Exception) {
                false
            }
        }

        fun isAccessEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = ComponentName(context, OledNotificationService::class.java).flattenToString()
            return flat.split(":").any { it.equals(target, ignoreCase = true) || it.contains(context.packageName) }
        }

        private fun notifyListeners() {
            mainHandler.post {
                for (l in listeners) {
                    try { l.invoke() } catch (_: Exception) {}
                }
            }
        }
    }
}
