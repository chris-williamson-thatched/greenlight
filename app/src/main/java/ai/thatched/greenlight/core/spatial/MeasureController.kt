package ai.thatched.greenlight.core.spatial

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Vector3

/**
 * Two-click measure. Each click names the node it hit and a point in model space; the point
 * snaps to the nearest corner of that node's bounding box (model space) when it lies within
 * [SNAP_M] of it, so clicks near a cube's corners read the true edge length; any other click
 * keeps the true hit point. Distance is in model units, i.e. the asset's
 * real metres, independent of the display scale applied to the model.
 */
class MeasureController(private val model: Entity) {
    private var first: Vector3? = null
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
            return null
        }
        first = null
        lastCm = Vector3.distance(a, p) * 100f
        return lastCm
    }

    fun reset() {
        first = null
    }

    /** Snaps to the nearest bbox corner only when the hit is within [SNAP_M] of it; otherwise the true hit point. */
    fun snapNearCorner(node: Entity, p: Vector3): Vector3 {
        val k = snapToCorner(node, p)
        return if (Vector3.distance(k, p) <= SNAP_M) k else p
    }

    fun snapToCorner(node: Entity, p: Vector3): Vector3 {
        val box = node.getVisualBounds(model, true, false)
        val c = box.center
        val h = box.halfExtent
        val x = if (p.x >= c.x) c.x + h.x else c.x - h.x
        val y = if (p.y >= c.y) c.y + h.y else c.y - h.y
        val z = if (p.z >= c.z) c.z + h.z else c.z - h.z
        return Vector3(x, y, z)
    }

    companion object {
        private const val MIN_SIDE = 0.002f
        const val SNAP_M = 0.03f

        /** Gives every mesh node a box collider (its own bounds) so ray clicks hit the part. */
        fun addColliders(root: Entity): Int {
            var n = 0
            if (root.components.get(ModelComponent::class.java) != null) {
                val b = root.getVisualBounds(root, true, false)
                val h = b.halfExtent
                // Flat or empty meshes have a zero side; the SDK rejects a zero-size box (INVALID_ARGS).
                val size = Vector3(maxOf(h.x * 2f, MIN_SIDE), maxOf(h.y * 2f, MIN_SIDE), maxOf(h.z * 2f, MIN_SIDE))
                try {
                    root.components.set(
                        CollisionComponent(
                            listOf(ShapeResource.createBox(size).offsetByTranslation(b.center)),
                            PhysicsMaterialResource(),
                        )
                    )
                    root.components.set(InteractableComponent())
                    n++
                } catch (e: Exception) {
                    android.util.Log.w("Greenlight", "collider skipped node=${root.getName()} size=$size: ${e.message}")
                }
            }
            for (c in root.getChildren()) n += addColliders(c)
            return n
        }
    }
}
