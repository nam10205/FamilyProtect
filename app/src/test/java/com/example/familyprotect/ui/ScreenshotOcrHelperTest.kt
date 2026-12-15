package com.example.familyprotect.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenshotOcrHelperTest {

    @Test
    fun stripsStatusBarClutterAndRejoinsWrappedUrls() {
        val raw = """
            09:41
            5G
            92%
            VCB thong bao: xac thuc tai:
            https://vcb-xacthuc.xyz/
            update-v2.apk
            Cam on quy khach
        """.trimIndent()

        val cleaned = cleanOcrText(raw)
        val expected = """
            VCB thong bao: xac thuc tai:
            https://vcb-xacthuc.xyz/update-v2.apk
            Cam on quy khach
        """.trimIndent()

        assertEquals(expected, cleaned)
    }
}
