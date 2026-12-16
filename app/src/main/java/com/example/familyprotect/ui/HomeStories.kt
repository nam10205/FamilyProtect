package com.example.familyprotect.ui

import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.Phones
import com.example.familyprotect.core.Severity
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val APK_TITLE_PREFIX = "Ứng dụng nguy hiểm vừa được cài:"
private const val PROTECTION_OFF_TITLE_PREFIX = "Bố/mẹ đã tắt:"
private const val FAKE_FRIEND_TITLE_PREFIX = "Lời mời kết bạn Zalo trùng tên "

/** Only things the app actually stopped belong under "Tuần này app đã chặn". */
internal val BLOCKED_STORY_TYPES = setOf(
    EventType.LINK_BLOCKED,
    EventType.MSG_SCAM,
    EventType.CALL_BLOCKED,
    EventType.CALL_SOS,
    EventType.CALL_BURST,
    EventType.COMBO_RISK,
    EventType.APK_RISK,
)

sealed interface HomeStory {
    val timePhrase: String
    val target: Pair<Screen, Map<String, String>>?
}

data class LinkStory(
    val domain: String,
    override val timePhrase: String,
    override val target: Pair<Screen, Map<String, String>>?,
) : HomeStory

data class CallStory(
    val phone: String,
    val chip: String,
    override val timePhrase: String,
    override val target: Pair<Screen, Map<String, String>>?,
    /** How many events of the same kind from the same number this week; the card shows the newest. */
    val count: Int = 1,
) : HomeStory

data class AppStory(
    val name: String,
    override val timePhrase: String,
    override val target: Pair<Screen, Map<String, String>>?,
) : HomeStory

data class OtherStory(
    val title: String,
    override val timePhrase: String,
    val type: EventType,
    val severity: Severity,
    override val target: Pair<Screen, Map<String, String>>?,
) : HomeStory

internal fun viDayName(dayOfWeek: Int): String = when (dayOfWeek) {
    Calendar.MONDAY -> "Thứ Hai"
    Calendar.TUESDAY -> "Thứ Ba"
    Calendar.WEDNESDAY -> "Thứ Tư"
    Calendar.THURSDAY -> "Thứ Năm"
    Calendar.FRIDAY -> "Thứ Sáu"
    Calendar.SATURDAY -> "Thứ Bảy"
    else -> "Chủ nhật"
}

internal fun extractDomain(url: String): String = runCatching {
    val normalized = if ("://" in url) url else "https://$url"
    URI(normalized).host?.removePrefix("www.")?.takeIf { it.isNotBlank() }
}.getOrNull() ?: url

internal fun formatPhoneDigits(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val normalized = Phones.normalize(trimmed)
    val digits = normalized.filter { it.isDigit() }
    if (digits.length != normalized.length) return trimmed
    return when (digits.length) {
        10, 11 -> "${digits.substring(0, 4)} ${digits.substring(4, 7)} ${digits.substring(7)}"
        9 -> "${digits.substring(0, 3)} ${digits.substring(3, 6)} ${digits.substring(6)}"
        else -> trimmed
    }
}

private fun formatPhoneForDisplay(raw: String?, vi: Boolean): String =
    raw?.takeIf { it.isNotBlank() }?.let(::formatPhoneDigits)?.takeIf { it.isNotBlank() }
        ?: if (vi) "Số ẩn" else "Unknown number"

internal fun apkDisplayName(e: Event): String {
    val fromPrefix = e.title.takeIf { it.startsWith(APK_TITLE_PREFIX) }
        ?.removePrefix(APK_TITLE_PREFIX)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    return fromPrefix ?: e.pkg?.takeIf { it.isNotBlank() } ?: e.title.ifBlank { "APK" }
}

internal fun protectionOffSubject(e: Event): String {
    if (e.detail.isNotBlank()) return e.detail
    val fromTitle = e.title.takeIf { it.startsWith(PROTECTION_OFF_TITLE_PREFIX) }
        ?.removePrefix(PROTECTION_OFF_TITLE_PREFIX)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    return fromTitle ?: e.title
}

internal fun eventTarget(e: Event): Pair<Screen, Map<String, String>>? = when (e.type) {
    EventType.LINK_BLOCKED -> Screen.Link to (e.url?.let { mapOf("domain" to extractDomain(it)) } ?: emptyMap())
    EventType.APK_RISK -> Screen.Apk to buildMap { e.pkg?.let { put("pkg", it) } }
    EventType.CALL_SOS, EventType.COMBO_RISK -> Screen.DontPay to buildMap { e.phone?.let { put("phone", it) } }
    EventType.FAKE_FRIEND -> Screen.FakeFriend to buildMap {
        val contact = e.title
            .takeIf { it.startsWith(FAKE_FRIEND_TITLE_PREFIX) }
            ?.removePrefix(FAKE_FRIEND_TITLE_PREFIX)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (contact != null) put("contact", contact)
        e.phone?.takeIf { it.isNotBlank() }?.let { put("phone", it) }
    }
    else -> null
}

private fun isCallStoryType(type: EventType): Boolean =
    type == EventType.CALL_BLOCKED ||
        type == EventType.CALL_SOS ||
        type == EventType.CALL_BURST ||
        type == EventType.COMBO_RISK ||
        type.name.startsWith("CALL_")

private fun callChip(type: EventType, vi: Boolean): String = when (type) {
    EventType.CALL_BLOCKED -> if (vi) "Đã chặn" else "Blocked"
    EventType.CALL_SOS -> if (vi) "Đã ngắt" else "Ended"
    EventType.CALL_BURST -> if (vi) "Gọi dồn dập" else "Repeated calls"
    EventType.COMBO_RISK -> if (vi) "Mở ngân hàng" else "Bank opened"
    else -> if (vi) "Cuộc gọi lạ" else "Unknown call"
}

internal fun storyTimePhrase(
    time: Long,
    now: Long,
    vi: Boolean,
    tz: TimeZone = TimeZone.getDefault(),
): String {
    val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = tz }.format(Date(time))
    val todayStart = startOfToday(now, tz)
    val yesterdayStart = Calendar.getInstance(tz).apply {
        timeInMillis = todayStart
        add(Calendar.DAY_OF_MONTH, -1)
    }.timeInMillis
    val dayStart = startOfToday(time, tz)
    val dayLabel = when (dayStart) {
        todayStart -> if (vi) "hôm nay" else "today"
        yesterdayStart -> if (vi) "hôm qua" else "yesterday"
        else -> {
            val cal = Calendar.getInstance(tz).apply { timeInMillis = time }
            if (vi) viDayName(cal.get(Calendar.DAY_OF_WEEK))
            else SimpleDateFormat("EEEE", Locale.ENGLISH).apply { timeZone = tz }.format(Date(time))
        }
    }
    return "$hm $dayLabel"
}

/**
 * Pure UI mapping for the home screen's "Blocked this week" evidence cards.
 * Keeps up to 3 newest events within the current Monday-to-Sunday week.
 */
fun homeStories(
    events: List<Event>,
    now: Long,
    vi: Boolean,
    tz: TimeZone = TimeZone.getDefault(),
): List<HomeStory> {
    val weekStart = startOfWeek(now, tz)
    val weekEnd = Calendar.getInstance(tz).apply {
        timeInMillis = weekStart
        add(Calendar.DAY_OF_MONTH, 7)
    }.timeInMillis

    val week = events
        .filter { it.time in weekStart until weekEnd && it.type in BLOCKED_STORY_TYPES }
        .sortedByDescending { it.time }
    // Repeats of the same thing (same type, same number/site/app) collapse into one card.
    val groups = week.groupBy { storyKey(it) }
    return week
        .distinctBy { storyKey(it) }
        .take(3)
        .map { e ->
            val timePhrase = storyTimePhrase(e.time, now, vi, tz)
            val target = eventTarget(e)
            when {
                e.type == EventType.LINK_BLOCKED -> LinkStory(
                    domain = e.url?.takeIf { it.isNotBlank() }?.let(::extractDomain)
                        ?: e.detail.ifBlank { e.title },
                    timePhrase = timePhrase,
                    target = target,
                )
                isCallStoryType(e.type) -> CallStory(
                    phone = formatPhoneForDisplay(e.phone, vi),
                    chip = callChip(e.type, vi),
                    timePhrase = timePhrase,
                    target = target,
                    count = groups[storyKey(e)]?.size ?: 1,
                )
                e.type == EventType.APK_RISK -> AppStory(
                    name = apkDisplayName(e),
                    timePhrase = timePhrase,
                    target = target,
                )
                else -> OtherStory(
                    title = eventDisplay(e, vi).first,
                    timePhrase = timePhrase,
                    type = e.type,
                    severity = e.severity,
                    target = target,
                )
            }
        }
}

private fun storyKey(e: Event): String = e.type.name + "|" + when (e.type) {
    EventType.LINK_BLOCKED -> e.url?.let(::extractDomain) ?: e.detail
    EventType.APK_RISK -> e.pkg ?: e.title
    else -> e.phone?.let { Phones.normalize(it) } ?: e.url ?: e.detail
}

fun demoHomeStories(vi: Boolean): List<HomeStory> = listOf(
    LinkStory(
        domain = "vneid-gov.com",
        timePhrase = if (vi) "09:12 hôm nay" else "09:12 today",
        target = Screen.Link to emptyMap(),
    ),
    CallStory(
        phone = "0283 456 7890",
        chip = if (vi) "Đã ngắt" else "Ended",
        timePhrase = if (vi) "08:05 hôm nay" else "08:05 today",
        target = Screen.DontPay to emptyMap(),
    ),
    AppStory(
        name = if (vi) "VNeID Cập nhật" else "VNeID Update",
        timePhrase = if (vi) "07:30 hôm nay" else "07:30 today",
        target = Screen.Apk to emptyMap(),
    ),
)

/**
 * Formats the single-line weekly summary sentence from non-zero intervention counts,
 * returning null when nothing was recorded so the UI can omit the sentence.
 */
fun weekSummary(stats: Stats, vi: Boolean): String? {
    val parts = buildList {
        if (stats.linksBlocked > 0) {
            add(
                if (vi) "${stats.linksBlocked} trang lừa đảo"
                else if (stats.linksBlocked == 1) "1 scam site" else "${stats.linksBlocked} scam sites",
            )
        }
        if (stats.callsFiltered > 0) {
            add(
                if (vi) "${stats.callsFiltered} cuộc gọi lạ"
                else if (stats.callsFiltered == 1) "1 unknown call" else "${stats.callsFiltered} unknown calls",
            )
        }
        if (stats.harmfulApps > 0) {
            add(
                if (vi) "${stats.harmfulApps} ứng dụng nguy hiểm"
                else if (stats.harmfulApps == 1) "1 harmful app" else "${stats.harmfulApps} harmful apps",
            )
        }
        if (stats.messagesFlagged > 0) {
            add(
                if (vi) "${stats.messagesFlagged} tin nhắn lừa đảo"
                else if (stats.messagesFlagged == 1) "1 scam message" else "${stats.messagesFlagged} scam messages",
            )
        }
    }
    return if (parts.isEmpty()) null else parts.joinToString(", ") + "."
}

/**
 * Returns a short generic title per event type paired with the event subject (domain/phone/app)
 * so rows never repeat the domain or wrap mid-URL.
 */
fun eventDisplay(e: Event, vi: Boolean): Pair<String, String> = when (e.type) {
    EventType.LINK_BLOCKED -> (if (vi) "Đã chặn trang lừa đảo" else "Blocked scam site") to
        (e.url?.takeIf { it.isNotBlank() }?.let(::extractDomain) ?: e.detail)
    EventType.QR_RISK -> (if (vi) "Mã QR nguy hiểm" else "Dangerous QR code") to e.title
    EventType.CALL_BLOCKED -> (if (vi) "Đã chặn cuộc gọi" else "Blocked scam call") to
        (e.phone?.takeIf { it.isNotBlank() }?.let(::formatPhoneDigits) ?: e.detail)
    EventType.CALL_SOS -> (if (vi) "Đã ngắt và gọi người thân" else "Ended call and called family") to
        (e.phone?.takeIf { it.isNotBlank() }?.let(::formatPhoneDigits) ?: e.detail)
    EventType.CALL_BURST -> (if (vi) "Số lạ gọi dồn dập" else "Repeated unknown calls") to
        (e.phone?.takeIf { it.isNotBlank() }?.let(::formatPhoneDigits) ?: e.detail)
    EventType.COMBO_RISK -> (if (vi) "Mở ngân hàng khi đang gọi" else "Banking opened during call") to
        (e.phone?.takeIf { it.isNotBlank() }?.let(::formatPhoneDigits) ?: e.pkg ?: e.detail)
    EventType.APK_RISK -> (if (vi) "Ứng dụng nguy hiểm" else "Harmful app") to apkDisplayName(e)
    EventType.MSG_SCAM -> (if (vi) "Tin nhắn lừa đảo" else "Scam message") to
        (e.url?.takeIf { it.isNotBlank() }?.let(::extractDomain) ?: e.detail)
    EventType.FAKE_FRIEND -> (if (vi) "Zalo giả người thân" else "Fake relative on Zalo") to e.title
    EventType.A11Y_ENABLED -> (if (vi) "Ứng dụng bật quyền trợ năng" else "Accessibility permission enabled") to
        (e.pkg?.takeIf { it.isNotBlank() } ?: e.detail)
    EventType.HEARTBEAT_LOST -> (if (vi) "Mất kết nối bảo vệ" else "Protection connection lost") to e.detail
    EventType.MONEY_LOST -> (if (vi) "Báo lỡ chuyển tiền" else "Reported scam transfer") to e.detail
    EventType.PROTECTION_OFF -> (if (vi) "Đã tắt một tính năng bảo vệ" else "Protection feature turned off") to
        protectionOffSubject(e)
    EventType.TEST -> (if (vi) "Sự kiện thử nghiệm" else "Test event") to e.detail
}
