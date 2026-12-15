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
import com.example.familyprotect.call.CallNotifications
import com.example.familyprotect.core.Backend
import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.Phones
import com.example.familyprotect.core.PrivacyPolicyEngine
import com.example.familyprotect.core.ProtectionPrefs
import com.example.familyprotect.core.Risk
import com.example.familyprotect.core.Screens
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.UrlVerdict
import com.example.familyprotect.core.event
import com.example.familyprotect.core.risk.ContextualSignal
import com.example.familyprotect.core.risk.ContextualSignalKind
import com.example.familyprotect.core.risk.RiskSessionManager
import com.example.familyprotect.core.risk.SessionDecision
import com.example.familyprotect.core.risk.VietnameseRiskEngine
import com.example.familyprotect.ui.CheckLevel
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
    private val seenLock = Any()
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

        if (pkg == PKG_ZALO && isZaloCall(notification.category, title, text, ongoing, hasFullScreen)) {
            if (zaloCallDeduper.shouldReport(key)) {
                val caller = title.ifBlank { "Người lạ" }
                Screens.open(this, Screen.Zalo, mapOf("caller" to caller))
            }
            return
        }

        if (!ProtectionPrefs.webBlock.value) return

        val combined = listOf(title, text)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n")
        if (combined.isBlank()) return

        if (!markIfNew(key, combined)) return

        scope.launch {
            runCatching {
                val risk = evaluateMessage(
                    text = combined,
                    blocklist = Services.blocklist,
                    expandShortUrl = Backend::checkUrl,
                    enabled = ProtectionPrefs.webBlock.value,
                )
                val engineEval = VietnameseRiskEngine.evaluate(combined, Services.blocklist, vi = true)
                val hasBlocklistHit = "blocklisted" in risk.matched
                val suppressedByNegation = engineEval.level == CheckLevel.NO_KNOWN_SIGN && !hasBlocklistHit

                if (!suppressedByNegation && (risk.score >= SCAM_THRESHOLD || engineEval.level == CheckLevel.HIGH_RISK)) {
                    val appName = appDisplayName(pkg)
                    val allReasons = (engineEval.reasons + risk.matched).distinct().take(3)
                    val safeSummary = PrivacyPolicyEngine.redactSensitiveText(
                        engineEval.headline.ifBlank { "Dấu hiệu lừa đảo từ $appName" },
                        maxLen = 100,
                    )
                    val hasOtpOrTransfer = engineEval.reasons.any { "OTP" in it || "chuyển tiền" in it || "mật khẩu" in it } ||
                        "otp" in combined.lowercase() ||
                        "chuyển" in combined.lowercase()

                    val effectiveRisk = if (risk.score >= SCAM_THRESHOLD) {
                        risk
                    } else {
                        Risk(
                            score = 80,
                            matched = allReasons,
                            urls = (risk.urls + engineEval.extractedUrls).distinct(),
                        )
                    }

                    // Local-first notification alert & activity log (never auto-share passive notif contents)
                    EventBus.recordLocalOnly(
                        event(
                            type = EventType.MSG_SCAM,
                            severity = Severity.DANGER,
                            title = "Tin nhắn nghi ngờ lừa đảo trong $appName",
                            detail = allReasons.joinToString(" · "),
                            url = PrivacyPolicyEngine.sanitizeDomainOnly(effectiveRisk.urls.firstOrNull()),
                        ),
                    )

                    val sessionDecision = RiskSessionManager.onNotificationSignal(
                        signal = ContextualSignal(
                            kind = ContextualSignalKind.SCAM_NOTIFICATION,
                            summary = safeSummary,
                            sourceApp = appName,
                            phoneHint = title.takeIf { it.any(Char::isDigit) },
                            hasGroundedRisk = true,
                            hasOtpOrTransferCue = hasOtpOrTransfer,
                        ),
                        enabled = ProtectionPrefs.webBlock.value,
                    )
                    if (sessionDecision is SessionDecision.InterveneLocal) {
                        EventBus.recordLocalOnly(
                            event(
                                type = EventType.COMBO_RISK,
                                severity = Severity.DANGER,
                                title = "Đang gọi số lạ kèm tin nhắn đáng ngờ ($appName)",
                                detail = sessionDecision.explanationLinesVi.joinToString(" · "),
                                phone = sessionDecision.phone,
                            ),
                        )
                        CallNotifications.showComboRiskAlert(
                            this@NotifScanner,
                            sessionDecision.phone,
                            "tin nhắn từ $appName",
                            "",
                        )
                    }

                    postScamAlertNotification(appName, effectiveRisk)
                }
            }.onFailure {
                Log.w(TAG, "Failed to scan notification: ${it.message}")
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun markIfNew(key: String, text: String): Boolean = synchronized(seenLock) {
        if (seenByKey[key] == text) return false
        seenByKey[key] = text
        true
    }

    private fun postScamAlertNotification(appName: String, risk: Risk) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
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
        val url = risk.urls.firstOrNull()
        val domain = url?.let { Domains.fromUrl(it) }.orEmpty()
        val reasons = risk.matched.joinToString(",")
        val args = Bundle().apply {
            putString("kind", "msg")
            putString("app", appName)
            putString("domain", domain)
            putString("url", url.orEmpty())
            putString("reasons", reasons)
        }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Screens.EXTRA_SCREEN, Screen.Link.name)
            putExtra(Screens.EXTRA_ARGS, args)
        }
        val pi = PendingIntent.getActivity(
            this,
            (appName + (url ?: "") + reasons).hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("Cảnh báo tin nhắn lừa đảo")
            .setContentText("Phát hiện dấu hiệu lừa đảo trong $appName — Bấm để xem và hỏi con")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
        manager.notify(ALERT_NOTIF_BASE + (appName.hashCode() and 0x7FFF), notification)
        Screens.open(
            this,
            Screen.Link,
            mapOf(
                "kind" to "msg",
                "app" to appName,
                "domain" to domain,
                "url" to url.orEmpty(),
                "reasons" to reasons,
            ),
        )
    }

    companion object {
        private const val TAG = "FpShield"
        private const val PKG_ZALO = "com.zing.zalo"
        private const val MAX_SEEN_CACHE = 200
        private const val ZALO_CALL_DEDUP_MS = 60_000L
        private const val SCAM_THRESHOLD = 60
        private const val ALERT_CHANNEL_ID = "shield_alerts"
        private const val ALERT_NOTIF_BASE = 3000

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
