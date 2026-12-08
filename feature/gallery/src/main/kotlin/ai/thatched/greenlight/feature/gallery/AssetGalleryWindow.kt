package ai.thatched.greenlight.feature.gallery

import ai.thatched.greenlight.core.designsystem.BrandTokens
import ai.thatched.greenlight.core.model.LoadState
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
private val Tint = Color(Brand.tint)
private val Ink = Color(Brand.ink)
private val Muted = Color(Brand.muted)
private val Error = Color(Brand.error)

/** A model shipped inside the app (CC0); [id] is the asset file name under assets/gallery/. */
data class BundledModel(val id: String, val title: String, val credit: String)

/**
 * The asset gallery: the bundled CC0 models (tap one to open it on the stage) above the
 * load status, cold/warm badge and progress of the model on the stage.
 */
@Composable
fun AssetGalleryWindow(
    models: List<BundledModel>,
    openId: String?,
    state: LoadState,
    onOpen: (BundledModel) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .width(260.dp)
            .background(Panel, RoundedCornerShape(20.dp))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Gallery", Modifier.weight(1f), style = TextStyle(Ink, 22.sp, FontWeight.SemiBold))
            GalleryText.badge(state)?.let { LoadBadge(it) }
        }
        BasicText(
            GalleryText.status(state),
            style = TextStyle(if (state is LoadState.Failed) Error else Muted, 15.sp)
        )
        ProgressBar(GalleryText.progress(state))
        models.forEach { m -> ModelRow(m, m.id == openId, onOpen) }
    }
}

@Composable
private fun ModelRow(model: BundledModel, open: Boolean, onOpen: (BundledModel) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (open) Tint else Track.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .pointerInput(model.id) { detectTapGestures { onOpen(model) } }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        BasicText(model.title, style = TextStyle(if (open) Accent else Ink, 16.sp, FontWeight.SemiBold))
        BasicText("CC0 · ${model.credit}", style = TextStyle(Muted, 12.sp))
    }
}
