package ai.thatched.greenlight.core.spatial

import kotlin.math.abs

/**
 * Revision diff (pure, unit-tested): parts of two revisions are matched by name path and each part is
 * classed added, changed, removed or same. Changed = local transform or mesh bounds moved past [tol], or
 * a different vertex count. Matching is time-sliced: [step] works until its budget is spent and is
 * called again next frame, so a large model never costs one long frame.
 */
class RevisionDiff(private val old: List<Node>, private val new: List<Node>, private val tol: Float = TOL) {
    /** One mesh part: name path from the model root, local TRS, mesh bounds (local) and vertex count. */
    class Node(
        val path: String,
        val t: FloatArray,
        val r: FloatArray,
        val s: FloatArray,
        val min: FloatArray,
        val max: FloatArray,
        val vertices: Int
    )

    enum class Kind { ADDED, CHANGED, REMOVED, SAME }

    /** Class of each node of the new revision, by index into the new list. */
    val newKind = arrayOfNulls<Kind>(new.size)

    /** True for each node of the old revision that has no match (removed). */
    val removed = BooleanArray(old.size)

    var added = 0
        private set
    var changed = 0
        private set
    var removedCount = 0
        private set
    var same = 0
        private set
    var done = false
        private set

    /** Number of [step] calls that did work; > 1 shows the slicing on large inputs. */
    var slices = 0
        private set

    private val oldByPath = HashMap<String, Int>()
    private val matched = BooleanArray(old.size)
    private var phase = 0
    private var i = 0

    /** Works until [budgetNanos] has passed on [clock] (checked every node); returns true once all is done. */
    fun step(budgetNanos: Long, clock: () -> Long = System::nanoTime): Boolean {
        if (done) return true
        slices++
        val end = clock() + budgetNanos
        while (clock() < end) {
            when (phase) {
                0 -> if (i < old.size) {
                    oldByPath[old[i].path] = i
                    i++
                } else {
                    phase = 1
                    i = 0
                }
                1 -> if (i < new.size) {
                    classify(i)
                    i++
                } else {
                    phase = 2
                    i = 0
                }
                2 -> if (i < old.size) {
                    if (!matched[i]) {
                        removed[i] = true
                        removedCount++
                    }
                    i++
                } else {
                    done = true
                    return true
                }
            }
        }
        return false
    }

    /** Runs to the end with no budget (tests, small models). */
    fun runAll(): RevisionDiff {
        while (!step(Long.MAX_VALUE / 4)) Unit
        return this
    }

    private fun classify(k: Int) {
        val n = new[k]
        val j = oldByPath[n.path]
        val kind = when {
            j == null -> Kind.ADDED
            else -> {
                matched[j] = true
                if (differs(old[j], n)) Kind.CHANGED else Kind.SAME
            }
        }
        newKind[k] = kind
        when (kind) {
            Kind.ADDED -> added++
            Kind.CHANGED -> changed++
            else -> same++
        }
    }

    /** Debug: which field made new part [k] count as changed, against its matched v1 part. */
    fun why(k: Int): String {
        val a = old[oldByPath[new[k].path] ?: return "added"]
        val b = new[k]
        return listOfNotNull(
            "verts ${a.vertices}->${b.vertices}".takeIf { a.vertices != b.vertices },
            "t ${a.t.toList()}->${b.t.toList()}".takeIf { far(a.t, b.t) },
            "r".takeIf { rotFar(a.r, b.r) },
            "s".takeIf { far(a.s, b.s) },
            "min ${a.min.toList()}->${b.min.toList()}".takeIf { far(a.min, b.min) },
            "max ${a.max.toList()}->${b.max.toList()}".takeIf { far(a.max, b.max) }
        ).joinToString(";")
    }

    private fun differs(a: Node, b: Node): Boolean =
        a.vertices != b.vertices || far(a.t, b.t) || rotFar(a.r, b.r) || far(a.s, b.s) || far(a.min, b.min) || far(a.max, b.max)

    private fun far(a: FloatArray, b: FloatArray): Boolean {
        for (k in a.indices) if (abs(a[k] - b[k]) > tol) return true
        return false
    }

    // q and -q are the same rotation.
    private fun rotFar(a: FloatArray, b: FloatArray): Boolean = far(a, b) && run {
        for (k in a.indices) if (abs(a[k] + b[k]) > tol) return@run true
        false
    }

    companion object {
        /** 1 mm / 0.1% scale / ~0.06 degree: below what a reviewer can see, above float noise. */
        const val TOL = 1e-3f

        /** Name paths made unique: a repeated path gets "#2", "#3", ... in tree order. */
        fun uniquePaths(paths: List<String>): List<String> {
            val seen = HashMap<String, Int>()
            return paths.map { p ->
                val c = (seen[p] ?: 0) + 1
                seen[p] = c
                if (c == 1) p else "$p#$c"
            }
        }
    }
}
