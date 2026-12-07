package ai.thatched.greenlight.feature.report

import ai.thatched.greenlight.core.model.AssetInfo
import java.util.Locale

/** Builds the plain markdown review report shared after a session (M2: asset facts only). */
object ReportBuilder {
    fun markdown(title: String, assets: List<AssetInfo>): String = buildString {
        appendLine("# $title")
        appendLine()
        if (assets.isEmpty()) {
            appendLine("No models opened yet.")
            return@buildString
        }
        appendLine("| Model | Triangles | Size | Compression | Cold load | Last load | Licence |")
        appendLine("|---|---:|---:|---|---:|---:|---|")
        assets.forEach { appendLine(row(it)) }
    }

    fun row(a: AssetInfo): String {
        val m = a.metadata
        val compression =
            listOfNotNull(
                "Draco".takeIf { m.isDraco },
                "meshopt".takeIf { m.isMeshopt },
                "quantized".takeIf { m.isQuantized }
            ).joinToString(", ").ifEmpty { "none" }
        val cells =
            listOf(
                a.name,
                String.format(Locale.ROOT, "%,d", m.triangleCount),
                String.format(Locale.ROOT, "%.1f MB", a.sizeBytes / BYTES_PER_MB),
                compression,
                ms(a.coldLoadMs),
                ms(a.lastLoadMs),
                m.licence ?: "unknown"
            )
        return cells.joinToString(" | ", prefix = "| ", postfix = " |")
    }

    private fun ms(v: Long?) = v?.let { "$it ms" } ?: "-"

    private const val BYTES_PER_MB = 1_048_576.0
}
