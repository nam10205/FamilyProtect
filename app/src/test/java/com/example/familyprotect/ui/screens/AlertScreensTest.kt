package com.example.familyprotect.ui.screens

import com.example.familyprotect.ui.CallSource
import com.example.familyprotect.ui.TileTone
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

    @Test
    fun dontPaySubtitleHonorsContactAndDemoFallback() {
        assertEquals(
            "Minh sẽ gọi lại ngay. Số 0283 456 7890 đã bị chặn trong 24 giờ.",
            dontPaySubtitle(phone = null, firstContactName = "Lan", vi = true),
        )
        assertEquals(
            "Đã gọi cho Lan. Số 02834567890 đã bị chặn trong 24 giờ.",
            dontPaySubtitle(phone = "02834567890", firstContactName = "Lan", vi = true),
        )
        assertEquals(
            "Số 02834567890 đã bị chặn trong 24 giờ.",
            dontPaySubtitle(phone = "02834567890", firstContactName = null, vi = true),
        )
        assertEquals(
            "02834567890 is blocked for 24 hours.",
            dontPaySubtitle(phone = "02834567890", firstContactName = "", vi = false),
        )
    }

    @Test
    fun alertNotificationCopyChecksPairingStatus() {
        val linkUnpaired = linkBlockedRowState(isReal = true, paired = false, childName = "Lan", vi = true)
        assertEquals("Chưa kết nối với người thân nên chưa gửi được cảnh báo", linkUnpaired.text)
        assertEquals(TileTone.Warn, linkUnpaired.tone)

        val linkPaired = linkBlockedRowState(isReal = true, paired = true, childName = "Lan", vi = true)
        assertEquals("Đã báo cho Lan qua Telegram", linkPaired.text)
        assertEquals(TileTone.Info, linkPaired.tone)

        val linkDemo = linkBlockedRowState(isReal = false, paired = false, childName = "Lan", vi = true)
        assertEquals("Đã gửi thông báo cho Minh lúc 09:12", linkDemo.text)

        assertEquals(
            "Chưa kết nối với người thân nên chưa gửi được cảnh báo. Không mở ứng dụng này trước khi gỡ cài đặt.",
            apkAlertNote(isReal = true, paired = false, childName = "Lan", vi = true),
        )
        assertEquals(
            "Đã báo cho Lan qua Telegram. Không mở ứng dụng này trước khi gỡ cài đặt.",
            apkAlertNote(isReal = true, paired = true, childName = "Lan", vi = true),
        )

        assertEquals(
            "Chưa kết nối với người thân nên chưa gửi được cảnh báo. Ứng dụng không thể tự ngắt cuộc gọi Zalo, vui lòng thực hiện:",
            zaloAlertBody(isReal = true, paired = false, childName = "Lan", vi = true),
        )
        assertEquals(
            "Đã báo cho Lan qua Telegram. Ứng dụng không thể tự ngắt cuộc gọi Zalo, vui lòng thực hiện:",
            zaloAlertBody(isReal = true, paired = true, childName = "Lan", vi = true),
        )
    }

    @Test
    fun lostMoneyNoteCoversReportedAndPairingStates() {
        assertEquals(
            "Giữ lại tin nhắn, số điện thoại và biên lai chuyển khoản làm bằng chứng.",
            lostMoneyNote(reported = false, paired = true, firstContactName = "Lan", vi = true),
        )
        assertEquals(
            "Keep the messages, phone numbers and transfer receipts as evidence.",
            lostMoneyNote(reported = false, paired = false, firstContactName = "Lan", vi = false),
        )
        assertEquals(
            "Giữ lại tin nhắn, số điện thoại và biên lai chuyển khoản làm bằng chứng. Đã báo cho Lan qua Telegram.",
            lostMoneyNote(reported = true, paired = true, firstContactName = "Lan", vi = true),
        )
        assertEquals(
            "Keep the messages, phone numbers and transfer receipts as evidence. Notified Lan on Telegram.",
            lostMoneyNote(reported = true, paired = true, firstContactName = "Lan", vi = false),
        )
        assertEquals(
            "Giữ lại tin nhắn, số điện thoại và biên lai chuyển khoản làm bằng chứng. Chưa kết nối với người thân nên chưa gửi được cảnh báo.",
            lostMoneyNote(reported = true, paired = false, firstContactName = "Lan", vi = true),
        )
        assertEquals(
            "Keep the messages, phone numbers and transfer receipts as evidence. Not connected to family, so the alert was not sent.",
            lostMoneyNote(reported = true, paired = false, firstContactName = "Lan", vi = false),
        )
    }

    @Test
    fun callingDoneLinesReflectPairingInRealMode() {
        assertEquals(
            listOf(
                "Đã ngắt cuộc gọi từ số lạ",
                "Chưa kết nối với người thân nên chưa gửi được cảnh báo",
                "Đã chặn số này trong 24 giờ",
            ),
            callingDoneLines(
                demoMode = false,
                callSource = CallSource.Call,
                paired = false,
                firstName = "Lan",
                callerPhoneArg = "02834567890",
                vi = true,
            ),
        )
        assertEquals(
            listOf(
                "Đã ngắt cuộc gọi từ số lạ",
                "Đã báo cho Lan qua Telegram: số 02834567890",
                "Đã chặn số này trong 24 giờ",
            ),
            callingDoneLines(
                demoMode = false,
                callSource = CallSource.Call,
                paired = true,
                firstName = "Lan",
                callerPhoneArg = "02834567890",
                vi = true,
            ),
        )
    }

    @Test
    fun apkScreenHeaderShowsFakeAppWarningWhenFakeArgPresent() {
        val (titleVi, bodyVi) = apkScreenHeader(
            appName = "VNeID",
            pkg = "com.fake.vneid",
            fake = "VNeID",
            vi = true,
        )
        assertEquals("Ứng dụng giả mạo VNeID", titleVi)
        assertEquals("VNeID\nKhông phải bản chính thức của VNeID", bodyVi)

        val (titleEn, bodyEn) = apkScreenHeader(
            appName = "VNeID",
            pkg = "com.fake.vneid",
            fake = "VNeID",
            vi = false,
        )
        assertEquals("Fake VNeID app", titleEn)
        assertEquals("VNeID\nNot the official VNeID app", bodyEn)

        val (plainTitle, plainBody) = apkScreenHeader(
            appName = "App Lạ",
            pkg = "com.unknown.app",
            fake = null,
            vi = true,
        )
        assertEquals("Ứng dụng nguy hiểm", plainTitle)
        assertEquals("App Lạ\ncom.unknown.app · Không phải CH Play", plainBody)
    }

    @Test
    fun fakeFriendBodyMentionsBothNamesInBothLanguages() {
        assertEquals(
            "Tài khoản tên Minh Nguyễn vừa gửi lời mời kết bạn trên Zalo. Tên này giống Minh trong danh bạ người thân. Kẻ gian hay lập tài khoản mới trùng tên người nhà để hỏi vay tiền.",
            fakeFriendBody(name = "Minh Nguyễn", contact = "Minh", vi = true),
        )
        assertEquals(
            "An account named Minh Nguyễn just sent you a friend request on Zalo. This name looks like Minh in your family contacts. Scammers often make new accounts with a relative's name to ask for money.",
            fakeFriendBody(name = "Minh Nguyễn", contact = "Minh", vi = false),
        )
        assertEquals(
            "Có tài khoản vừa gửi lời mời kết bạn trên Zalo với tên giống Minh trong danh bạ người thân. Kẻ gian hay lập tài khoản mới trùng tên người nhà để hỏi vay tiền.",
            fakeFriendBody(name = null, contact = "Minh", vi = true),
        )
    }
}
