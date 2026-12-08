package ai.thatched.greenlight.feature.review

import ai.thatched.greenlight.core.designsystem.BrandTokens
import ai.thatched.greenlight.core.model.AiFinding
import ai.thatched.greenlight.core.model.AiFindingState
import ai.thatched.greenlight.core.model.AiReview
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Brand = BrandTokens.Dark

/** One small "AI-generated" tag; every AI line on screen carries it. */
@Composable
private fun AiBadge() {
    Box(Modifier.background(Color(Brand.highlight), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
        BasicText("AI-generated", style = TextStyle(Color(Brand.bg), 11.sp))
    }
}

/**
 * One proposed defect: badge, part, severity, issue and Keep. Tapping the card highlights its part on the model.
 * Keep is the only way a finding reaches the exported issue.
 */
@Composable
fun DefectCardItem(
    finding: AiFinding,
    selected: Boolean,
    onSelect: () -> Unit,
    onKeep: () -> Unit,
    keepModifier: Modifier = Modifier
) {
    val kept = finding.state == AiFindingState.Kept
    Row(
        Modifier.padding(top = 4.dp).width(560.dp)
            .background(Color(if (selected) Brand.surface else Brand.bg), RoundedCornerShape(12.dp))
            .pointerInput(finding) { detectTapGestures { onSelect() } }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AiBadge()
                BasicText(
                    "  ${finding.part}" + (if (finding.partKnown) "" else " (not in model)") + "  ·  ${finding.severity}",
                    style = TextStyle(Color(if (selected) Brand.accent else Brand.ink), 15.sp)
                )
            }
            BasicText(finding.issue, Modifier.padding(top = 2.dp), style = TextStyle(Color(Brand.muted), 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.padding(start = 10.dp).then(keepModifier)
                .background(Color(if (kept) Brand.accent else Brand.line), RoundedCornerShape(10.dp))
                .pointerInput(finding) { detectTapGestures { if (!kept) onKeep() } }
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            BasicText(if (kept) "Kept" else "Keep", style = TextStyle(Color(if (kept) Brand.bg else Brand.ink), 14.sp))
        }
    }
}

/** The AI review block: proposed defects, then the scale check and licence line, each badged. */
@Composable
fun AiReviewCards(
    review: AiReview,
    selectedPart: String?,
    onSelect: (Int) -> Unit,
    onKeep: (Int) -> Unit,
    keepModifier: (Int) -> Modifier = { Modifier }
) {
    Column(Modifier.padding(top = 8.dp)) {
        BasicText(
            "AI review (${review.source}): proposals, keep only what you agree with",
            style = TextStyle(Color(Brand.muted), 13.sp)
        )
        review.findings.forEachIndexed { i, f ->
            DefectCardItem(f, f.part == selectedPart, { onSelect(i) }, { onKeep(i) }, keepModifier(i))
        }
        for ((title, text) in listOf("Scale" to review.scale, "Licence" to review.licence)) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AiBadge()
                BasicText("  $title: $text", style = TextStyle(Color(Brand.ink), 13.sp))
            }
        }
    }
}
