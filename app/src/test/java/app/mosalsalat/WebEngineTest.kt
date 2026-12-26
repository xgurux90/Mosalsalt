package app.mosalsalat

import app.mosalsalat.ui.player.WebEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Issue #56: a TV froze at start because the web engine was loaded on the main thread. */
class WebEngineTest {
    @Test fun loadsOffTheCallersThread() = runBlocking {
        var loadedOn: Thread? = null
        val engine = WebEngine { loadedOn = Thread.currentThread() }
        engine.load()
        assertNotEquals(Thread.currentThread(), loadedOn)
        assertTrue(engine.state(), engine.state().startsWith("ready"))
    }

    @Test fun theCallersThreadStaysFreeWhileItLoads() = runBlocking {
        val go = java.util.concurrent.CountDownLatch(1)
        val engine = WebEngine { go.await(10, java.util.concurrent.TimeUnit.SECONDS) }
        val loading = async { engine.load() }
        while (!engine.state().startsWith("loading")) kotlinx.coroutines.delay(5)   // this thread still runs
        assertTrue(loading.isActive)
        go.countDown()
        loading.await()
    }

    @Test fun loadsOnceAndEveryoneWaitsForIt() = runBlocking {
        val times = AtomicInteger()
        val engine = WebEngine { Thread.sleep(50); times.incrementAndGet() }
        List(4) { async { engine.load(); times.get() } }.awaitAll().forEach { assertEquals(1, it) }
    }

    @Test fun aFailureIsNotACrash() = runBlocking {
        val engine = WebEngine { throw UnsatisfiedLinkError("no web view") }
        engine.load()
        assertEquals("failed: UnsatisfiedLinkError", engine.state())
    }
}
