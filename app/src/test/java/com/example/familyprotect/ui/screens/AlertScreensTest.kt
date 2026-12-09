package com.example.familyprotect.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class AlertScreensTest {
    @Test
    fun selectsSmsAndOverlayRowsInOrder() {
        val rows = selectApkPermissionRows("SMS,hiển thị đè")
        assertEquals(listOf("SMS", "hiển thị đè"), rows.map { it.reason })
        assertEquals(
            listOf("Đọc tin nhắn SMS", "Hiển thị trên ứng dụng khác"),
            rows.map { it.titleVi },
        )
    }

    @Test
    fun fallsBackToThreeDefaultRowsWhenReasonsMissing() {
        val rows = selectApkPermissionRows(null)
        assertEquals(listOf("SMS", "hiển thị đè", "trợ năng"), rows.map { it.reason })
    }

    @Test
    fun selectsDeviceAdminRow() {
        val rows = selectApkPermissionRows("quản trị thiết bị")
        assertEquals(listOf("quản trị thiết bị"), rows.map { it.reason })
        assertEquals("Quản trị thiết bị", rows.single().titleVi)
        assertEquals("Có thể khoá máy, khó gỡ cài đặt", rows.single().subVi)
    }
}
