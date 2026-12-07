package ai.thatched.greenlight.core.spatial

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3

/**
 * A grabbable puck. The controller ray needs an InteractableComponent plus a CollisionComponent
 * to hit an entity; without them spatial gestures never fire (kill-test finding K3).
 * [value] is the handle's travel in metres along y, clamped to [min, max].
 */
class InputHandle(
    name: String,
    private val baseX: Float,
    private val baseY: Float,
    private val baseZ: Float,
    color: Color4,
    private val min: Float,
    private val max: Float,
) {
    val entity: Entity = Entity().apply {
        setName(name)
        components.set(
            ModelComponent(
                MeshResource.createBox(Vector3(SIZE, SIZE * 0.5f, SIZE), SIZE * 0.2f),
                UnlitMaterial.create().apply { setBaseColor(color) },
            )
        )
        components.set(TransformComponent().apply { setPosition(Vector3(baseX, baseY, baseZ)) })
        components.set(InteractableComponent())
        components.set(
            CollisionComponent(
                listOf(ShapeResource.createBox(Vector3(HIT, HIT * 0.6f, HIT))),
                PhysicsMaterialResource(),
            )
        )
        enabled = true
    }

    // Static invisible rail over the whole travel: the puck moves with the value, so a second drag
    // that starts where the puck used to be would miss it. A grab anywhere on the rail catches the handle.
    val rail: Entity = Entity().apply {
        setName("$name.rail")
        components.set(TransformComponent().apply { setPosition(Vector3(baseX, baseY + (min + max) * 0.5f, baseZ)) })
        components.set(InteractableComponent())
        components.set(
            CollisionComponent(
                listOf(ShapeResource.createBox(Vector3(HIT, (max - min) + HIT, HIT))),
                PhysicsMaterialResource(),
            )
        )
        enabled = true
    }

    // Puck positions, one per millimetre of travel, built once: moving the puck allocates nothing.
    private val steps = ((max - min) * 1000f).toInt()
    private val positions = Array(steps + 1) { Vector3(baseX, baseY + min + it / 1000f, baseZ) }
    private var transform: TransformComponent? = null

    var value = 0f
        private set

    /** Adds [dy] metres of travel; returns true when the value changed. Moves the puck with it. */
    fun dragBy(dy: Float): Boolean = set(value + dy)

    fun set(v: Float): Boolean {
        val next = v.coerceIn(min, max)
        if (next == value) return false
        value = next
        val t = transform ?: entity.components.get(TransformComponent::class.java)!!.also { transform = it }
        t.setPosition(positions[((next - min) * 1000f).toInt().coerceIn(0, steps)])
        return true
    }

    companion object {
        const val SIZE = 0.06f
        const val HIT = 0.12f
    }
}
