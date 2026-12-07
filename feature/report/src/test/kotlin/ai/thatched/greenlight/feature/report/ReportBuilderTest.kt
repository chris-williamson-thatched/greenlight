package ai.thatched.greenlight.feature.report

import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.GlbMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportBuilderTest {
    private fun meta(ext: List<String>, licence: String?) = GlbMetadata("g", null, licence, 49_936, 5, 5, ext, emptyList())

    @Test
    fun emptyReportSaysSo() {
        assertEquals("# Review\n\nNo models opened yet.\n", ReportBuilder.markdown("Review", emptyList()))
    }

    @Test
    fun rowsListCompressionTimesAndLicence() {
        val draco =
            AssetInfo(
                "stress-50k",
                "/a.glb",
                3_145_728,
                "ab",
                meta(listOf("KHR_draco_mesh_compression", "KHR_mesh_quantization"), "CC-BY-4.0"),
                lastLoadMs = 310,
                coldLoadMs = 1_240
            )
        val plain = AssetInfo("cube", "/c.glb", 1_024, "cd", meta(emptyList(), null))
        val md = ReportBuilder.markdown("Review", listOf(draco, plain))
        assertTrue(md.contains("| stress-50k | 49,936 | 3.0 MB | Draco, quantized | 1240 ms | 310 ms | CC-BY-4.0 |"))
        assertTrue(md.contains("| cube | 49,936 | 0.0 MB | none | - | - | unknown |"))
        assertTrue(md.lines()[2].startsWith("| Model |"))
    }

    @Test
    fun meshoptIsNamed() {
        val a = AssetInfo("m", "/m.glb", 0, "x", meta(listOf("EXT_meshopt_compression"), null))
        assertTrue(ReportBuilder.row(a).contains("| meshopt |"))
    }
}
