package ai.thatched.greenlight.core.spatial

import ai.thatched.greenlight.core.designsystem.BrandTokens
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4

/**
 * Ray hover and select for model parts. Each part is a node with a ModelComponent; its label is the
 * glTF node name. Materials are swapped, never created, after [attach]: the hover and select
 * materials are built once per model from BRAND.lock tokens and each part's own materials are cached
 * once, so [hover] and [select] allocate nothing on the frame path.
 */
class GazeAndRayHighlighter {
    // Destroying an entity closes every material set on it, and the LOD-first low model shares its
    // materials with the full one; toGlobal() keeps these swap materials and the cached originals
    // alive across that destroy (else paint() hits a closed Material).
    private val hoverMat: Material = newMat(BrandTokens.Dark.highlight)
    private val selectMat: Material = newMat(BrandTokens.Dark.accent)

    private val parts = ArrayList<Entity>()
    private val labels = ArrayList<String>()
    private val arrays = ArrayList<ModelComponent.MaterialArray>()
    private val originals = ArrayList<Array<Material?>>()
    private val index = HashMap<Entity, Int>()

    var hovered = -1
        private set
    var selected = -1
        private set

    val partCount: Int get() = parts.size
    val selectedLabel: String get() = if (selected < 0) "" else labels[selected]
    val hoveredLabel: String get() = if (hovered < 0) "" else labels[hovered]
    fun label(i: Int): String = labels[i]
    fun part(i: Int): Entity = parts[i]

    /** Collects the parts under [model] and caches their materials; call once per loaded model. */
    fun attach(model: Entity) {
        // The previous model is already destroyed here, so its materials are dropped, not restored.
        drop()
        collect(model, model)
    }

    private fun drop() {
        parts.clear(); labels.clear(); arrays.clear(); originals.clear(); index.clear()
        hovered = -1; selected = -1
    }

    fun clear() {
        restoreAll()
        drop()
    }

    /** Index of the part [e] belongs to (walking up the parents), or -1. */
    fun partOf(e: Entity?): Int {
        var cur = e
        while (cur != null) {
            val i = index[cur]
            if (i != null) return i
            cur = cur.getParent()
        }
        return -1
    }

    /** Returns true when the hovered part changed. */
    fun hover(i: Int): Boolean {
        if (i == hovered) return false
        val old = hovered
        hovered = i
        if (old >= 0) paint(old)
        if (i >= 0) paint(i)
        return true
    }

    /** Selects part [i] (or clears with -1); returns true when it changed. */
    fun select(i: Int): Boolean {
        if (i == selected) return false
        val old = selected
        selected = i
        if (old >= 0) paint(old)
        if (i >= 0) paint(i)
        return true
    }

    private fun paint(i: Int) {
        val arr = arrays[i]
        val orig = originals[i]
        val swap = when (i) {
            selected -> selectMat
            hovered -> hoverMat
            else -> null
        }
        for (k in orig.indices) arr.set(k, swap ?: orig[k] ?: continue)
    }

    private fun restoreAll() {
        for (i in parts.indices) {
            val arr = arrays[i]
            val orig = originals[i]
            for (k in orig.indices) arr.set(k, orig[k] ?: continue)
        }
    }

    private fun collect(e: Entity, model: Entity) {
        for (child in e.getChildren()) {
            val mc = child.components.get(ModelComponent::class.java)
            if (mc != null) {
                val arr = mc.materials
                index[child] = parts.size
                parts += child
                labels += nameOf(child, model)
                arrays += arr
                originals += Array(arr.size) { k -> arr.get(k)?.also { m -> runCatching { m.toGlobal() } } }
            } else {
                collect(child, model)
            }
        }
    }

    // Mesh nodes exported without a name take the closest named parent's name.
    private fun nameOf(e: Entity, model: Entity): String {
        var cur: Entity? = e
        while (cur != null && cur !== model) {
            val n = cur.getName()
            if (n.isNotBlank()) return n
            cur = cur.getParent()
        }
        return "part ${parts.size + 1}"
    }

    companion object {
        private fun newMat(v: Long): Material = UnlitMaterial.create().apply { setBaseColor(token(v)); toGlobal() }

        fun token(v: Long): Color4 =
            Color4(((v shr 16) and 0xFF) / 255f, ((v shr 8) and 0xFF) / 255f, (v and 0xFF) / 255f, 1f)
    }
}
