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
class ExplodeController(private val spread: Float = 0.25f) {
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
        val centre = model.getVisualBounds(model, true, false).center
        val ps = found.toTypedArray()
        val ts = Array(ps.size) { i -> ps[i].components.get(TransformComponent::class.java) ?: TransformComponent().also { ps[i].components.set(it) } }
        val d = FloatArray(ps.size * 3)
        val tab = Array(ps.size) { i ->
            val part = ps[i]
            val parent = part.getParent() ?: model
            val base = ts[i].position
            val c = part.getVisualBounds(model, true, false).center
            val a = parent.convertPositionFrom(c, model)
            val b = parent.convertPositionFrom(centre, model)
            var dx = a.x - b.x; var dy = a.y - b.y; var dz = a.z - b.z
            var len = sqrt(dx * dx + dy * dy + dz * dz)
            if (len < 1e-4f) {
                // Part sits on the centre: fan it out by index so it still separates.
                val ang = (i * 2.399963f)
                dx = kotlin.math.cos(ang); dy = 0.5f; dz = kotlin.math.sin(ang)
                len = sqrt(dx * dx + dy * dy + dz * dz)
            }
            dx /= len; dy /= len; dz /= len
            d[i * 3] = dx; d[i * 3 + 1] = dy; d[i * 3 + 2] = dz
            Array(STEPS + 1) { s ->
                val k = spread * s / STEPS
                Vector3(base.x + dx * k, base.y + dy * k, base.z + dz * k)
            }
        }
        parts = ps; transforms = ts; table = tab; dirs = d; writtenStep = 0; factor = 0f
    }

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
            if (child.components.get(ModelComponent::class.java) != null) out += child
            else collect(child, out)
        }
    }

    companion object {
        const val STEPS = 100
    }
}
