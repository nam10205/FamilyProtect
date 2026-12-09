package com.example.familyprotect.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkRiskTest {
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
