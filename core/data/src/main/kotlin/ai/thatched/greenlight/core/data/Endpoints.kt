package ai.thatched.greenlight.core.data

/** Whether a Worker URL can be reached by this build: blank or blocked cleartext means work offline. */
object Endpoints {
    fun usable(url: String, cleartextPermitted: Boolean): Boolean {
        val u = url.trim().lowercase()
        return when {
            u.startsWith("https://") -> u.length > "https://".length
            u.startsWith("http://") -> cleartextPermitted && u.length > "http://".length
            else -> false
        }
    }
}
