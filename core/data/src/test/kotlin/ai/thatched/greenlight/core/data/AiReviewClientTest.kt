package ai.thatched.greenlight.core.data

import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class AiReviewClientTest {
    private val reply = """{"defects":[{"part":"Lid","issue":"gap","severity":"high","partKnown":true}],""" +
        """"scale":"ok","licence":"CC0"}"""

    /** Encodes the request (needs the serialization plugin), posts it, then serves the cached reply offline. */
    @Test
    fun postsRequestThenServesCacheOffline() {
        var seen = ""
        val server = ServerSocket(0)
        val worker = thread {
            server.accept().use { sock ->
                val inp = sock.getInputStream().bufferedReader()
                var length = 0
                while (true) {
                    val line = inp.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.lowercase().startsWith("content-length:")) length = line.substringAfter(':').trim().toInt()
                }
                val body = CharArray(length)
                var n = 0
                while (n < length) n += inp.read(body, n, length - n)
                seen = body.concatToString()
                val out = reply.toByteArray()
                sock.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Length: ${out.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(out)
                    flush()
                }
            }
        }
        try {
            val cache = OfflineReviewCache(Files.createTempDirectory("ai").toFile())
            val client = AiReviewClient("http://127.0.0.1:${server.localPort}/review", cache)
            val glb = glb("""{"asset":{"version":"2.0"},"nodes":[{"name":"Lid"}]}""")
            val online = client.review("Box.glb", glb, listOf("width" to 20f))
            assertNull(client.lastError)
            assertEquals("online", online?.source)
            assertTrue(seen, seen.contains("\"parts\":[\"Lid\"]") && seen.contains("\"metres\":0.2"))
            val offline = client.review("Box.glb", glb, emptyList(), offline = true)
            assertEquals("cache", offline?.source)
            assertEquals("Lid", offline?.findings?.single()?.part)
        } finally {
            server.close()
            worker.join(2000)
        }
    }

    private fun glb(json: String): ByteArray {
        val body = json.toByteArray()
        val buf = ByteBuffer.allocate(20 + body.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x46546C67).putInt(2).putInt(20 + body.size).putInt(body.size).putInt(0x4E4F534A).put(body)
        return buf.array()
    }
}
