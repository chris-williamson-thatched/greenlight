package ai.thatched.greenlight.core.spatial

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RevisionDiffTest {
    private fun fixture(name: String) = File("../testing/fixtures/$name")

    /** Mesh nodes of a GLB scene as diff nodes (paths from the scene root, bounds from accessor min/max). */
    private fun nodes(f: File): List<RevisionDiff.Node> {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val len = b.getInt(12)
        val j = Json.parseToJsonElement(String(f.readBytes(), 20, len)).jsonObject
        val all = j["nodes"]!!.jsonArray
        val meshes = j["meshes"]!!.jsonArray
        val acc = j["accessors"]!!.jsonArray
        fun arr(o: JsonObject, k: String, d: FloatArray) = (o[k] as? JsonArray)?.map { it.jsonPrimitive.float }?.toFloatArray() ?: d
        val paths = ArrayList<String>()
        val out = ArrayList<Triple<Int, String, Unit>>()
        fun walk(i: Int, prefix: String) {
            val n = all[i].jsonObject
            val name = n["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val p = if (prefix.isEmpty()) name else "$prefix/$name"
            if (n["mesh"] != null) {
                paths += p
                out += Triple(i, p, Unit)
            }
            (n["children"] as? JsonArray)?.forEach { walk(it.jsonPrimitive.int, p) }
        }
        j["scenes"]!!.jsonArray[0].jsonObject["nodes"]!!.jsonArray.forEach { walk(it.jsonPrimitive.int, "") }
        val unique = RevisionDiff.uniquePaths(paths)
        return out.mapIndexed { k, (i, _, _) ->
            val n = all[i].jsonObject
            val pos = acc[
                meshes[n["mesh"]!!.jsonPrimitive.int].jsonObject["primitives"]!!.jsonArray[0]
                    .jsonObject["attributes"]!!.jsonObject["POSITION"]!!.jsonPrimitive.int
            ].jsonObject
            RevisionDiff.Node(
                unique[k],
                arr(n, "translation", FloatArray(3)),
                arr(n, "rotation", floatArrayOf(0f, 0f, 0f, 1f)),
                arr(n, "scale", floatArrayOf(1f, 1f, 1f)),
                arr(pos, "min", FloatArray(3)),
                arr(pos, "max", FloatArray(3)),
                pos["count"]!!.jsonPrimitive.int
            )
        }
    }

    @Test fun fixturePairIsThreeAddedTwoChangedOneRemoved() {
        val v1 = nodes(fixture("diff-v1.glb"))
        val v2 = nodes(fixture("diff-v2.glb"))
        val d = RevisionDiff(v1, v2).runAll()
        assertEquals(3, d.added)
        assertEquals(2, d.changed)
        assertEquals(1, d.removedCount)
        assertEquals(1, d.same)
        val kinds = v2.indices.associate { v2[it].path.substringAfterLast('/') to d.newKind[it] }
        assertEquals(RevisionDiff.Kind.CHANGED, kinds["Bottle_Shell"])
        assertEquals(RevisionDiff.Kind.CHANGED, kinds["Pump_Base"])
        assertEquals(RevisionDiff.Kind.SAME, kinds["Filter_Core"])
        for (n in listOf("Cap_Ring", "Side_Clip", "Drip_Tray")) assertEquals(RevisionDiff.Kind.ADDED, kinds[n])
        assertEquals("Mount_Bracket", v1[v1.indices.single { d.removed[it] }].path.substringAfterLast('/'))
    }

    @Test fun sameRevisionHasNoDiff() {
        val v1 = nodes(fixture("diff-v1.glb"))
        val d = RevisionDiff(v1, v1).runAll()
        assertEquals(0, d.added + d.changed + d.removedCount)
        assertEquals(v1.size, d.same)
    }

    @Test fun changeBelowToleranceIsSame() {
        fun n(x: Float, v: Int = 8, q: FloatArray = floatArrayOf(0f, 0f, 0f, 1f)) =
            RevisionDiff.Node("a", floatArrayOf(x, 0f, 0f), q, floatArrayOf(1f, 1f, 1f), FloatArray(3), floatArrayOf(1f, 1f, 1f), v)
        assertEquals(1, RevisionDiff(listOf(n(0f)), listOf(n(0.0004f))).runAll().same)
        assertEquals(1, RevisionDiff(listOf(n(0f)), listOf(n(0.01f))).runAll().changed)
        assertEquals(1, RevisionDiff(listOf(n(0f)), listOf(n(0f, v = 9))).runAll().changed)
        // q and -q are one rotation.
        assertEquals(1, RevisionDiff(listOf(n(0f)), listOf(n(0f, q = floatArrayOf(0f, 0f, 0f, -1f)))).runAll().same)
    }

    @Test fun matchingIsTimeSlicedAcrossFrames() {
        val big = (0 until 1000).map {
            RevisionDiff.Node(
                "p$it",
                FloatArray(3),
                floatArrayOf(0f, 0f, 0f, 1f),
                floatArrayOf(1f, 1f, 1f),
                FloatArray(3),
                FloatArray(3),
                3
            )
        }
        val d = RevisionDiff(big, big.drop(1))
        // Fake clock: every read advances 1 us, budget 100 us -> ~100 nodes per slice.
        var t = 0L
        var frames = 0
        while (!d.step(100_000L) {
                t += 1_000L
                t
            }
            ) frames++
        assertTrue("slices=${d.slices}", d.slices > 10)
        assertEquals(1, d.removedCount)
        assertEquals(999, d.same)
    }

    @Test fun repeatedPathsAreMadeUnique() {
        assertEquals(listOf("a", "b", "a#2", "a#3"), RevisionDiff.uniquePaths(listOf("a", "b", "a", "a")))
    }
}
