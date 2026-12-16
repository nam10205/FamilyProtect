package com.example.familyprotect.ui

import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventType
import java.util.Calendar
import java.util.TimeZone

data class Stats(
    val linksBlocked: Int,
    val callsFiltered: Int,
    val harmfulApps: Int,
    val messagesFlagged: Int,
) {
    /** Everything the app stopped. Home and Activity both show this same figure. */
    val total: Int get() = linksBlocked + callsFiltered + harmfulApps + messagesFlagged

    /** Scam links blocked in the browser plus scam links caught in messages. */
    val scamLinks: Int get() = linksBlocked + messagesFlagged
}

fun statsOf(events: List<Event>, since: Long): Stats {
    var linksBlocked = 0
    var callsFiltered = 0
    var harmfulApps = 0
    var messagesFlagged = 0
    for (e in events) {
        if (e.time < since) continue
        when (e.type) {
            EventType.LINK_BLOCKED,
            EventType.QR_RISK,
            -> linksBlocked++
            EventType.CALL_BLOCKED,
            EventType.CALL_SOS,
            EventType.CALL_BURST,
            EventType.COMBO_RISK,
            -> callsFiltered++
            EventType.APK_RISK -> harmfulApps++
            EventType.MSG_SCAM,
            EventType.FAKE_FRIEND,
            -> messagesFlagged++
            EventType.A11Y_ENABLED,
            EventType.HEARTBEAT_LOST,
            EventType.MONEY_LOST,
            EventType.PROTECTION_OFF,
            EventType.TEST,
            -> Unit
        }
    }
    return Stats(
        linksBlocked = linksBlocked,
        callsFiltered = callsFiltered,
        harmfulApps = harmfulApps,
        messagesFlagged = messagesFlagged,
    )
}

fun perDay(events: List<Event>, weekStart: Long): List<Int> =
    perDay(events, weekStart, TimeZone.getDefault())

fun perDay(events: List<Event>, weekStart: Long, tz: TimeZone): List<Int> {
    val boundaries = LongArray(8)
    val cal = Calendar.getInstance(tz).apply { timeInMillis = weekStart }
    for (i in 0..7) {
        boundaries[i] = cal.timeInMillis
        cal.add(Calendar.DAY_OF_MONTH, 1)
    }
    val counts = IntArray(7)
    val weekEnd = boundaries[7]
    for (e in events) {
        val t = e.time
        if (t < weekStart || t >= weekEnd) continue
        for (day in 0..6) {
            if (t >= boundaries[day] && t < boundaries[day + 1]) {
                counts[day]++
                break
            }
        }
    }
    return counts.toList()
}

fun startOfToday(
    now: Long = System.currentTimeMillis(),
    tz: TimeZone = TimeZone.getDefault(),
): Long = Calendar.getInstance(tz).apply {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

fun startOfWeek(
    now: Long = System.currentTimeMillis(),
    tz: TimeZone = TimeZone.getDefault(),
): Long {
    val cal = Calendar.getInstance(tz).apply { timeInMillis = startOfToday(now, tz) }
    val offsetFromMonday = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
    cal.add(Calendar.DAY_OF_MONTH, -offsetFromMonday)
    return cal.timeInMillis
}

fun dayIndexInWeek(
    now: Long = System.currentTimeMillis(),
    tz: TimeZone = TimeZone.getDefault(),
): Int {
    val cal = Calendar.getInstance(tz).apply { timeInMillis = now }
    return (cal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
}

fun dayStartFor(time: Long, tz: TimeZone = TimeZone.getDefault()): Long = startOfToday(time, tz)

fun shouldShowWeekChart(dayCounts: List<Int>): Boolean = dayCounts.count { it > 0 } >= 2
