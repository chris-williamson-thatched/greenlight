package ai.thatched.greenlight.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewAiTest {
    private val asset = AssetInfo("Chair", "/x/Chair.glb", 10, "ab", GlbMetadata(null, null, "CC0", 1, 1, 1, emptyList(), emptyList()))

    private fun ai() = AiReview(
        listOf(
            AiFinding("leg", "clips", "high", true, AiFindingState.Kept),
            AiFinding("arm", "thin", "low", false)
        ),
        "ok",
        "CC0",
        "test"
    )

    @Test fun noAiResultYet() {
        val r = Review(asset)
        assertNull(r.ai)
        assertTrue(r.aiFindings.isEmpty())
        assertFalse(r.keepAi(0))
        assertEquals(ReviewStatus.Open, r.status)
    }

    @Test fun setAiResetsEveryFindingToProposed() {
        val r = Review(asset)
        r.setAi(ai())
        assertEquals(2, r.aiFindings.size)
        assertTrue(r.aiFindings.all { it.state == AiFindingState.Proposed && it.aiGenerated })
        assertEquals("test", r.ai?.source)
    }

    @Test fun keepAiMovesOnlyTheChosenFinding() {
        val r = Review(asset)
        r.setAi(ai())
        assertTrue(r.keepAi(1))
        assertEquals(AiFindingState.Proposed, r.aiFindings[0].state)
        assertEquals(AiFindingState.Kept, r.aiFindings[1].state)
        assertFalse(r.keepAi(2))
        assertFalse(r.keepAi(-1))
    }

    @Test fun verdictLabels() {
        assertEquals("Changes requested", Verdict.ChangesRequested.label)
        assertEquals(3, Verdict.values().size)
    }
}
