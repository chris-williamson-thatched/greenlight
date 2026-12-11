package ai.thatched.greenlight.core.spatial

import kotlin.math.roundToInt

/** Section-plane quantisation shared by the plane table and the drag handle (pure, unit-tested). */
object SectionMath {
    const val MIN_Y = -0.7f
    const val MAX_Y = 0.7f
    const val STEP = 0.0005f
    const val DIRTY_EPS = 0.0005f
    val STEPS = ((MAX_Y - MIN_Y) / STEP).roundToInt()

    fun yToIndex(y: Float): Int = ((y.coerceIn(MIN_Y, MAX_Y) - MIN_Y) / STEP).roundToInt().coerceIn(0, STEPS)

    fun indexToY(i: Int): Float = MIN_Y + i * STEP
}
