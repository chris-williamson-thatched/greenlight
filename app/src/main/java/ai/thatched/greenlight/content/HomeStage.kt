package ai.thatched.greenlight.content

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Trace
import androidx.compose.ui.layout.onSizeChanged
import com.pico.spatial.core.coordinate.SpatialCoordinateSpaceConverter
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import ai.thatched.greenlight.core.spatial.ExplodeController
import ai.thatched.greenlight.core.spatial.FrameWorkTracker
import ai.thatched.greenlight.core.spatial.InputHandle
import ai.thatched.greenlight.core.spatial.MeasureController
import ai.thatched.greenlight.core.spatial.PortalSectionController
import ai.thatched.greenlight.core.data.AssetStore
import ai.thatched.greenlight.core.data.GlbLoaderRepository
import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.Revision
import ai.thatched.greenlight.core.spatial.RevisionDiffOverlay
import ai.thatched.greenlight.core.designsystem.BrandTokens
import ai.thatched.greenlight.core.spatial.GazeAndRayHighlighter
import ai.thatched.greenlight.core.spatial.StageRoot
import ai.thatched.greenlight.feature.gallery.BundledModel
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import org.koin.core.context.GlobalContext
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.core.annotation.ExperimentalSpatialApi
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.portal.PortalBackgroundMode
import com.pico.spatial.core.math.Color3
import com.pico.spatial.core.ecs.PortalWorldComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PortalMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Quat
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.PhysicalLengthConverter
import java.io.File
import kotlinx.coroutines.launch

internal const val TAG = "Greenlight"

/** Section plane travel (portal-relative metres) shared by the handle and the slider. */
private const val PLANE_MIN = -0.7f
private const val PLANE_MAX = 0.7f
private val PORTAL_POS = Vector3(0f, 1.2f, -0.9f)

// Left-centre of the wide view, clear of the dashboard window (x -0.85); taps right of ~79% of the view raise no event (round 4).
private val MODEL_POS = Vector3(-0.85f, 0.95f, -1.5f)

private fun modelTransform(z: Float, s: Float) = TransformComponent().apply {
    setPosition(Vector3(MODEL_POS.x, MODEL_POS.y, z))
    // 1:1 real size (M2): the GLB is in metres. Gallery models are fitted down to [Stage.fit] instead.
    setScaleVector(Vector3(s))
    setEulerAngles(EulerAngles(0f, 30f, 0f))
}

// Dashboard window centre: centred in the view and large (about x 240-1720, y 165-995 of a 1920x1080 frame).
private val PANEL_POS = Vector3(0.06f, 1.621f, -0.86f)

/** Dashboard width at setup (mm); the texture is DASH_W x DASH_H and this width sets its scale. */
private const val PANEL_W0 = 1490f

/** Side pose (DEBUG_PANEL --es pose bottle): a smaller window at the right so the model stands free on the left. */
private val PANEL_POS_SIDE = Vector3(0.355f, 1.485f, -0.86f)
private const val PANEL_W_SIDE = 700f
private const val PANEL_ID = "review.controls"

/** Backdrop and floor (children of the portal world, no colliders): token colours instead of the black void. */
private val BACKDROP_POS = Vector3(0f, 1.5f, -2.6f)
private const val BACKDROP_W = 5.2f
private const val BACKDROP_H = 3.0f
private val FLOOR_POS = Vector3(0f, 0.45f, -1.1f)
private const val FLOOR_W = 5.2f
private const val FLOOR_D = 3.2f
private val BUNDLED = listOf(
    BundledModel("AntiqueCamera.glb", "Antique camera", "Maximillan Kamps / UX3D"),
    BundledModel("Lantern.glb", "Lantern", "sbtron / Microsoft"),
    BundledModel("SheenChair.glb", "Sheen chair", "Eric Chadwick / Wayfair"),
    BundledModel("FilterBottle.glb", "Filter bottle", "Microsoft (base) / Thatched, CC0-1.0"),
    BundledModel("diff-v2.glb", "Filter bottle rev 2", "Microsoft (base) / Thatched, CC0-1.0")
)

/**
 * Film lock (wide2 F1/F2): every model's box bottom-centre sits on this one world point, yaw 30, no tilt, for the
 * whole session. Left of the side-pose window and fully inside the 16:9 film crop; no re-fit, no drift.
 */
private val ANCHOR = Vector3(-0.55f, 0.83f, -1.75f)
private const val ANCHOR_YAW = 30f

/** Real-world height (m) for gallery GLBs authored without metre units; every other model is 1:1 (metres). */
private val TRUE_HEIGHT = mapOf("AntiqueCamera" to 1.10f, "Lantern" to 1.10f)
private const val WARM_GAP_MS = 1500L

/** Debug builds only: `adb shell am broadcast -a ai.thatched.greenlight.DEBUG_RESET` (no section, explode 0, reload). */
const val ACTION_DEBUG_RESET = "ai.thatched.greenlight.DEBUG_RESET"

/** Debug builds only: `am broadcast -a ai.thatched.greenlight.DEBUG_OPEN --es name FilterBottle` opens a bundled asset, logs OPEN_DONE. */
const val ACTION_DEBUG_OPEN = "ai.thatched.greenlight.DEBUG_OPEN"
const val ACTION_DEBUG_PANEL = "ai.thatched.greenlight.DEBUG_PANEL"
const val ACTION_DEBUG_INSPECT = "ai.thatched.greenlight.DEBUG_INSPECT"

/** Debug builds only: `am broadcast -a ai.thatched.greenlight.DEBUG_DIFF [--ez on false]` compares the open model with v1, logs DIFF_DONE. */
const val ACTION_DEBUG_DIFF = "ai.thatched.greenlight.DEBUG_DIFF"

/** Debug builds only: `am broadcast -a ai.thatched.greenlight.DEBUG_DASH --es name explode` lights a dashboard row and runs its action, logs DASH_ROW. */
const val ACTION_DEBUG_DASH = "ai.thatched.greenlight.DEBUG_DASH"

/** Everything the input handlers and the frame loop share. All objects are made once. */
private class Stage {
    var portal: Entity? = null
    var world: Entity? = null
    var content: SpatialCoordinateSpaceConverter? = null
    var model: Entity? = null
    var section: PortalSectionController? = null
    val explode = ExplodeController()
    var measure: MeasureController? = null

    /** Reopens and places the model (set once the SpatialView content exists). */
    var reload: (suspend () -> Boolean)? = null
    val sectionHandle =
        InputHandle(
            "handle.section",
            0.32f,
            PORTAL_POS.y,
            PORTAL_POS.z + 0.1f,
            GazeAndRayHighlighter.token(BrandTokens.Dark.accent),
            PLANE_MIN,
            PLANE_MAX
        )
    val explodeHandle =
        InputHandle(
            "handle.explode",
            -0.32f,
            PORTAL_POS.y + 0.2f,
            PORTAL_POS.z + 0.1f,
            GazeAndRayHighlighter.token(BrandTokens.Dark.warn),
            0f,
            0.8f
        )
    val highlighter = GazeAndRayHighlighter()

    /** Model scale set by open(): 1 for the pushed model, fitted to [fit] for gallery models. */
    var scale = 1f
    /** z openAndPlace gave the model (pushed back behind the portal when needed); the proof view keeps it. */
    /** Where [frameModel] put the model on open; inspect starts from the same base. */
    var placePos = MODEL_POS
    var fit = 0f
    /** Opens a bundled gallery model by asset id (set once the SpatialView content exists). */
    /** Debug builds only: opens a model file from the app files dir at 1:1 (DEBUG_OPEN of a non-bundled name, e.g. Box). */
    var openLocal: (suspend (File) -> Boolean)? = null
    var openBundled: (suspend (String) -> Boolean)? = null

    /** Loads the previous revision of the open model, or null when it has none. */
    var loadPrevious: (suspend (String) -> Entity?)? = null
    val diff = RevisionDiffOverlay(highlighter)

    /** Perf scenario (scenario.txt = "perf"): plane sweep + explode + preset measure, no logs, no allocation. */
    var scenario = false
    var t0 = 0L
    var measureA = Vector3(0f, 0f, 0f)
    var measureB = Vector3(0f, 0f, 0f)
    var scenarioCm = 0f

    val work = object : FrameWorkTracker.Work {
        override fun systemUpdate(frameTimeNanos: Long) {
            highlighter.pulse(frameTimeNanos)
            if (!scenario) return
            if (t0 == 0L) t0 = frameTimeNanos
            val t = ((frameTimeNanos - t0) % 4_000_000_000L) / 4e9f // 0..1 over 4 s
            val tri = if (t < 0.5f) t * 2f else 2f - t * 2f
            val y = PLANE_MIN + (PLANE_MAX - PLANE_MIN) * tri
            section?.setY(y)
            sectionHandle.set(y)
            explode.setFactor(tri)
            explodeHandle.set(tri * 0.8f)
            scenarioCm = Vector3.distance(measureA, measureB) * 100f
            // Highlighter on the frame path (T13): hover walks the parts, one every 0.5 s; swaps only, no allocation.
            val n = highlighter.partCount
            if (n > 0) highlighter.hover((((frameTimeNanos - t0) / 500_000_000L) % n).toInt())
        }

        override fun renderSubmit(frameTimeNanos: Long) {
            // Bookkeeping only: the SDK submits the scene after this callback.
            if (scenario && scenarioCm < 0f) scenarioCm = 0f
        }
    }
    val tracker = FrameWorkTracker(work)
}

/**
 * M1 review stage: a glTF model loaded at runtime from app storage, shown inside a portal world.
 * The portal's clip plane is the section; it moves by a 3D drag handle or the slider in
 * the dashboard window (DashboardWindow). A second handle and slider explode the model; two clicks on the model
 * measure between the nearest part corners.
 */
@OptIn(ExperimentalSpatialApi::class)
@Composable
fun HomeStage() {
    val ctx = LocalContext.current
    val converter = LocalPhysicalLengthConverter.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val stage = remember { Stage() }
    val modelFile = remember { File(ctx.getExternalFilesDir(null), "model.glb") }
    val repo = remember { GlobalContext.get().get<GlbLoaderRepository>() }
    val assets = remember { GlobalContext.get().get<AssetStore>() }
    val loadState by repo.state.collectAsState()
    var recent by remember { mutableStateOf(emptyList<AssetInfo>()) }

    var planeY by remember { mutableFloatStateOf(0f) }
    var sectionOn by remember { mutableStateOf(false) }
    val debug = remember { (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 }
    var flipped by remember { mutableStateOf(false) }
    var explode by remember { mutableFloatStateOf(0f) }
    var measureLabel by remember { mutableStateOf("Click two points to measure") }
    var selectedLabel by remember { mutableStateOf("") }
    // Every select path (ray tap, finding card, debug view) goes through the highlighter, so the Part row follows it.
    stage.highlighter.onSelect = { n ->
        Log.i(TAG, "SELECT_DONE label=$n")
        selectedLabel = n
    }
    var openId by remember { mutableStateOf<String?>(null) }
    var compareOn by remember { mutableStateOf(false) }
    // The in-world section (teal) and explode (amber) drag handles read as stray parts in the compare view,
    // whose colours mean added/changed/removed: hide them while Compare is on; the panel sliders stay.
    LaunchedEffect(compareOn) {
        for (h in listOf(stage.sectionHandle, stage.explodeHandle)) {
            h.entity.enabled = !compareOn
            h.rail.enabled = !compareOn
        }
    }
    var diffCounts by remember { mutableStateOf(Triple(0, 0, 0)) }
    // Control window: moved by its grab bar, resized by its corner (the OS stage has no window chrome).
    // Kept for the process: coming back from another app recreates the activity, and the window keeps its place.
    var panelW by remember { mutableFloatStateOf(PanelLayout.w) }
    var panelH by remember { mutableFloatStateOf(PanelLayout.h) }
    var panelPos by remember { mutableStateOf(PanelLayout.pos) }
    var panelEntityRef by remember { mutableStateOf<Entity?>(null) }
    var rootPx by remember { mutableStateOf("0x0") }
    val conf = LocalConfiguration.current
    // Texture px per dashboard dp: the window renders at DASH_DENSITY x the pixels for the same room size (wide2 F3).
    val dpPx = density.density * DASH_DENSITY
    // The dashboard texture is laid out once at DASH_W x DASH_H; a resize scales the whole window uniformly.
    val panel = panelSize((DASH_W * DASH_DENSITY).dp, (DASH_H * DASH_DENSITY).dp)
    var activeRow by remember { mutableStateOf("open") }
    var partLabels by remember { mutableStateOf(emptyList<String>()) }
    fun applyPanelTransform() {
        PanelLayout.w = panelW
        PanelLayout.h = panelH
        PanelLayout.pos = panelPos
        panelEntityRef?.components?.set(
            TransformComponent().apply {
                setPosition(panelPos)
                setScaleVector(Vector3(panelW / (DASH_W * DASH_DENSITY)))
            }
        )
    }
    fun movePanel(dxM: Float, dyM: Float) {
        panelPos = Vector3(panelPos.x + dxM, panelPos.y + dyM, panelPos.z)
        applyPanelTransform()
    }
    fun resizePanel(w: Float, h: Float) {
        // One uniform scale: the height follows the width (the texture keeps its aspect).
        panelW = w.coerceIn(600f, 1800f)
        panelH = panelW * DASH_H / DASH_W
        if (h != panelW * DASH_H / DASH_W && w == panelW) Log.i(TAG, "WINDOW_RESIZE h=$h ignored (uniform scale)")
        applyPanelTransform()
    }
    if (debug) {
        LaunchedEffect(conf.screenWidthDp, conf.screenHeightDp, conf.orientation, panelW, panelH, panelPos, rootPx) {
            Log.i(
                TAG,
                "WINDOW_BOUNDS panel pos=%.3f,%.3f,%.3f size=%.0fx%.0fdp root=%spx cfg=%dx%ddp".format(
                    panelPos.x,
                    panelPos.y,
                    panelPos.z,
                    panelW,
                    panelH,
                    rootPx,
                    conf.screenWidthDp,
                    conf.screenHeightDp
                )
            )
        }
    }
    // Stage view box (metres, stage space): its laid-out size is the tap area, so it is sized from the
    // fixed scene (portal, handles, panels) and, once loaded, the model's de-quantized bounds, plus margin.
    var box by remember { mutableStateOf(stageBox(null)) }

    fun applyPlane(y: Float, source: String) {
        val clamped = y.coerceIn(PLANE_MIN, PLANE_MAX)
        stage.section?.setY(clamped)
        stage.sectionHandle.set(clamped)
        planeY = clamped
        sectionOn = true
        val back = stage.section?.readbackY() ?: Float.NaN
        // slider = value the UI state holds (what the slider shows); readback = clipping plane position read from the portal.
        Log.i(TAG, "plane input=%.4f slider=%.4f readback=%.4f src=%s".format(y, planeY, back, source))
    }

    fun applyExplode(f: Float, source: String) {
        val v = f.coerceIn(0f, 1f)
        stage.explode.setFactor(v)
        stage.explodeHandle.set(v * 0.8f)
        Log.i(TAG, "explode factor=%.3f src=%s".format(v, source))
        if (v >= 0.999f && explode < 0.999f) for (line in stage.explode.displacementReport(stage.world)) Log.i(TAG, "EXPLODE_DUMP $line")
        explode = v
    }

    /** Test start state: section plane removed, explode 0, measure cleared, model reopened. */
    fun reset() {
        // A perf run's scenario.txt left on the device sweeps explode and hover forever (M6 round 4 root cause).
        stage.scenario = false
        inspectCx = Float.NaN
        inspectCy = Float.NaN
        inspectDist = Float.NaN
        File(ctx.getExternalFilesDir(null), "scenario.txt").delete()
        stage.diff.off()
        compareOn = false
        stage.section?.clear()
        stage.sectionHandle.set(PLANE_MAX)
        planeY = PLANE_MAX
        sectionOn = false
        flipped = false
        applyExplode(0f, "reset")
        measureLabel = "Click two points to measure"
        selectedLabel = ""
        openId = null
        M4Session.clear()
        // Reset also puts the control window back at its start pose (a moved window survived RESET before).
        panelW = PANEL_W0
        panelH = PANEL_W0 * DASH_H / DASH_W
        panelPos = PANEL_POS
        applyPanelTransform()
        Log.i(TAG, "RESET section=off explode=0 scenario=off readback=${stage.section?.readbackY()}")
        scope.launch { Log.i(TAG, "RESET_DONE reload=${stage.reload?.invoke()}") }
    }

    /**
     * Proof view (debug only): the open model stays at its normal spot, grows in place and tips toward the
     * camera. Hidden part selected (BRAND highlight), section at [frac] of the model height or off.
     */
    /** Compare v1 on/off: v2 parts tinted added/changed, removed v1 parts as ghosts; logs DIFF_DONE. */
    fun compare(on: Boolean) {
        if (!on) {
            stage.diff.off()
            compareOn = false
            Log.i(TAG, "DIFF_OFF")
            return
        }
        val id = openId
        val model = stage.model
        if (id == null || model == null) {
            Log.w(TAG, "DIFF_DONE ok=false why=no model open")
            return
        }
        scope.launch {
            val old = stage.loadPrevious?.invoke(id)
            if (old == null) {
                Log.w(TAG, "DIFF_DONE ok=false why=no previous revision of $id")
                return@launch
            }
            val raw = stage.loadPrevious?.invoke(RAW + id)
            if (stage.model !== model || !stage.diff.compare(model, old, raw)) return@launch
            compareOn = true
            diffCounts = Triple(stage.diff.added, stage.diff.changed, stage.diff.removed)
        }
    }

    fun inspect(
        section: Boolean,
        frac: Float,
        grow: Float,
        pitch: Float,
        fitCut: Boolean = false,
        plane: Float = Float.NaN,
        handles: Boolean = true
    ) {
        // Debug view only: hide the handle pills the way the compare view does.
        for (h in listOf(stage.sectionHandle, stage.explodeHandle)) {
            h.entity.enabled = handles
            h.rail.enabled = handles
        }
        scope.launch {
            stage.inspectInPlace(section, frac, grow, pitch, ::applyPlane, fitCut, plane) {
                stage.section?.clear()
                sectionOn = false
            }
        }
    }

    // Rail rows: light the row and make its tool visible (explode / section / compare start from a readable state).
    fun dashRow(name: String, source: String) {
        if (DASH_ROWS.none { it.first == name }) {
            Log.w(TAG, "DASH_ROW name=$name ok=false rows=${DASH_ROWS.joinToString("|") { it.first }}")
            return
        }
        activeRow = name
        when (name) {
            "explode" -> if (explode == 0f) applyExplode(0.5f, "dash")
            "section" -> if (!sectionOn) applyPlane(0f, "dash")
            "compare" -> if (!compareOn && openId?.let { Revision.previousOf(it) } != null) compare(true)
            "review" -> openId?.let { id ->
                scope.launch {
                    M4Session.runReview(ctx, "gallery/$id") { n ->
                        (0 until stage.highlighter.partCount).firstOrNull { stage.highlighter.label(it) == n }?.let {
                            stage.highlighter.select(
                                it
                            )
                        }
                    }
                }
            }
        }
        Log.i(TAG, "DASH_ROW name=$name source=$source ok=true")
    }

    DisposableEffect(Unit) {
        if (!debug) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == ACTION_DEBUG_PANEL) {
                    // Named poses: start (centred, large) or bottle (small, right); dx/dy/dz/w then adjust from there.
                    when (i.getStringExtra("pose")) {
                        "start" -> {
                            panelW = PANEL_W0
                            panelH = PANEL_W0 * DASH_H / DASH_W
                            panelPos = PANEL_POS
                            applyPanelTransform()
                        }
                        "bottle" -> {
                            panelW = PANEL_W_SIDE
                            panelH = PANEL_W_SIDE * DASH_H / DASH_W
                            panelPos = PANEL_POS_SIDE
                            applyPanelTransform()
                        }
                    }
                    i.getStringExtra("pose")?.let {
                        Log.i(TAG, "WINDOW_POSE name=$it pos=%.3f,%.3f,%.3f w=%.0f".format(panelPos.x, panelPos.y, panelPos.z, panelW))
                    }
                    movePanel(i.getFloatExtra("dx", 0f), i.getFloatExtra("dy", 0f))
                    if (i.hasExtra("dz")) {
                        panelPos = Vector3(panelPos.x, panelPos.y, panelPos.z + i.getFloatExtra("dz", 0f))
                        applyPanelTransform()
                    }
                    if (i.hasExtra("w")) resizePanel(i.getFloatExtra("w", panelW), i.getFloatExtra("h", panelH))
                    return
                }
                if (i.action == ACTION_DEBUG_INSPECT) {
                    inspectYaw = i.getFloatExtra("yaw", INSPECT_YAW)
                    inspectCx = i.getFloatExtra("cx", Float.NaN)
                    inspectCy = i.getFloatExtra("cy", Float.NaN)
                    inspectDist = i.getFloatExtra("dist", Float.NaN)
                    return inspect(
                        i.getBooleanExtra("section", true),
                        i.getFloatExtra("frac", INSPECT_FRAC),
                        i.getFloatExtra("grow", INSPECT_GROW),
                        i.getFloatExtra("pitch", INSPECT_PITCH),
                        i.getBooleanExtra("fitcut", false),
                        i.getFloatExtra("plane", Float.NaN),
                        i.getBooleanExtra("handles", true)
                    )
                }
                if (i.action == ACTION_DEBUG_DIFF) return compare(i.getBooleanExtra("on", true))
                if (i.action == ACTION_DEBUG_DASH) {
                    // Optional --ez handles false: hide the in-world drag handles for a clean wide still (panel sliders stay).
                    if (i.hasExtra("handles")) {
                        val on = i.getBooleanExtra("handles", true)
                        for (h in listOf(stage.sectionHandle, stage.explodeHandle)) {
                            h.entity.enabled = on
                            h.rail.enabled = on
                        }
                    }
                    return dashRow(i.getStringExtra("name").orEmpty(), "debug")
                }
                if (i.action != ACTION_DEBUG_OPEN) return reset()
                val name = i.getStringExtra("name").orEmpty().removeSuffix(".glb")
                val m = BUNDLED.firstOrNull { it.id.removeSuffix(".glb").equals(name, ignoreCase = true) }
                val local = File(ctx.getExternalFilesDir(null), "$name.glb")
                if (m == null && local.isFile) {
                    openId = null
                    scope.launch { Log.i(TAG, "OPEN_DONE name=$name ok=${stage.openLocal?.invoke(local)} local=true") }
                    return
                }
                if (m == null) {
                    Log.w(TAG, "OPEN_DONE name=$name ok=false why=unknown (bundled: ${BUNDLED.joinToString { it.id }})")
                    return
                }
                openId = m.id
                scope.launch { Log.i(TAG, "OPEN_DONE name=${m.id.removeSuffix(".glb")} ok=${stage.openBundled?.invoke(m.id)}") }
            }
        }
        val filter = IntentFilter(ACTION_DEBUG_RESET).apply {
            addAction(ACTION_DEBUG_OPEN)
            addAction(ACTION_DEBUG_PANEL)
            addAction(ACTION_DEBUG_INSPECT)
            addAction(ACTION_DEBUG_DIFF)
            addAction(ACTION_DEBUG_DASH)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            ctx.registerReceiver(
                receiver,
                filter,
                Context.RECEIVER_EXPORTED
            )
        } else {
            ctx.registerReceiver(receiver, filter)
        }
        onDispose { ctx.unregisterReceiver(receiver) }
    }

    DisposableEffect(Unit) {
        stage.scenario = runCatching { File(ctx.getExternalFilesDir(null), "scenario.txt").readText().trim() }
            .getOrDefault("") == "perf"
        Log.i(TAG, "scenario perf=${stage.scenario}")
        stage.tracker.start()
        onDispose { stage.tracker.stop() }
    }

    Box(Modifier.fillMaxSize()) {
        SpatialView(
            modifier =
            Modifier.requiredSize(converter.lengthToDp(box.first, LengthUnit.Meters), converter.lengthToDp(box.second, LengthUnit.Meters))
                .onSizeChanged {
                    rootPx = "${it.width}x${it.height}"
                    Log.i(TAG, "stage view laid out ${it.width}x${it.height} px")
                }
                .pointerInput(Unit) {
                    // SDK 6.3.4 order (observed): onDragStart(start, v), onDragEnd(v), onDragCancel(v), onDrag(v);
                    // v.dragAmount is the per-event delta in px, so it is accumulated.
                    var base = 0f
                    detectSpatialDragGesture(
                        ctx,
                        TargetEntity.any { e -> e == stage.sectionHandle.entity || e == stage.sectionHandle.rail },
                        { _, _ ->
                            base = stage.sectionHandle.value
                            Log.i(TAG, "drag start handle=section base=%.4f".format(base))
                        },
                        { Log.i(TAG, "drag end y=%.4f".format(planeY)) },
                        { Log.i(TAG, "drag cancel y=%.4f".format(planeY)) },
                        { v ->
                            val dy = v.dragAmount.y.pxToMeter(density, converter)
                            base -= dy
                            applyPlane(base, "handle")
                            Log.i(TAG, "drag offset=%.4f dy=%.4f raw=%.1f".format(planeY, dy, v.dragAmount.y))
                        }
                    )
                }
                .pointerInput(Unit) {
                    var base = 0f
                    detectSpatialDragGesture(
                        ctx,
                        TargetEntity.any { e -> e == stage.explodeHandle.entity || e == stage.explodeHandle.rail },
                        { _, _ -> base = stage.explodeHandle.value },
                        { Log.i(TAG, "explode drag end") },
                        { },
                        { v ->
                            val dy = v.dragAmount.y.pxToMeter(density, converter)
                            base -= dy
                            applyExplode(base / 0.8f, "handle")
                        }
                    )
                }
                .pointerInput(Unit) {
                    // Ray hover: the pointer's targeted entity, walked up to its part. Never consumes, so taps still arrive.
                    detectSpatialPointerEvent(ctx, TargetEntity.any { e -> isPartOf(e, stage.model) }) { events ->
                        for (ev in events) {
                            val i = stage.highlighter.partOf(ev.targetedEntity)
                            if (stage.highlighter.hover(i) && i >= 0) {
                                Log.i(
                                    TAG,
                                    "HOVER part=${stage.highlighter.label(i)} pressed=${ev.pressed}"
                                )
                            }
                        }
                        false
                    }
                }
                .pointerInput(Unit) {
                    detectSpatialTapGesture(ctx, TargetEntity.any { e -> stage.measure != null && isPartOf(e, stage.model) }) { tap ->
                        val m = stage.measure ?: return@detectSpatialTapGesture
                        val model = stage.model ?: return@detectSpatialTapGesture
                        val p = tap.position
                        // tap.position is the SDK pointer hit on the part's collider (3D, view-local px).
                        // The converter resolves it in the portal world's space (it ignores transforms below
                        // the portal world), so map it to the world entity, then the hierarchy takes it to model space.
                        val world = stage.world ?: return@detectSpatialTapGesture
                        val hitWorld = stage.content?.convertPosition(Vector3(p.x, p.y, p.z), ViewCoordinateSpace.Local, world)
                            ?: return@detectSpatialTapGesture
                        val local = model.convertPositionFrom(hitWorld, world)
                        val node = tap.targetEntity ?: model
                        val part = stage.highlighter.partOf(node)
                        if (part >= 0) {
                            stage.highlighter.select(part)
                            Log.i(TAG, "SELECT part=${stage.highlighter.label(part)}")
                        }
                        M4Session.tapped(model, node, local)
                        val cm = m.click(node, local)
                        // Hit point in the part's own frame against its true bounds (5 mm tolerance): proves the tap landed on that part.
                        val partPt = node.convertPositionFrom(local, model)
                        val inside = MeasureController.trueBounds(node)?.let { (lo, hi) ->
                            val t = 0.005f / maxOf(
                                Vector3.distance(
                                    node.convertPositionFrom(Vector3(0f, 0f, 0f), model),
                                    node.convertPositionFrom(Vector3(1f, 0f, 0f), model)
                                ).let { 1f / it },
                                1e-6f
                            )
                            partPt.x in lo.x - t..hi.x + t && partPt.y in lo.y - t..hi.y + t && partPt.z in lo.z - t..hi.z + t
                        }
                        Log.i(
                            TAG,
                            "measure click node=${node.getName()} raw=${p.x},${p.y},${p.z} world=$hitWorld " +
                                "model=$local part=$partPt inPart=$inside snap=${m.snap}"
                        )
                        if (cm != null) {
                            measureLabel = "%.1f cm".format(cm)
                            M4Session.measured(selectedLabel, cm)
                            Log.i(TAG, "MEASURE_RESULT %.1f cm".format(cm))
                            Log.i(TAG, "MEASURE_RAW snapped=%.2f cm raw=%.2f cm".format(cm, m.lastRawCm))
                        } else {
                            measureLabel = "Click the second point"
                        }
                    }
                },
            attachments = {
                AttachmentPanel(PANEL_ID, panel, AttachmentPanelComponent.Alignment.CENTER) {
                    val selectPart: (String) -> Unit = { n ->
                        (0 until stage.highlighter.partCount).firstOrNull { stage.highlighter.label(it) == n }?.let {
                            stage.highlighter.select(
                                it
                            )
                        }
                    }
                    CompositionLocalProvider(LocalDensity provides Density(density.density * DASH_DENSITY, density.fontScale)) {
                        DashboardWindow(
                            activeRow = activeRow,
                            onRow = { dashRow(it, "tap") },
                            models = BUNDLED,
                            openId = openId,
                            loadState = loadState,
                            onOpen = { m ->
                                Log.i(TAG, "GALLERY_OPEN id=${m.id}")
                                openId = m.id
                                activeRow = "open"
                                scope.launch { Log.i(TAG, "GALLERY_PLACED id=${m.id} ok=${stage.openBundled?.invoke(m.id)}") }
                            },
                            planeFraction = (planeY - PLANE_MIN) / (PLANE_MAX - PLANE_MIN),
                            onPlaneFraction = { f -> applyPlane(PLANE_MIN + f * (PLANE_MAX - PLANE_MIN), "slider") },
                            planeLabel = if (sectionOn) "%+.3f m".format(planeY) else "off",
                            flipped = flipped,
                            onFlip = {
                                flipped = !flipped
                                stage.section?.setFlipped(flipped)
                                Log.i(TAG, "plane flip=$flipped")
                            },
                            explode = explode,
                            onExplode = { f -> applyExplode(f, "slider") },
                            measureLabel = measureLabel,
                            selectedLabel = selectedLabel,
                            parts = partLabels,
                            onPart = selectPart,
                            compareOn = compareOn,
                            canCompare = openId?.let { Revision.previousOf(it) } != null,
                            onCompare = { compare(!compareOn) },
                            diffCounts = diffCounts,
                            onMove = { acc ->
                                // Applied once on release: moving mid-drag shifts the bar under the pointer and feeds back.
                                // Drag px are texture px; the window is scaled by panelW / DASH_W in the room.
                                val k = panelW / DASH_W
                                movePanel(acc.x / dpPx / 1000f * k, -acc.y / dpPx / 1000f * k)
                                Log.i(TAG, "WINDOW_MOVE_END drag=%.0f,%.0fpx pos=$panelPos".format(acc.x, acc.y))
                            },
                            onResize = { acc ->
                                resizePanel(panelW + acc.x / dpPx, panelH + acc.y / dpPx)
                                Log.i(TAG, "WINDOW_RESIZE_END drag=%.0f,%.0fpx size=${panelW}x$panelH".format(acc.x, acc.y))
                            },
                            debugLog = if (debug) { line -> Log.i(TAG, line) } else null,
                            selectPart = selectPart
                        )
                    }
                }
            }
        ) { content, attachments ->
            val world =
                Entity().apply {
                    components.set(TransformComponent().apply { setPosition(Vector3(0f, 0f, 0f)) })
                    components.set(PortalWorldComponent())
                }
            world.enabled = true
            content.addEntity(world)
            stage.world = world
            stage.content = content

            fun flat(w: Float, h: Float, token: Long, pos: Vector3, pitch: Float) = Entity().apply {
                components.set(
                    ModelComponent(
                        MeshResource.createPlane(w, h, 0f),
                        UnlitMaterial.create().apply { setBaseColor(GazeAndRayHighlighter.token(token)) }
                    )
                )
                components.set(
                    TransformComponent().apply {
                        setPosition(pos)
                        setEulerAngles(EulerAngles(pitch, 0f, 0f))
                    }
                )
                enabled = true
            }
            // Room view (default): the portal shows the real room (passthrough) behind the model.
            // stage-room.txt "0" brings back the calm dark studio (BRAND.lock Dark.bg / Dark.surface).
            val roomView = readExtra(ctx, "stage-room.txt") != "0"
            if (!roomView) {
                world.addChild(flat(BACKDROP_W, BACKDROP_H, BrandTokens.Dark.bg, BACKDROP_POS, 0f))
                world.addChild(flat(FLOOR_W, FLOOR_D, BrandTokens.Dark.surface, FLOOR_POS, -90f))
            }
            // Studio light: warm-neutral key, cool fill, soft rim point light, raised environment light.
            // stage-light.txt "key fill rim env" overrides the intensities.
            val lv = readExtra(ctx, "stage-light.txt")?.trim()?.split(Regex("\\s+"))?.mapNotNull { it.toFloatOrNull() }.orEmpty()
            fun lvl(i: Int, d: Float) = lv.getOrNull(i) ?: d
            fun dirLight(c: Color4, k: Float, pitch: Float, yaw: Float) = Entity().apply {
                components.set(DirectionalLightComponent(c, k))
                components.set(
                    TransformComponent().apply {
                        setPosition(MODEL_POS)
                        setEulerAngles(EulerAngles(pitch, yaw, 0f))
                    }
                )
                enabled = true
            }
            world.addChild(dirLight(Color4(1f, 0.97f, 0.92f, 1f), lvl(0, 12f), -40f, -35f))
            world.addChild(dirLight(Color4(0.88f, 0.94f, 1f, 1f), lvl(1, 4f), -15f, 50f))
            world.addChild(
                Entity().apply {
                    components.set(PointLightComponent(Color4(1f, 1f, 1f, 1f), lvl(2, 5f), 3f))
                    components.set(TransformComponent().apply { setPosition(Vector3(ANCHOR.x, ANCHOR.y + 1.02f, ANCHOR.z - 0.35f)) })
                    enabled = true
                }
            )
            world.components.set(EnvironmentLightingSettingsComponent(lvl(3, 3f)))
            Log.i(TAG, "STAGE_LIGHT room=$roomView key=${lvl(0, 12f)} fill=${lvl(1, 4f)} rim=${lvl(2, 5f)} env=${lvl(3, 3f)}")

            val portal =
                Entity().apply {
                    components.set(ModelComponent(MeshResource.createPlane(1.4f, 1.4f, 0.05f), PortalMaterial()))
                    components.set(TransformComponent().apply { setPosition(PORTAL_POS) })
                    // Solid brand background: the section plane clips the backdrop geometry, never this colour (no black void).
                    val bg = BrandTokens.Dark.bg
                    val bgColor = Color3(((bg shr 16) and 0xFF) / 255f, ((bg shr 8) and 0xFF) / 255f, (bg and 0xFF) / 255f)
                    components.set(
                        PortalComponent(
                            world,
                            true,
                            true,
                            true,
                            true,
                            bgColor,
                            if (roomView) PortalBackgroundMode.PASSTHROUGH else PortalBackgroundMode.SOLID_COLOR
                        )
                    )
                }
            portal.enabled = true
            content.addEntity(portal)
            stage.portal = portal
            // Start with no section plane (same state as the debug reset).
            stage.section = PortalSectionController(portal).also { it.clear() }
            stage.sectionHandle.set(PLANE_MAX)
            planeY = PLANE_MAX
            content.addEntity(stage.sectionHandle.entity)
            content.addEntity(stage.sectionHandle.rail)
            content.addEntity(stage.explodeHandle.entity)
            content.addEntity(stage.explodeHandle.rail)
            attachments.entity(PANEL_ID)?.let { panelEntity ->
                panelEntityRef = panelEntity
                applyPanelTransform()
                content.addEntity(panelEntity)
                Log.i(TAG, "control panel attached at $panelPos size=${panelW}x${panelH}dp")
            } ?: Log.w(TAG, "control panel entity missing")

            fun finishPlace(model: Entity) {
                // The old model, and the v1 copy under it, is destroyed by now.
                stage.diff.forget()
                compareOn = false
                stage.model = model
                stage.highlighter.attach(model)
                selectedLabel = ""
                partLabels = (0 until stage.highlighter.partCount).map { stage.highlighter.label(it) }
                Log.i(
                    TAG,
                    "HIGHLIGHT parts=${stage.highlighter.partCount} labels=${(0 until stage.highlighter.partCount).joinToString(
                        "|"
                    ) { stage.highlighter.label(it) }}"
                )
                stage.explode.attach(model)
                stage.measure =
                    MeasureController(model).also { m ->
                        // measure-snap.txt = "off" disables corner snap (off-corner hit check).
                        val snapSetting = readExtra(ctx, "measure-snap.txt")
                        m.snap = snapSetting != "off"
                        Log.i(TAG, "measure snap=${m.snap} setting=$snapSetting")
                        val b = model.getVisualBounds(model, true, false)
                        stage.measureA = b.min
                        stage.measureB = b.max
                    }
                // Lift and aim from the true bounds: the same pose DEBUG_INSPECT starts from, at the real scale.
                val wb = anchorModel(model, world, stage.scale)?.also { stage.placePos = it.pos }?.let { it.lo to it.hi }
                if (wb != null) Log.i(TAG, "MODEL_FRAME lo=${wb.first} hi=${wb.second} pos=${stage.placePos}")
                box = stageBox(wb)
                if (debug) wb?.let { Log.i(TAG, "STAGE_BOUNDS lo=${it.first} hi=${it.second}") }
                Log.i(TAG, "stage box w=%.3f h=%.3f d=%.3f m".format(box.first, box.second, box.third))
                Log.i(TAG, "explode parts=${stage.explode.partCount}")
                for (line in stage.explode.attachLog) Log.i(TAG, "EXPLODE_DIR $line")
                if (debug) {
                    modelBounds(model, model)?.let { (lo, hi) ->
                        // Test aiming (debug only): the model's 8 bound corners in model space.
                        for (i in 0 until 8) {
                            val c =
                                Vector3(
                                    if (i and 1 == 0) lo.x else hi.x,
                                    if (i and 2 == 0) lo.y else hi.y,
                                    if (i and 4 == 0) lo.z else hi.z
                                )
                            Log.i(TAG, "CORNER $i model=%.4f,%.4f,%.4f".format(c.x, c.y, c.z))
                        }
                    }
                }
            }

            fun root(model: Entity) {
                model.setName("model")
                model.components.set(
                    TransformComponent().apply {
                        setPosition(ANCHOR)
                        setScaleVector(Vector3(stage.scale))
                        setEulerAngles(EulerAngles(0f, ANCHOR_YAW, 0f))
                    }
                )
                stage.placePos = ANCHOR
                model.enabled = true
            }

            /** place-mode "all": the whole model enters the scene in one frame (M2 round 1). */
            fun placeAll(model: Entity, colliders: List<MeasureController.Companion.PlannedCollider>) {
                Trace.beginSection("GL/place")
                stage.model?.destroy()
                root(model)
                world.addChild(model)
                MeasureController.applyColliders(colliders)
                Trace.endSection()
                finishPlace(model)
            }

            /**
             * place-mode "parts" (T2): the SDK uploads a mesh in the frame it enters the scene, so the
             * model's parts go in one per frame, then their colliders one per frame. [low] (LOD-first)
             * is a model already on stage whose parts are swapped out by name as the full parts arrive.
             */
            suspend fun placeParts(model: Entity, colliders: List<MeasureController.Companion.PlannedCollider>, low: Entity?) {
                val parts = model.getChildren().toList()
                model.removeAllChildren()
                root(model)
                withFrameNanos { }
                Trace.beginSection("GL/placeRoot")
                world.addChild(model)
                Trace.endSection()
                val lowParts = low?.getChildren()?.associateBy { it.getName() }.orEmpty()
                for (part in parts) {
                    withFrameNanos { }
                    Trace.beginSection("GL/placePart")
                    model.addChild(part)
                    lowParts[part.getName()]?.enabled = false
                    Trace.endSection()
                }
                val old = stage.model
                if (old != null && old !== low) {
                    withFrameNanos { }
                    Trace.beginSection("GL/destroyOld")
                    old.destroy()
                    Trace.endSection()
                }
                for (c in colliders) {
                    withFrameNanos { }
                    Trace.beginSection("GL/placeCollider")
                    MeasureController.applyColliders(listOf(c))
                    Trace.endSection()
                }
                // attach() makes the shared materials global first, so destroying the low model keeps them.
                finishPlace(model)
                if (low != null) {
                    withFrameNanos { }
                    Trace.beginSection("GL/destroyLow")
                    low.destroy()
                    Trace.endSection()
                }
            }

            suspend fun open(
                file: File = modelFile,
                colliders: Boolean = true,
                name: String = readExtra(ctx, "model-name.txt") ?: file.nameWithoutExtension
            ): Pair<Entity, List<MeasureController.Companion.PlannedCollider>>? {
                // The repository reads, hashes and parses off the main thread, then runs the SDK loader on IO.
                val r = repo.load(file, name) { f -> Entity.load("file://" + f.absolutePath) }
                recent = assets.recent(RECENT_ROWS)
                if (r == null) {
                    Log.e(TAG, "load failed: ${file.absolutePath} state=${repo.state.value}")
                    return null
                }
                Log.i(TAG, "loaded ${file.name} (${file.length()} bytes) in ${r.loadMs} ms")
                stage.scale = TRUE_HEIGHT[name]?.let { h ->
                    modelBounds(r.value, r.value)?.let { (lo, hi) -> h / maxOf(hi.y - lo.y, 1e-3f) }
                } ?: 1f
                withContext(Dispatchers.Main) { M4Session.begin(r.asset, r.value) }
                Log.i(TAG, "LOAD_MS name=$name ms=${r.loadMs} warm=${r.warm} tris=${r.asset.metadata.triangleCount}")
                // Collider shapes for 50k triangles: built one part per main-thread turn (T2: no block > 8 ms).
                val plan = if (colliders) MeasureController.planColliders(r.value) else emptyList()
                return r.value to plan
            }

            // place-mode.txt: "all" (one frame), "parts" (default, one part per frame) or "lod" (low LOD first).
            val placeMode = readExtra(ctx, "place-mode.txt") ?: PLACE_MODE_DEFAULT
            val lowFile = File(modelFile.parentFile, modelFile.nameWithoutExtension + ".lod.glb")
            suspend fun openAndPlace(): Boolean {
                stage.fit = 0f
                when {
                    placeMode == "all" -> {
                        val (m, c) = open() ?: return false
                        placeAll(m, c)
                    }
                    placeMode == "lod" && lowFile.isFile -> {
                        // Colliders come from the low LOD (a quarter of the triangles to cook), moved onto
                        // the full parts by node name once those are in.
                        val (lo, loPlan) = open(lowFile) ?: return false
                        placeParts(lo, emptyList(), null)
                        val (hi, _) = open(colliders = false) ?: return false
                        val hiParts = hi.getChildren().associateBy { it.getName() }
                        // A low LOD left over from another model must never lend it colliders.
                        val match = hiParts.keys == lo.getChildren().map { it.getName() }.toSet()
                        val plan =
                            if (match) {
                                loPlan.mapNotNull { c ->
                                    hiParts[c.node.getName()]?.let { MeasureController.Companion.PlannedCollider(it, c.shape, c.log) }
                                }
                            } else {
                                Log.w(TAG, "LOD parts do not match ${modelFile.name}; colliders from the full model")
                                MeasureController.planColliders(hi)
                            }
                        placeParts(hi, plan, lo)
                    }
                    else -> {
                        val (m, c) = open() ?: return false
                        placeParts(m, c, null)
                    }
                }
                return true
            }
            Log.i(TAG, "place mode=$placeMode")
            stage.reload = { openAndPlace() }
            // Bundled models ship in the APK; the loader reads files, so each is copied out once.
            stage.openLocal = { f ->
                stage.fit = 0f
                val r = open(f, name = f.nameWithoutExtension)
                if (r == null) {
                    false
                } else {
                    placeParts(r.first, r.second, null)
                    true
                }
            }
            val installed = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime
            stage.openBundled = { id ->
                val f = File(ctx.getExternalFilesDir(null), "gallery/$id")
                withContext(Dispatchers.IO) {
                    // re-copy after an app update, else an older cached asset outlives the APK
                    if (!f.isFile || f.lastModified() < installed) {
                        f.parentFile?.mkdirs()
                        ctx.assets.open("gallery/$id").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                    }
                }
                val r = open(f, name = id.removeSuffix(".glb"))
                if (r == null) {
                    false
                } else {
                    placeParts(r.first, r.second, null)
                    true
                }
            }

            stage.loadPrevious = { id ->
                // "raw:<file>" loads a fresh, unplaced copy of the open revision itself (the diff reads it).
                (if (id.startsWith(RAW)) Revision.of(id.removePrefix(RAW)) else Revision.previousOf(id))?.let { prev ->
                    val f = File(ctx.getExternalFilesDir(null), "gallery/${prev.file}")
                    withContext(Dispatchers.IO) {
                        // re-copy after an app update, else an older cached asset outlives the APK
                        if (!f.isFile || f.lastModified() < installed) {
                            f.parentFile?.mkdirs()
                            ctx.assets.open("gallery/${prev.file}").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                        }
                        runCatching { Entity.load("file://" + f.absolutePath) }.onFailure { Log.e(TAG, "v1 load failed: $it") }.getOrNull()
                    }
                }
            }

            // Desk snap: on a scene plane at desk height the stage moves to it (handles and panels stay put).
            scope.launch {
                val snap = StageRoot.resolve()
                Log.i(TAG, "STAGE_ROOT src=${snap.source} y=%.3f detail=${snap.detail}".format(snap.y))
                if (snap.source != "plane") return@launch
                val dy = snap.y - StageRoot.FALLBACK_Y
                for (e in listOf(portal, world)) {
                    val t = e.components.get(TransformComponent::class.java) ?: continue
                    val p0 = t.position
                    t.setPosition(Vector3(p0.x, p0.y + dy, p0.z))
                }
            }

            scope.launch {
                // Fresh install: no model.glb yet, so stay on "No model open" instead of a load error.
                if (!modelFile.isFile) return@launch
                if (!openAndPlace()) return@launch
                // autoreload = N: reopen the same file N times (warm-load test and owner shot).
                val reloads = readExtra(ctx, "autoreload")?.toIntOrNull() ?: 0
                repeat(reloads) {
                    delay(WARM_GAP_MS)
                    if (!openAndPlace()) return@launch
                }
            }
        }
    }
}

private fun isPartOf(e: Entity, model: Entity?): Boolean {
    var cur: Entity? = e
    while (cur != null) {
        if (cur === model) return true
        cur = cur.getParent()
    }
    return false
}

private fun Float.pxToMeter(density: Density, converter: PhysicalLengthConverter) =
    with(density) { converter.dpToLength(this@pxToMeter.toDp(), LengthUnit.Meters) }

private const val RECENT_ROWS = 4
private const val PLACE_MODE_DEFAULT = "lod"

private val hmd by lazy { HMDTrackingProvider().also { Log.i(TAG, "INSPECT_HMD start=${it.start()}") } }

/** Latest head pose, waiting up to ~2 s for the tracker's first sample. */
private suspend fun headPose(): Pair<Vector3, Quat>? {
    repeat(40) {
        hmd.latestData?.hmdPose?.let { return it.position to it.rotation }
        delay(50)
    }
    return null
}

/** Pinhole projection of a world point with the head pose; null when behind the eye. */
private fun project(p: Vector3, head: Vector3, inv: Quat): Pair<Float, Float>? {
    val v = inv.rotateVector(Vector3(p.x - head.x, p.y - head.y, p.z - head.z))
    if (v.z > -0.01f) return null
    return (FRAME_W / 2f + INSPECT_FOCAL * v.x / -v.z) to (FRAME_H / 2f - INSPECT_FOCAL * v.y / -v.z)
}

/** Screen box (l, t, r, b) of the given world corners. */
private fun screenBox(pts: List<Vector3>, head: Vector3, inv: Quat): FloatArray? {
    val q = pts.map { project(it, head, inv) ?: return null }
    return floatArrayOf(q.minOf { it.first }, q.minOf { it.second }, q.maxOf { it.first }, q.maxOf { it.second })
}

private fun boxCorners(lo: Vector3, hi: Vector3) = (0 until 8).map {
    Vector3(if (it and 1 == 0) lo.x else hi.x, if (it and 2 == 0) lo.y else hi.y, if (it and 4 == 0) lo.z else hi.z)
}

/** Corners of an upright window of [w] x [h] metres centred at [c]. */
private fun windowCorners(c: Vector3, w: Float, h: Float) =
    boxCorners(Vector3(c.x - w / 2, c.y - h / 2, c.z), Vector3(c.x + w / 2, c.y + h / 2, c.z))

private fun overlaps(a: FloatArray, b: FloatArray) = a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]
private fun FloatArray.fmt() = "%.0f,%.0f,%.0f,%.0f".format(this[0], this[1], this[2], this[3])

/**
 * The proof view: the model tips toward the camera, then [frameModel] scales it to [INSPECT_SPAN] x [grow] of the
 * frame height and lifts it into the same clear space it opens in. The section plane goes through the model's own
 * point at [frac] of its height.
 */
private suspend fun Stage.inspectInPlace(
    section: Boolean,
    frac: Float,
    grow: Float,
    pitch: Float,
    applyPlane: (Float, String) -> Unit,
    fitCut: Boolean = false,
    plane: Float = Float.NaN,
    clearPlane: () -> Unit
) {
    val model = model ?: run {
        Log.w(TAG, "INSPECT_DONE ok=false why=no-model")
        return
    }
    val world = world ?: return
    // wide2 F1: the inspect view keeps the locked anchor pose (true scale, yaw 30, no tilt); grow and pitch are ignored.
    val f = anchorModel(model, world, scale) ?: run {
        Log.w(TAG, "INSPECT_DONE ok=false why=no-bounds")
        return
    }
    val s = f.scale
    delay(400)
    // INSPECT_FRAME and the plane come from the bounds read after the move, not the pre-move ones (round 2 bug).
    val (lo, hi) = modelBounds(model, world) ?: (f.lo to f.hi)
    val (ml, mh) = modelBounds(model, model)!!
    val wy = world.convertPositionFrom(Vector3((ml.x + mh.x) / 2, ml.y + frac * (mh.y - ml.y), (ml.z + mh.z) / 2), model).y
    var bracketY = Float.NaN
    // A part already selected (a finding card's) stays selected; else the hidden bracket is.
    val keep = highlighter.selected >= 0
    for (k in 0 until highlighter.partCount) if (highlighter.label(k).contains("Bracket", true)) {
        if (!keep) highlighter.select(k)
        modelBounds(highlighter.part(k), world)?.let { (a, b) -> bracketY = (a.y + b.y) / 2 }
    }
    headPose()?.let { (head, rot) ->
        val box = screenBox(boxCorners(lo, hi), head, rot.conjugate())
        Log.i(TAG, "INSPECT_FRAME box=${box?.fmt()} span=%.2f".format(box?.let { (it[3] - it[1]) / FRAME_H } ?: Float.NaN))
    }
    // Retake 2: the section-on call read different bounds than the section-off one; reuse the first stable height.
    if (!section || inspectPlane.isNaN() || fitCut) inspectPlane = if (fitCut && !plane.isNaN()) plane else wy - PORTAL_POS.y
    val y = inspectPlane
    if (section) applyPlane(y, "inspect") else clearPlane()
    Log.i(
        TAG,
        (
            "INSPECT_DONE ok=true section=$section frac=%.2f worldY=%.4f bracketY=%.4f box=%.3f,%.3f,%.3f..%.3f,%.3f,%.3f " +
                "plane=%.4f readback=%.4f scale=%.5f grow=%.2f pitch=%.0f z=%.3f"
            ).format(
            frac, wy, bracketY, lo.x, lo.y, lo.z, hi.x, hi.y, hi.z, y, this.section?.readbackY() ?: Float.NaN, s, grow, pitch, f.pos.z
        )
    )
}

private fun readExtra(ctx: android.content.Context, name: String): String? =
    runCatching { File(ctx.getExternalFilesDir(null), name).readText().trim() }.getOrNull()

private const val BOX_MARGIN = 0.15f

/** Gap (m) kept between the model's nearest point and the portal window. */
private const val PORTAL_CLEAR = 0.03f

// DEBUG_INSPECT view: growth about the model's own origin and tilt toward the camera (degrees); override with --ef grow/pitch.
/** Plane height measured by the section-off call, reused by the section-on call. */
private var inspectPlane = Float.NaN
private const val INSPECT_GROW = 1f

/** Debug-only turn of the inspect view (degrees); DEBUG_INSPECT --ef yaw sets it, default 30 as before. */
private const val INSPECT_YAW = 30f
private var inspectYaw = INSPECT_YAW

/** Debug-only framing for capture (DEBUG_INSPECT --ef cx/cy screen px of the box centre, --ef dist metres); NaN keeps the defaults. */
private var inspectCx = Float.NaN
private var inspectCy = Float.NaN
private var inspectDist = Float.NaN

/** Model box height as a fraction of the frame in the inspect view (explode adds a little on top). */
private const val INSPECT_SPAN = 0.315f // 25% smaller than 0.42: the bottle sits left of the window with clear room

/** Widest the model box may be, as a fraction of the frame width; the box reads ~2x the drawn model (r5c stills), so 0.9 draws ~45%. */
private const val FRAME_MAX_W = 0.9f

/** Screen row (px) of the model box centre: middle of the clear space under the panels (bottom ~1050 px). */
private const val FRAME_CY = 1590f

/** Screen row (px) of the box base when the cut is placed on a given plane height (debug fitcut + plane) */
private const val FIT_BOTTOM = 2150f

/** Default eye for framing; the emulator camera sits here looking down -z. */
private val EYE = Vector3(0f, 1.6f, 0f)

private class Framed(val lo: Vector3, val hi: Vector3, val pos: Vector3, val scale: Float)

/**
 * Puts [model] at scale [s0], yaw [ANCHOR_YAW], no tilt, with its world box bottom-centre on [ANCHOR]. Reads the
 * bounds at that rotation and scale, then translates only, so the pose is the same on every open and every take.
 */
private fun anchorModel(model: Entity, world: Entity, s0: Float): Framed? {
    model.components.set(
        TransformComponent().apply {
            setPosition(ANCHOR)
            setScaleVector(Vector3(s0))
            setEulerAngles(EulerAngles(0f, ANCHOR_YAW, 0f))
        }
    )
    val (lo, hi) = modelBounds(model, world) ?: return null
    val d = Vector3(ANCHOR.x - (lo.x + hi.x) / 2f, ANCHOR.y - lo.y, ANCHOR.z - (lo.z + hi.z) / 2f)
    val p = Vector3(ANCHOR.x + d.x, ANCHOR.y + d.y, ANCHOR.z + d.z)
    model.components.set(
        TransformComponent().apply {
            setPosition(p)
            setScaleVector(Vector3(s0))
            setEulerAngles(EulerAngles(0f, ANCHOR_YAW, 0f))
        }
    )
    fun moved(v: Vector3) = Vector3(v.x + d.x, v.y + d.y, v.z + d.z)
    Log.i(TAG, "ANCHOR_POSE pos=%.4f,%.4f,%.4f scale=%.5f".format(p.x, p.y, p.z, s0))
    return Framed(moved(lo), moved(hi), p, s0)
}
private const val INSPECT_PITCH = 40f

/** Emulator frame (px) and focal length (px) for the INSPECT_FRAME projection. */
private const val FRAME_W = 2160f
private const val FRAME_H = 2158f
private const val INSPECT_FOCAL = 1625f
private const val INSPECT_FRAC = 0.5f

/** Stage-space min/max of every part's de-quantized vertex bounds (8 corners each), or null. */
private fun modelBounds(model: Entity, world: Entity): Pair<Vector3, Vector3>? {
    var lo: Vector3? = null
    var hi: Vector3? = null
    fun visit(e: Entity) {
        if (!e.enabled) return // hidden v1 parts under Compare would stretch the box
        MeasureController.trueBounds(e)?.let { (a, b) ->
            for (i in 0 until 8) {
                val c = Vector3(if (i and 1 == 0) a.x else b.x, if (i and 2 == 0) a.y else b.y, if (i and 4 == 0) a.z else b.z)
                val w = world.convertPositionFrom(c, e)
                lo = lo?.let { Vector3(minOf(it.x, w.x), minOf(it.y, w.y), minOf(it.z, w.z)) } ?: w
                hi = hi?.let { Vector3(maxOf(it.x, w.x), maxOf(it.y, w.y), maxOf(it.z, w.z)) } ?: w
            }
        }
        for (k in e.getChildren()) visit(k)
    }
    visit(model)
    val l = lo ?: return null
    val h = hi ?: return null
    return l to h
}

/**
 * Width, height, depth (m) of a box centred on the stage view that holds the portal, both handles,
 * the dashboard window and the model bounds, plus [BOX_MARGIN] on every side.
 */
private fun stageBox(model: Pair<Vector3, Vector3>?): Triple<Float, Float, Float> {
    val pts = mutableListOf(
        Vector3(-0.7f, PORTAL_POS.y - 0.7f, PORTAL_POS.z),
        Vector3(0.7f, PORTAL_POS.y + 0.7f, PORTAL_POS.z),
        // Dashboard corners at its setup size (dp = mm, scaled by PANEL_W0 / DASH_W).
        Vector3(PANEL_POS.x - PANEL_W0 / 2000f, PANEL_POS.y - PANEL_W0 * DASH_H / DASH_W / 2000f, PANEL_POS.z),
        Vector3(PANEL_POS.x + PANEL_W0 / 2000f, PANEL_POS.y + PANEL_W0 * DASH_H / DASH_W / 2000f, PANEL_POS.z),
        Vector3(BACKDROP_POS.x - BACKDROP_W / 2f, BACKDROP_POS.y + BACKDROP_H / 2f, BACKDROP_POS.z),
        Vector3(BACKDROP_POS.x + BACKDROP_W / 2f, FLOOR_POS.y, FLOOR_POS.z + FLOOR_D / 2f)
    )
    model?.let {
        pts += it.first
        pts += it.second
    }
    val cy = PORTAL_POS.y
    val cz = PORTAL_POS.z
    val w = 2f * (pts.maxOf { kotlin.math.abs(it.x) } + BOX_MARGIN)
    val h = 2f * (pts.maxOf { kotlin.math.abs(it.y - cy) } + BOX_MARGIN)
    val d = 2f * (pts.maxOf { kotlin.math.abs(it.z - cz) } + BOX_MARGIN)
    return Triple(w, h, d)
}

private object PanelLayout {
    var w = PANEL_W0
    var h = PANEL_W0 * DASH_H / DASH_W
    var pos = PANEL_POS
}

/** Prefix for [HomeStage.loadPrevious]: load the named revision itself, not its previous one. */
private const val RAW = "raw:"
