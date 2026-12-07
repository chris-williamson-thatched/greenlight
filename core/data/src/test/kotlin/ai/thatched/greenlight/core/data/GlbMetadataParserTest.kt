package ai.thatched.greenlight.core.data

import ai.thatched.greenlight.core.testing.Fixtures
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlbMetadataParserTest {
    @Test
    fun stressFixtureMatchesTricount() {
        val m = GlbMetadataParser.parse(Fixtures.stress50k.readBytes())
        assertEquals(49_936L, m.triangleCount)
        assertEquals(5, m.meshCount)
        assertEquals(5, m.nodeCount)
        assertTrue(m.isDraco)
        assertTrue(m.isQuantized)
        assertFalse(m.isMeshopt)
        assertEquals("glTF-Transform v4.5.1", m.generator)
    }

    @Test
    fun cubeFixture() {
        val m = GlbMetadataParser.parse(Fixtures.cube1m.readBytes())
        assertEquals(12L, m.triangleCount)
        assertEquals(emptyList<String>(), m.extensionsUsed)
        assertNull(m.licence)
    }

    @Test
    fun skipsNonTriangleAndUsesPositionWhenNoIndices() {
        val json =
            """
            {"asset":{"version":"2.0","copyright":"(c) Someone","extras":{"license":"CC-BY-4.0"}},
             "accessors":[{"count":9},{"count":30},{"count":6}],
             "meshes":[{"primitives":[{"attributes":{"POSITION":0}},{"attributes":{"POSITION":0},"indices":1,"mode":1},
                                      {"attributes":{"POSITION":0},"indices":2,"mode":4}]}]}
            """.trimIndent()
        val m = GlbMetadataParser.parseJson(json)
        assertEquals(5L, m.triangleCount)
        assertEquals("CC-BY-4.0", m.licence)
        assertEquals("(c) Someone", m.copyright)
        assertEquals(0, m.nodeCount)
    }

    @Test
    fun licenceFallsBackToCopyright() {
        val m = GlbMetadataParser.parseJson("""{"asset":{"version":"2.0","copyright":"CC0"}}""")
        assertEquals("CC0", m.licence)
        assertEquals(0L, m.triangleCount)
    }

    @Test
    fun roundTripsJsonChunk() {
        val text = """{"asset":{"version":"2.0"}}"""
        assertEquals(text, GlbMetadataParser.jsonChunk(glb(text)))
    }

    @Test(expected = GlbMetadataParser.InvalidGlbException::class)
    fun rejectsShortFile() {
        GlbMetadataParser.parse(ByteArray(4))
    }

    @Test(expected = GlbMetadataParser.InvalidGlbException::class)
    fun rejectsBadMagic() {
        GlbMetadataParser.parse(glb("{}").also { it[0] = 0 })
    }

    @Test(expected = GlbMetadataParser.InvalidGlbException::class)
    fun rejectsVersion1() {
        GlbMetadataParser.parse(glb("{}").also { it[4] = 1 })
    }

    @Test(expected = GlbMetadataParser.InvalidGlbException::class)
    fun rejectsNonJsonFirstChunk() {
        GlbMetadataParser.parse(glb("{}").also { it[16] = 'B'.code.toByte() })
    }

    @Test(expected = GlbMetadataParser.InvalidGlbException::class)
    fun rejectsOverrunningChunk() {
        GlbMetadataParser.parse(glb("{}").also { it[12] = 100 })
    }

    private fun glb(json: String): ByteArray {
        val body = json.toByteArray()
        val buf = ByteBuffer.allocate(20 + body.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x46546C67).putInt(2).putInt(20 + body.size).putInt(body.size).putInt(0x4E4F534A).put(body)
        return buf.array()
    }
}
