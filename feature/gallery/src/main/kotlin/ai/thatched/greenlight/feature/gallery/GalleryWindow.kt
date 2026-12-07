package ai.thatched.greenlight.feature.gallery

import ai.thatched.greenlight.core.designsystem.BrandTokens
import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.LoadState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Colours come from BRAND.lock (dark theme) via BrandTokens; never inline hex here.
private val Brand = BrandTokens.Dark
private val Panel = Color(Brand.surface)
private val Track = Color(Brand.line)
private val Accent = Color(Brand.accent)
private val Ink = Color(Brand.ink)
private val Muted = Color(Brand.muted)
private val Tint = Color(Brand.tint)
private val Error = Color(Brand.error)
private val OnAccent = Color(Brand.bg)

/**
 * Gallery window beside the stage: load progress, the cold/warm load-time badge,
 * and the models opened before (tap one to open it again).
 */
@Composable
fun GalleryWindow(state: LoadState, recent: List<AssetInfo>, onOpen: (AssetInfo) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .width(260.dp)
            .background(Panel, RoundedCornerShape(20.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Models", Modifier.weight(1f), style = TextStyle(Ink, 22.sp, FontWeight.SemiBold))
            GalleryText.badge(state)?.let { LoadBadge(it) }
        }
        BasicText(
            GalleryText.status(state),
            style = TextStyle(if (state is LoadState.Failed) Error else Muted, 15.sp)
        )
        ProgressBar(GalleryText.progress(state))
        recent.take(MAX_ROWS).forEach { asset -> AssetRow(asset, onOpen) }
    }
}

@Composable
internal fun LoadBadge(badge: Badge) {
    Box(
        Modifier
            .background(if (badge.warm) Accent else Tint, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        BasicText(
            badge.text,
            style = TextStyle(if (badge.warm) OnAccent else Ink, 16.sp, FontWeight.SemiBold)
        )
    }
}

@Composable
internal fun ProgressBar(fraction: Float) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(Track, RoundedCornerShape(3.dp))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .background(Accent, RoundedCornerShape(3.dp))
        )
    }
}

@Composable
private fun AssetRow(asset: AssetInfo, onOpen: (AssetInfo) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Track.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .pointerInput(asset.sha256) { detectTapGestures { onOpen(asset) } }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        BasicText(GalleryText.row(asset), style = TextStyle(Ink, 15.sp))
        BasicText(GalleryText.times(asset), style = TextStyle(Muted, 13.sp))
    }
}

private const val MAX_ROWS = 4
