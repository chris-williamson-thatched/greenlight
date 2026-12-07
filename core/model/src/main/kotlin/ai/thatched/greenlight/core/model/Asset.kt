package ai.thatched.greenlight.core.model

/** What a GLB file says about itself, read from its JSON chunk without touching the SDK. */
data class GlbMetadata(
    val generator: String?,
    val copyright: String?,
    val licence: String?,
    val triangleCount: Long,
    val meshCount: Int,
    val nodeCount: Int,
    val extensionsUsed: List<String>,
    val extensionsRequired: List<String>
) {
    val isDraco: Boolean get() = DRACO in extensionsUsed
    val isMeshopt: Boolean get() = MESHOPT in extensionsUsed
    val isQuantized: Boolean get() = QUANTIZATION in extensionsUsed

    companion object {
        const val DRACO = "KHR_draco_mesh_compression"
        const val MESHOPT = "EXT_meshopt_compression"
        const val QUANTIZATION = "KHR_mesh_quantization"
    }
}

/** One model the user has opened: file facts plus the last measured load time. */
data class AssetInfo(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val sha256: String,
    val metadata: GlbMetadata,
    val lastLoadMs: Long? = null,
    val coldLoadMs: Long? = null
) {
    /** The file's own licence, else the bundled-gallery entry for this exact file, else its copyright line. */
    val licence: String get() = metadata.licence ?: BundledLicences.bySha256[sha256] ?: metadata.copyright ?: "unknown"
}

/** Gallery GLBs that carry no licence in the file; keyed by sha256 so an edited copy is not covered (LICENSES.md). */
object BundledLicences {
    val bySha256 = mapOf(
        "ae89695479ad997f09ebea8060a5ad01312ad8fe7ffb92f73b4e895109feecd2" to "CC0-1.0 (AntiqueCamera, Maximillan Kamps / UX3D)",
        "a79458c4b02d695187a952f23a63b8bf278e7bc3d316a3c2a314f2d6974181f1" to "CC0-1.0 (Lantern, sbtron / Microsoft)",
        "f0af2a2b102d28d540236306ae19f8fb36842df76bd38cf76f063f9bd2853399" to "CC0-1.0 (SheenChair, Eric Chadwick / Wayfair)"
    )
}

/** Loading progress for the gallery window. */
sealed interface LoadState {
    data object Idle : LoadState

    data class Loading(val name: String, val step: LoadStep, val fraction: Float) : LoadState

    data class Loaded(val asset: AssetInfo, val loadMs: Long, val warm: Boolean) : LoadState

    data class Failed(val name: String, val reason: String) : LoadState
}

enum class LoadStep(val label: String, val fraction: Float) {
    READ("Reading file", 0.15f),
    HASH("Checking file", 0.35f),
    PARSE("Reading model info", 0.5f),
    BUILD("Building 3D model", 0.75f),
    PLACE("Placing on stage", 0.95f)
}
