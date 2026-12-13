package ai.thatched.greenlight.feature.report

import ai.thatched.greenlight.core.model.AiFindingState
import ai.thatched.greenlight.core.model.NoteSource
import ai.thatched.greenlight.core.model.Review
import ai.thatched.greenlight.core.model.ReviewStatus
import java.util.Locale

/** One GitHub issue for one reviewed asset: title plus markdown body. */
data class IssueDraft(val title: String, val body: String, val labels: List<String>)

/**
 * Turns a finished review into the issue a reviewer would file by hand: the asset, the verdict,
 * each kept defect with its part and model-space point, the measurements and the licence line.
 */
object BuildIssueMarkdown {
    fun build(review: Review): IssueDraft {
        val a = review.asset
        val verdict = (review.status as? ReviewStatus.Stamped)?.verdict?.label ?: "Not stamped"
        val kept = review.notes.filter { it.keep }
        val title = "$verdict: ${a.name}" + if (kept.isEmpty()) "" else " (${kept.size} defect${if (kept.size == 1) "" else "s"})"
        val body = buildString {
            appendLine("## Asset")
            appendLine()
            appendLine(ReportBuilder.markdown("Model", listOf(a)).lineSequence().drop(2).joinToString("\n").trim())
            appendLine()
            appendLine("**Verdict:** $verdict")
            appendLine()
            appendLine("## Kept defects")
            appendLine()
            if (kept.isEmpty()) appendLine("None.")
            kept.forEachIndexed { i, n ->
                appendLine("${i + 1}. **${n.nodeId}** at ${n.point} (model space, m): ${n.text}")
            }
            appendLine()
            // Only findings a human kept; proposed ones never leave the headset.
            val aiKept = review.aiFindings.filter { it.state == AiFindingState.Kept }
            appendLine("## AI findings (kept by reviewer)")
            appendLine()
            if (aiKept.isEmpty()) appendLine("None.")
            aiKept.forEach { f ->
                appendLine(
                    "- [AI-generated, kept] **${aiText(f.part, 80)}** (${aiText(f.severity, 16)})" +
                        (if (f.partKnown) "" else " (part not in model)") + ": ${aiText(f.issue, 400)}"
                )
            }
            appendLine()
            appendLine("## Measurements")
            appendLine()
            if (review.measurements.isEmpty()) appendLine("None.")
            review.measurements.forEach {
                appendLine("- ${it.label}: " + String.format(Locale.ROOT, "%.1f cm", it.centimetres))
            }
            appendLine()
            appendLine("## Notes")
            appendLine()
            if (review.notes.isEmpty()) appendLine("None.")
            review.notes.forEach { n ->
                val how = if (n.source == NoteSource.Voice) "voice" else "typed"
                appendLine("- [$how] ${n.nodeId} ${n.point}: ${n.text}" + if (n.keep) "" else " (not kept)")
            }
            appendLine()
            appendLine("---")
            appendLine("Licence: ${a.licence} (${a.name}, sha256 ${a.sha256.take(12)})")
        }
        val labels = listOf("review", if (verdict == "Greenlit") "greenlit" else "needs-work")
        return IssueDraft(title, body, labels)
    }

    /** Model text is untrusted: one line, capped, markdown and mention characters escaped. */
    private fun aiText(s: String, max: Int): String =
        s.replace(Regex("\\s+"), " ").trim().take(max).replace(Regex("[\\\\`*_\\[\\]()#!<>|@~]")) { "\\" + it.value }
}
