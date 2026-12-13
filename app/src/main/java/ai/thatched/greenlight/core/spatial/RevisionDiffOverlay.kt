package ai.thatched.greenlight.core.spatial

import ai.thatched.greenlight.core.designsystem.BrandTokens
import android.util.Log
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.DrawOrderGroup
import com.pico.spatial.core.ecs.DrawOrderGroupComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Vector3

/**
 * Shows a [RevisionDiff] of the open model (v2) against its previous revision (v1) on device. Added
 * parts take the BRAND.lock success tint, changed parts the warn tint; removed parts stay visible as a
 * see-through red ghost taken from v1, drawn on top of the shell, and join the highlighter, so the Part row and select work on them too.
 *
 * The three tint materials are built once from the lock's status tokens. Reading the parts and matching
 * them both run in 4 ms slices, one slice per frame, so a large model never costs one long frame.
 */
class RevisionDiffOverlay(private val hl: GazeAndRayHighlighter) {
    private val addMat: Material = mat(BrandTokens.Dark.success, 1f)

    // The changed shell is see-through (lit, depth not written): the emulator renderer ignores the ghost's
    // depthTest(false) and draw order (round 5 dump: ghost in place inside the shell, red material set, unseen).
    private val changeMat: Material = runCatching {
        PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(GazeAndRayHighlighter.token(BrandTokens.Dark.warn, 1f))
            setRoughness(0.6f)
            setMetallic(0f)
            setOpacity(SHELL)
            setDepthWrite(false)
            toGlobal()
        } as Material
    }.getOrElse { mat(BrandTokens.Dark.warn, 1f) }

    // Removed parts usually sit inside the v2 shell: the ghost skips the depth test and blends at GHOST
    // opacity. Without a draw order the opaque shell is drawn after it and paints it out (round 5 dump:
    // ghost enabled, in place, ghost material set, yet unseen), so v2 parts and the ghost share one
    // DrawOrderGroup with the ghost last.
    private val ghostMat: Material = runCatching {
        PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
            val red = GazeAndRayHighlighter.token(BrandTokens.Dark.error, 1f)
            setBaseColor(red)
            setEmissiveColor(red)
            setRoughness(0.6f)
            setMetallic(0f)
            setOpacity(GHOST)
            setDepthTest(false)
            setDepthWrite(false)
            toGlobal()
        } as Material
    }.getOrElse {
        UnlitMaterial.create().apply {
            setBaseColor(GazeAndRayHighlighter.token(BrandTokens.Dark.error, 1f))
            setBlendingMode(BlendingMode.TRANSPARENT)
            setOpacity(GHOST)
            setDepthTest(false)
            setDepthWrite(false)
            toGlobal()
        }
    }

    private var v1: Entity? = null
    var added = 0
        private set
    var changed = 0
        private set
    var removed = 0
        private set
    val active: Boolean get() = v1 != null

    /**
     * Diffs [model] against [old] (loaded, not yet in the scene) and paints the result. [old] becomes a
     * child of [model] with no transform of its own, so its ghosts follow every move, grow and tilt of v2;
     * it is destroyed by [off] or together with [model]. [raw] is a fresh copy of v2 itself: placing the
     * model moves its parts, so v2 placement is read from [raw] (same walk order) and [raw] is destroyed.
     */
    suspend fun compare(model: Entity, old: Entity, raw: Entity? = null): Boolean {
        off()
        v1 = old
        val newMeshes = ArrayList<Entity>().also { meshes(model, it) }
        val oldMeshes = ArrayList<Entity>().also { meshes(old, it) }
        val rawMeshes = raw?.let { r -> ArrayList<Entity>().also { meshes(r, it) } }?.takeIf { it.size == newMeshes.size }
        val newNodes = if (raw != null && rawMeshes != null) {
            model.addChild(raw)
            nodes(raw, rawMeshes).also { runCatching { raw.destroy() } }
        } else {
            runCatching { raw?.destroy() }
            nodes(model, newMeshes)
        }
        model.addChild(old)
        val oldNodes = nodes(old, oldMeshes)
        val diff = RevisionDiff(oldNodes, newNodes)
        while (!diff.step(BUDGET)) withFrameNanos { }
        if (v1 !== old) return false
        added = diff.added
        changed = diff.changed
        removed = diff.removedCount
        for (i in newNodes.indices) {
            if (diff.newKind[i] == RevisionDiff.Kind.CHANGED) Log.i(TAG, "DIFF_PART changed=${newNodes[i].path} why=${diff.why(i)}")
            val p = hl.partOf(newMeshes[i]).takeIf { it >= 0 } ?: continue
            when (diff.newKind[i]) {
                RevisionDiff.Kind.ADDED -> hl.tint(p, addMat)
                RevisionDiff.Kind.CHANGED -> hl.tint(p, changeMat)
                else -> Unit
            }
        }
        // Only removed parts of v1 stay; the rest would sit exactly on top of v2.
        for (j in oldMeshes.indices) {
            val e = oldMeshes[j]
            if (diff.removed[j]) {
                hl.adopt(e, oldNodes[j].path.substringAfterLast('/') + " (removed)")
                hl.tint(hl.partCount - 1, ghostMat)
            } else {
                e.enabled = false
            }
        }
        val group = DrawOrderGroup.create()
        for (e in newMeshes) e.components.set(DrawOrderGroupComponent(group, 0))
        for (j in oldMeshes.indices) if (diff.removed[j]) {
            oldMeshes[j].components.set(DrawOrderGroupComponent(group, 1))
            dumpGhost(oldMeshes[j])
        }
        Log.i(TAG, "DIFF_DONE added=$added changed=$changed removed=$removed slices=${diff.slices}")
        return true
    }

    /** Clears tints, drops the ghosts from the highlighter and destroys the v1 copy. */
    fun off() {
        val old = v1 ?: return
        v1 = null
        hl.clearTints()
        hl.dropAdopted()
        runCatching { old.destroy() }
        added = 0
        changed = 0
        removed = 0
    }

    /** The model (and v1 under it) is already destroyed: forget the state, destroy nothing. */
    fun forget() {
        v1 = null
        added = 0
        changed = 0
        removed = 0
    }

    // Evidence for "the ghost is missing": enabled chain, world bounds and material of a removed part.
    private fun dumpGhost(e: Entity) {
        var top: Entity = e
        val chain = StringBuilder()
        var cur: Entity? = e
        while (cur != null) {
            chain.append(cur.getName().ifBlank { "?" }).append(if (cur.enabled) "+" else "-").append('<')
            top = cur
            cur = cur.getParent()
        }
        val b = MeasureController.trueBounds(e)
        val lo = b?.let { top.convertPositionFrom(it.first, e) }
        val hi = b?.let { top.convertPositionFrom(it.second, e) }
        val mc = e.components.get(ModelComponent::class.java)
        val mats = runCatching { (0 until mc!!.materials.size).joinToString { k -> mc.materials.get(k)?.javaClass?.simpleName ?: "null" } }
            .getOrElse { "err:${it.javaClass.simpleName}" }
        Log.i(
            TAG,
            "GHOST_DUMP name=${e.getName()} chain=$chain wb=${lo?.let {
                "%.3f,%.3f,%.3f".format(
                    it.x,
                    it.y,
                    it.z
                )
            }}..${hi?.let { "%.3f,%.3f,%.3f".format(it.x, it.y, it.z) }} mats=$mats"
        )
    }

    // Same walk as the highlighter's collect(), so the order of parts matches.
    private fun meshes(e: Entity, out: ArrayList<Entity>) {
        for (child in e.getChildren()) {
            if (child.components.get(ModelComponent::class.java) != null) out += child else meshes(child, out)
        }
    }

    private suspend fun nodes(root: Entity, meshes: List<Entity>): List<RevisionDiff.Node> {
        val paths = RevisionDiff.uniquePaths(meshes.map { pathOf(it, root) })
        val out = ArrayList<RevisionDiff.Node>(meshes.size)
        var t0 = System.nanoTime()
        for (i in meshes.indices) {
            out += node(meshes[i], root, paths[i])
            if (System.nanoTime() - t0 > BUDGET) {
                withFrameNanos { }
                t0 = System.nanoTime()
            }
        }
        return out
    }

    // Placement is read in the revision root's space (origin and two axis tips), not from the part's own
    // TransformComponent: a freshly loaded copy can lack that component, which reads as the origin.
    private fun node(e: Entity, root: Entity, path: String): RevisionDiff.Node {
        val o = root.convertPositionFrom(ZERO, e)
        val x = root.convertPositionFrom(UX, e)
        val y = root.convertPositionFrom(UY, e)
        val b = MeasureController.trueBounds(e)
        val mc = e.components.get(ModelComponent::class.java)
        val mesh = runCatching { mc?.javaClass?.getMethod("getMesh")?.invoke(mc) as MeshResource? }.getOrNull()
        val verts = runCatching { mesh?.getPositions()?.size ?: 0 }.getOrDefault(0) / 3
        return RevisionDiff.Node(
            path,
            floatArrayOf(o.x, o.y, o.z),
            floatArrayOf(x.x - o.x, x.y - o.y, x.z - o.z, 0f),
            floatArrayOf(y.x - o.x, y.y - o.y, y.z - o.z),
            b?.first?.let { floatArrayOf(it.x, it.y, it.z) } ?: FloatArray(3),
            b?.second?.let { floatArrayOf(it.x, it.y, it.z) } ?: FloatArray(3),
            verts
        )
    }

    // Name path from the model root, blank (unnamed) nodes skipped, as in the unit test's GLB reader.
    private fun pathOf(e: Entity, root: Entity): String {
        val names = ArrayList<String>()
        var cur: Entity? = e
        while (cur != null && cur !== root) {
            val n = cur.getName()
            if (n.isNotBlank()) names += n
            cur = cur.getParent()
        }
        return names.asReversed().joinToString("/")
    }

    companion object {
        private const val TAG = "Greenlight"
        private const val BUDGET = 4_000_000L

        /** Opacity of the removed-part ghost: see-through red, so it reads as "gone", not as a part. */
        private const val GHOST = 0.6f

        /** Opacity of a changed shell, so a removed part inside it shows through. */
        private const val SHELL = 0.55f
        private val ZERO = Vector3(0f, 0f, 0f)
        private val UX = Vector3(1f, 0f, 0f)
        private val UY = Vector3(0f, 1f, 0f)

        // Lit, so a tinted part keeps its shading and reads as a shape, not a flat cut-out.
        private fun mat(v: Long, f: Float): Material = runCatching {
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(GazeAndRayHighlighter.token(v, f))
                setRoughness(0.6f)
                setMetallic(0f)
                toGlobal()
            } as Material
        }.getOrElse {
            UnlitMaterial.create().apply {
                setBaseColor(GazeAndRayHighlighter.token(v, f))
                toGlobal()
            }
        }
    }
}
