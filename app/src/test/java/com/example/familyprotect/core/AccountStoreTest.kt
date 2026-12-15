package com.example.familyprotect.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AccountStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun maskPhoneIdentifierFormatsSafely() {
        assertEquals("0912 ••• 678", maskPhoneIdentifier("+84 912 345 678"))
        assertEquals("0987 ••• 321", maskPhoneIdentifier("0987654321"))
        assertEquals("113", maskPhoneIdentifier("113"))
    }

    @Test
    fun localPreferencesPersistEvenWhenSignedOut() {
        val file = tmp.newFile("acc.json")
        AccountStore.init(file)
        assertEquals(AuthStatus.SIGNED_OUT, AccountStore.profile.authStatus)

        AccountStore.setUsageFocus(UsageFocus.BOTH)
        AccountStore.setFontScale(FontScaleTier.LARGE)
        AccountStore.setReadAloudAuto(true)
        AccountStore.markOnboardingCompleted()

        // Re-init from disk
        AccountStore.init(file)
        assertEquals(AuthStatus.SIGNED_OUT, AccountStore.profile.authStatus)
        assertEquals(UsageFocus.BOTH, AccountStore.profile.usageFocus)
        assertEquals(FontScaleTier.LARGE, AccountStore.profile.fontScale)
        assertTrue(AccountStore.profile.readAloudAuto)
        assertTrue(AccountStore.profile.onboardingCompleted)
    }

    @Test
    fun otpLifecycleAndExpiryAndRecoveryWorkHonest() {
        var now = 1_000_000L
        val accFile = tmp.newFile("acc.json")
        AccountStore.init(accFile, clock = { now }, otpGenerator = { "654321" })

        val badPhone = AccountStore.requestPhoneOtp("12345")
        assertFalse(badPhone.ok)
        assertEquals(AuthStatus.FAILED, AccountStore.profile.authStatus)
        assertEquals("INVALID_PHONE", AccountStore.profile.lastError)

        val issued = AccountStore.requestPhoneOtp("0912 345 678")
        assertTrue(issued.ok)
        assertEquals("654321", issued.devPreviewCode)
        assertEquals(AuthStatus.SIGNED_OUT, AccountStore.profile.authStatus)

        // Wrong OTP fails with OTP_MISMATCH
        assertFalse(AccountStore.verifyPhoneOtp("111111"))
        assertEquals(AuthStatus.FAILED, AccountStore.profile.authStatus)
        assertEquals("OTP_MISMATCH", AccountStore.profile.lastError)

        // Valid OTP signs in cleanly
        assertTrue(AccountStore.verifyPhoneOtp("654321"))
        assertEquals(AuthStatus.SIGNED_IN, AccountStore.profile.authStatus)
        assertEquals(AuthMethod.PHONE_OTP, AccountStore.profile.authMethod)
        assertEquals("0912 ••• 678", AccountStore.profile.verifiedIdentifier)
        assertNull(AccountStore.profile.lastError)

        // Expired OTP fails after 5 minutes
        AccountStore.signOut()
        AccountStore.requestPhoneOtp("0987654321")
        now += 5 * 60_000L + 1L
        assertFalse(AccountStore.verifyPhoneOtp("654321"))
        assertEquals("OTP_EXPIRED", AccountStore.profile.lastError)
    }

    @Test
    fun signOutPreservesContactsAndDeleteAccountClearsOptionalHistory() {
        val famFile = tmp.newFile("fam.json")
        val reqFile = tmp.newFile("req.json")
        val evFile = tmp.newFile("ev.json")
        val accFile = tmp.newFile("acc.json")

        FamilyStore.init(famFile)
        FamilyStore.setContacts(listOf(FamilyContact("Minh", "0912345678", "Con trai")))
        SupportRequestStore.init(reqFile)
        EventBus.init(evFile) { }
        AccountStore.init(accFile, otpGenerator = { "888999" })

        AccountStore.requestPhoneOtp("0912345678")
        assertTrue(AccountStore.verifyPhoneOtp("888999"))
        SupportRequestStore.recordActivity(ActivityKind.MANUAL_CHECK, "Check", "Safe")
        assertEquals(1, SupportRequestStore.activities.value.size)

        // Sign out preserves contacts and local settings
        AccountStore.signOut()
        assertEquals(AuthStatus.SIGNED_OUT, AccountStore.profile.authStatus)
        assertEquals(1, FamilyStore.contacts.value.size)
        assertEquals(1, SupportRequestStore.activities.value.size)

        // Re-sign-in and deleteAccount with history clear leaves contacts intact
        AccountStore.requestPhoneOtp("0912345678")
        assertTrue(AccountStore.verifyPhoneOtp("888999"))
        AccountStore.deleteAccount(clearLocalHistory = true)
        assertEquals(AuthStatus.SIGNED_OUT, AccountStore.profile.authStatus)
        assertEquals(0, SupportRequestStore.activities.value.size)
        assertEquals(1, FamilyStore.contacts.value.size)
    }
}
