package ai.thatched.greenlight.core.spatial

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pushes every mesh node of a model away from the model centre. factor 0..1 maps to
 * [STEPS] precomputed positions per part (built once in [attach], off the frame loop), so
 * a factor change is a table lookup plus setPosition: no allocation per frame.
 */
class ExplodeController(private val spread: Float = 0.45f) {
    private var parts: Array<Entity> = emptyArray()
    private var transforms: Array<TransformComponent> = emptyArray()
    private var table: Array<Array<Vector3>> = emptyArray()
    private var writtenStep = 0

    /** Unit direction each part moves along, in its parent's space (for the displacement dump). */
    private var dirs: FloatArray = FloatArray(0)

    var factor = 0f
        private set

    val partCount get() = parts.size

    fun attach(model: Entity) {
        val found = ArrayList<Entity>()
        collect(model, found)
        val ps = found.toTypedArray()
        // Explode centre = unweighted mean of the part centres, not the model bounds centre: one
        // big flat part (a plinth) drags the bounds centre to the floor and every other part then
        // moves along the same "up" vector, so nothing separates from its neighbour.
        val centres = Array(ps.size) { i -> ps[i].getVisualBounds(model, true, false).center }
        var mx = 0f
        var my = 0f
        var mz = 0f
        for (c in centres) {
            mx += c.x
            my += c.y
            mz += c.z
        }
        val n = maxOf(ps.size, 1).toFloat()
        val centre = Vector3(mx / n, my / n, mz / n)
        // "On the centre" is relative to how far the parts spread, not to the model box: a large
        // box (floor quad, plinth) would otherwise push every part under the threshold.
        var far = 0f
        for (c in centres) far = maxOf(far, Vector3.distance(c, centre))
        val tiny = maxOf(0.05f * far, 1e-4f)
        val log = ArrayList<String>()
        val ts =
            Array(
                ps.size
            ) { i -> ps[i].components.get(TransformComponent::class.java) ?: TransformComponent().also { ps[i].components.set(it) } }
        val d = FloatArray(ps.size * 3)
        val tab = Array(ps.size) { i ->
            val part = ps[i]
            val parent = part.getParent() ?: model
            val base = ts[i].position
            val c = centres[i]
            val a = parent.convertPositionFrom(c, model)
            val b = parent.convertPositionFrom(centre, model)
            var dx = a.x - b.x
            var dy = a.y - b.y
            var dz = a.z - b.z
            var len = sqrt(dx * dx + dy * dy + dz * dz)
            // Model-space length decides "on the centre" (parent space may be scaled).
            val lenModel = Vector3.distance(c, centre)
            if (lenModel < tiny || len < 1e-6f) {
                // Part sits on (or within 5% of the widest spread of) the centre: fan it out by index so it still separates.
                val ang = (i * 2.399963f)
                dx = kotlin.math.cos(ang)
                dy = 0.5f
                dz = kotlin.math.sin(ang)
                len = sqrt(dx * dx + dy * dy + dz * dz)
            }
            // Distance scales with how far the part sits from the centre (floor 25%), so stacked
            // parts that share a direction still pull apart from each other.
            val mag = maxOf(lenModel / maxOf(far, 1e-4f), MIN_MAG)
            dx = dx / len * mag
            dy = dy / len * mag
            dz = dz / len * mag
            d[i * 3] = dx
            d[i * 3 + 1] = dy
            d[i * 3 + 2] = dz
            log += "part=${part.getName()} centre=%.3f,%.3f,%.3f dir=%.3f,%.3f,%.3f fan=${lenModel < tiny} mag=%.2f"
                .format(c.x, c.y, c.z, dx / mag, dy / mag, dz / mag, mag)
            Array(STEPS + 1) { s ->
                val k = spread * s / STEPS
                Vector3(base.x + dx * k, base.y + dy * k, base.z + dz * k)
            }
        }
        parts = ps
        transforms = ts
        table = tab
        dirs = d
        writtenStep = 0
        factor = 0f
        attachLog = log
    }

    /** One line per part from the last [attach]: centre and direction (for the evidence log). */
    var attachLog: List<String> = emptyList()
        private set

    /** Returns true when positions were written. */
    fun setFactor(f: Float): Boolean {
        val step = (f.coerceIn(0f, 1f) * STEPS).roundToInt()
        factor = step.toFloat() / STEPS
        if (step == writtenStep) return false
        for (i in transforms.indices) transforms[i].setPosition(table[i][step])
        writtenStep = step
        return true
    }

    /** One line per part: name and how far its world-space centre moved from factor 0 (metres). Not for the frame loop. */
    fun displacementReport(world: Entity?): List<String> {
        val out = ArrayList<String>()
        val step = writtenStep
        for (i in parts.indices) {
            val p = parts[i]
            setRaw(i, 0)
            val c0 = worldCentre(p, world)
            setRaw(i, step)
            val c1 = worldCentre(p, world)
            out += "node=${p.getName()} moved_m=${"%.4f".format(Vector3.distance(c0, c1))}"
        }
        return out
    }

    private fun setRaw(i: Int, step: Int) = transforms[i].setPosition(table[i][step])

    private fun worldCentre(e: Entity, world: Entity?): Vector3 {
        val c = e.getVisualBounds(e, true, false).center
        return if (world == null) c else world.convertPositionFrom(c, e)
    }

    private fun collect(e: Entity, out: MutableList<Entity>) {
        for (child in e.getChildren()) {
            if (child.components.get(ModelComponent::class.java) != null) {
                out += child
            } else {
                collect(child, out)
            }
        }
    }

    companion object {
        const val STEPS = 100
        const val MIN_MAG = 0.25f
    }
}
