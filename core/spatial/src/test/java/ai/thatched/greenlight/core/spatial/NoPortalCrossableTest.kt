package ai.thatched.greenlight.core.spatial

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The model inside the portal world must never carry PortalCrossableComponent: with it, the
 * portal's custom clipping plane ignores the model and the section cut disappears (kill-test trap).
 */
class NoPortalCrossableTest {
    private fun sources(): List<File> {
        var root = File("").absoluteFile
        while (!File(root, "settings.gradle.kts").exists()) root = root.parentFile ?: error("repo root not found")
        return listOf(File(root, "app/src/main"), File(root, "core/spatial/src/main"))
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
    }

    @Test
    fun noSourceAddsPortalCrossable() {
        val files = sources()
        assertTrue("expected Kotlin sources to scan", files.size >= 5)
        val offenders = files.filter { f ->
            f.readLines().any { line ->
                val t = line.trimStart()
                !t.startsWith("//") && !t.startsWith("*") && line.contains("PortalCrossableComponent(")
            }
        }
        assertEquals("PortalCrossableComponent constructed in: $offenders", emptyList<File>(), offenders)
    }

    @Test
    fun sectionPlaneTableCoversRangeAtHalfMillimetre() {
        for (mm in -500..500) {
            val y = mm / 1000f
            val q = SectionMath.indexToY(SectionMath.yToIndex(y))
            assertTrue("y=$y snapped to $q", kotlin.math.abs(q - y) <= 0.00026f)
        }
    }
}
