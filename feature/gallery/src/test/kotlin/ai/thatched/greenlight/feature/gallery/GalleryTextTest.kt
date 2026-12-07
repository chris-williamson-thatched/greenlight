package ai.thatched.greenlight.feature.gallery

import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.GlbMetadata
import ai.thatched.greenlight.core.model.LoadState
import ai.thatched.greenlight.core.model.LoadStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GalleryTextTest {
    private val meta =
        GlbMetadata(
            generator = "g",
            copyright = null,
            licence = null,
            triangleCount = 49_936,
            meshCount = 5,
            nodeCount = 5,
            extensionsUsed = listOf("KHR_draco_mesh_compression"),
            extensionsRequired = emptyList()
        )
    private val asset = AssetInfo("stress-50k", "/m.glb", 3_180_832, "ab", meta, lastLoadMs = 310, coldLoadMs = 1_240)

    @Test
    fun badgeShowsWarmAndColdSeconds() {
        assertEquals(Badge("warm 0.31 s", true), GalleryText.badge(LoadState.Loaded(asset, 310, true)))
        assertEquals(Badge("cold 1.24 s", false), GalleryText.badge(LoadState.Loaded(asset, 1_240, false)))
        assertNull(GalleryText.badge(LoadState.Idle))
    }

    @Test
    fun statusAndProgressFollowTheState() {
        val loading = LoadState.Loading("stress-50k", LoadStep.PARSE, 0.5f)
        assertEquals("Loading stress-50k: Reading model info 50%", GalleryText.status(loading))
        assertEquals(0.5f, GalleryText.progress(loading))
        assertEquals("Waiting for a model", GalleryText.status(LoadState.Idle))
        assertEquals(0f, GalleryText.progress(LoadState.Idle))
        assertEquals(1f, GalleryText.progress(LoadState.Loaded(asset, 1, true)))
        assertEquals("stress-50k ready", GalleryText.status(LoadState.Loaded(asset, 1, true)))
        assertEquals("x failed: bad", GalleryText.status(LoadState.Failed("x", "bad")))
        assertEquals(0f, GalleryText.progress(LoadState.Failed("x", "bad")))
    }

    @Test
    fun rowAndTimes() {
        assertEquals("stress-50k · 49,936 tris · 3.0 MB · Draco", GalleryText.row(asset))
        assertEquals("cold 1.24 s  last 0.31 s", GalleryText.times(asset))
        assertEquals("not opened yet", GalleryText.times(asset.copy(lastLoadMs = null, coldLoadMs = null)))
    }
}
