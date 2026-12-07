package ai.thatched.greenlight.core.designsystem

// Values copied verbatim from BRAND.lock (app "greenlight", version 0); scripts/check-tokens.py fails on drift.

/** One theme of the brand palette, as ARGB longs ready for Compose `Color(Long)`. */
data class BrandPalette(
    val bg: Long,
    val surface: Long,
    val ink: Long,
    val muted: Long,
    val line: Long,
    val accent: Long,
    val tint: Long,
    val highlight: Long,
    val success: Long,
    val warn: Long,
    val error: Long
)

object BrandTokens {
    val Light = BrandPalette(
        bg = 0xFFF7F6F2,
        surface = 0xFFFFFFFF,
        ink = 0xFF15191E,
        muted = 0xFF5A6470,
        line = 0xFFD9DDE2,
        accent = 0xFF26BFBF,
        tint = 0xFFDFF5F5,
        highlight = 0xFFCFE600,
        success = 0xFF1F8A4C,
        warn = 0xFFB86E00,
        error = 0xFFC0392B
    )

    val Dark = BrandPalette(
        bg = 0xFF0F1216,
        surface = 0xFF171C22,
        ink = 0xFFECEEF1,
        muted = 0xFF9AA4AE,
        line = 0xFF2A323B,
        accent = 0xFF26BFBF,
        tint = 0xFF123A3A,
        highlight = 0xFFCFE600,
        success = 0xFF3FBF73,
        warn = 0xFFE0A030,
        error = 0xFFF0655A
    )

    val Chart = listOf(0xFF26BFBF, 0xFFCFE600, 0xFFF0655A, 0xFF8A9BB0, 0xFFE0A030)

    const val FONT_DISPLAY = "Space Grotesk"
    const val FONT_BODY = "IBM Plex Sans"
    const val FONT_MONO = "JetBrains Mono"

    fun palette(dark: Boolean): BrandPalette = if (dark) Dark else Light
}
