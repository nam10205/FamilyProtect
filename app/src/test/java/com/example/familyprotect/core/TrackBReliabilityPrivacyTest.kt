package com.example.familyprotect.core

import android.content.SharedPreferences
import com.example.familyprotect.ui.AppState
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackBReliabilityPrivacyTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @After
    fun tearDown() {
        SupportOutbox.clear()
        SupportRequestStore.clearAll()
        EventBus.reset()
    }

    @Test
    fun disablingSharingWhileOfflineBlocksAndClearsOutboxUntilConsentSynced() = runTest {
        var now = 10_000L
        FamilyStore.init(tmp.newFile("fam_b.json")) { now }
        FamilyStore.paired = true
        SupportRequestStore.init(tmp.newFile("req_b.json")) { now }
        SupportRequestStore.clearAll()
        SupportOutbox.init(tmp.newFile("out_b.json"))

        // Enqueue an item while offline
        val queued = SupportRequestRepository.submit(
            context = null,
            recipientName = "Minh",
            recipientRelation = "Con trai",
            situation = "Kiem tra",
            reasons = listOf("Chuyen gap"),
            nowMs = now,
            createRemote = { _, _, _, _, _ -> null },
            scheduleWorker = {},
        )
        assertEquals(RequestStatus.QUEUED, queued.status)
        assertEquals(1, SupportOutbox.peekAll().size)

        // User toggles help request sharing OFF while offline
        FamilyStore.shareHelpRequestsEnabled = false
        assertTrue(FamilyStore.consentSyncPending)
        assertTrue(FamilyStore.consentVersion >= 1L)
        assertTrue(SupportOutbox.peekAll().isEmpty())

        // Even turning it back ON while still offline keeps consentSyncPending = true until synced
        FamilyStore.shareHelpRequestsEnabled = true
        assertTrue(FamilyStore.consentSyncPending)
        assertFalse(
            PrivacyPolicyEngine.canSendSupportRequest(
                paired = true,
                shareHelpRequestsEnabled = true,
                pendingServerRevoke = false,
                consentSyncPending = FamilyStore.consentSyncPending,
            ),
        )

        // Attempting drainOutbox while syncConsentRemote fails aborts cleanly without sending
        var networkCreateCalled = false
        val stillPending = SupportRequestRepository.drainOutbox(
            nowMs = now + 40_000L,
            syncConsentRemote = { _, _, _ -> null },
            createRemote = { _, _, _, _, _ ->
                networkCreateCalled = true
                null
            },
        )
        assertTrue(stillPending)
        assertFalse(networkCreateCalled)
        assertTrue(FamilyStore.consentSyncPending)

        // When back online, syncConsentRemote clears consentSyncPending atomically
        var syncedVersion: Long = -1L
        SupportRequestRepository.drainOutbox(
            nowMs = now + 80_000L,
            syncConsentRemote = { sa, sh, cv ->
                syncedVersion = cv
                ConsentDto(consentVersion = cv, shareAlertsEnabled = sa, shareHelpRequestsEnabled = sh, accepted = true)
            },
        )
        assertEquals(FamilyStore.consentVersion, syncedVersion)
        assertFalse(FamilyStore.consentSyncPending)
    }

    @Test
    fun localHistoryClearDoesNotResurrectServerRequestsOnSync() = runTest {
        var clockMs = 100_000L
        FamilyStore.init(tmp.newFile("fam_hist.json")) { clockMs }
        FamilyStore.paired = true
        SupportRequestStore.init(tmp.newFile("req_hist.json")) { clockMs }
        SupportRequestStore.clearAll()
        SupportOutbox.init(tmp.newFile("out_hist.json"))

        val oldReq = SupportRequestStore.createAndSend(
            recipientName = "Minh",
            recipientRelation = "Con trai",
            situation = "Can xem tin cu",
            reasons = emptyList(),
            initialStatus = RequestStatus.SENT,
        )
        assertEquals(1, SupportRequestStore.requests.value.size)

        clockMs = 120_000L
        SupportRequestStore.clearLocalHistory()
        assertTrue(SupportRequestStore.requests.value.isEmpty())

        // Server returns old request (same ID & earlier timestamp) + brand new request created AFTER clear
        val syncedOk = SupportRequestRepository.syncFromBackend {
            listOf(
                SupportRequestDto(
                    id = oldReq.id,
                    idempotencyKey = oldReq.idempotencyKey,
                    recipientName = "Minh",
                    situation = "Can xem tin cu",
                    reasons = emptyList(),
                    status = "ACKNOWLEDGED",
                    createdAt = 100_000L,
                    expiresAt = 700_000L,
                ),
                SupportRequestDto(
                    id = "srv-after-clear",
                    idempotencyKey = "k-after",
                    recipientName = "Minh",
                    situation = "Tin moi sau khi xoa",
                    reasons = emptyList(),
                    status = "SENT",
                    createdAt = 130_000L,
                    expiresAt = 730_000L,
                ),
            )
        }
        assertTrue(syncedOk)
        val afterSyncIds = SupportRequestStore.requests.value.map { it.id }
        assertFalse(oldReq.id in afterSyncIds)
        assertTrue("srv-after-clear" in afterSyncIds)
    }

    @Test
    fun trustedContactDialUseCaseEnforcesLatestSnapshotAndRejectsStaleFallback() {
        FamilyStore.init(tmp.newFile("fam_dial.json"))
        SupportRequestStore.init(tmp.newFile("req_dial.json")) { 200_000L }
        SupportRequestStore.clearAll()

        val initial = FamilyContact(name = "Minh", phone = "0912345678", relation = "Con trai", id = "c-minh")
        FamilyStore.setContacts(listOf(initial))
        val storedInitial = FamilyStore.findContactById("c-minh")!!

        // 1. Unchanged -> Ready with normalized tel: URI
        val ready = TrustedContactDialUseCase.prepareDial(storedInitial)
        assertTrue(ready is TrustedContactDialUseCase.DialCheckResult.Ready)
        assertEquals("tel:0912345678", (ready as TrustedContactDialUseCase.DialCheckResult.Ready).dialUri)

        // 2. Phone updated in store behind screen's back -> Changed (NO fallback to old number)
        FamilyStore.setContacts(listOf(storedInitial.copy(phone = "0988777666")))
        val changed = TrustedContactDialUseCase.prepareDial(storedInitial)
        assertTrue(changed is TrustedContactDialUseCase.DialCheckResult.Changed)
        val ch = changed as TrustedContactDialUseCase.DialCheckResult.Changed
        assertEquals("0988777666", ch.latest.phone)
        assertTrue(ch.latest.version > storedInitial.version)

        // 3. Contact removed -> Missing
        FamilyStore.setContacts(emptyList())
        val missing = TrustedContactDialUseCase.prepareDial(storedInitial)
        assertTrue(missing is TrustedContactDialUseCase.DialCheckResult.Missing)
    }

    @Test
    fun pendingShareExpiresAfterTtlAndClearsExplicitly() {
        val prefs = InMemoryPrefs()
        val appState = AppState(prefs)
        appState.savePendingShare(
            mapOf("mode" to "text", "prefill" to "Tin nhan nghi lua dao"),
            nowMs = 1_000_000L,
        )
        // Within TTL -> returns payload and clears storage
        val restored = appState.consumePendingShare(nowMs = 1_000_000L + 60_000L)
        assertNotNull(restored)
        assertEquals("Tin nhan nghi lua dao", restored?.get("prefill"))
        assertNull(appState.consumePendingShare(nowMs = 1_000_000L + 61_000L))

        // Past 10-minute TTL -> evicted and returns null
        appState.savePendingShare(
            mapOf("mode" to "text", "prefill" to "Tin cu het han"),
            nowMs = 2_000_000L,
        )
        assertNull(appState.consumePendingShare(nowMs = 2_000_000L + AppState.PENDING_SHARE_TTL_MS + 1L))
    }

    private class InMemoryPrefs : SharedPreferences {
        private val map = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map
        override fun getString(key: String?, defValue: String?) = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String?, defValue: Int) = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long) = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float) = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean) = map[key] as? Boolean ?: defValue
        override fun contains(key: String?) = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String?, value: String?) = apply { if (key != null) map[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = this
            override fun putInt(key: String?, value: Int) = apply { if (key != null) map[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) map[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) map[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) map[key] = value }
            override fun remove(key: String?) = apply { map.remove(key) }
            override fun clear() = apply { map.clear() }
            override fun commit() = true
            override fun apply() {}
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }
}
