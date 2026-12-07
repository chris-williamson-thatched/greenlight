package ai.thatched.greenlight.core.spatial

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.portal.PortalPlane
import com.pico.spatial.core.ecs.portal.PortalPlaneType
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs

/**
 * Moves the portal's custom clipping plane. y is portal-relative metres.
 *
 * PortalPlane is immutable, so every plane the controller can write is built once up front:
 * one per 0.5 mm step over [MIN_Y, MAX_Y], for both normals. A write is a table lookup and
 * happens only when the quantized y or the normal changed (|dy| >= 0.5 mm): no per-frame allocation.
 */
class PortalSectionController(private val portal: Entity) {
    private val down = Array(STEPS + 1) { PortalPlane(Vector3(0f, MIN_Y + it * STEP, 0f), Vector3(0f, -1f, 0f)) }
    private val up = Array(STEPS + 1) { PortalPlane(Vector3(0f, MIN_Y + it * STEP, 0f), Vector3(0f, 1f, 0f)) }
    private var component: PortalComponent? = null
    private var writtenIndex = -1
    private var writtenFlip = false

    /** Last y written to the portal (quantized, metres). */
    var y = 0f
        private set
    var flipped = false
        private set

    fun setY(target: Float): Boolean {
        y = indexToY(yToIndex(target))
        return write()
    }

    fun setFlipped(value: Boolean): Boolean {
        flipped = value
        return write()
    }

    /** Removes the plane (no section); the next setY writes again. */
    fun clear() {
        portal().clearCustomPlane(PortalPlaneType.CLIPPING)
        writtenIndex = -1
        flipped = false
        writtenFlip = false
    }

    /** y read back from the portal component, NaN when no plane is set. */
    fun readbackY(): Float =
        if (portal().hasCustomPlane(PortalPlaneType.CLIPPING)) portal().customClippingPlane.position.y else Float.NaN

    private fun write(): Boolean {
        val index = yToIndex(y)
        if (index == writtenIndex && flipped == writtenFlip) return false
        if (writtenIndex >= 0 && flipped == writtenFlip && abs(index - writtenIndex) * STEP < DIRTY_EPS) return false
        portal().customClippingPlane = if (flipped) up[index] else down[index]
        writtenIndex = index
        writtenFlip = flipped
        return true
    }

    private fun portal(): PortalComponent = component ?: portal.components.get(PortalComponent::class.java)!!.also { component = it }

    companion object {
        const val MIN_Y = SectionMath.MIN_Y
        const val MAX_Y = SectionMath.MAX_Y
        const val STEP = SectionMath.STEP
        const val DIRTY_EPS = SectionMath.DIRTY_EPS
        val STEPS = SectionMath.STEPS

        fun yToIndex(y: Float): Int = SectionMath.yToIndex(y)

        fun indexToY(i: Int): Float = SectionMath.indexToY(i)
    }
}
