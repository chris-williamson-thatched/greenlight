package ai.thatched.greenlight.core.spatial

import android.os.Trace
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.yield

/**
 * Two-click measure. Each click names the node it hit and a point in model space; the point
 * snaps to the nearest corner of that node's bounding box (model space) when it lies within
 * [SNAP_M] of it, so clicks near a cube's corners read the true edge length; any other click
 * keeps the true hit point. Distance is in model units, i.e. the asset's
 * real metres, independent of the display scale applied to the model.
 */
class MeasureController(private val model: Entity) {
    private var first: Vector3? = null
    private var firstRaw: Vector3? = null

    /** Distance in cm between the unsnapped hit points of the last completed pair (logging only). */
    var lastRawCm = Float.NaN
        private set
    var lastCm = Float.NaN
        private set

    /** Corner snap on/off; off keeps every raw hit point (used to check the hit itself). */
    var snap = true

    /** Returns the distance in cm when this click completes a pair, else null. */
    fun click(node: Entity, pointModel: Vector3): Float? {
        val p = if (snap) snapNearCorner(node, pointModel) else pointModel
        val a = first
        if (a == null) {
            first = p
            firstRaw = pointModel
            return null
        }
        first = null
        firstRaw?.let { lastRawCm = Vector3.distance(it, pointModel) * 100f }
        firstRaw = null
        lastCm = Vector3.distance(a, p) * 100f
        return lastCm
    }

    fun reset() {
        first = null
        firstRaw = null
    }

    /** Snaps to the nearest bbox corner only when the hit is within [SNAP_M] of it; otherwise the true hit point. */
    fun snapNearCorner(node: Entity, p: Vector3): Vector3 {
        val k = snapToCorner(node, p)
        return if (Vector3.distance(k, p) <= SNAP_M) k else p
    }

    fun snapToCorner(node: Entity, p: Vector3): Vector3 {
        // True local bounds (from CPU vertices), not getVisualBounds: on KHR_mesh_quantization
        // models the SDK's bounds are the raw int16 range, 32767x too large.
        val (lo, hi) = trueBounds(node) ?: return p
        val q = node.convertPositionFrom(p, model)
        val c = Vector3((lo.x + hi.x) / 2f, (lo.y + hi.y) / 2f, (lo.z + hi.z) / 2f)
        val k = Vector3(if (q.x >= c.x) hi.x else lo.x, if (q.y >= c.y) hi.y else lo.y, if (q.z >= c.z) hi.z else lo.z)
        return model.convertPositionFrom(k, node)
    }

    companion object {
        private const val MIN_SIDE = 0.002f
        const val SNAP_M = 0.03f

        private val SKIP = Regex("(?i)plinth|base|floor|ground|pedestal")
        private val bounds = java.util.WeakHashMap<Entity, Pair<Vector3, Vector3>>()

        /** Node-local min/max of the mesh's CPU vertex positions (already de-quantized), cached. */
        fun trueBounds(e: Entity): Pair<Vector3, Vector3>? {
            bounds[e]?.let { return it }
            val mc = e.components.get(ModelComponent::class.java) ?: return null
            // getMesh() is hidden from Kotlin in SDK 6.3.4 (only getMesh$annotations is visible); reflect.
            val mesh = runCatching { mc.javaClass.getMethod("getMesh").invoke(mc) as MeshResource? }.getOrNull() ?: return null
            val pos = mesh.getPositions()
            if (pos.size < 3) return null
            var lx = Float.MAX_VALUE
            var ly = lx
            var lz = lx
            var hx = -Float.MAX_VALUE
            var hy = hx
            var hz = hx
            var i = 0
            while (i + 2 < pos.size) {
                lx = minOf(lx, pos[i])
                ly = minOf(ly, pos[i + 1])
                lz = minOf(lz, pos[i + 2])
                hx = maxOf(hx, pos[i])
                hy = maxOf(hy, pos[i + 1])
                hz = maxOf(hz, pos[i + 2])
                i += 3
            }
            return (Vector3(lx, ly, lz) to Vector3(hx, hy, hz)).also { bounds[e] = it }
        }

        /**
         * Gives every mesh part its own collider: a static triangle mesh of the part (exact hit
         * points, overlapping parts still name the right node), falling back to a tight box from
         * the part's true bounds. Plinth/base/floor nodes get none so they never swallow a tap.
         */
        /** One planned collider: the part, its shape (null = none) and the log line. */
        class PlannedCollider(val node: Entity, val shape: ShapeResource?, val log: String)

        /**
         * Reads part bounds and builds the collider shapes. The SDK only allows this on the main thread,
         * so it yields after every part: one part per main-thread turn, never one long block (T2 < 8 ms).
         */
        suspend fun planColliders(root: Entity, out: MutableList<PlannedCollider> = mutableListOf()): List<PlannedCollider> {
            Trace.beginSection("GL/planCollider")
            val mc = root.components.get(ModelComponent::class.java)
            if (mc != null && !SKIP.containsMatchIn(root.getName())) {
                val tb = trueBounds(root)
                val mesh = runCatching { mc.javaClass.getMethod("getMesh").invoke(mc) as MeshResource? }.getOrNull()
                val shape = runCatching { ShapeResource.createStaticMesh(mesh!!) }.getOrNull()
                    ?: tb?.let { (lo, hi) ->
                        val size = Vector3(maxOf(hi.x - lo.x, MIN_SIDE), maxOf(hi.y - lo.y, MIN_SIDE), maxOf(hi.z - lo.z, MIN_SIDE))
                        val centre = Vector3((lo.x + hi.x) / 2f, (lo.y + hi.y) / 2f, (lo.z + hi.z) / 2f)
                        ShapeResource.createBox(size).offsetByTranslation(centre)
                    }
                val kind = if (mesh != null && shape != null && tb != null) "mesh" else "box"
                out += PlannedCollider(root, shape, "collider node=${root.getName()} kind=$kind lo=${tb?.first} hi=${tb?.second}")
            }
            val kids = root.getChildren().toList()
            Trace.endSection()
            yield()
            for (c in kids) planColliders(c, out)
            return out
        }

        /** Attaches planned colliders (main thread: changes the scene). */
        fun applyColliders(plan: List<PlannedCollider>): Int {
            var n = 0
            for (p in plan) {
                try {
                    if (p.shape != null) {
                        p.node.components.set(CollisionComponent(listOf(p.shape), PhysicsMaterialResource()))
                        p.node.components.set(InteractableComponent())
                        n++
                    }
                } catch (e: Exception) {
                    android.util.Log.w("Greenlight", "collider skipped node=${p.node.getName()}: ${e.message}")
                }
                android.util.Log.i("Greenlight", p.log)
            }
            return n
        }

        suspend fun addColliders(root: Entity): Int = applyColliders(planColliders(root))
    }
}
