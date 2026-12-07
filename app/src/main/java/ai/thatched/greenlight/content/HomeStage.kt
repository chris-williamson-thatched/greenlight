package ai.thatched.greenlight.content

import android.os.Trace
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
import ai.thatched.greenlight.feature.gallery.GalleryWindow
import ai.thatched.greenlight.feature.review.ReviewControlWindow
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import org.koin.core.context.GlobalContext
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.core.annotation.ExperimentalSpatialApi
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.PortalWorldComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PortalMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.PhysicalLengthConverter
import java.io.File
import kotlinx.coroutines.launch

private const val TAG = "Greenlight"

/** Section plane travel (portal-relative metres) shared by the handle and the slider. */
private const val PLANE_MIN = -0.4f
private const val PLANE_MAX = 0.4f
private val PORTAL_POS = Vector3(0f, 1.2f, -0.9f)
private val PANEL_POS = Vector3(0f, 1.85f, -0.75f)
private const val PANEL_ID = "review.controls"
private val GALLERY_POS = Vector3(-1.15f, 1.35f, -1.25f)
private const val GALLERY_ID = "gallery.window"
private const val WARM_GAP_MS = 1500L

/** Everything the input handlers and the frame loop share. All objects are made once. */
private class Stage {
    var portal: Entity? = null
    var world: Entity? = null
    var content: SpatialCoordinateSpaceConverter? = null
    var model: Entity? = null
    var section: PortalSectionController? = null
    val explode = ExplodeController()
    var measure: MeasureController? = null
    val sectionHandle =
        InputHandle("handle.section", 0.32f, PORTAL_POS.y, PORTAL_POS.z + 0.1f, Color4(0.22f, 0.85f, 0.54f, 1f), PLANE_MIN, PLANE_MAX)
    val explodeHandle =
        InputHandle("handle.explode", -0.32f, PORTAL_POS.y + 0.2f, PORTAL_POS.z + 0.1f, Color4(0.95f, 0.65f, 0.2f, 1f), 0f, 0.8f)

    /** Perf scenario (scenario.txt = "perf"): plane sweep + explode + preset measure, no logs, no allocation. */
    var scenario = false
    var t0 = 0L
    var measureA = Vector3(0f, 0f, 0f)
    var measureB = Vector3(0f, 0f, 0f)
    var scenarioCm = 0f

    val work = object : FrameWorkTracker.Work {
        override fun systemUpdate(frameTimeNanos: Long) {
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
 * [ReviewControlWindow]. A second handle and slider explode the model; two clicks on the model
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
    var flipped by remember { mutableStateOf(false) }
    var explode by remember { mutableFloatStateOf(0f) }
    var measureLabel by remember { mutableStateOf("Click two points to measure") }
    val panel = panelSize(420.dp, 240.dp)
    val galleryPanel = panelSize(400.dp, 320.dp)

    fun applyPlane(y: Float, source: String) {
        val clamped = y.coerceIn(PLANE_MIN, PLANE_MAX)
        stage.section?.setY(clamped)
        stage.sectionHandle.set(clamped)
        planeY = clamped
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
            Modifier.fillMaxSize()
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
                            Log.i(TAG, "MEASURE_RESULT %.1f cm".format(cm))
                            Log.i(TAG, "MEASURE_RAW snapped=%.2f cm raw=%.2f cm".format(cm, m.lastRawCm))
                        } else {
                            measureLabel = "Click the second point"
                        }
                    }
                },
            attachments = {
                AttachmentPanel(PANEL_ID, panel, AttachmentPanelComponent.Alignment.CENTER) {
                    ReviewControlWindow(
                        planeFraction = (planeY - PLANE_MIN) / (PLANE_MAX - PLANE_MIN),
                        onPlaneFraction = { f -> applyPlane(PLANE_MIN + f * (PLANE_MAX - PLANE_MIN), "slider") },
                        planeLabel = "%+.3f m".format(planeY),
                        flipped = flipped,
                        onFlip = {
                            flipped = !flipped
                            stage.section?.setFlipped(flipped)
                            Log.i(TAG, "plane flip=$flipped")
                        },
                        explode = explode,
                        onExplode = { f -> applyExplode(f, "slider") },
                        measureLabel = measureLabel
                    )
                }
                AttachmentPanel(GALLERY_ID, galleryPanel, AttachmentPanelComponent.Alignment.CENTER) {
                    GalleryWindow(
                        state = loadState,
                        recent = recent,
                        onOpen = { a -> Log.i(TAG, "gallery open ${a.name} (only the pushed model is on disk in M2)") }
                    )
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

            val portal =
                Entity().apply {
                    components.set(ModelComponent(MeshResource.createPlane(1.4f, 1.4f, 0.05f), PortalMaterial()))
                    components.set(TransformComponent().apply { setPosition(PORTAL_POS) })
                    components.set(PortalComponent(world, true, true, true, true))
                }
            portal.enabled = true
            content.addEntity(portal)
            stage.portal = portal
            stage.section = PortalSectionController(portal).also { it.setY(PLANE_MAX) }
            stage.sectionHandle.set(PLANE_MAX)
            planeY = PLANE_MAX
            content.addEntity(stage.sectionHandle.entity)
            content.addEntity(stage.sectionHandle.rail)
            content.addEntity(stage.explodeHandle.entity)
            content.addEntity(stage.explodeHandle.rail)
            attachments.entity(PANEL_ID)?.let { panelEntity ->
                panelEntity.components.set(TransformComponent().apply { setPosition(PANEL_POS) })
                content.addEntity(panelEntity)
                Log.i(TAG, "control panel attached at $PANEL_POS")
            } ?: Log.w(TAG, "control panel entity missing")
            attachments.entity(GALLERY_ID)?.let { galleryEntity ->
                galleryEntity.components.set(
                    TransformComponent().apply {
                        setPosition(GALLERY_POS)
                        setEulerAngles(EulerAngles(0f, 25f, 0f))
                    }
                )
                content.addEntity(galleryEntity)
                Log.i(TAG, "gallery window attached at $GALLERY_POS")
            } ?: Log.w(TAG, "gallery window entity missing")

            fun place(model: Entity, colliders: List<MeasureController.Companion.PlannedCollider>) {
                Trace.beginSection("GL/place")
                model.setName("model")
                model.components.set(
                    TransformComponent().apply {
                        setPosition(Vector3(0f, 0.75f, -1.5f))
                        // 1:1 real size (M2): the GLB is in metres.
                        setScaleVector(Vector3(1f))
                        setEulerAngles(EulerAngles(0f, 30f, 0f))
                    }
                )
                model.enabled = true
                world.addChild(model)
                stage.model = model
                stage.explode.attach(model)
                stage.measure =
                    MeasureController(model).also { m ->
                        // measure-snap.txt = "off" disables corner snap (off-corner hit check).
                        m.snap = readExtra(ctx, "measure-snap.txt") != "off"
                        val b = model.getVisualBounds(model, true, false)
                        stage.measureA = b.min
                        stage.measureB = b.max
                    }
                MeasureController.applyColliders(colliders)
                Trace.endSection()
                Log.i(TAG, "explode parts=${stage.explode.partCount}")
                for (line in stage.explode.attachLog) Log.i(TAG, "EXPLODE_DIR $line")
            }

            suspend fun open(): Pair<Entity, List<MeasureController.Companion.PlannedCollider>>? {
                val name = readExtra(ctx, "model-name.txt") ?: modelFile.nameWithoutExtension
                // The repository reads, hashes and parses off the main thread, then runs the SDK loader on IO.
                val r = repo.load(modelFile, name) { f -> Entity.load("file://" + f.absolutePath) }
                recent = assets.recent(RECENT_ROWS)
                if (r == null) {
                    Log.e(TAG, "load failed: ${modelFile.absolutePath} state=${repo.state.value}")
                    return null
                }
                Log.i(TAG, "loaded ${modelFile.name} (${modelFile.length()} bytes) in ${r.loadMs} ms")
                Log.i(TAG, "LOAD_MS name=$name ms=${r.loadMs} warm=${r.warm} tris=${r.asset.metadata.triangleCount}")
                // Collider shapes for 50k triangles: built one part per main-thread turn (T2: no block > 8 ms).
                val plan = MeasureController.planColliders(r.value)
                return r.value to plan
            }

            scope.launch {
                open()?.let { (m, c) -> place(m, c) } ?: return@launch
                // autoreload = N: reopen the same file N times (warm-load test and owner shot).
                val reloads = readExtra(ctx, "autoreload")?.toIntOrNull() ?: 0
                repeat(reloads) {
                    delay(WARM_GAP_MS)
                    val (next, plan) = open() ?: return@launch
                    stage.model?.destroy()
                    place(next, plan)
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

private fun readExtra(ctx: android.content.Context, name: String): String? =
    runCatching { File(ctx.getExternalFilesDir(null), name).readText().trim() }.getOrNull()
