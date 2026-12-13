package ai.thatched.greenlight.content

import ai.thatched.greenlight.core.designsystem.BrandTokens
import ai.thatched.greenlight.core.model.AiFindingState
import ai.thatched.greenlight.core.model.LoadState
import ai.thatched.greenlight.feature.gallery.BundledModel
import ai.thatched.greenlight.feature.gallery.GalleryText
import ai.thatched.greenlight.feature.review.FractionSlider
import ai.thatched.greenlight.feature.review.Legend
import ai.thatched.greenlight.feature.review.prettyPartName
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Colours come from BRAND.lock (dark theme) via BrandTokens; never inline hex here.
private val B = BrandTokens.Dark
private val Bg = Color(B.bg)
private val Surface = Color(B.surface)
private val Ink = Color(B.ink)
private val Muted = Color(B.muted)
private val Line = Color(B.line)
private val Accent = Color(B.accent)
private val Tint = Color(B.tint)
private val Highlight = Color(B.highlight)
private val Error = Color(B.error)
private val Added = Color(B.success)
private val Changed = Color(B.warn)

/** Left-rail rows; ids are what DEBUG_DASH takes as `name`. */
val DASH_ROWS = listOf(
    "open" to "Open",
    "explode" to "Explode",
    "section" to "Section",
    "measure" to "Measure",
    "compare" to "Compare",
    "review" to "AI review",
    "export" to "Export"
)

/** Size the dashboard is laid out at (dp = mm at scale 1); a resize scales the whole window. */
const val DASH_W = 1280f
const val DASH_H = 720f

/** Texture px multiplier: the panel is DASH_W x DASH_DENSITY dp wide with the layout drawn at DASH_DENSITY x density (wide2 F3). */
const val DASH_DENSITY = 1f

/**
 * One window for the whole review: rail (22%), tools (48%), AI findings + verdict + export (30%),
 * and four stat tiles read from live state. Replaces the control window and the model gallery.
 */
@Composable
fun DashboardWindow(
    activeRow: String,
    onRow: (String) -> Unit,
    models: List<BundledModel>,
    openId: String?,
    loadState: LoadState,
    onOpen: (BundledModel) -> Unit,
    planeFraction: Float,
    onPlaneFraction: (Float) -> Unit,
    planeLabel: String,
    flipped: Boolean,
    onFlip: () -> Unit,
    explode: Float,
    onExplode: (Float) -> Unit,
    measureLabel: String,
    selectedLabel: String,
    parts: List<String>,
    onPart: (String) -> Unit,
    compareOn: Boolean,
    canCompare: Boolean,
    onCompare: () -> Unit,
    diffCounts: Triple<Int, Int, Int>,
    onMove: (Offset) -> Unit,
    onResize: (Offset) -> Unit,
    debugLog: ((String) -> Unit)?,
    selectPart: (String) -> Unit
) {
    // Debug builds log every control's bounds and every press in panel px (root-relative), so test drivers
    // map panel -> screen from logged positions, never from image search.
    var root: LayoutCoordinates? = null
    fun bounds(name: String): Modifier = if (debugLog == null) {
        Modifier
    } else {
        Modifier.onGloballyPositioned { c ->
            root?.takeIf { it.isAttached }?.localBoundingBoxOf(c)?.let { b ->
                debugLog("SLIDER_BOUNDS name=$name l=%.1f t=%.1f r=%.1f b=%.1f".format(b.left, b.top, b.right, b.bottom))
            }
        }
    }
    M4Session.Receivers(debugLog != null, selectPart)
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier.fillMaxSize()
            .then(
                if (debugLog == null) {
                    Modifier
                } else {
                    Modifier.onGloballyPositioned { root = it }.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                e.changes.firstOrNull { it.pressed && !it.previousPressed }?.let {
                                    debugLog(
                                        "PANEL_TAP x=%.1f y=%.1f w=%d h=%d".format(it.position.x, it.position.y, size.width, size.height)
                                    )
                                }
                            }
                        }
                    }
                }
            )
            .background(Surface, shape)
            .border(1.dp, Line, shape)
    ) {
        Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, bottom = 22.dp)) {
            // Grab strip: drag moves the window (applied once on release).
            Box(
                Modifier.fillMaxWidth().height(24.dp).then(bounds("grab")).pointerInput(Unit) {
                    var acc = Offset.Zero
                    detectDragGestures(onDragStart = { acc = Offset.Zero }, onDragEnd = { onMove(acc) }) { ch, d ->
                        ch.consume()
                        acc += d
                    }
                },
                contentAlignment = Alignment.Center
            ) { Box(Modifier.size(72.dp, 5.dp).background(Line, RoundedCornerShape(3.dp))) }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.weight(0.66f).fillMaxHeight()) {
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Rail(Modifier.weight(0.20f / 0.66f), activeRow, onRow)
                        Column(
                            Modifier.weight(0.46f / 0.66f).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ModelCard(models, openId, loadState, onOpen, activeRow == "open", ::bounds)
                            PartChips(parts, selectedLabel, onPart)
                            Group(activeRow == "section") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BasicText(
                                        "Section $planeLabel",
                                        style = TextStyle(Ink, 21.sp),
                                        modifier = Modifier.width(170.dp),
                                        maxLines = 1
                                    )
                                    FractionSlider(planeFraction, onPlaneFraction, Modifier.weight(1f).then(bounds("section")))
                                    Chip("Flip", flipped, Modifier.padding(start = 12.dp)) { onFlip() }
                                }
                            }
                            Group(activeRow == "explode") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BasicText(
                                        "Explode ${"%.2f".format(explode)}",
                                        style = TextStyle(Ink, 21.sp),
                                        modifier = Modifier.width(170.dp),
                                        maxLines = 1
                                    )
                                    FractionSlider(explode, onExplode, Modifier.weight(1f).then(bounds("explode")))
                                }
                            }
                            Group(activeRow == "measure" || activeRow == "compare") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BasicText(
                                        measureLabel,
                                        style = TextStyle(if (measureLabel.endsWith(" cm")) Ink else Muted, 21.sp),
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (canCompare) Chip("Compare v1", compareOn, bounds("compare")) { onCompare() }
                                }
                                if (canCompare && compareOn) {
                                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Legend(Added, "Added ${diffCounts.first}")
                                        Legend(Changed, "Changed ${diffCounts.second}")
                                        Legend(Error, "Removed ${diffCounts.third}")
                                    }
                                }
                            }
                        }
                    }
                    StatTiles(parts.size, selectedLabel, measureLabel, Modifier.padding(top = 14.dp))
                }
                Column(
                    Modifier.weight(0.34f).fillMaxHeight().background(Bg, RoundedCornerShape(20.dp)).padding(14.dp)
                ) {
                    BasicText("AI findings", style = TextStyle(Ink, 24.sp, FontWeight.SemiBold))
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        val tick = M4Session.aiTick
                        if (tick >= 0 && M4Session.review?.ai == null) {
                            BasicText(
                                if (M4Session.review == null) "Open a model, then run AI review" else "Run AI review to get proposals",
                                style = TextStyle(Muted, 18.sp),
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                        M4Session.FindingsList(::bounds, selectPart)
                    }
                    BasicText("Verdict", style = TextStyle(Muted, 18.sp), modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                    M4Session.VerdictRow(::bounds)
                    Spacer(Modifier.height(10.dp))
                    M4Session.ExportRow(::bounds)
                }
            }
        }
        // Resize corner: drag grows or shrinks the window.
        Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 4.dp).size(30.dp)
                .drawBehind {
                    val w = 2.dp.toPx()
                    val e = size.width - 6.dp.toPx()
                    val b = size.height - 6.dp.toPx()
                    drawLine(Muted, Offset(e - 14.dp.toPx(), b), Offset(e, b - 14.dp.toPx()), w)
                    drawLine(Muted, Offset(e - 7.dp.toPx(), b), Offset(e, b - 7.dp.toPx()), w)
                }
                .then(bounds("corner"))
                .pointerInput(Unit) {
                    var acc = Offset.Zero
                    detectDragGestures(onDragStart = { acc = Offset.Zero }, onDragEnd = { onResize(acc) }) { ch, d ->
                        ch.consume()
                        acc += d
                    }
                }
        )
    }
}

@Composable
private fun Rail(modifier: Modifier, active: String, onRow: (String) -> Unit) {
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(Accent, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                BasicText("G", style = TextStyle(Bg, 24.sp, FontWeight.Bold))
            }
            Column(Modifier.padding(start = 12.dp)) {
                BasicText("Greenlight", style = TextStyle(Ink, 24.sp, FontWeight.SemiBold), maxLines = 1)
                BasicText("3D asset review", style = TextStyle(Muted, 16.sp), maxLines = 1)
            }
        }
        for ((id, label) in DASH_ROWS) {
            val on = id == active
            Row(
                Modifier.fillMaxWidth().height(46.dp)
                    .background(if (on) Tint else Color.Transparent, RoundedCornerShape(12.dp))
                    .pointerInput(id) { detectTapGestures { onRow(id) } }
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        onClick {
                            onRow(id)
                            true
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(4.dp).height(26.dp).background(if (on) Accent else Color.Transparent, RoundedCornerShape(2.dp)))
                Box(Modifier.padding(start = 12.dp).size(9.dp).background(if (on) Accent else Line, CircleShape))
                BasicText(
                    label,
                    style = TextStyle(if (on) Ink else Muted, 21.sp, if (on) FontWeight.SemiBold else FontWeight.Normal),
                    modifier = Modifier.padding(start = 12.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ModelCard(
    models: List<BundledModel>,
    openId: String?,
    state: LoadState,
    onOpen: (BundledModel) -> Unit,
    active: Boolean,
    bounds: (String) -> Modifier
) {
    Group(active) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val title = models.firstOrNull { it.id == openId }?.title ?: "No model open"
            BasicText(title, style = TextStyle(Ink, 24.sp, FontWeight.SemiBold), modifier = Modifier.weight(1f), maxLines = 1)
            GalleryText.badge(state)?.let { b ->
                BasicText(
                    b.text,
                    style = TextStyle(if (b.warm) Accent else Highlight, 18.sp),
                    modifier = Modifier.background(Bg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        BasicText(
            GalleryText.status(state),
            style = TextStyle(Muted, 18.sp),
            modifier = Modifier.padding(top = 2.dp)
        )
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).background(Line, RoundedCornerShape(2.dp))) {
            Box(Modifier.fillMaxWidth(GalleryText.progress(state)).height(4.dp).background(Accent, RoundedCornerShape(2.dp)))
        }
        for (row in models.chunked(3)) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in row) Chip(m.title, m.id == openId, bounds("model:${m.id.removeSuffix(".glb")}")) { onOpen(m) }
            }
        }
    }
}

@Composable
private fun PartChips(parts: List<String>, selected: String, onPart: (String) -> Unit) {
    Column {
        BasicText(if (parts.isEmpty()) "Parts" else "Parts (${parts.size})", style = TextStyle(Muted, 18.sp))
        if (parts.isEmpty()) BasicText("Parts appear when a model is open", style = TextStyle(Muted, 18.sp))
        // Two rows at most; the rest are reachable by pointing at the model.
        val shown = parts.take(6)
        for (row in shown.chunked(3)) {
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in row) Chip(prettyPartName(p), p == selected, Modifier, small = true) { onPart(p) }
            }
        }
        if (parts.size > shown.size) {
            BasicText(
                "+${parts.size - shown.size} more: point at the model",
                style = TextStyle(Muted, 16.sp),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun StatTiles(partCount: Int, selected: String, measureLabel: String, modifier: Modifier) {
    val tick = M4Session.aiTick // re-read the review when AI findings change
    val review = M4Session.review
    val ai = if (tick >= 0) review?.ai else null
    val kept = ai?.findings?.count { it.state == AiFindingState.Kept } ?: 0
    val measured = measureLabel.endsWith(" cm")
    val saved = review?.measurements?.size ?: 0
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile("Parts", "$partCount", Accent, if (selected.isEmpty()) "tap a part to pick it" else prettyPartName(selected))
        Tile("Measure", if (measured) measureLabel else "--", Highlight, "$saved saved")
        Tile(
            "AI findings",
            if (ai == null) "--" else "$kept/${ai.findings.size}",
            Accent,
            if (ai == null) "no AI review yet" else "kept by you"
        )
        Tile(
            "Issues",
            "${M4Session.exportCount}",
            Error,
            M4Session.exportStatus.ifEmpty {
                M4Session.stamped?.let { "stamped: $it" } ?: "stamp to queue"
            }
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Tile(label: String, value: String, color: Color, sub: String) {
    Column(
        Modifier.weight(1f).fillMaxHeight().background(Bg, RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        BasicText(label, style = TextStyle(Muted, 17.sp), maxLines = 1)
        BasicText(value, style = TextStyle(color, 38.sp, FontWeight.SemiBold), maxLines = 1)
        BasicText(sub, style = TextStyle(Muted, 15.sp))
    }
}

@Composable
private fun Group(active: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Bg, RoundedCornerShape(16.dp))
            .border(1.dp, if (active) Accent else Line, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        content = content
    )
}

@Composable
private fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, small: Boolean = false, onTap: () -> Unit) {
    Box(
        modifier.background(if (on) Accent else Line, RoundedCornerShape(12.dp))
            .pointerInput(text) { detectTapGestures { onTap() } }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick {
                    onTap()
                    true
                }
            }
            .padding(horizontal = if (small) 10.dp else 14.dp, vertical = if (small) 5.dp else 8.dp)
    ) {
        BasicText(text, style = TextStyle(if (on) Bg else Ink, if (small) 18.sp else 20.sp), maxLines = 1)
    }
}
