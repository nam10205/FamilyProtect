package com.example.familyprotect.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class A11yWorkerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun firstRunSavesWithoutReportingAndLaterRunFlagsNewPackages() {
        val stateFile = tmp.newFile("shield_a11y.json").apply { delete() }

        val first = A11yWorker.diffAndSaveEnabledPackages(setOf("com.system.talkback"), stateFile)
        assertTrue(first.isEmpty())

        val second = A11yWorker.diffAndSaveEnabledPackages(
            setOf("com.system.talkback", "com.scam.helper"),
            stateFile,
        )
        assertEquals(setOf("com.scam.helper"), second)

        val third = A11yWorker.diffAndSaveEnabledPackages(
            setOf("com.system.talkback", "com.scam.helper"),
            stateFile,
        )
        assertTrue(third.isEmpty())
    }
}
