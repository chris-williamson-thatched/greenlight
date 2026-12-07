package ai.thatched.greenlight.core.data

import ai.thatched.greenlight.core.model.GlbMetadata
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Reads the JSON chunk of a binary glTF (GLB 2.0) and returns its metadata: triangle count,
 * mesh/node counts, compression extensions and the licence text if the file carries one.
 * Triangle count follows tools/tricount.py: TRIANGLES primitives only, index count / 3.
 */
object GlbMetadataParser {
    private const val MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val HEADER = 12
    private const val CHUNK_HEADER = 8
    private const val MODE_TRIANGLES = 4
    private const val VERSION_OFFSET = 4
    private const val CHUNK_TYPE_OFFSET = HEADER + 4
    private const val SUPPORTED_VERSION = 2
    private const val INDICES_PER_TRIANGLE = 3

    class InvalidGlbException(message: String) : IllegalArgumentException(message)

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(bytes: ByteArray): GlbMetadata = parseJson(jsonChunk(bytes))

    /** Returns the JSON chunk text of a GLB; throws [InvalidGlbException] on a bad header. */
    fun jsonChunk(bytes: ByteArray): String {
        ensure(bytes.size >= HEADER + CHUNK_HEADER) { "file too short (${bytes.size} bytes)" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        ensure(buf.getInt(0) == MAGIC) { "not a GLB (bad magic)" }
        val version = buf.getInt(VERSION_OFFSET)
        ensure(version == SUPPORTED_VERSION) { "unsupported GLB version $version" }
        val length = buf.getInt(HEADER)
        ensure(buf.getInt(CHUNK_TYPE_OFFSET) == CHUNK_JSON) { "first chunk is not JSON" }
        ensure(length >= 0 && HEADER + CHUNK_HEADER + length <= bytes.size) { "JSON chunk overruns file" }
        return String(bytes, HEADER + CHUNK_HEADER, length, Charsets.UTF_8)
    }

    private inline fun ensure(ok: Boolean, message: () -> String) {
        if (!ok) throw InvalidGlbException(message())
    }

    fun parseJson(text: String): GlbMetadata {
        val root = json.parseToJsonElement(text).jsonObject
        val asset = root["asset"]?.jsonObject
        val accessors = root.array("accessors")
        val meshes = root.array("meshes")
        val tris = meshes.sumOf { mesh -> mesh.jsonObject.array("primitives").sumOf { primitiveTris(it.jsonObject, accessors) } }
        return GlbMetadata(
            generator = asset?.string("generator"),
            copyright = asset?.string("copyright"),
            licence = licenceOf(asset),
            triangleCount = tris,
            meshCount = meshes.size,
            nodeCount = root.array("nodes").size,
            extensionsUsed = root.array("extensionsUsed").mapNotNull { (it as? JsonPrimitive)?.content },
            extensionsRequired = root.array("extensionsRequired").mapNotNull { (it as? JsonPrimitive)?.content }
        )
    }

    /** Triangles in one primitive: TRIANGLES mode only, index (or vertex) count / 3. */
    private fun primitiveTris(p: JsonObject, accessors: JsonArray): Long {
        if ((p["mode"]?.jsonPrimitive?.intOrNull ?: MODE_TRIANGLES) != MODE_TRIANGLES) return 0L
        val index = p["indices"]?.jsonPrimitive?.intOrNull
            ?: p["attributes"]?.jsonObject?.get("POSITION")?.jsonPrimitive?.intOrNull
            ?: return 0L
        val count = accessors.getOrNull(index)?.jsonObject?.get("count")?.jsonPrimitive?.longOrNull ?: 0L
        return count / INDICES_PER_TRIANGLE
    }

    /** Licence from asset.extras (license/licence/rights), else the copyright line. */
    private fun licenceOf(asset: JsonObject?): String? {
        val extras = asset?.get("extras") as? JsonObject
        val fromExtras = listOf("license", "licence", "rights").firstNotNullOfOrNull { extras?.string(it) }
        return fromExtras ?: asset?.string("copyright")
    }

    private fun JsonObject.array(key: String): JsonArray = (this[key] as? JsonArray) ?: JsonArray(emptyList())

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
