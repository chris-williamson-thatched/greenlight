package ai.thatched.greenlight.core.data

import ai.thatched.greenlight.core.model.AiFinding
import ai.thatched.greenlight.core.model.AiReview
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends an asset's metadata, part names, part bounding boxes and measurements to the Worker's /review route (which calls Claude)
 * and caches the reply by the GLB's SHA-256. When the network fails it returns the cached reply.
 * Blocking; call off the main thread.
 */
class AiReviewClient(private val endpoint: String, private val cache: OfflineReviewCache) {
    /** Why the last online try fell back to the cache, for the debug log. */
    var lastError: String? = null
        private set

    @Serializable private data class Meta(
        val generator: String?,
        val copyright: String?,
        val licence: String?,
        val triangleCount: Long,
        val meshCount: Int,
        val nodeCount: Int
    )

    @Serializable private data class Measure(val label: String, val metres: Double)

    @Serializable data class Box(val part: String, val min: List<Double>, val max: List<Double>)

    @Serializable private data class Request(
        val asset: String,
        val sha256: String,
        val metadata: Meta,
        val parts: List<String>,
        val measurements: List<Measure>,
        val bounds: List<Box>
    )

    @Serializable private data class Defect(val part: String, val issue: String, val severity: String, val partKnown: Boolean)

    @Serializable private data class Reply(val defects: List<Defect>, val scale: String, val licence: String, val model: String? = null)

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = true
    }

    /** Returns null when the Worker is unreachable and nothing is cached. [offline] skips the network. */
    fun review(name: String, glb: ByteArray, measurementsCm: List<Pair<String, Float>>, offline: Boolean = false): AiReview? {
        val sha = Sha256.of(glb)
        if (!offline) {
            val m = GlbMetadataParser.parse(glb)
            val bounds = runCatching { partBounds(glb, name) }.getOrDefault(emptyList())
            val req = Request(
                name,
                sha,
                Meta(m.generator, m.copyright, m.licence, m.triangleCount, m.meshCount, m.nodeCount),
                (partNames(glb) + bounds.map { it.part }).distinct().ifEmpty { listOf(name) },
                measurementsCm.map { Measure(it.first, it.second / 100.0) },
                bounds
            )
            try {
                val text = post(json.encodeToString(req))
                val reply = json.decodeFromString<Reply>(text)
                cache.put(sha, text)
                return reply.toModel("online")
            } catch (e: IOException) {
                lastError = e.toString() // fall through to the cache
            } catch (e: IllegalArgumentException) {
                lastError = e.toString() // bad reply; fall through to the cache
            }
        }
        val cached = cache.get(sha) ?: return null
        return json.decodeFromString<Reply>(cached).toModel("cache")
    }

    private fun Reply.toModel(source: String) = AiReview(
        defects.map {
            AiFinding(it.part, it.issue, it.severity, it.partKnown)
        },
        scale,
        licence,
        if (model == null) source else "$source · Claude $model"
    )

    private fun post(body: String): String {
        val c = URL(endpoint).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 1500
            c.readTimeout = 60_000
            c.doOutput = true
            c.setRequestProperty("content-type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
            if (c.responseCode != 200) throw IOException("review status ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** Node names from the GLB JSON chunk, in order; unnamed nodes are skipped. */
        fun partNames(glb: ByteArray): List<String> =
            Json.parseToJsonElement(GlbMetadataParser.jsonChunk(glb)).jsonObject["nodes"]?.jsonArray
                ?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content }
                .orEmpty()

        /**
         * World-space axis-aligned box (metres, 1 mm rounding) of every named node with a mesh, from the POSITION
         * accessor min/max through the node transforms. Lets the model see clashes it cannot see from names alone.
         * An unnamed mesh node counts as its nearest named ancestor, else [fallback] (the asset name), so assets with
         * unnamed nodes (Khronos Box.glb) still send bounds; boxes that share a part name are merged.
         */
        fun partBounds(glb: ByteArray, fallback: String? = null): List<Box> {
            val root = Json.parseToJsonElement(GlbMetadataParser.jsonChunk(glb)).jsonObject
            val nodes = root["nodes"]?.jsonArray ?: return emptyList()
            val meshes = root["meshes"]?.jsonArray
            val acc = root["accessors"]?.jsonArray
            fun nums(e: kotlinx.serialization.json.JsonElement?) = e?.jsonArray?.map { it.jsonPrimitive.content.toDouble() }
            fun local(n: kotlinx.serialization.json.JsonObject): DoubleArray {
                nums(n["matrix"])?.let { return it.toDoubleArray() }
                val t = nums(n["translation"]) ?: listOf(0.0, 0.0, 0.0)
                val (x, y, z, w) = nums(n["rotation"]) ?: listOf(0.0, 0.0, 0.0, 1.0)
                val s = nums(n["scale"]) ?: listOf(1.0, 1.0, 1.0)
                val r = doubleArrayOf(
                    1 - 2 * (y * y + z * z), 2 * (x * y + z * w), 2 * (x * z - y * w),
                    2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w),
                    2 * (x * z + y * w), 2 * (y * z - x * w), 1 - 2 * (x * x + y * y)
                )
                return doubleArrayOf(
                    r[0] * s[0], r[1] * s[0], r[2] * s[0], 0.0, r[3] * s[1], r[4] * s[1], r[5] * s[1], 0.0,
                    r[6] * s[2], r[7] * s[2], r[8] * s[2], 0.0, t[0], t[1], t[2], 1.0
                )
            }
            fun mul(a: DoubleArray, b: DoubleArray) = DoubleArray(16) { i ->
                val c = i / 4
                val r = i % 4
                (0..3).sumOf { k -> a[k * 4 + r] * b[c * 4 + k] }
            }
            val out = LinkedHashMap<String, Box>()
            fun walk(i: Int, parent: DoubleArray, depth: Int, owner: String?) {
                if (depth > 64) return
                val n = nodes[i].jsonObject
                val m = mul(parent, local(n))
                val name = n["name"]?.jsonPrimitive?.content ?: owner
                val mesh = n["mesh"]?.jsonPrimitive?.content?.toInt()
                if (name != null && mesh != null && meshes != null && acc != null) {
                    val lo = DoubleArray(3) { Double.MAX_VALUE }
                    val hi = DoubleArray(3) { -Double.MAX_VALUE }
                    meshes[mesh].jsonObject["primitives"]?.jsonArray?.forEach { p ->
                        val a = p.jsonObject["attributes"]?.jsonObject?.get("POSITION")?.jsonPrimitive?.content?.toInt()
                        val pa = a?.let { acc[it].jsonObject }
                        val mn = nums(pa?.get("min"))
                        val mx = nums(pa?.get("max"))
                        if (mn != null && mx != null) {
                            for (corner in 0..7) {
                                val v = DoubleArray(3) { k -> if (corner shr k and 1 == 0) mn[k] else mx[k] }
                                for (k in 0..2) {
                                    val w = m[k] * v[0] + m[4 + k] * v[1] + m[8 + k] * v[2] + m[12 + k]
                                    lo[k] = minOf(lo[k], w)
                                    hi[k] = maxOf(hi[k], w)
                                }
                            }
                        }
                    }
                    fun mm(d: Double) = Math.round(d * 1000) / 1000.0
                    if (lo[0] <= hi[0]) {
                        val old = out[name]
                        val a = lo.mapIndexed { k, v -> mm(minOf(v, old?.min?.get(k) ?: v)) }
                        val b = hi.mapIndexed { k, v -> mm(maxOf(v, old?.max?.get(k) ?: v)) }
                        out[name] = Box(name, a, b)
                    }
                }
                n["children"]?.jsonArray?.forEach { walk(it.jsonPrimitive.content.toInt(), m, depth + 1, name) }
            }
            val scene = root["scenes"]?.jsonArray?.getOrNull(root["scene"]?.jsonPrimitive?.content?.toInt() ?: 0)?.jsonObject
            val id = DoubleArray(16) { if (it % 5 == 0) 1.0 else 0.0 }
            val roots = scene?.get("nodes")?.jsonArray?.map { it.jsonPrimitive.content.toInt() } ?: nodes.indices.toList()
            roots.forEach { walk(it, id, 0, fallback) }
            return out.values.toList()
        }
    }
}
