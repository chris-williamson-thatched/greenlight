package ai.thatched.greenlight.feature.review

import ai.thatched.greenlight.core.designsystem.BrandTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Colours come from BRAND.lock (dark theme) via BrandTokens; never inline hex here.
private val Brand = BrandTokens.Dark
private val Panel = Color(Brand.surface)
private val Track = Color(Brand.line)
private val Accent = Color(Brand.accent)
private val Ink = Color(Brand.ink)
private val OnAccent = Color(Brand.bg)
private val Muted = Color(Brand.muted)
private val Highlight = Color(Brand.highlight)

// Revision diff legend: the same status tokens the 3D tints are made from.
private val Added = Color(Brand.success)
private val Changed = Color(Brand.warn)
private val Removed = Color(Brand.error)

/**
 * Review controls under the 3D view. Every tool has a slider here paired with a handle in 3D:
 * section height and explode amount; plus normal flip, the selected part's name and the last measurement.
 * "Compare v1" (shown when the model has an earlier revision) tints the diff; the legend gives the counts
 * as (added, changed, removed).
 */
@Composable
fun ReviewControlWindow(
    planeFraction: Float,
    onPlaneFraction: (Float) -> Unit,
    planeLabel: String,
    flipped: Boolean,
    onFlip: () -> Unit,
    explode: Float,
    onExplode: (Float) -> Unit,
    measureLabel: String,
    selectedLabel: String = "",
    compareOn: Boolean = false,
    canCompare: Boolean = false,
    onCompare: () -> Unit = {},
    diffCounts: Triple<Int, Int, Int> = Triple(0, 0, 0),
    modifier: Modifier = Modifier,
    debugLog: ((String) -> Unit)? = null,
    extra: (@Composable (bounds: (String) -> Modifier) -> Unit)? = null
) {
    // Debug builds: log each slider's bounds and every press in panel px, so test drivers can map panel -> screen
    // from logged positions (no image search).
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
    Column(
        modifier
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
            .width(420.dp)
            .background(Panel, RoundedCornerShape(20.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Section $planeLabel", style = TextStyle(Ink, 21.sp), modifier = Modifier.width(150.dp))
            FractionSlider(
                planeFraction,
                onPlaneFraction,
                Modifier.weight(1f).then(bounds("section"))
            ) // fills what the label and Flip leave, so Flip never wraps
            Box(
                Modifier.padding(start = 14.dp)
                    .background(if (flipped) Accent else Track, RoundedCornerShape(12.dp))
                    .pointerInput(Unit) { detectTapGestures { onFlip() } }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                BasicText("Flip", style = TextStyle(if (flipped) OnAccent else Ink, 21.sp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Explode ${"%.2f".format(explode)}", style = TextStyle(Ink, 21.sp), modifier = Modifier.width(150.dp))
            FractionSlider(explode, onExplode, Modifier.width(190.dp).then(bounds("explode")))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Part", style = TextStyle(Muted, 21.sp), modifier = Modifier.width(150.dp))
            BasicText(
                prettyPartName(selectedLabel).ifEmpty {
                    "point at a part"
                },
                style = TextStyle(if (selectedLabel.isEmpty()) Muted else Highlight, 22.sp)
            )
        }
        if (canCompare) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.then(bounds("compare"))
                        .background(if (compareOn) Accent else Track, RoundedCornerShape(12.dp))
                        .pointerInput(Unit) { detectTapGestures { onCompare() } }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    BasicText("Compare v1", style = TextStyle(if (compareOn) OnAccent else Ink, 21.sp))
                }
            }
            // Own row, one line each: beside the button the three labels wrapped mid-word (owner-M6).
            if (compareOn) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Legend(Added, "Added ${diffCounts.first}")
                    Legend(Changed, "Changed ${diffCounts.second}")
                    Legend(Removed, "Removed ${diffCounts.third}")
                }
            }
        }
        BasicText(measureLabel, style = TextStyle(Accent, 30.sp))
        extra?.invoke(::bounds)
    }
}

@Composable
fun Legend(c: Color, text: String) {
    Box(Modifier.padding(end = 6.dp).size(14.dp).background(c, RoundedCornerShape(3.dp)))
    BasicText(text, Modifier.padding(end = 14.dp), style = TextStyle(Ink, 21.sp), maxLines = 1, softWrap = false)
}

/** A track you tap or drag; reports the touch x as a 0..1 fraction. */
@Composable
fun FractionSlider(value: Float, onValue: (Float) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier
            .height(40.dp)
            .pointerInput(Unit) {
                detectTapGestures { onValue((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> onValue((change.position.x / size.width).coerceIn(0f, 1f)) }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(Track, RoundedCornerShape(3.dp)))
        Box(
            Modifier.offset(x = (maxWidth - 24.dp) * value.coerceIn(0f, 1f))
                .size(24.dp)
                .background(Accent, RoundedCornerShape(12.dp))
        )
    }
}

/** On-screen part name from a raw model node name: "Mount_Bracket" -> "Mount bracket". Matching keeps the raw name. */
fun prettyPartName(raw: String): String {
    val words = raw.replace('_', ' ').replace(Regex("(?<=[a-z])(?=[A-Z])"), " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.mapIndexed { i, w ->
        if (i == 0) {
            w.replaceFirstChar {
                it.uppercase()
            }
        } else if (w.length > 1 && w.all { it.isUpperCase() || it.isDigit() }) w else w.lowercase()
    }.joinToString(" ")
}
