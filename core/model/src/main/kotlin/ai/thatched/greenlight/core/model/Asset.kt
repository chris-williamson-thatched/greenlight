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
)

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
