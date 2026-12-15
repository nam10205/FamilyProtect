package com.example.familyprotect.core

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrivacyPolicyEngineTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @After
    fun tearDown() {
        EventBus.reset()
        Backend.deviceId = { FamilyStore.deviceId }
    }

    @Test
    fun sanitizeDomainOnlyStripsPathsQueriesAndCredentials() {
        assertEquals(
            "vcb-xacthuc.xyz",
            PrivacyPolicyEngine.sanitizeDomainOnly("https://user:pass@www.vcb-xacthuc.xyz:8443/login?otp=123456&tok=abc#frag"),
        )
        assertNull(PrivacyPolicyEngine.sanitizeDomainOnly("javascript:alert(1)"))
        assertNull(PrivacyPolicyEngine.sanitizeDomainOnly("   "))
    }

    @Test
    fun redactSensitiveTextRemovesOtpsBankAccountsAndFullUrls() {
        val raw = "Vào https://evil-bank.xyz/auth?token=secret99 nhập mã OTP là 482910 cho TK 19034567890123"
        val redacted = PrivacyPolicyEngine.redactSensitiveText(raw)
        assertTrue(redacted.contains("evil-bank.xyz"))
        assertFalse(redacted.contains("token=secret99"))
        assertFalse(redacted.contains("482910"))
        assertFalse(redacted.contains("19034567890123"))
        assertTrue(redacted.contains("[OTP]"))
        assertTrue(redacted.contains("[STK]"))
    }

    @Test
    fun sanitizeEventForSharingRestrictsPhoneToCallEventsAndStripsUrls() {
        val msgScam = event(
            type = EventType.MSG_SCAM,
            severity = Severity.DANGER,
            title = "Cảnh báo OTP: 123456",
            detail = "Nhận link https://phish.top/claim?id=99",
            phone = "0912345678",
            url = "https://phish.top/claim?id=99",
        )
        val sharedMsg = PrivacyPolicyEngine.sanitizeEventForSharing(msgScam)
        assertEquals("phish.top", sharedMsg.url)
        assertNull(sharedMsg.phone)
        assertFalse(sharedMsg.title.contains("123456"))
        assertFalse(sharedMsg.detail.contains("claim?id=99"))

        val callSos = event(
            type = EventType.CALL_SOS,
            severity = Severity.DANGER,
            title = "Gọi người thân",
            phone = "0912345678",
        )
        val sharedCall = PrivacyPolicyEngine.sanitizeEventForSharing(callSos)
        assertEquals("0912345678", sharedCall.phone)
    }

    @Test
    fun eventBusRespectsHistoryDisabledAndDoesNotPersistEvents() {
        val file = tmp.newFile("ev.json")
        val forwarded = mutableListOf<Event>()
        var historyOn = false
        EventBus.init(file, sender = { forwarded += it }, shouldStore = { historyOn })

        EventBus.report(
            event(
                type = EventType.LINK_BLOCKED,
                severity = Severity.WARN,
                title = "Đã chặn trang giả mạo",
                url = "https://scam.xyz/pay?otp=654321",
            ),
        )

        assertEquals(0, EventBus.events.value.size)
        assertEquals(0, readEventsFile(file).size)
        assertEquals(1, forwarded.size)
        assertEquals("scam.xyz", forwarded.first().url)

        historyOn = true
        EventBus.report(event(EventType.TEST, Severity.INFO, "Sự kiện thử"))
        assertEquals(1, EventBus.events.value.size)
        assertEquals(1, readEventsFile(file).size)
    }

    @Test
    fun policyGatesBlockSharingWhenUnpairedConsentOffOrRevokePending() {
        assertTrue(PrivacyPolicyEngine.canShareAlert(paired = true, shareAlertsEnabled = true, pendingServerRevoke = false))
        assertFalse(PrivacyPolicyEngine.canShareAlert(paired = false, shareAlertsEnabled = true, pendingServerRevoke = false))
        assertFalse(PrivacyPolicyEngine.canShareAlert(paired = true, shareAlertsEnabled = false, pendingServerRevoke = false))
        assertFalse(PrivacyPolicyEngine.canShareAlert(paired = true, shareAlertsEnabled = true, pendingServerRevoke = true))

        assertTrue(PrivacyPolicyEngine.canSendSupportRequest(paired = true, shareHelpRequestsEnabled = true, pendingServerRevoke = false))
        assertFalse(PrivacyPolicyEngine.canSendSupportRequest(paired = true, shareHelpRequestsEnabled = false, pendingServerRevoke = false))
        assertFalse(PrivacyPolicyEngine.canSendSupportRequest(paired = true, shareHelpRequestsEnabled = true, pendingServerRevoke = true))
    }

    @Test
    fun revokeWithServerTracksPendingRevokeUntilServerConfirms() = runTest {
        FamilyStore.init(tmp.newFile("fam.json"))
        FamilyStore.paired = true
        FamilyStore.childName = "Minh"

        // Offline failure leaves pendingServerRevoke = true
        val offlineResult = FamilyStore.revokeWithServer { false }
        assertFalse(offlineResult)
        assertFalse(FamilyStore.paired)
        assertTrue(FamilyStore.connectionRevoked)
        assertTrue(FamilyStore.pendingServerRevoke)

        // Subsequent retry success clears pendingServerRevoke
        val retryResult = FamilyStore.revokeWithServer { true }
        assertTrue(retryResult)
        assertFalse(FamilyStore.pendingServerRevoke)
    }

    @Test
    fun sendWithBackendNeverClaimsSentOnDeliveryFailureOrDisabledConsent() = runTest {
        FamilyStore.init(tmp.newFile("fam2.json"))
        SupportRequestStore.init(tmp.newFile("req2.json"))

        // Unpaired -> FAILED
        val unpairedReq = SupportRequestStore.sendWithBackend("Minh", "Con trai", "Nghi lừa đảo", listOf("OTP 123456")) { true }
        assertEquals(RequestStatus.FAILED, unpairedReq.status)
        assertFalse(unpairedReq.reasons.first().contains("123456"))

        // Paired + consent enabled + server failure -> FAILED
        FamilyStore.paired = true
        val failedDelivery = SupportRequestStore.sendWithBackend("Minh", "Con trai", "Nghi giả danh", listOf("Đòi chuyển khoản")) { false }
        assertEquals(RequestStatus.FAILED, failedDelivery.status)

        // Retry with server success -> SENT
        val retried = SupportRequestStore.retryWithBackend(failedDelivery) { true }
        assertEquals(RequestStatus.SENT, retried.status)
    }

    @Test
    fun backendRevokeAndConsentCallExpectedEndpoints() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            Backend.baseUrl = server.url("/").toString().trimEnd('/')
            Backend.deviceId = { "dev-phase0" }
            server.enqueue(MockResponse().setBody("""{"ok":true,"revoked":1}"""))
            server.enqueue(MockResponse().setBody("""{"ok":true}"""))

            assertTrue(Backend.revokePair())
            val reqRevoke = server.takeRequest()
            assertEquals("POST", reqRevoke.method)
            assertEquals("/pair/revoke", reqRevoke.path)
            assertEquals("dev-phase0", reqRevoke.getHeader("X-Device-Id"))

            assertTrue(Backend.updateConsent(shareAlerts = false, shareHelpRequests = true))
            val reqConsent = server.takeRequest()
            assertEquals("POST", reqConsent.method)
            assertEquals("/consent", reqConsent.path)
            val body = reqConsent.body.readUtf8()
            assertTrue(body.contains("\"shareAlertsEnabled\":false"))
            assertTrue(body.contains("\"shareHelpRequestsEnabled\":true"))
        } finally {
            server.shutdown()
        }
    }
}
