package com.example.familyprotect.core

import android.content.SharedPreferences
import com.example.familyprotect.ui.AppState
import com.example.familyprotect.ui.Screen
import com.example.familyprotect.ui.screens.moveContactUpById
import com.example.familyprotect.ui.screens.removeContactById
import com.example.familyprotect.ui.screens.upsertContactById
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalCoreFlowPhase2Test {

    @Test
    fun familyStoreMigratesLegacyContactsMissingIdsAndPreservesLookupAcrossReorder() {
        val tempFile = File.createTempFile("family_phase2_", ".json").apply { deleteOnExit() }
        // Legacy format with no "id" field on FamilyContact entries
        tempFile.writeText(
            """
            {
              "contacts": [
                {"name": "Minh", "phone": "0912345678", "relation": "Con trai"},
                {"name": "Lan", "phone": "0987654321", "relation": "Con gái"}
              ],
              "paired": false
            }
            """.trimIndent(),
        )

        FamilyStore.init(tempFile)
        val migrated = FamilyStore.contacts.value
        assertEquals(2, migrated.size)
        assertTrue(migrated.all { it.id.isNotBlank() })
        assertNotEquals(migrated[0].id, migrated[1].id)

        val lanId = migrated[1].id
        val foundBefore = FamilyStore.findContactById(lanId)
        assertNotNull(foundBefore)
        assertEquals("Lan", foundBefore!!.name)

        // Move Lan to top via stable ID and confirm lookup & update stay anchored to ID
        val reordered = moveContactUpById(migrated, lanId)
        assertEquals(lanId, reordered[0].id)
        val edited = upsertContactById(reordered, FamilyContact("Lan (mới)", "0988000111", "Con gái", id = lanId))
        FamilyStore.setContacts(edited)

        val after = FamilyStore.findContactById(lanId)
        assertNotNull(after)
        assertEquals("Lan (mới)", after!!.name)
        assertEquals("0988000111", after.phone)

        val removed = removeContactById(FamilyStore.contacts.value, lanId)
        FamilyStore.setContacts(removed)
        assertNull(FamilyStore.findContactById(lanId))
    }

    @Test
    fun pendingShareIntentSurvivesOnboardingAndProcessRecreationWithoutClobberingNormalHomeNav() {
        val prefs = Phase2FakePrefs()
        val firstProcess = AppState(prefs)
        assertEquals(Screen.Consent, firstProcess.screen)

        // User shares suspicious text from Zalo/Messages during initial Consent step
        val sharedArgs = mapOf(
            "mode" to "text",
            "prefill" to "Con đây bố ơi chuyển gấp 5tr",
            "shared" to "1",
        )
        firstProcess.handleIncomingTarget(Screen.Check, sharedArgs)

        // Stays on Consent while persisting pending share safely
        assertEquals(Screen.Consent, firstProcess.screen)
        assertTrue(firstProcess.hasPendingShare)

        // Simulate Activity/process recreation after agreeing and reaching Permissions
        firstProcess.agree()
        assertEquals(Screen.Permissions, firstProcess.screen)
        assertTrue(firstProcess.hasPendingShare)

        val recreatedState = AppState(prefs)
        assertTrue(recreatedState.hasPendingShare)

        // Completing Permissions / tapping Home opens Check directly with shared content
        recreatedState.go(Screen.Home)
        assertEquals(Screen.Check, recreatedState.screen)
        assertEquals("Con đây bố ơi chuyển gấp 5tr", recreatedState.args["prefill"])
        assertEquals("text", recreatedState.args["mode"])
        assertEquals("1", recreatedState.args["shared"])
        assertFalse(recreatedState.hasPendingShare)

        // Normal Home navigation afterwards still clears args as expected
        recreatedState.go(Screen.Home)
        assertEquals(Screen.Home, recreatedState.screen)
        assertTrue(recreatedState.args.isEmpty())
    }

    private class Phase2FakePrefs : SharedPreferences {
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
