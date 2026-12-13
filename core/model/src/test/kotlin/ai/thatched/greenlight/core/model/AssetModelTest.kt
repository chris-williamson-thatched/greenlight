package ai.thatched.greenlight.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetModelTest {
    private fun meta(licence: String? = null, copyright: String? = null, used: List<String> = emptyList()) =
        GlbMetadata("gen", copyright, licence, 5, 2, 3, used, emptyList())

    private fun asset(m: GlbMetadata, sha: String = "zz") = AssetInfo("A", "/a.glb", 1, sha, m)

    @Test fun compressionFlags() {
        val plain = meta()
        assertFalse(plain.isDraco || plain.isMeshopt || plain.isQuantized)
        val all = meta(used = listOf(GlbMetadata.DRACO, GlbMetadata.MESHOPT, GlbMetadata.QUANTIZATION))
        assertTrue(all.isDraco && all.isMeshopt && all.isQuantized)
    }

    @Test fun licenceOrderIsFileThenBundledThenCopyright() {
        val bundledSha = BundledLicences.bySha256.keys.first()
        assertEquals("MIT", asset(meta(licence = "MIT"), bundledSha).licence)
        assertEquals(BundledLicences.bySha256.getValue(bundledSha), asset(meta(copyright = "c"), bundledSha).licence)
        assertEquals("c", asset(meta(copyright = "c")).licence)
        assertEquals("unknown", asset(meta()).licence)
    }

    @Test fun loadStateAndSteps() {
        val a = asset(meta())
        assertEquals(LoadState.Idle, LoadState.Idle)
        assertEquals("x", LoadState.Failed("n", "x").reason)
        assertTrue(LoadState.Loaded(a, 10, true).warm)
        assertEquals(0.5f, LoadState.Loading("n", LoadStep.PARSE, LoadStep.PARSE.fraction).fraction)
        assertEquals(5, LoadStep.values().size)
        assertEquals("Reading file", LoadStep.READ.label)
        assertNull(a.lastLoadMs)
        assertNull(a.coldLoadMs)
    }
}
