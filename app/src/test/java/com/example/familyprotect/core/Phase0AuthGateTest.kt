package com.example.familyprotect.core

import com.example.familyprotect.BuildConfig
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Phase0AuthGateTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @After
    fun tearDown() {
        Backend.baseUrl = BuildConfig.BACKEND_URL
        Backend.deviceId = { FamilyStore.deviceId }
        Backend.authTokenProvider = { FamilyStore.authToken }
        Backend.deviceSecretProvider = { FamilyStore.deviceSecret }
    }

    @Test
    fun deviceKeySignInVerifiesSessionAndSignOutRevokesTokens() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            Backend.baseUrl = server.url("/").toString().trimEnd('/')
            FamilyStore.init(tmp.newFile("fam_p0.json"))
            AccountStore.init(tmp.newFile("acc_p0.json"), clock = { 5_000_000L })
            val devId = FamilyStore.deviceId

            server.enqueue(
                MockResponse().setBody(
                    """{"accessToken":"tok-v1","tokenType":"Bearer","deviceId":"$devId","expiresAt":9999999999,"tokenVersion":1}""",
                ),
            )
            server.enqueue(
                MockResponse().setBody(
                    """{"deviceId":"$devId","userId":null,"tokenVersion":1,"issuedAt":5000,"expiresAt":9999999999}""",
                ),
            )
            server.enqueue(MockResponse().setBody("""{"ok":true,"tokenVersion":2}"""))

            val reg = Backend.registerDeviceAuth()
            assertNotNull(reg)
            assertEquals("tok-v1", FamilyStore.authToken)

            val session = Backend.verifyAuthSession()
            assertNotNull(session)
            assertEquals(devId, session!!.deviceId)
            assertEquals(1, session.tokenVersion)

            AccountStore.signInWithDeviceKey(session.deviceId, session.tokenVersion)
            val profile = AccountStore.profile
            assertEquals(AuthStatus.SIGNED_IN, profile.authStatus)
            assertEquals(AuthMethod.DEVICE_KEY, profile.authMethod)
            assertTrue(profile.verifiedIdentifier.contains("v1"))

            // Sign out revokes tokens on server and clears local token
            assertTrue(Backend.revokeDeviceTokens())
            assertEquals("", FamilyStore.authToken)
            AccountStore.signOut()
            assertEquals(AuthStatus.SIGNED_OUT, AccountStore.profile.authStatus)

            val req1 = server.takeRequest()
            assertEquals("/auth/device/register", req1.path)
            val req2 = server.takeRequest()
            assertEquals("/auth/session", req2.path)
            assertEquals("Bearer tok-v1", req2.getHeader("Authorization"))
            val req3 = server.takeRequest()
            assertEquals("/auth/device/sign-out", req3.path)
            assertEquals("Bearer tok-v1", req3.getHeader("Authorization"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun simulatedOtpDisabledCheckStillBlocksReleaseFlow() {
        AccountStore.init(tmp.newFile("acc_p0_otp.json"), clock = { 1000L })
        val denied = AccountStore.requestPhoneOtp("0912345678", allowSimulatedOtp = false)
        assertFalse(denied.ok)
        assertNull(denied.devPreviewCode)
        assertEquals("REAL_OTP_PROVIDER_REQUIRED", denied.errorReason)
    }
}
