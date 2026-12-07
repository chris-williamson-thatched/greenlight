package ai.thatched.greenlight.core.designsystem

import kotlin.math.pow

/** WCAG 2.x contrast ratio between two opaque ARGB colours. */
object Contrast {
    // WCAG 2.x relative-luminance constants (sRGB transfer curve and Rec. 709 weights).
    private const val FLARE = 0.05
    private const val CHANNEL_MAX = 255.0
    private const val LINEAR_LIMIT = 0.03928
    private const val LINEAR_SLOPE = 12.92
    private const val GAMMA_OFFSET = 0.055
    private const val GAMMA_SCALE = 1.055
    private const val GAMMA = 2.4
    private const val WEIGHT_R = 0.2126
    private const val WEIGHT_G = 0.7152
    private const val WEIGHT_B = 0.0722
    private const val SHIFT_R = 16
    private const val SHIFT_G = 8
    private const val CHANNEL_MASK = 0xFFL

    fun ratio(a: Long, b: Long): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + FLARE) / (minOf(la, lb) + FLARE)
    }

    fun luminance(argb: Long): Double {
        fun channel(shift: Int): Double {
            val c = ((argb shr shift) and CHANNEL_MASK) / CHANNEL_MAX
            return if (c <= LINEAR_LIMIT) c / LINEAR_SLOPE else ((c + GAMMA_OFFSET) / GAMMA_SCALE).pow(GAMMA)
        }
        return WEIGHT_R * channel(SHIFT_R) + WEIGHT_G * channel(SHIFT_G) + WEIGHT_B * channel(0)
    }

    /** Text/background pairs the app actually draws; every one must reach [MIN_TEXT].  */
    fun textPairs(p: BrandPalette): Map<String, Pair<Long, Long>> = mapOf(
        "ink/bg" to (p.ink to p.bg),
        "ink/surface" to (p.ink to p.surface),
        "ink/tint" to (p.ink to p.tint)
    )

    const val MIN_TEXT = 7.0
}
