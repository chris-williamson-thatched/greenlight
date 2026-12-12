package ai.thatched.greenlight.core.data

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineReviewCacheTest {
    private val sha = Sha256.of("box".toByteArray())

    @Test
    fun replyReadsBackBySha() {
        val cache = OfflineReviewCache(Files.createTempDirectory("cache").toFile())
        assertNull(cache.get(sha))
        cache.put(sha, """{"defects":[]}""")
        assertEquals("""{"defects":[]}""", cache.get(sha))
        cache.put(sha, """{"defects":[1]}""")
        assertEquals("""{"defects":[1]}""", cache.get(sha))
    }

    @Test
    fun keyThatIsNotAShaIsIgnored() {
        val dir = Files.createTempDirectory("cache").toFile()
        val cache = OfflineReviewCache(dir)
        cache.put("../escape", "x")
        assertNull(cache.get("../escape"))
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test
    fun seedNeverOverwritesARealReply() {
        val cache = OfflineReviewCache(Files.createTempDirectory("cache").toFile())
        val sha = "b".repeat(64)
        assertEquals(true, cache.seed(sha, "{\"recorded\":1}"))
        cache.put(sha, "{\"live\":1}")
        assertEquals(false, cache.seed(sha, "{\"recorded\":2}"))
        assertEquals("{\"live\":1}", cache.get(sha))
    }
}
