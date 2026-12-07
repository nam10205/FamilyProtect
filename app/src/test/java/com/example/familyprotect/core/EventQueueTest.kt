package com.example.familyprotect.core

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EventQueueTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun keepsOrderAndSurvivesReload() {
        val f = tmp.newFile("q.json")
        val a = event(EventType.TEST, Severity.INFO, "a")
        val b = event(EventType.TEST, Severity.INFO, "b")
        EventQueue(f).apply {
            add(a)
            add(b)
        }
        val q = EventQueue(f)
        assertEquals(listOf(a.id, b.id), q.peekAll().map { it.id })
        q.remove(a.id)
        assertEquals(listOf(b.id), EventQueue(f).peekAll().map { it.id })
    }
}
