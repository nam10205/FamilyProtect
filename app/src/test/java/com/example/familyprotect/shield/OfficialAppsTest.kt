package com.example.familyprotect.shield

import com.example.familyprotect.call.RiskyApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OfficialAppsTest {
    @Test
    fun parseCerts_ignores_comments_and_normalizes_hex() {
        assertEquals(
            setOf("aabb", "cc"),
            OfficialApps.parseCerts("# x\nAA:BB\n\n cc \n"),
        )
    }

    @Test
    fun bundled_official_apps_includes_all_banks() {
        val candidates = listOf(
            File("src/main/assets/shield/official_apps.json"),
            File("app/src/main/assets/shield/official_apps.json"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate official_apps.json in ${File(".").absolutePath}")

        val apps = OfficialApps.parse(file.readText())
        assertTrue(apps.isNotEmpty())

        val pkgs = apps.flatMap { it.pkgs }.toSet()
        for (bankPkg in RiskyApps.banks.keys) {
            assertTrue("Missing bank package $bankPkg in official_apps.json", bankPkg in pkgs)
        }
    }
}
