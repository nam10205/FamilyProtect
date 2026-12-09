package com.example.familyprotect.call

import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LegacyCallControllerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val lan = FamilyContact("Lan", "0912345678", "Con gái")
    private val minh = FamilyContact("Minh", "0987654321", "Con trai")
    private var now = 1_000_000L

    @Before
    fun setUp() {
        now = 1_000_000L
        FamilyStore.init(tmp.newFile("family.json"), clock = { now })
        FamilyStore.setContacts(listOf(lan, minh))
    }

    @Test
    fun sosReportsBlocksAndOpensScreen() {
        val telecom = FakeTelecom(endResult = true)
        val events = mutableListOf<Event>()
        val sequenced = mutableListOf<List<FamilyContact>>()
        val opened = mutableListOf<String?>()
        val controller = LegacyCallController(
            telecom = telecom,
            sequencer = { sequenced += it },
            report = { events += it },
            openDontPay = { opened += it },
            currentCall = { CallState(active = true, phone = "0911222333", startedAt = now - 45_000L, unknown = true) },
            now = { now },
        )

        assertTrue(controller.endActive())
        controller.callFamily("Bấm nút", "0911222333")

        assertEquals(1, events.size)
        val ev = events.single()
        assertEquals(EventType.CALL_SOS, ev.type)
        assertEquals(Severity.DANGER, ev.severity)
        assertEquals("0911222333", ev.phone)
        assertTrue(ev.detail.contains("Bấm nút"))
        assertTrue(ev.detail.contains("45 giây"))
        assertFalse(ev.detail.contains("không ngắt được cuộc gọi"))
        assertTrue(FamilyStore.isTempBlocked("0911222333"))
        assertEquals(listOf("0911222333"), opened)
        assertEquals(listOf(listOf(lan, minh)), sequenced)
    }

    @Test
    fun failedEndCallIsNotedButStillCallsFamily() {
        val telecom = FakeTelecom(endResult = false)
        val events = mutableListOf<Event>()
        val sequenced = mutableListOf<List<FamilyContact>>()
        val opened = mutableListOf<String?>()
        val controller = LegacyCallController(
            telecom = telecom,
            sequencer = { sequenced += it },
            report = { events += it },
            openDontPay = { opened += it },
            currentCall = { null },
            now = { now },
        )

        assertFalse(controller.endActive())
        controller.callFamily("Tắt cuộc gọi đang nói", "0911222333")

        assertEquals(1, events.size)
        assertTrue(events.single().detail.contains("không ngắt được cuộc gọi"))
        assertEquals(listOf(listOf(lan, minh)), sequenced)
        assertEquals(listOf("0911222333"), opened)
    }

    @Test
    fun noContactsStillReportsAndShowsScreen() {
        FamilyStore.setContacts(emptyList())
        val telecom = FakeTelecom(endResult = true)
        val events = mutableListOf<Event>()
        val sequenced = mutableListOf<List<FamilyContact>>()
        val opened = mutableListOf<String?>()
        val controller = LegacyCallController(
            telecom = telecom,
            sequencer = { sequenced += it },
            report = { events += it },
            openDontPay = { opened += it },
            currentCall = { null },
            now = { now },
        )

        controller.callFamily("Bấm nút", "0911222333")

        assertEquals(1, events.size)
        assertTrue(sequenced.isEmpty())
        assertEquals(listOf("0911222333"), opened)
    }

    @Test
    fun burstDoesNotReportSos() {
        val telecom = FakeTelecom(endResult = true)
        val events = mutableListOf<Event>()
        val sequenced = mutableListOf<List<FamilyContact>>()
        val opened = mutableListOf<String?>()
        val controller = LegacyCallController(
            telecom = telecom,
            sequencer = { sequenced += it },
            report = { events += it },
            openDontPay = { opened += it },
            currentCall = { null },
            now = { now },
        )

        controller.callFamily(LegacyCallController.BURST_REASON, "0911222333")

        assertTrue(events.isEmpty())
        assertTrue(FamilyStore.isTempBlocked("0911222333"))
        assertEquals(listOf(listOf(lan, minh)), sequenced)
        assertEquals(listOf("0911222333"), opened)
    }

    private class FakeTelecom(private val endResult: Boolean) : Telecom {
        val placed = mutableListOf<String>()
        var endCalls = 0

        override fun endCall(): Boolean {
            endCalls++
            return endResult
        }

        override fun placeCall(phone: String) {
            placed += phone
        }
    }
}
