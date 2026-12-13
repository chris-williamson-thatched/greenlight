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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Brand = BrandTokens.Dark

/** One small "AI-generated" tag; every AI line on screen carries it. */
@Composable
private fun AiBadge() {
    Box(Modifier.background(Color(Brand.highlight), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp)) {
        BasicText("AI-generated", style = TextStyle(Color(Brand.bg), 16.sp))
    }
}

/**
 * One proposed defect: badge, part, severity, issue and Keep. Tapping the card highlights its part on the model.
 * Keep is the only way a finding reaches the exported issue.
 */
@Composable
fun DefectCardItem(finding: AiFinding, selected: Boolean, onSelect: () -> Unit, onKeep: () -> Unit, keepModifier: Modifier = Modifier) {
    val kept = finding.state == AiFindingState.Kept
    Row(
        Modifier.padding(top = 4.dp).fillMaxWidth() // fills the panel column; a fixed 560dp overflowed the 420dp panel
            .background(Color(if (selected) Brand.surface else Brand.bg), RoundedCornerShape(12.dp))
            .pointerInput(finding) { detectTapGestures { onSelect() } }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            AiBadge() // tag on its own line so the part name keeps the full width
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    "${prettyPartName(finding.part)}" + (if (finding.partKnown) "" else " (not in model)") + "  ·  ${finding.severity}",
                    style = TextStyle(Color(if (selected) Brand.accent else Brand.ink), 18.sp)
                )
            }
            // Full sentence, wrapped: coordinate brackets dropped and raw part ids shown by their names, never cut short.
            BasicText(shortIssue(finding.issue), Modifier.padding(top = 2.dp), style = TextStyle(Color(Brand.muted), 18.sp))
        }
        Box(
            Modifier.padding(start = 10.dp).then(keepModifier)
                .background(Color(if (kept) Brand.accent else Brand.line), RoundedCornerShape(10.dp))
                .pointerInput(finding) { detectTapGestures { if (!kept) onKeep() } }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick {
                        if (!kept) onKeep()
                        true
                    }
                }
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            BasicText(if (kept) "Kept" else "Keep", style = TextStyle(Color(if (kept) Brand.bg else Brand.ink), 18.sp))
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
    Column(Modifier.padding(top = 4.dp)) {
        BasicText(
            "Proposals from ${review.source}. Keep only what you agree with.",
            // End inset keeps the line clear of the PICO window orb that sits over the panel's top-right corner.
            Modifier.padding(end = 104.dp),
            style = TextStyle(Color(Brand.muted), 16.sp)
        )
        review.findings.forEachIndexed { i, f ->
            DefectCardItem(f, f.part == selectedPart, { onSelect(i) }, { onKeep(i) }, keepModifier(i))
        }
        // Scale check and licence share one badged card; each line leads with its title so nothing needs its own row.
        Column(
            Modifier.padding(top = 6.dp).fillMaxWidth()
                .background(Color(Brand.bg), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            AiBadge()
            for ((title, text) in listOf("Scale" to review.scale, "Licence" to review.licence)) {
                BasicText(
                    buildAnnotatedString {
                        withStyle(SpanStyle(Color(Brand.ink))) { append("$title  ") }
                        append(shortIssue(text))
                    },
                    Modifier.padding(top = 2.dp),
                    style = TextStyle(Color(Brand.muted), 18.sp)
                )
            }
        }
    }
}

private val bracket = Regex("""\s*\([^)]*\)""")
private val partId = Regex("""\b[A-Z][A-Za-z0-9]*(?:_[A-Za-z0-9]+)+\b""")

/** AI text for a small card: bracketed coordinates removed, part ids such as Mount_Bracket shown as names. */
fun shortIssue(text: String): String = text.replace(bracket, "").replace(partId) { prettyPartName(it.value) }.trim()
