package com.example.familyprotect.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkRiskTest {
    private val apps = OfficialApps.parse(
        """
        [
          {"name":"VNeID"},
          {"name":"Vietcombank","pkgs":["com.VCB"],"certs":["aa11"]},
          {"name":"eTax Mobile","aliases":["eTax"],"pkgs":["com.etax.icanhan"]}
        ]
        """.trimIndent(),
    )

    @Test
    fun sideloaded_lookalike_is_fake() {
        assertEquals(
            "VNeID",
            ApkRisk.impersonation("VNeID - Định danh", "com.fake.vneid", null, listOf("bb"), apps, emptySet())?.official,
        )
    }

    @Test
    fun play_store_lookalike_not_flagged() {
        assertNull(
            ApkRisk.impersonation("VNeID", "vn.gov.unknown", "com.android.vending", listOf("bb"), apps, emptySet()),
        )
    }

    @Test
    fun official_pkg_wrong_cert_is_fake() {
        assertEquals(
            "Vietcombank",
            ApkRisk.impersonation("Vietcombank", "com.VCB", null, listOf("cc"), apps, emptySet())?.official,
        )
    }

    @Test
    fun official_pkg_right_cert_ok() {
        assertNull(
            ApkRisk.impersonation("Vietcombank", "com.VCB", null, listOf("AA:11"), apps, emptySet()),
        )
    }

    @Test
    fun official_pkg_without_known_cert_ok() {
        assertNull(
            ApkRisk.impersonation("eTax Mobile", "com.etax.icanhan", null, listOf("cc"), apps, emptySet()),
        )
    }

    @Test
    fun bad_cert_flagged_even_from_play() {
        assertNotNull(
            ApkRisk.impersonation("Ghi chú", "com.notes", "com.android.vending", listOf("dd"), apps, setOf("dd")),
        )
    }

    @Test
    fun unrelated_app_ok() {
        assertNull(
            ApkRisk.impersonation("Ghi chú", "com.notes", null, listOf("ee"), apps, emptySet()),
        )
    }

    @Test
    fun sideloaded_alias_match_is_fake() {
        assertEquals(
            "eTax Mobile",
            ApkRisk.impersonation("eTax - Thuế", "com.fake.etax", null, listOf("bb"), apps, emptySet())?.official,
        )
    }

    @Test
    fun sideloadedSmsAppIsDangerous() = assertEquals(
        listOf("SMS"),
        ApkRisk.dangerousReasons(
            null,
            listOf("android.permission.RECEIVE_SMS", "android.permission.INTERNET"),
            emptyList(),
            emptyList(),
        ),
    )

    @Test
    fun playStoreAppIsSafe() = assertTrue(
        ApkRisk.dangerousReasons(
            "com.android.vending",
            listOf("android.permission.RECEIVE_SMS"),
            emptyList(),
            emptyList(),
        ).isEmpty(),
    )

    @Test
    fun accessibilityAndAdminAreFlagged() = assertEquals(
        listOf("trợ năng", "quản trị thiết bị"),
        ApkRisk.dangerousReasons(
            "com.android.chrome",
            emptyList(),
            listOf("android.permission.BIND_ACCESSIBILITY_SERVICE"),
            listOf("android.permission.BIND_DEVICE_ADMIN"),
        ),
    )

    @Test
    fun harmlessSideloadIsSafe() = assertTrue(
        ApkRisk.dangerousReasons(
            null,
            listOf("android.permission.INTERNET"),
            emptyList(),
            emptyList(),
        ).isEmpty(),
    )

    @Test
    fun disabledApkCheckReturnsNoReasons() = assertTrue(
        ApkRisk.dangerousReasons(
            null,
            listOf("android.permission.RECEIVE_SMS"),
            listOf("android.permission.BIND_ACCESSIBILITY_SERVICE"),
            listOf("android.permission.BIND_DEVICE_ADMIN"),
            enabled = false,
        ).isEmpty(),
    )
}
