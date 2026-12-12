package ai.thatched.greenlight.core.data

import java.io.File

/** Last AI review reply per asset, keyed by the GLB's SHA-256, so a review opens offline. */
class OfflineReviewCache(private val dir: File) {
    private val hex = Regex("^[0-9a-f]{64}$")

    fun get(sha256: String): String? = fileOf(sha256)?.takeIf { it.isFile }?.readText()

    fun put(sha256: String, replyJson: String) {
        val f = fileOf(sha256) ?: return
        dir.mkdirs()
        val tmp = File(dir, "${f.name}.tmp")
        tmp.writeText(replyJson)
        tmp.renameTo(f)
    }

    /** Writes a bundled reply only when no real reply exists yet; true when it seeded. */
    fun seed(sha256: String, replyJson: String): Boolean {
        if (get(sha256) != null || fileOf(sha256) == null) return false
        put(sha256, replyJson)
        return true
    }

    private fun fileOf(sha256: String): File? = if (hex.matches(sha256)) File(dir, "$sha256.json") else null
}
