package ai.thatched.greenlight.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetTest {
    private fun meta(used: List<String>) = GlbMetadata(null, null, null, 0, 0, 0, used, emptyList())

    @Test
    fun compressionFlagsFollowExtensions() {
        val m = meta(listOf(GlbMetadata.DRACO, GlbMetadata.QUANTIZATION))
        assertTrue(m.isDraco)
        assertTrue(m.isQuantized)
        assertFalse(m.isMeshopt)
        assertTrue(meta(listOf(GlbMetadata.MESHOPT)).isMeshopt)
    }

    @Test
    fun loadStepsGrow() {
        val fractions = LoadStep.entries.map { it.fraction }
        assertEquals(fractions.sorted(), fractions)
        val loading = LoadState.Loading("a", LoadStep.READ, LoadStep.READ.fraction)
        assertEquals(0.15f, loading.fraction)
        val info = AssetInfo("a", "/a", 1, "x", meta(emptyList()), lastLoadMs = 5)
        assertEquals(5L, (LoadState.Loaded(info, 5, true)).loadMs)
        assertTrue(LoadState.Failed("a", "b") != LoadState.Idle)
    }
}
