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
import androidx.compose.ui.input.pointer.pointerInput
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

/**
 * Review controls under the 3D view. Every tool has a slider here paired with a handle in 3D:
 * section height and explode amount; plus normal flip, the selected part's name and the last measurement.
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
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .width(420.dp)
            .background(Panel, RoundedCornerShape(20.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Section $planeLabel", style = TextStyle(Ink, 16.sp), modifier = Modifier.width(118.dp))
            FractionSlider(planeFraction, onPlaneFraction, Modifier.width(190.dp))
            Box(
                Modifier.padding(start = 14.dp)
                    .background(if (flipped) Accent else Track, RoundedCornerShape(12.dp))
                    .pointerInput(Unit) { detectTapGestures { onFlip() } }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                BasicText("Flip", style = TextStyle(if (flipped) OnAccent else Ink, 16.sp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Explode ${"%.2f".format(explode)}", style = TextStyle(Ink, 16.sp), modifier = Modifier.width(118.dp))
            FractionSlider(explode, onExplode, Modifier.width(190.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Part", style = TextStyle(Muted, 16.sp), modifier = Modifier.width(118.dp))
            BasicText(selectedLabel.ifEmpty { "point at a part" }, style = TextStyle(if (selectedLabel.isEmpty()) Muted else Highlight, 18.sp))
        }
        BasicText(measureLabel, style = TextStyle(Accent, 26.sp))
    }
}

/** A track you tap or drag; reports the touch x as a 0..1 fraction. */
@Composable
private fun FractionSlider(value: Float, onValue: (Float) -> Unit, modifier: Modifier = Modifier) {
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
