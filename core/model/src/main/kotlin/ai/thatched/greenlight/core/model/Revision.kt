package ai.thatched.greenlight.core.model

/** One saved revision of a model: [file] is the GLB, [previous] the file of the revision before it (or null). */
data class Revision(val assetId: String, val version: Int, val file: String, val previous: String?) {
    val label: String get() = "v$version"

    companion object {
        /** Bundled revision history: the M6 filter bottle pair (v1 = the bottle, v2 = 2 moved, 3 added, 1 removed). */
        val BUNDLED = listOf(
            Revision("filter-bottle", 1, "diff-v1.glb", null),
            Revision("filter-bottle", 2, "diff-v2.glb", "diff-v1.glb")
        )

        fun of(file: String): Revision? = BUNDLED.firstOrNull { it.file.equals(file, ignoreCase = true) }

        /** The revision [file] can be compared against, or null when it is the first one. */
        fun previousOf(file: String): Revision? = of(file)?.previous?.let(::of)
    }
}
