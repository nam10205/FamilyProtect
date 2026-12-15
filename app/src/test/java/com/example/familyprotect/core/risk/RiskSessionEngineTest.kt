package com.example.familyprotect.core.risk

import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RiskSessionEngineTest {

    @After
    fun tearDown() {
        EventBus.reset()
    }

    @Test
    fun triggersLongUnknownCallBankInterventionOnceAndRespectsCooldownAndDismissal() {
        var seq = 1
        val engine = RiskSessionEngine(
            appLabelLookup = { if (it == "com.VCB") "Vietcombank" else null },
            idFactory = { "sess-${seq++}" },
        )
        val t0 = 1_000_000L
        val session = engine.onUnknownCallStarted("0909888777", nowMs = t0, enabled = true)
        assertNotNull(session)
        assertEquals(RiskSessionState.ACTIVE, session!!.state)

        // Before threshold (5 min = 300s): adaptive slow poll first, no intervention
        assertEquals(RiskSessionEngine.SLOW_POLL_INTERVAL_MS, engine.recommendedPollIntervalMs(t0 + 10_000L, 300))
        assertEquals(
            SessionDecision.NoAction,
            engine.onForegroundAppsObserved(setOf("com.VCB"), t0 + 100_000L, minCallSeconds = 300, bankGuardEnabled = true),
        )

        // Within 30s of threshold: speeds up polling to 5s
        assertEquals(RiskSessionEngine.FAST_POLL_INTERVAL_MS, engine.recommendedPollIntervalMs(t0 + 280_000L, 300))

        // At threshold (305s): triggers local intervention
        val hit = engine.onForegroundAppsObserved(setOf("com.VCB"), t0 + 305_000L, minCallSeconds = 300, bankGuardEnabled = true)
        assertTrue(hit is SessionDecision.InterveneLocal)
        hit as SessionDecision.InterveneLocal
        assertEquals("sess-1", hit.sessionId)
        assertEquals(CorrelationReason.LONG_UNKNOWN_CALL_WITH_BANK_APP, hit.reason)
        assertEquals("Vietcombank", hit.appLabel)

        // Duplicate poll on same session & app is suppressed cleanly
        assertEquals(
            SessionDecision.NoAction,
            engine.onForegroundAppsObserved(setOf("com.VCB"), t0 + 310_000L, minCallSeconds = 300, bankGuardEnabled = true),
        )

        // Starting a second call within 3-minute cooldown (180s) for same phone & app suppresses alert spam
        engine.onCallEnded(t0 + 320_000L)
        engine.onUnknownCallStarted("0909888777", nowMs = t0 + 330_000L, enabled = true)
        assertEquals(
            SessionDecision.NoAction,
            engine.onForegroundAppsObserved(setOf("com.VCB"), t0 + 365_000L, minCallSeconds = 30, bankGuardEnabled = true),
        )

        // Once 3-minute cooldown expires (t0 + 305s + 180s = t0 + 485s), a subsequent observation triggers again
        val afterCooldown = engine.onForegroundAppsObserved(
            setOf("com.VCB"),
            t0 + 500_000L,
            minCallSeconds = 30,
            bankGuardEnabled = true,
        )
        assertTrue(afterCooldown is SessionDecision.InterveneLocal)
    }

    @Test
    fun corroboratesRiskyNotificationAndAcceleratesBankCheckTo20Seconds() {
        val engine = RiskSessionEngine(
            appLabelLookup = { if (it == "com.mbmobile") "MB" else null },
            idFactory = { "sess-corrob" },
        )
        val t0 = 5_000_000L
        engine.onUnknownCallStarted("02834567890", nowMs = t0, enabled = true)

        // Non-grounded / benign notification does not correlate or falsely intervene
        val benign = engine.onNotificationSignal(
            ContextualSignal(
                kind = ContextualSignalKind.SCAM_NOTIFICATION,
                summary = "Khong bao gio doc OTP cho ai",
                sourceApp = "Tin nhắn",
                hasGroundedRisk = false,
            ),
            nowMs = t0 + 5_000L,
            enabled = true,
        )
        assertEquals(SessionDecision.NoAction, benign)

        // Grounded scam SMS arrives during unknown call -> immediate local intervention + fast poll
        val grounded = engine.onNotificationSignal(
            ContextualSignal(
                kind = ContextualSignalKind.SCAM_NOTIFICATION,
                summary = "Yêu cầu đọc mã OTP xác minh tài khoản",
                sourceApp = "Tin nhắn",
                hasGroundedRisk = true,
                hasOtpOrTransferCue = true,
            ),
            nowMs = t0 + 10_000L,
            enabled = true,
        )
        assertTrue(grounded is SessionDecision.InterveneLocal)
        assertEquals(CorrelationReason.CALL_WITH_GROUNDED_SCAM_SMS, (grounded as SessionDecision.InterveneLocal).reason)

        // Duplicate identical notification within 60s dedup window -> NoAction
        val dupNotif = engine.onNotificationSignal(
            ContextualSignal(
                kind = ContextualSignalKind.SCAM_NOTIFICATION,
                summary = "Yêu cầu đọc mã OTP xác minh tài khoản",
                sourceApp = "Tin nhắn",
                hasGroundedRisk = true,
                hasOtpOrTransferCue = true,
            ),
            nowMs = t0 + 25_000L,
            enabled = true,
        )
        assertEquals(SessionDecision.NoAction, dupNotif)

        // Corroborated call triggers bank-app alert at 25s (< 300s default)
        val bankHit = engine.onForegroundAppsObserved(setOf("com.mbmobile"), t0 + 25_000L, minCallSeconds = 300, bankGuardEnabled = true)
        assertTrue(bankHit is SessionDecision.InterveneLocal)
        assertEquals(CorrelationReason.CORROBORATED_CALL_WITH_BANK_APP, (bankHit as SessionDecision.InterveneLocal).reason)
    }

    @Test
    fun stopsMonitoringImmediatelyOnCallEndOrExpirationAndNeverCorrelatesCoincidence() {
        val engine = RiskSessionEngine(appLabelLookup = { if (it == "com.VCB") "Vietcombank" else null })
        val t0 = 10_000_000L
        engine.onUnknownCallStarted("0901234567", nowMs = t0, enabled = true)

        // Normal uncorroborated call ends -> stops monitoring immediately so later bank use isn't flagged
        val endDecision = engine.onCallEnded(t0 + 30_000L)
        assertTrue(endDecision is SessionDecision.StopMonitoring)
        assertEquals(0L, engine.recommendedPollIntervalMs(t0 + 31_000L, 300))

        val postCall = engine.onForegroundAppsObserved(setOf("com.VCB"), t0 + 40_000L, minCallSeconds = 300, bankGuardEnabled = true)
        assertTrue(postCall is SessionDecision.StopMonitoring)

        // Hard TTL expiration stops session cleanly
        engine.onUnknownCallStarted("0901234567", nowMs = t0 + 100_000L, enabled = true)
        val expiredDecision = engine.onForegroundAppsObserved(
            setOf("com.VCB"),
            nowMs = t0 + 100_000L + RiskSessionEngine.MAX_ACTIVE_CALL_TTL_MS + 1_000L,
            minCallSeconds = 300,
            bankGuardEnabled = true,
        )
        assertTrue(expiredDecision is SessionDecision.StopMonitoring)
        assertEquals(RiskSessionState.EXPIRED, engine.snapshot()?.state)
    }

    @Test
    fun dismissSessionClosesSessionAndHaltsMonitoring() {
        val engine = RiskSessionEngine(idFactory = { "s-dismiss" })
        val t0 = 20_000_000L
        engine.onUnknownCallStarted("0909", nowMs = t0, enabled = true)
        engine.dismissSession("s-dismiss", nowMs = t0 + 5_000L)

        assertEquals(RiskSessionState.CLOSED, engine.snapshot()?.state)
        assertEquals(0L, engine.recommendedPollIntervalMs(t0 + 6_000L, 60))
        assertTrue(
            engine.onForegroundAppsObserved(setOf("com.VCB"), t0 + 10_000L, minCallSeconds = 10, bankGuardEnabled = true)
                is SessionDecision.StopMonitoring,
        )
    }

    @Test
    fun disablesMonitoringWhenBankGuardIsOff() {
        val engine = RiskSessionEngine(appLabelLookup = { "Vietcombank" })
        val t0 = 30_000_000L
        assertNull(engine.onUnknownCallStarted("0909", nowMs = t0, enabled = false))
        engine.onUnknownCallStarted("0909", nowMs = t0, enabled = true)
        val res = engine.onForegroundAppsObserved(setOf("com.VCB"), t0 + 400_000L, minCallSeconds = 300, bankGuardEnabled = false)
        assertTrue(res is SessionDecision.StopMonitoring)
    }

    @Test
    fun eventBusRecordLocalOnlyPersistsOnDeviceWithoutRemoteUpload() {
        val tempFile = File.createTempFile("events_phase4_", ".json").apply { deleteOnExit() }
        val remotelySent = mutableListOf<String>()
        EventBus.init(
            file = tempFile,
            shouldStore = { true },
            sender = { remotelySent += it.id },
        )

        EventBus.recordLocalOnly(
            event(
                type = EventType.COMBO_RISK,
                severity = Severity.DANGER,
                title = "Mở Vietcombank khi đang nghe số lạ (OTP 123456)",
                pkg = "com.VCB",
            ),
        )

        assertEquals(1, EventBus.events.value.size)
        assertTrue("[OTP]" in EventBus.events.value.first().title)
        assertTrue("Local-only contextual event must never trigger remote AlertSender", remotelySent.isEmpty())
    }
}
