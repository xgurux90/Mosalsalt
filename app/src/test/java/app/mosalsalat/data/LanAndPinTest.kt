package app.mosalsalat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

class LanAndPinTest {
    /** The phone's plain-socket request reaches a TV-like server and reads its answer (Arabic text too). */
    @Test fun lanRequestRoundTrip() {
        ServerSocket(0).use { server ->
            var seen = ""
            val tv = thread {
                server.accept().use { s ->
                    val input = s.getInputStream().bufferedReader(Charsets.UTF_8)
                    val head = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val length = head.first { it.startsWith("Content-Length:") }.substringAfter(':').trim().toInt()
                    val body = CharArray(length).also { input.read(it) }
                    seen = head.first() + "|" + head.first { it.startsWith("X-Sync-Code:") } + "|" + String(body)
                    val answer = "\"مسلسلات\"".toByteArray(Charsets.UTF_8)
                    s.getOutputStream().apply {
                        write("HTTP/1.1 200 X\r\nContent-Length: ${answer.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(answer)
                        flush()
                    }
                }
            }
            val resp = lanRequest(FoundTv("id", "TV", "127.0.0.1", server.localPort), "POST", "/remote", "123456", "\"toggle\"")
            tv.join(5_000)
            assertTrue(resp.ok)
            assertEquals("\"مسلسلات\"", resp.body)
            assertEquals("POST /remote HTTP/1.1|X-Sync-Code: 123456|\"toggle\"", seen)
        }
    }

    @Test fun lanRequestWrongCode() {
        ServerSocket(0).use { server ->
            val tv = thread {
                server.accept().use { s ->
                    s.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine() }.takeWhile { it.isNotEmpty() }.toList() }
                    s.getOutputStream().write("HTTP/1.1 403 X\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            }
            val resp = lanRequest(FoundTv("id", "TV", "127.0.0.1", server.localPort), "GET", "/hello", "000000")
            tv.join(5_000)
            assertFalse(resp.ok)
            assertEquals(403, resp.code)
        }
    }

    /** The PIN is never kept as itself; the same PIN with another salt gives another hash. */
    @Test fun pinHash() {
        val salt = ParentPin.newSalt()
        val h = ParentPin.hash("1234", salt)
        assertEquals(h, ParentPin.hash("1234", salt))
        assertNotEquals(h, ParentPin.hash("1235", salt))
        assertNotEquals(h, ParentPin.hash("1234", ParentPin.newSalt()))
        assertEquals(64, h.length)
    }
}
