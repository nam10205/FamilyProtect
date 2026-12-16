package com.example.familyprotect.shield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.familyprotect.MainActivity
import com.example.familyprotect.R
import com.example.familyprotect.call.CallChannel
import com.example.familyprotect.call.StrangerCall
import com.example.familyprotect.call.StrangerCalls
import com.example.familyprotect.core.Backend
import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.ProtectionPrefs
import com.example.familyprotect.core.Risk
import com.example.familyprotect.core.Screens
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.TextNorm
import com.example.familyprotect.core.UrlVerdict
import com.example.familyprotect.core.event
import com.example.familyprotect.ui.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Scans notifications from SMS, Zalo, and Messenger for scam links/keywords and incoming Zalo calls.
 * Never logs or uploads raw message contents off-device.
 */
class NotifScanner : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val zaloCallDeduper = Deduper(windowMs = ZALO_CALL_DEDUP_MS)
    private val fakeFriendDeduper = Deduper(windowMs = FAKE_FRIEND_DEDUP_MS)
    private val qrPromptDeduper = Deduper(windowMs = QR_PROMPT_DEDUP_MS)
    private val seenLock = Any()
    private val zaloCallLock = Any()
    @Volatile
    private var activeZaloKey: String? = null
    private val seenByKey = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_SEEN_CACHE
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val record = sbn ?: return
        val pkg = record.packageName ?: return
        if (pkg !in TARGET_PACKAGES) return

        val notification = record.notification ?: return
        val extras = notification.extras ?: Bundle.EMPTY
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extractNotificationText(extras)
        val key = record.key ?: "$pkg:${record.id}"
        val ongoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val hasFullScreen = notification.fullScreenIntent != null

        if (pkg == PKG_ZALO) {
            val usesChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
            when (ZaloCall.phase(notification.category, title, text, ongoing, hasFullScreen, usesChronometer)) {
                ZaloCallPhase.RINGING -> {
                    clearActiveZaloKeyIfMatching(key)
                    if (zaloCallDeduper.shouldReport(key)) {
                        val caller = title.ifBlank { "Người lạ" }
                        Screens.open(this, Screen.Zalo, mapOf("caller" to caller))
                    }
                    return
                }

                ZaloCallPhase.ACTIVE -> {
                    val isFamily = FamilyStore.contacts.value.any { TextNorm.similarName(title, it.name) }
                    if (isFamily) {
                        clearActiveZaloKeyIfMatching(key)
                    } else {
                        synchronized(zaloCallLock) {
                            val existing = StrangerCalls.current.value
                            val startTime = if (activeZaloKey == key && existing?.channel == CallChannel.ZALO) {
                                existing.startedAt
                            } else {
                                resolveStartedAt(notification.`when`)
                            }
                            activeZaloKey = key
                            StrangerCalls.start(StrangerCall(CallChannel.ZALO, title, null, startTime))
                        }
                    }
                    return
                }

                ZaloCallPhase.NONE -> {
                    clearActiveZaloKeyIfMatching(key)
                }
            }
            if (handleZaloFriendRequest(title, text)) {
                return
            }
        }

        if (!ProtectionPrefs.webBlock.value) return

        val combined = listOf(title, text)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n")
        if (combined.isBlank()) return

        if (!markIfNew(key, combined)) return

        val promptSource = text.ifBlank { title }
        if (hasQrScanPrompt(promptSource) && qrPromptDeduper.shouldReport(QR_PROMPT_DEDUP_KEY)) {
            postQrPromptNotification()
        }

        scope.launch {
            runCatching {
                val risk = evaluateMessage(
                    text = combined,
                    blocklist = Services.blocklist,
                    expandShortUrl = Backend::checkUrl,
                    enabled = ProtectionPrefs.webBlock.value,
                )
                if (risk.score >= SCAM_THRESHOLD) {
                    val appName = appDisplayName(pkg)
                    EventBus.report(
                        event(
                            type = EventType.MSG_SCAM,
                            severity = Severity.DANGER,
                            title = "Tin nhắn lừa đảo trong $appName",
                            detail = risk.matched.joinToString(),
                            url = risk.urls.firstOrNull(),
                        ),
                    )
                    postScamAlertNotification(appName, risk.urls.firstOrNull())
                }
            }.onFailure {
                Log.w(TAG, "Failed to scan notification: ${it.message}")
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val record = sbn ?: return
        val pkg = record.packageName ?: return
        val key = record.key ?: "$pkg:${record.id}"
        clearActiveZaloKeyIfMatching(key)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun clearActiveZaloKeyIfMatching(key: String) {
        synchronized(zaloCallLock) {
            if (key == activeZaloKey) {
                activeZaloKey = null
                StrangerCalls.end(CallChannel.ZALO)
            }
        }
    }

    private fun markIfNew(key: String, text: String): Boolean = synchronized(seenLock) {
        if (seenByKey[key] == text) return false
        seenByKey[key] = text
        true
    }

    private fun handleZaloFriendRequest(title: String, text: String): Boolean {
        val friendName = FriendRequest.parseName(title, text) ?: return false
        val contact = FriendRequest.matchFamily(friendName, FamilyStore.contacts.value) ?: return false
        if (fakeFriendDeduper.shouldReport(TextNorm.fold(friendName))) {
            EventBus.report(
                event(
                    type = EventType.FAKE_FRIEND,
                    severity = Severity.WARN,
                    title = "Lời mời kết bạn Zalo trùng tên ${contact.name}",
                    detail = "Có thể là tài khoản giả. Gọi số đã lưu để hỏi.",
                ),
            )
            val args = mapOf(
                "name" to friendName,
                "contact" to contact.name,
                "phone" to contact.phone,
            )
            runCatching {
                Screens.open(this, Screen.FakeFriend, args)
            }.onFailure {
                Log.w(TAG, "Failed to open FakeFriend screen directly: ${it.message}")
            }
            postFakeFriendNotification(friendName, contact)
        }
        return true
    }

    private fun ensureAlertChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(ALERT_CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(
                    ALERT_CHANNEL_ID,
                    "Cảnh báo bảo mật",
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
    }

    private fun postFakeFriendNotification(friendName: String, contact: FamilyContact) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        ensureAlertChannel(manager)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Screens.EXTRA_SCREEN, Screen.FakeFriend.name)
            putExtra(
                Screens.EXTRA_ARGS,
                Bundle().apply {
                    putString("name", friendName)
                    putString("contact", contact.name)
                    putString("phone", contact.phone)
                },
            )
        }
        val foldedKey = TextNorm.fold(friendName)
        val pi = PendingIntent.getActivity(
            this,
            ("fake_friend:$foldedKey").hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Cảnh báo lời mời kết bạn Zalo")
            .setContentText("Tài khoản \"$friendName\" trùng tên ${contact.name}")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        manager.notify(FAKE_FRIEND_NOTIF_BASE + (foldedKey.hashCode() and 0x7FFF), notification)
    }

    private fun postScamAlertNotification(appName: String, url: String?) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        ensureAlertChannel(manager)
        val domain = url?.let { Domains.fromUrl(it) }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (domain != null) {
                putExtra(Screens.EXTRA_SCREEN, Screen.Link.name)
                putExtra(Screens.EXTRA_ARGS, Bundle().apply { putString("domain", domain) })
            } else {
                putExtra(Screens.EXTRA_SCREEN, Screen.Activity.name)
            }
        }
        val pi = PendingIntent.getActivity(
            this,
            (appName + (url ?: "")).hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Cảnh báo tin nhắn lừa đảo")
            .setContentText("Phát hiện dấu hiệu lừa đảo trong $appName")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        manager.notify(ALERT_NOTIF_BASE + (appName.hashCode() and 0x7FFF), notification)
    }

    private fun postQrPromptNotification() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        ensureAlertChannel(manager)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Screens.EXTRA_SCREEN, Screen.QrScan.name)
        }
        val pi = PendingIntent.getActivity(
            this,
            QR_PROMPT_NOTIF_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Có người bảo bạn quét mã?")
            .setContentText("Bấm vào đây để quét bằng FamilyProtect trước")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        manager.notify(QR_PROMPT_NOTIF_ID, notification)
    }

    companion object {
        private const val TAG = "FpShield"
        private const val PKG_ZALO = "com.zing.zalo"
        private const val MAX_SEEN_CACHE = 200
        private const val ZALO_CALL_DEDUP_MS = 60_000L
        private const val FAKE_FRIEND_DEDUP_MS = 24L * 60 * 60 * 1000L
        private const val QR_PROMPT_DEDUP_MS = 30L * 60 * 1000L
        private const val QR_PROMPT_DEDUP_KEY = "qr_prompt"
        private const val SCAM_THRESHOLD = 60
        private const val ALERT_CHANNEL_ID = "shield_alerts"
        private const val ALERT_NOTIF_BASE = 3000
        private const val FAKE_FRIEND_NOTIF_BASE = 5000
        private const val QR_PROMPT_NOTIF_ID = 6000

        internal val TARGET_PACKAGES = setOf(
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms",
            PKG_ZALO,
            "com.facebook.orca",
        )

        private val SHORTENER_DOMAINS = setOf(
            "bit.ly",
            "tinyurl.com",
            "t.ly",
            "shorturl.at",
            "s.id",
            "rb.gy",
            "cutt.ly",
        )

        private val ZALO_CALL_MARKERS = listOf(
            "cuộc gọi",
            "gọi thoại",
            "gọi video",
            "cuoc goi",
            "goi thoai",
            "goi video",
        )

        private val ZALO_MISSED_REGEX = Regex("""(?<!\p{L})(nhỡ|nho|missed)(?!\p{L})""")
        private val QR_PROMPT_PHRASES = listOf("quet ma", "quet qr", "scan qr")

        internal fun hasQrScanPrompt(text: String): Boolean {
            val folded = TextNorm.fold(text)
            if (folded.isEmpty()) return false
            return QR_PROMPT_PHRASES.any { it in folded }
        }

        internal fun resolveStartedAt(postedAt: Long, now: Long = System.currentTimeMillis()): Long =
            if (postedAt in 1..now) postedAt else now

        internal fun isZaloCall(
            category: String?,
            title: String,
            text: String,
            ongoing: Boolean = false,
            hasFullScreen: Boolean = false,
        ): Boolean {
            val combined = "$title $text".lowercase()
            if (ZALO_MISSED_REGEX.containsMatchIn(combined)) return false
            if (category == Notification.CATEGORY_CALL) return true
            if (!ongoing && !hasFullScreen) return false
            return ZALO_CALL_MARKERS.any { it in combined }
        }

        internal fun appDisplayName(pkg: String): String = when (pkg) {
            PKG_ZALO -> "Zalo"
            "com.facebook.orca" -> "Messenger"
            else -> "Tin nhắn"
        }

        internal suspend fun evaluateMessage(
            text: String,
            blocklist: Blocklist,
            expandShortUrl: suspend (String) -> UrlVerdict,
            enabled: Boolean = true,
        ): Risk {
            if (!enabled) return Risk(0, emptyList(), emptyList())
            val urls = Domains.extractUrls(text)
            val expandedUrls = mutableListOf<String>()
            val extraBlockedDomains = mutableSetOf<String>()

            for (url in urls) {
                val domain = Domains.fromUrl(url) ?: continue
                if (Domains.matches(domain, SHORTENER_DOMAINS)) {
                    val verdict = runCatching { expandShortUrl(url) }.getOrNull() ?: continue
                    if (verdict.finalUrl.isNotBlank()) {
                        expandedUrls += verdict.finalUrl
                    }
                    if (verdict.blocked) {
                        Domains.normalize(verdict.domain).takeIf { it.isNotEmpty() }?.let { extraBlockedDomains += it }
                        Domains.fromUrl(verdict.finalUrl)?.let { extraBlockedDomains += it }
                    }
                }
            }

            val textToScore = if (expandedUrls.isEmpty()) {
                text
            } else {
                (listOf(text) + expandedUrls).joinToString("\n")
            }

            return if (blocklist is BlocklistImpl) {
                blocklist.check(textToScore) { domain ->
                    Domains.matches(domain, extraBlockedDomains)
                }
            } else {
                val base = blocklist.check(textToScore)
                if (extraBlockedDomains.isNotEmpty() && "blocklisted" !in base.matched) {
                    base.copy(
                        score = base.score + 100,
                        matched = base.matched + "blocklisted",
                    )
                } else {
                    base
                }
            }
        }

        @Suppress("DEPRECATION")
        private fun extractNotificationText(extras: Bundle): String {
            val parts = linkedSetOf<String>()
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(parts::add)
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(parts::add)
            val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            val lastBundle = messages?.lastOrNull() as? Bundle
            lastBundle?.getCharSequence("text")?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(parts::add)
            return parts.joinToString("\n")
        }
    }
}
