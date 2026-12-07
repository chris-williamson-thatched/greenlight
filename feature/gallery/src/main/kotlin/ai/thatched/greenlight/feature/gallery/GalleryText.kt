package ai.thatched.greenlight.feature.gallery

import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.LoadState
import java.util.Locale

/** What the load-time badge shows: text plus whether it reads as the warm (fast) kind. */
data class Badge(val text: String, val warm: Boolean)

/** Pure text rules for the gallery window, kept out of Compose so they are unit-tested on the JVM. */
object GalleryText {
    fun badge(state: LoadState): Badge? = when (state) {
        is LoadState.Loaded -> Badge("${if (state.warm) "warm" else "cold"} ${seconds(state.loadMs)}", state.warm)
        else -> null
    }

    fun status(state: LoadState): String = when (state) {
        LoadState.Idle -> "Waiting for a model"
        is LoadState.Loading -> "Loading ${state.name}: ${state.step.label} ${percent(state.fraction)}"
        is LoadState.Loaded -> "${state.asset.name} ready"
        is LoadState.Failed -> "${state.name} failed: ${state.reason}"
    }

    fun progress(state: LoadState): Float = when (state) {
        is LoadState.Loading -> state.fraction.coerceIn(0f, 1f)
        is LoadState.Loaded -> 1f
        else -> 0f
    }

    fun row(asset: AssetInfo): String {
        val tris = String.format(Locale.ROOT, "%,d", asset.metadata.triangleCount)
        val mb = String.format(Locale.ROOT, "%.1f MB", asset.sizeBytes / BYTES_PER_MB)
        val draco = if (asset.metadata.isDraco) " · Draco" else ""
        return "${asset.name} · $tris tris · $mb$draco"
    }

    fun times(asset: AssetInfo): String {
        val cold = asset.coldLoadMs?.let { "cold ${seconds(it)}" }
        val last = asset.lastLoadMs?.let { "last ${seconds(it)}" }
        return listOfNotNull(cold, last).joinToString("  ").ifEmpty { "not opened yet" }
    }

    fun seconds(ms: Long): String = String.format(Locale.ROOT, "%.2f s", ms / MS_PER_S)

    private fun percent(f: Float) = "${(f.coerceIn(0f, 1f) * PERCENT).toInt()}%"

    private const val BYTES_PER_MB = 1_048_576.0
    private const val MS_PER_S = 1000.0
    private const val PERCENT = 100
}
