package com.example.familyprotect.ui.screens

import com.example.familyprotect.core.PairStatus
import com.example.familyprotect.ui.Perm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupScreensTest {
    @Test
    fun onboardingPermissionOrderMatchesSpec() {
        assertEquals(
            listOf(
                Perm.NOTIFICATIONS,
                Perm.LOCAL_NETWORK,
                Perm.PHONE,
                Perm.CALL_PHONE,
                Perm.CONTACTS,
                Perm.CALL_SCREENING,
                Perm.OVERLAY,
                Perm.NOTIF_LISTENER,
                Perm.VPN,
                Perm.USAGE,
                Perm.BATTERY,
            ),
            ONBOARDING_PERMS,
        )
    }

    @Test
    fun nextUngrantedSkipsAlreadyGrantedPermissionsAndReturnsNullAtEnd() {
        val granted = setOf(Perm.NOTIFICATIONS, Perm.PHONE, Perm.BATTERY)
        assertEquals(1, nextUngrantedPermissionIndex(0) { it in granted })
        assertEquals(3, nextUngrantedPermissionIndex(2) { it in granted })
        assertNull(nextUngrantedPermissionIndex(10) { it in granted })
    }

    @Test
    fun ensurePairCodeReusesExistingCodeWithoutGeneratingNewOne() {
        var savedCode: String? = null
        var generatedCalls = 0
        val existing = ensurePairCode(
            existing = "654321",
            save = { savedCode = it },
            generate = { generatedCalls++; "999999" },
        )
        assertEquals("654321", existing)
        assertNull(savedCode)
        assertEquals(0, generatedCalls)

        val generated = ensurePairCode(
            existing = null,
            save = { savedCode = it },
            generate = { generatedCalls++; "123456" },
        )
        assertEquals("123456", generated)
        assertEquals("123456", savedCode)
        assertEquals(1, generatedCalls)
    }

    @Test
    fun pairingLoopRetriesPairOnFailureThenPollsUntilPaired() = runTest {
        var pairCalls = 0
        var statusCalls = 0
        val registerEvents = mutableListOf<Boolean>()
        var pairedChild: String? = null
        val waitIntervals = mutableListOf<Long>()

        runPairingLoop(
            code = "123456",
            pollIntervalMs = 3_000L,
            registerPair = {
                pairCalls++
                pairCalls >= 3
            },
            fetchStatus = {
                statusCalls++
                if (statusCalls < 2) PairStatus(paired = false)
                else PairStatus(paired = true, childName = "Lan")
            },
            waitMs = { waitIntervals += it },
            onRegisterResult = { registerEvents += it },
            onPaired = { pairedChild = it },
        )

        assertEquals(listOf(false, false, true), registerEvents)
        assertEquals(3, pairCalls)
        assertEquals(2, statusCalls)
        assertEquals("Lan", pairedChild)
        assertEquals(listOf(3_000L, 3_000L, 3_000L), waitIntervals)
    }

    @Test
    fun pairingLoopStopsWhenCancelled() = runTest {
        var statusCalls = 0
        var waitCount = 0
        lateinit var job: kotlinx.coroutines.Job
        job = launch {
            try {
                runPairingLoop(
                    code = "123456",
                    registerPair = { true },
                    fetchStatus = {
                        statusCalls++
                        PairStatus(paired = false)
                    },
                    waitMs = {
                        waitCount++
                        if (waitCount >= 2) job.cancel()
                        kotlinx.coroutines.yield()
                    },
                    onRegisterResult = {},
                    onPaired = {},
                )
            } catch (_: CancellationException) {
            }
        }
        job.join()
        assertTrue(statusCalls in 1..2)
    }
}
