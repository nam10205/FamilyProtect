package com.example.familyprotect.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class EventBusTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @After
    fun tearDown() {
        EventBus.reset()
    }

    @Test
    fun reportBeforeInitDoesNotCrash() {
        EventBus.reset()
        EventBus.report(event(EventType.TEST, Severity.INFO, "Chưa init"))
        assertEquals(emptyList<Event>(), EventBus.events.value)
    }

    @Test
    fun reportCapsAt500NewestFirstAndPersists() {
        val f = tmp.newFile("events.json")
        val sent = mutableListOf<String>()
        EventBus.init(f) { sent += it.id }

        repeat(505) { idx ->
            EventBus.report(event(EventType.TEST, Severity.INFO, "e$idx"))
        }

        val current = EventBus.events.value
        assertEquals(500, current.size)
        assertEquals("e504", current.first().title)
        assertEquals("e5", current.last().title)
        assertEquals(505, sent.size)

        EventBus.init(f) {}
        assertEquals(500, EventBus.events.value.size)
        assertEquals("e504", EventBus.events.value.first().title)
    }

    @Test
    fun reportIsThreadSafeAcrossThreads() {
        val f = tmp.newFile("events.json")
        val sentCount = java.util.concurrent.atomic.AtomicInteger(0)
        EventBus.init(f) { sentCount.incrementAndGet() }

        val threads = 8
        val perThread = 25
        val latch = CountDownLatch(threads)
        repeat(threads) { t ->
            thread {
                try {
                    repeat(perThread) { i ->
                        EventBus.report(event(EventType.TEST, Severity.INFO, "t$t-$i"))
                    }
                } finally {
                    latch.countDown()
                }
            }
        }
        latch.await(10, TimeUnit.SECONDS)

        assertEquals(threads * perThread, EventBus.events.value.size)
        assertEquals(threads * perThread, sentCount.get())
    }
}
