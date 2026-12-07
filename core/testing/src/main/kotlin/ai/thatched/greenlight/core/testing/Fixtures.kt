package ai.thatched.greenlight.core.testing

import java.io.File

/** Test GLB files kept in core/testing/fixtures. Works from any module's test task. */
object Fixtures {
    val dir: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "core/testing/fixtures") }
            .firstOrNull { it.isDirectory }
            ?: error("core/testing/fixtures not found above ${File("").absolutePath}")
    }

    fun file(name: String): File = File(dir, name).also { require(it.isFile) { "missing fixture $it" } }

    val stress50k: File get() = file("stress-50k.glb")
    val cube1m: File get() = file("cube-1m.glb")
}
