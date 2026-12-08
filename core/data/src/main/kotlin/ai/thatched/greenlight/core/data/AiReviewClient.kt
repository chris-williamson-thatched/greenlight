package ai.thatched.greenlight.core.data

import ai.thatched.greenlight.core.model.AiFinding
import ai.thatched.greenlight.core.model.AiReview
import ai.thatched.greenlight.core.model.GlbMetadata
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
 * Sends an asset's metadata, part names and measurements to the Worker's /review route (which calls Claude)
 * and caches the reply by the GLB's SHA-256. When the network fails it returns the cached reply.
 * Blocking; call off the main thread.
 */
class AiReviewClient(private val endpoint: String, private val cache: OfflineReviewCache) {
    /** Why the last online try fell back to the cache, for the debug log. */
    var lastError: String? = null; private set

    @Serializable private data class Meta(
        val generator: String?, val copyright: String?, val licence: String?,
        val triangleCount: Long, val meshCount: Int, val nodeCount: Int
    )
    @Serializable private data class Measure(val label: String, val metres: Double)
    @Serializable private data class Request(
        val asset: String, val sha256: String, val metadata: Meta, val parts: List<String>, val measurements: List<Measure>
    )
    @Serializable private data class Defect(val part: String, val issue: String, val severity: String, val partKnown: Boolean)
    @Serializable private data class Reply(val defects: List<Defect>, val scale: String, val licence: String)

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = true }

    /** Returns null when the Worker is unreachable and nothing is cached. [offline] skips the network. */
    fun review(name: String, glb: ByteArray, measurementsCm: List<Pair<String, Float>>, offline: Boolean = false): AiReview? {
        val sha = Sha256.of(glb)
        if (!offline) {
            val m = GlbMetadataParser.parse(glb)
            val req = Request(
                name, sha,
                Meta(m.generator, m.copyright, m.licence, m.triangleCount, m.meshCount, m.nodeCount),
                partNames(glb).ifEmpty { listOf(name) },
                measurementsCm.map { Measure(it.first, it.second / 100.0) }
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

    private fun Reply.toModel(source: String) =
        AiReview(defects.map { AiFinding(it.part, it.issue, it.severity, it.partKnown) }, scale, licence, source)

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
    }
}
