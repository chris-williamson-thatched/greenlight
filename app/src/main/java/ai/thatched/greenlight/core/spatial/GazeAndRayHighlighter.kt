package ai.thatched.greenlight.core.spatial

import ai.thatched.greenlight.core.designsystem.BrandTokens
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4

/**
 * Ray hover and select for model parts. Each part is a node with a ModelComponent; its label is the
 * glTF node name. Materials are swapped, never created, after [attach]: the hover and select
 * materials are built once per model from BRAND.lock tokens and each part's own materials are cached
 * once, so [hover] and [select] allocate nothing on the frame path.
 *
 * Select is the BRAND.lock highlight (lime), a colour no bundled asset uses, and it pulses gently
 * ([pulse]) so it never reads as a part's own colour. Hover is the lock's ink (near white).
 */
class GazeAndRayHighlighter {
    // Destroying an entity closes every material set on it, and the LOD-first low model shares its
    // materials with the full one; toGlobal() keeps these swap materials and the cached originals
    // alive across that destroy (else paint() hits a closed Material).
    private val hoverMat: Material = newMat(BrandTokens.Dark.ink)
    private val selectMat: PhysicallyBasedMaterial = newMat(BrandTokens.Dark.highlight)

    // Pulse steps: the highlight token at 100% down to 70% brightness, made once.
    private val pulseSteps = Array(PULSE_STEPS) { k -> token(BrandTokens.Dark.highlight, 1f - 0.3f * k / (PULSE_STEPS - 1)) }
    private var pulseStep = 0

    /** Called with the part name on every [select] of a part, whichever path selected it (ray, card, debug). */
    var onSelect: ((String) -> Unit)? = null

    private val parts = ArrayList<Entity>()
    private val labels = ArrayList<String>()
    private val arrays = ArrayList<ModelComponent.MaterialArray>()
    private val originals = ArrayList<Array<Material?>>()
    private val index = HashMap<Entity, Int>()

    // Per-part tint (revision diff) painted under hover and select; null = the part's own materials.
    private val tints = ArrayList<Material?>()
    private val keeps = ArrayList<Int>()

    // Parts from [adopt] (removed-part ghosts) sit after this index.
    private var ownCount = 0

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
        ownCount = parts.size
    }

    private fun drop() {
        parts.clear()
        labels.clear()
        arrays.clear()
        originals.clear()
        index.clear()
        tints.clear()
        keeps.clear()
        hovered = -1
        selected = -1
        ownCount = 0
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
        if (i == selected) {
            if (i >= 0) onSelect?.invoke(labels[i])
            return false
        }
        val old = selected
        selected = i
        if (old >= 0) paint(old)
        if (i >= 0) {
            paint(i)
            onSelect?.invoke(labels[i])
        }
        return true
    }

    /** Paints part [i] with [m] under hover and select (null = its own materials). */
    fun tint(i: Int, m: Material?) {
        tints[i] = m
        paint(i)
    }

    fun clearTints() {
        for (i in parts.indices) if (tints[i] != null) {
            tints[i] = null
            paint(i)
        }
    }

    /** Adds [e] (a mesh node outside the model, e.g. a removed-part ghost) as a part labelled [label]. */
    fun adopt(e: Entity, label: String) {
        val mc = e.components.get(ModelComponent::class.java) ?: return
        add(e, label, mc)
    }

    /** Forgets the [adopt]ed parts; their entities are destroyed by their owner. */
    fun dropAdopted() {
        if (hovered >= ownCount) hovered = -1
        if (selected >= ownCount) selected = -1
        while (parts.size > ownCount) {
            val i = parts.size - 1
            index.remove(parts[i])
            parts.removeAt(i)
            labels.removeAt(i)
            arrays.removeAt(i)
            originals.removeAt(i)
            tints.removeAt(i)
            keeps.removeAt(i)
        }
    }

    /** Frame path: brightness pulse of the select colour, 1.2 s period, ping-pong; no allocation. */
    fun pulse(frameTimeNanos: Long) {
        if (selected < 0) return
        val ph = ((frameTimeNanos / (PULSE_NANOS / (2 * PULSE_STEPS - 2))) % (2 * PULSE_STEPS - 2)).toInt()
        val k = if (ph < PULSE_STEPS) ph else 2 * PULSE_STEPS - 2 - ph
        if (k == pulseStep) return
        pulseStep = k
        runCatching { selectMat.setBaseColor(pulseSteps[k]) }
    }

    private fun paint(i: Int) {
        val arr = arrays[i]
        val orig = originals[i]
        // Ghosts (adopted, i >= ownCount) keep their no-depth-test tint: hover/select mats are depth-tested
        // and would hide the ghost inside the shell it sits in.
        val swap = if (i >= ownCount && tints[i] != null) {
            tints[i]
        } else {
            when (i) {
                selected -> selectMat
                hovered -> hoverMat
                else -> tints[i]
            }
        }
        for (k in orig.indices) arr.set(k, (if (k == keeps[i]) null else swap) ?: orig[k] ?: continue)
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
                add(child, nameOf(child, model), mc)
            } else {
                collect(child, model)
            }
        }
    }

    private fun add(e: Entity, label: String, mc: ModelComponent) {
        val arr = mc.materials
        index[e] = parts.size
        parts += e
        labels += label
        arrays += arr
        originals += Array(arr.size) { k -> arr.get(k)?.also { m -> runCatching { m.toGlobal() } } }
        tints += null
        // the bracket's last primitive is the red clash-overlap fill: it keeps its colour under hover/select
        keeps += if (label.startsWith("Mount_Bracket") && arr.size > 1) arr.size - 1 else -1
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
        private const val PULSE_STEPS = 6
        private const val PULSE_NANOS = 1_200_000_000L

        // Lit (not unlit): the highlighted part keeps its shading, so its form stays readable.
        private fun newMat(v: Long): PhysicallyBasedMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(token(v))
            setRoughness(0.6f)
            setMetallic(0f)
            toGlobal()
        }

        /** A BRAND.lock token as a colour; [f] scales brightness (the select pulse), 1 = the token itself. */
        fun token(v: Long, f: Float = 1f): Color4 =
            Color4(f * ((v shr 16) and 0xFF) / 255f, f * ((v shr 8) and 0xFF) / 255f, f * (v and 0xFF) / 255f, 1f)
    }
}
