package com.example.familyprotect.shield

import com.example.familyprotect.core.FamilyContact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FriendRequestTest {
    private val fam = listOf(
        FamilyContact("Minh", "0901234567", "Con trai"),
        FamilyContact("Nguyễn Thị Lan", "0912345678", "Con gái"),
    )

    @Test
    fun parse_from_text() {
        assertEquals("Minh Nguyễn", FriendRequest.parseName("Zalo", "Minh Nguyễn đã gửi lời mời kết bạn"))
    }

    @Test
    fun parse_from_title() {
        assertEquals("Nguyen Thi Lan", FriendRequest.parseName("Nguyen Thi Lan", "Muốn kết bạn với bạn"))
    }

    @Test
    fun parse_english() {
        assertEquals("Lan", FriendRequest.parseName("Zalo", "Lan sent you a friend request"))
    }

    @Test
    fun parse_ignores_normal_message() {
        assertNull(FriendRequest.parseName("Minh", "Mẹ ơi con về muộn"))
    }

    @Test
    fun match_contains() {
        assertEquals("Minh", FriendRequest.matchFamily("Minh Nguyễn", fam)?.name)
    }

    @Test
    fun match_typo() {
        assertEquals("Nguyễn Thị Lan", FriendRequest.matchFamily("Nguyen Thi Lanh", fam)?.name)
    }

    @Test
    fun no_match() {
        assertNull(FriendRequest.matchFamily("Trần Hùng", fam))
    }

    @Test
    fun parse_ignores_marker_title_and_empty_name() {
        assertNull(FriendRequest.parseName("Zalo", "Đã gửi lời mời kết bạn"))
        assertEquals("Minh Nguyễn", FriendRequest.parseName("Lời mời kết bạn", "Minh Nguyễn muốn kết bạn"))
        assertEquals("Minh", FriendRequest.parseName("Zalo", "Minh wants to be friends"))
        assertEquals("Minh", FriendRequest.parseName("Zalo", "Minh friend request"))
        assertNull(FriendRequest.parseName("", ""))
        assertNull(FriendRequest.parseName("Zalo", "..."))
        assertTrue(FriendRequest.MARKERS.isNotEmpty())
    }

    @Test
    fun chat_message_mentioning_request_is_not_a_request() {
        assertNull(FriendRequest.parseName("Minh", "Con gửi lời mời kết bạn cho mẹ rồi đấy"))
    }
}
