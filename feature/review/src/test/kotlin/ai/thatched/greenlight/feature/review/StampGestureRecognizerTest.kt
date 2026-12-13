package ai.thatched.greenlight.feature.review

import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.GlbMetadata
import ai.thatched.greenlight.core.model.Review
import ai.thatched.greenlight.core.model.ReviewStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StampGestureRecognizerTest {
    private fun review() = Review(AssetInfo("A", "/a", 1, "x", GlbMetadata(null, null, null, 0, 0, 0, emptyList(), emptyList())))

    @Test fun burstsNeverStamp() {
        val r = review()
        val g = StampGestureRecognizer()
        var t = 0L
        repeat(20) { i ->
            g.press(t)
            g.tick(t + 100)
            g.release(t + 50 + i * 12) // all under 300 ms
            assertFalse(g.confirm(r, t + 400))
            t += 1000
        }
        assertEquals(ReviewStatus.Open, r.status)
    }

    @Test fun doubleTriggerAborts() {
        val r = review()
        val g = StampGestureRecognizer()
        g.press(0)
        g.press(40)
        assertEquals(StampGestureRecognizer.State.Idle, g.state)
        g.tick(700)
        g.release(700)
        assertFalse(g.confirm(r, 800))
        assertEquals(ReviewStatus.Open, r.status)
    }

    @Test fun duplicateDuringPendingIsRejected() {
        val r = review()
        val g = StampGestureRecognizer()
        g.press(0)
        g.release(650)
        assertTrue(g.state is StampGestureRecognizer.State.PendingStamp)
        val before = g.rejected
        g.press(700)
        assertEquals(before + 1, g.rejected)
        assertTrue(g.state is StampGestureRecognizer.State.PendingStamp)
        assertTrue(g.confirm(r, 800))
        assertFalse(g.confirm(r, 801))
        assertTrue(r.status is ReviewStatus.Stamped)
    }

    @Test fun deliberateHoldsStampEveryTime() {
        repeat(10) {
            val r = review()
            val g = StampGestureRecognizer()
            g.press(0)
            g.tick(300)
            g.tick(600)
            assertTrue(g.state is StampGestureRecognizer.State.PendingStamp)
            g.release(610)
            assertTrue(g.confirm(r, 900))
        }
    }

    @Test fun cancelAndReset() {
        val g = StampGestureRecognizer()
        g.press(0)
        g.cancel()
        assertEquals(StampGestureRecognizer.State.Idle, g.state)
        g.press(1)
        g.release(700)
        g.cancel()
        assertEquals(StampGestureRecognizer.State.Idle, g.state)
        g.press(2)
        g.press(3)
        g.reset()
        assertEquals(0, g.rejected)
    }

    @Test fun secondReviewStampFailsCas() {
        val r = review()
        r.stamp(ai.thatched.greenlight.core.model.Verdict.Rejected, 0)
        val g = StampGestureRecognizer()
        g.press(0)
        g.release(600)
        assertFalse(g.confirm(r, 700))
    }
}
