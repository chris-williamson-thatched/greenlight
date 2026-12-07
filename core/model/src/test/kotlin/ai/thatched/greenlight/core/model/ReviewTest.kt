package ai.thatched.greenlight.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewTest {
    private val asset = AssetInfo("Chair", "/x/Chair.glb", 10, "ab", GlbMetadata(null, null, "CC0", 1, 1, 1, emptyList(), emptyList()))

    @Test fun stampsOnceOnly() {
        val r = Review(asset)
        assertTrue(r.stamp(Verdict.Greenlit, 1))
        assertFalse(r.stamp(Verdict.Rejected, 2))
        assertEquals(ReviewStatus.Stamped(Verdict.Greenlit, 1), r.status)
    }

    @Test fun keepsNotesAndMeasurements() {
        val r = Review(asset)
        r.addNote(ReviewNote("leg", Point3(0f, 1f, 2f), "clash", NoteSource.Typed))
        r.addMeasurement(Measurement("leg", 41.5f))
        assertEquals(1, r.notes.size)
        assertEquals("(0.000, 1.000, 2.000)", r.notes[0].point.toString())
        assertEquals(41.5f, r.measurements[0].centimetres)
    }
}
