package ai.thatched.greenlight.feature.report

import ai.thatched.greenlight.core.model.AiFinding
import ai.thatched.greenlight.core.model.AiFindingState
import ai.thatched.greenlight.core.model.AiReview
import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.GlbMetadata
import ai.thatched.greenlight.core.model.Measurement
import ai.thatched.greenlight.core.model.NoteSource
import ai.thatched.greenlight.core.model.Point3
import ai.thatched.greenlight.core.model.Review
import ai.thatched.greenlight.core.model.ReviewNote
import ai.thatched.greenlight.core.model.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildIssueMarkdownTest {
    private val asset = AssetInfo(
        "SheenChair",
        "/g/SheenChair.glb",
        4_300_000,
        "0123456789abcdef",
        GlbMetadata("Blender", "Wayfair", "CC-BY 4.0", 12_000, 4, 6, emptyList(), emptyList()),
        400,
        900
    )

    @Test fun issueCarriesEverySection() {
        val r = Review(asset)
        r.addNote(ReviewNote("leg.left", Point3(0.1f, 0.2f, 0.3f), "Leg pokes through seat", NoteSource.Voice))
        r.addNote(ReviewNote("cushion", Point3(0f, 0.4f, 0f), "fine", NoteSource.Typed, keep = false))
        r.addMeasurement(Measurement("seat height", 45.25f))
        r.stamp(Verdict.ChangesRequested, 10)
        val d = BuildIssueMarkdown.build(r)
        assertEquals("Changes requested: SheenChair (1 defect)", d.title)
        listOf(
            "| SheenChair |", "**Verdict:** Changes requested", "1. **leg.left** at (0.100, 0.200, 0.300)",
            "Leg pokes through seat", "- seat height: 45.3 cm", "[voice] leg.left", "[typed] cushion", "(not kept)",
            "Licence: CC-BY 4.0 (SheenChair, sha256 0123456789ab)"
        ).forEach { assertTrue(it, d.body.contains(it)) }
        assertEquals(listOf("review", "needs-work"), d.labels)
    }

    @Test fun onlyKeptAiFindingsExport() {
        val r = Review(asset)
        // Caller-supplied Kept is ignored: setAi always starts findings Proposed.
        r.setAi(
            AiReview(
                listOf(
                    AiFinding("Hinge_Left", "invented hinge", "high", partKnown = false, state = AiFindingState.Kept),
                    AiFinding("leg.left", "leg pokes through", "medium", partKnown = true)
                ),
                "plausible",
                "CC-BY 4.0",
                "online"
            )
        )
        assertFalse(BuildIssueMarkdown.build(r).body.contains("Hinge_Left"))
        assertFalse(r.keepAi(5))
        assertTrue(r.keepAi(1))
        val body = BuildIssueMarkdown.build(r).body
        assertTrue(body.contains("- [AI-generated, kept] **leg.left** (medium): leg pokes through"))
        assertFalse(body.contains("Hinge_Left"))
        assertFalse(body.contains("invented hinge"))
    }

    @Test fun emptyReviewSaysSo() {
        val d = BuildIssueMarkdown.build(Review(asset.copy(metadata = asset.metadata.copy(licence = null, copyright = null))))
        assertEquals("Not stamped: SheenChair", d.title)
        assertTrue(d.body.contains("None."))
        assertTrue(d.body.contains("Licence: unknown"))
    }

    @Test fun bundledGalleryFileGetsItsLicenceByHash() {
        val sha = "f0af2a2b102d28d540236306ae19f8fb36842df76bd38cf76f063f9bd2853399"
        val bare = asset.metadata.copy(licence = null, copyright = null)
        val d = BuildIssueMarkdown.build(Review(asset.copy(sha256 = sha, metadata = bare)))
        assertTrue(d.body, d.body.contains("Licence: CC0-1.0 (SheenChair, Eric Chadwick / Wayfair)"))
        // An edited copy (other hash) is not covered by the table.
        assertTrue(
            BuildIssueMarkdown.build(Review(asset.copy(sha256 = sha.replace('f', 'e'), metadata = bare))).body.contains("Licence: unknown")
        )
    }

    @Test fun greenlitLabel() {
        val r = Review(asset).apply { stamp(Verdict.Greenlit, 1) }
        assertEquals(listOf("review", "greenlit"), BuildIssueMarkdown.build(r).labels)
    }
}
