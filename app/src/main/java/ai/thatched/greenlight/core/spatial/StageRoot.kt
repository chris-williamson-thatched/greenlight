package ai.thatched.greenlight.core.spatial

import com.pico.spatial.sense.plane.PlaneTrackingManager
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Desk snap: the stage stands on the highest upward-facing scene plane at desk height (a table when
 * the device labels one), else at [FALLBACK_Y]. Plane tracking needs scene data that the emulator
 * does not have, so every failure path ends in the fallback.
 */
object StageRoot {
    const val FALLBACK_Y = 1.2f
    private const val TIMEOUT_MS = 1500L
    private const val DESK_MIN = 0.5f
    private const val DESK_MAX = 1.4f

    data class Snap(val y: Float, val source: String, val detail: String)

    suspend fun resolve(): Snap {
        val planes = try {
            PlaneTrackingManager.start()
            withTimeoutOrNull(TIMEOUT_MS) { PlaneTrackingManager.loadAllAnchors() }
        } catch (t: Throwable) {
            return Snap(FALLBACK_Y, "fallback", "plane tracking unavailable: ${t.javaClass.simpleName}")
        } ?: return Snap(FALLBACK_Y, "fallback", "no plane answer in $TIMEOUT_MS ms")
        var best = Float.NaN
        var table = false
        for (p in planes) {
            if (p.planeOrientation.name != "HORIZONTAL_UPWARD") continue
            val y = heightOf(p.transform) ?: continue
            if (y !in DESK_MIN..DESK_MAX) continue
            val isTable = p.semantics.name.contains("TABLE")
            if (best.isNaN() || (isTable && !table) || (isTable == table && y > best)) {
                best = y
                table = isTable
            }
        }
        runCatching { PlaneTrackingManager.stop() }
        return if (best.isNaN()) {
            Snap(FALLBACK_Y, "fallback", "planes=${planes.size} none at desk height")
        } else {
            Snap(best, "plane", "planes=${planes.size} table=$table")
        }
    }

    // The transform's class is not in the published SDK jars, so its translation is read by reflection.
    private fun heightOf(t: Any?): Float? {
        t ?: return null
        for (name in arrayOf("getTranslation", "getPosition")) {
            val v = runCatching { t.javaClass.getMethod(name).invoke(t) }.getOrNull() ?: continue
            return runCatching { v.javaClass.getMethod("getY").invoke(v) as Float }.getOrNull()
        }
        return null
    }
}
