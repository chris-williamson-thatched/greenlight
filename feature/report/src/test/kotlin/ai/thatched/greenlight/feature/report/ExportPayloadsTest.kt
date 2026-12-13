package ai.thatched.greenlight.feature.report

import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.GlbMetadata
import ai.thatched.greenlight.core.model.Measurement
import ai.thatched.greenlight.core.model.NoteSource
import ai.thatched.greenlight.core.model.Point3
import ai.thatched.greenlight.core.model.Review
import ai.thatched.greenlight.core.model.ReviewNote
import ai.thatched.greenlight.core.model.Verdict
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Writes the Worker request bodies for 3 reviewed assets to build/m4-payloads (T9 host leg). */
class ExportPayloadsTest {
    private fun esc(s: String) = buildString {
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
    }

    @Test fun writesThreePayloads() {
        val dir = File("build/m4-payloads").apply { mkdirs() }
        val cases = listOf(
            Triple("SheenChair", "Wayfair / Eric Chadwick, CC-BY 4.0", Verdict.Greenlit),
            Triple("FilterBottle", "Microsoft (base) / Thatched, CC0-1.0", Verdict.ChangesRequested),
            Triple("ChairDefect", "Thatched, CC0-1.0", Verdict.Rejected)
        )
        cases.forEachIndexed { i, (name, licence, verdict) ->
            val r = Review(
                AssetInfo(
                    name,
                    "/gallery/$name.glb",
                    1_000_000L + i,
                    "sha$i",
                    GlbMetadata("Blender", name, licence, 10_000, 2, 3, emptyList(), emptyList())
                )
            )
            r.addNote(ReviewNote("part.$i", Point3(0.1f * i, 0.2f, 0.3f), "Seam gap on part $i", NoteSource.Typed))
            r.addNote(ReviewNote("part.x", Point3(0f, 0f, 0f), "dropped note", NoteSource.Typed, keep = false))
            r.addMeasurement(Measurement("seat height", 44.5f + i))
            r.stamp(verdict, 1_000L + i)
            val d = BuildIssueMarkdown.build(r)
            val labels = d.labels.joinToString(",") { "\"${esc(it)}\"" }
            File(dir, "payload-${i + 1}.json").writeText(
                "{\"asset\":\"${esc(
                    name
                )}\",\"verdict\":\"${verdict.label}\",\"title\":\"${esc(d.title)}\",\"body\":\"${esc(d.body)}\",\"labels\":[$labels]}"
            )
            assertTrue(d.body.contains(licence.substringAfterLast(", ")))
        }
    }
}
