package ai.thatched.greenlight.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandTokensTest {
    @Test
    fun textPairsReachSevenToOneInBothThemes() {
        for (dark in listOf(false, true)) {
            for ((name, pair) in Contrast.textPairs(BrandTokens.palette(dark))) {
                val r = Contrast.ratio(pair.first, pair.second)
                assertTrue("$name dark=$dark ratio=$r", r >= Contrast.MIN_TEXT)
            }
        }
    }

    @Test
    fun contrastMatchesKnownValues() {
        assertEquals(21.0, Contrast.ratio(0xFF000000, 0xFFFFFFFF), 0.01)
        assertEquals(1.0, Contrast.ratio(0xFF26BFBF, 0xFF26BFBF), 0.0001)
    }

    @Test
    fun themesDifferAndAccentIsShared() {
        assertNotEquals(BrandTokens.Light.bg, BrandTokens.Dark.bg)
        assertEquals(BrandTokens.Light.accent, BrandTokens.Dark.accent)
        assertEquals(5, BrandTokens.Chart.size)
        assertEquals("Space Grotesk", BrandTokens.FONT_DISPLAY)
        assertTrue(BrandTokens.FONT_BODY.isNotEmpty() && BrandTokens.FONT_MONO.isNotEmpty())
    }
}
