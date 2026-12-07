package com.example.familyprotect.core

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BackendTest {
    private val server = MockWebServer()

    @Before
    fun setUp() {
        server.start()
        Backend.baseUrl = server.url("/").toString().trimEnd('/')
        Backend.deviceId = { "dev-1" }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun sendEventPostsJsonWithDeviceHeader() = runTest {
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        assertTrue(Backend.sendEvent(event(EventType.TEST, Severity.INFO, "Thử")))
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/events", req.path)
        assertEquals("dev-1", req.getHeader("X-Device-Id"))
        assertTrue(req.body.readUtf8().contains("\"type\":\"TEST\""))
    }

    @Test
    fun serverErrorReturnsFalse() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        assertFalse(Backend.sendEvent(event(EventType.TEST, Severity.INFO, "Thử")))
    }

    @Test
    fun checkUrlPostsUrlAndParsesVerdict() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"finalUrl":"https://vneid-gov.com/login","domain":"vneid-gov.com","blocked":true,"reason":"blocklist"}"""
            )
        )
        val v = Backend.checkUrl("https://bit.ly/x")
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/check-url", req.path)
        assertEquals("dev-1", req.getHeader("X-Device-Id"))
        assertEquals("""{"url":"https://bit.ly/x"}""", req.body.readUtf8())
        assertEquals(
            UrlVerdict(
                finalUrl = "https://vneid-gov.com/login",
                domain = "vneid-gov.com",
                blocked = true,
                reason = "blocklist",
            ),
            v,
        )
    }

    @Test
    fun checkUrlFailureIsUnknownNotCrash() = runTest {
        server.enqueue(MockResponse().setResponseCode(502))
        val v = Backend.checkUrl("https://bit.ly/x")
        assertFalse(v.blocked)
        assertEquals("https://bit.ly/x", v.finalUrl)
        assertEquals("bit.ly", v.domain)
        assertNull(v.reason)
    }

    @Test
    fun pairPostsCodeAndParsesOk() = runTest {
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        assertTrue(Backend.pair("123456"))
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/pair", req.path)
        assertEquals("dev-1", req.getHeader("X-Device-Id"))
        assertEquals("""{"code":"123456"}""", req.body.readUtf8())
    }

    @Test
    fun pairErrorReturnsFalse() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        assertFalse(Backend.pair("123456"))
    }

    @Test
    fun heartbeatPostsEmptyJsonAndParsesOk() = runTest {
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        assertTrue(Backend.heartbeat())
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/heartbeat", req.path)
        assertEquals("dev-1", req.getHeader("X-Device-Id"))
        assertEquals("{}", req.body.readUtf8())
    }

    @Test
    fun heartbeatErrorReturnsFalse() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        assertFalse(Backend.heartbeat())
    }

    @Test
    fun pairStatusGetsAndParsesBody() = runTest {
        server.enqueue(MockResponse().setBody("""{"paired":true,"childName":"Lan"}"""))
        val status = Backend.pairStatus()
        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/pair/status", req.path)
        assertEquals("dev-1", req.getHeader("X-Device-Id"))
        assertEquals(PairStatus(paired = true, childName = "Lan"), status)
    }

    @Test
    fun pairStatusErrorReturnsDefault() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        val status = Backend.pairStatus()
        assertEquals(PairStatus(paired = false, childName = null), status)
    }

    @Test
    fun blocklistGetsSinceQueryAndParsesDelta() = runTest {
        server.enqueue(
            MockResponse().setBody("""{"version":3,"add":["bad.com"],"remove":["old.com"]}""")
        )
        val delta = Backend.blocklist(since = 2)
        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/blocklist?since=2", req.path)
        assertEquals("dev-1", req.getHeader("X-Device-Id"))
        assertEquals(BlocklistDelta(version = 3, add = listOf("bad.com"), remove = listOf("old.com")), delta)
    }

    @Test
    fun blocklistErrorReturnsDefault() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))
        val delta = Backend.blocklist(since = 7)
        assertEquals(BlocklistDelta(version = 7, add = emptyList(), remove = emptyList()), delta)
    }
}
