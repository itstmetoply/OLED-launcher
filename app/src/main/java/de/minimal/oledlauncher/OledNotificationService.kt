package de.minimal.oledlauncher

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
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
        isConnected = true
        serviceRef = WeakReference(this)
        refreshSnapshot()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        serviceRef = null
        snapshot = emptyList()
        lastRawCount = 0
        notifyListeners()
        try {
            if (isAccessEnabled(applicationContext)) {
                tryRebind(applicationContext)
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        isConnected = false
        serviceRef = null
        super.onDestroy()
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

        // Erst alle Nicht-Summary-Gruppen sammeln, damit Group-Summaries nur übersprungen werden,
        // wenn tatsächlich einzelne Einträge derselben Gruppe vorliegen (wichtig für HyperOS/WhatsApp).
        val nonSummaryGroups = mutableSetOf<String>()
        for (sbn in active) {
            val pkg = sbn.packageName ?: continue
            if (pkg == packageName || pkg == "android" || pkg == "com.android.systemui") continue
            val n = sbn.notification ?: continue
            val flags = n.flags
            if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) continue
            if ((flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) continue
            if ((flags and Notification.FLAG_GROUP_SUMMARY) == 0) {
                nonSummaryGroups.add(sbn.groupKey ?: pkg)
            }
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

            val isSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
            val groupId = sbn.groupKey ?: pkg
            if (isSummary && nonSummaryGroups.contains(groupId)) continue

            val (title, text) = extractTitleAndText(n)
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
        lastRawCount = list.size
        lastRefreshTime = System.currentTimeMillis()
        snapshot = list
        notifyListeners()
    }

    private fun extractTitleAndText(n: Notification): Pair<String, String> {
        val extras = n.extras
        var title = extras?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        if (title.isEmpty()) {
            title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        }
        if (title.isEmpty()) {
            title = extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim().orEmpty()
        }

        var text = ""

        // 1) MessagingStyle (WhatsApp, Google Messages, Signal, Telegram)
        if (extras != null) {
            val msgs = readParcelableArrayCompat(extras, Notification.EXTRA_MESSAGES)
            if (!msgs.isNullOrEmpty()) {
                val latest = msgs.lastOrNull() as? Bundle
                if (latest != null) {
                    val msgText = latest.getCharSequence("text")?.toString()?.trim().orEmpty()
                    val sender = extractSenderName(latest)
                    if (msgText.isNotEmpty()) {
                        text = if (sender.isNotEmpty() && title.isNotEmpty() && !title.equals(sender, ignoreCase = true)) {
                            "$sender: $msgText"
                        } else {
                            msgText
                        }
                        if (title.isEmpty() && sender.isNotEmpty()) {
                            title = sender
                        }
                    }
                }
            }
        }

        // 2) InboxStyle (mehrzeilige Zusammenfassungen)
        if (text.isEmpty() && extras != null) {
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            val lastLine = lines?.lastOrNull { !it.isNullOrBlank() }?.toString()?.trim().orEmpty()
            if (lastLine.isNotEmpty()) {
                text = lastLine
            }
        }

        // 3) Standard-Textfelder
        if (text.isEmpty() && extras != null) {
            text = (
                extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras.getCharSequence(Notification.EXTRA_TEXT)
                    ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
                )?.toString()?.trim().orEmpty()
        }

        // 4) Fallback auf tickerText
        if (text.isEmpty() && !n.tickerText.isNullOrBlank()) {
            text = n.tickerText.toString().trim()
        }

        return title to text
    }

    private fun extractSenderName(msgBundle: Bundle): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val person: Person? = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    msgBundle.getParcelable("sender_person", Person::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    msgBundle.getParcelable("sender_person") as? Person
                }
            } catch (_: Exception) {
                null
            }
            val personName = person?.name?.toString()?.trim().orEmpty()
            if (personName.isNotEmpty()) return personName
        }
        return msgBundle.getCharSequence("sender")?.toString()?.trim().orEmpty()
    }

    private fun readParcelableArrayCompat(extras: Bundle, key: String): Array<out Parcelable>? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelableArray(key, Bundle::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelableArray(key)
            }
        } catch (_: Exception) {
            null
        }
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
        if (MAIL_HINTS.any { lower.contains(it) }) return NotifCategory.MAIL_CALENDAR
        return NotifCategory.OTHER
    }

    companion object {
        private val mainHandler = Handler(Looper.getMainLooper())
        private val listeners = CopyOnWriteArraySet<() -> Unit>()

        @Volatile
        private var serviceRef: WeakReference<OledNotificationService>? = null

        @Volatile
        private var snapshot: List<NotifItem> = emptyList()

        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        var lastRawCount: Int = 0
            private set

        @Volatile
        var lastRefreshTime: Long = 0L
            private set

        private val MESSENGER_HINTS = listOf(
            "whatsapp", "telegram", "signal", "threema", "discord",
            "orca", "messaging", "mms", "sms", "dialer", "phone", "telecom", "incallui",
            "viber", "skype", "slack", "teams", "element"
        )
        private val SOCIAL_HINTS = listOf(
            "instagram", "tiktok", "musically", "trill", "reddit", "snapchat",
            "facebook.katana", "twitter", "barcelona", "threads", "bluesky", "bereal", "pinterest", "linkedin", "youtube"
        )
        private val MAIL_HINTS = listOf(
            "com.google.android.gm", ".gm", "gmail", "mail", "outlook",
            "calendar", "kalender", "proton", "k9", "thunderbird", "spark", "gmx", "webde"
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

        fun tryRebind(context: Context): Boolean {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    requestRebind(ComponentName(context.applicationContext, OledNotificationService::class.java))
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
        }

        fun forceRefresh(context: Context) {
            val svc = serviceRef?.get()
            if (svc != null && isConnected) {
                svc.refreshSnapshot()
            } else if (isAccessEnabled(context)) {
                tryRebind(context)
            }
        }

        fun isServiceDeclared(context: Context): Boolean {
            return try {
                val intent = Intent("android.service.notification.NotificationListenerService")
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
            return flat.split(":").any { entry ->
                entry.equals(target, ignoreCase = true) ||
                    ComponentName.unflattenFromString(entry)?.packageName == context.packageName ||
                    entry.contains(context.packageName)
            }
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
