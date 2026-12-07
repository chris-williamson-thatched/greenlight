package ai.thatched.greenlight.content

import android.util.Log
import android.view.Choreographer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.pico.spatial.core.annotation.ExperimentalSpatialApi
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.PortalWorldComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.portal.PortalPlane
import com.pico.spatial.core.ecs.portal.PortalPlaneType
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PortalMaterial
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.SpatialPointerInfo
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.PhysicalLengthConverter
import java.io.File
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "GreenlightFPS"

/** Kill-test state: the portal whose clip plane we move, and the user's drag offset (metres). */
private object ClipState {
    var portal: Entity? = null
    @Volatile var dragOffset = 0f
    @Volatile var planeY = 0f
}

/**
 * Kill test: a glTF model loaded at runtime from app storage, shown inside a portal world,
 * cut by the portal's custom clipping plane. The plane sweeps on its own (sine, 4 s period)
 * and a controller-ray / hand drag adds an offset, so `pico-cli emulator input drag` moves it.
 */
@OptIn(ExperimentalSpatialApi::class)
@Composable
fun HomeStage() {
    val ctx = LocalContext.current
    val converter = LocalPhysicalLengthConverter.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val modelFile = remember {
        File(ctx.getExternalFilesDir(null), "model.glb")
    }

    // Move the clipping plane once per frame. Mode file (clipmode.txt in app storage) picks the test:
    // "wide" sweeps y over 0..2 m (8 s period), "off" clears the plane, anything else sweeps +-0.3 m.
    LaunchedEffect(Unit) {
        val mode =
            runCatching { File(ctx.getExternalFilesDir(null), "clipmode.txt").readText().trim() }
                .getOrDefault("narrow")
        Log.i(TAG, "clip mode=$mode")
        val t0 = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val t = (now - t0) / 1e9f
                val y =
                    if (mode.startsWith("hold:")) mode.removePrefix("hold:").toFloat()
                    else if (mode.startsWith("sweep:")) mode.removePrefix("sweep:").split(",").let { (c, a) ->
                        c.toFloat() + a.toFloat() * sin(t * (2f * Math.PI.toFloat() / 4f))
                    }
                    else if (mode == "wide") 1.0f + 1.0f * sin(t * (2f * Math.PI.toFloat() / 8f))
                    else -0.1f + 0.3f * sin(t * (2f * Math.PI.toFloat() / 4f))
                ClipState.planeY = y + ClipState.dragOffset
                ClipState.portal?.components?.get(PortalComponent::class.java)?.apply {
                    if (mode == "sample") {
                        customClippingPlane = PortalPlane(position = Vector3(0f, 0f, 0f), normal = Vector3(1f, 1f, 0f))
                        if (t.toInt() % 5 == 0 && (now / 16_000_000L) % 60 == 0L)
                            Log.i(TAG, "readback plane=$customClippingPlane allowClipping=$allowClipping")
                    } else if (mode == "off") clearCustomPlane(PortalPlaneType.CLIPPING)
                    else
                        customClippingPlane =
                            PortalPlane(position = Vector3(0f, ClipState.planeY, 0f), normal = Vector3(0f, -1f, 0f))
                }
            }
        }
    }

    // Per-second frame stats from Choreographer (app UI thread vsync), logged under GreenlightFPS.
    DisposableEffect(Unit) {
        val choreographer = Choreographer.getInstance()
        var last = 0L
        var windowStart = 0L
        var frames = 0
        var worstNs = 0L
        var over16 = 0
        var over11 = 0
        val cb =
            object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (last != 0L) {
                        val dt = frameTimeNanos - last
                        frames++
                        if (dt > worstNs) worstNs = dt
                        if (dt > 16_700_000L) over16++
                        if (dt > 11_100_000L) over11++
                    } else {
                        windowStart = frameTimeNanos
                    }
                    last = frameTimeNanos
                    if (frameTimeNanos - windowStart >= 1_000_000_000L) {
                        Log.i(
                            TAG,
                            "fps=$frames worstMs=${"%.2f".format(worstNs / 1e6)} " +
                                "over16.7=$over16 over11.1=$over11 planeY=${"%.3f".format(ClipState.planeY)}",
                        )
                        frames = 0
                        worstNs = 0
                        over16 = 0
                        over11 = 0
                        windowStart = frameTimeNanos
                    }
                    choreographer.postFrameCallback(this)
                }
            }
        choreographer.postFrameCallback(cb)
        onDispose { choreographer.removeFrameCallback(cb) }
    }

    SpatialView(
        modifier =
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectSpatialPointerEvent(
                    context = ctx,
                    targetedToEntity = TargetEntity.any(),
                    onEvent =
                        object : (List<SpatialPointerInfo>) -> Boolean {
                            private var lastY = 0f

                            override fun invoke(events: List<SpatialPointerInfo>): Boolean {
                                events[0].run {
                                    if (!isDownEvent() || isUpEvent()) {
                                        val dy = (y - lastY).pxToMeter(density, converter)
                                        ClipState.dragOffset =
                                            (ClipState.dragOffset - dy).coerceIn(-0.4f, 0.4f)
                                        Log.i(TAG, "drag offset=${ClipState.dragOffset}")
                                    }
                                    lastY = y
                                }
                                return true
                            }
                        },
                )
            }
    ) { content, _ ->
        val world =
            Entity().apply {
                components.set(TransformComponent().apply { setPosition(Vector3(0f, 0f, 0f)) })
                components.set(PortalWorldComponent())
            }
        world.enabled = true
        content.addEntity(world)

        val portal =
            Entity().apply {
                components.set(
                    ModelComponent(MeshResource.createPlane(1.4f, 1.4f, 0.05f), PortalMaterial())
                )
                components.set(TransformComponent().apply { setPosition(Vector3(0f, 1.2f, -0.9f)) })
                components.set(PortalComponent(world, true, true, true, true))
            }
        portal.enabled = true
        content.addEntity(portal)
        ClipState.portal = portal

        scope.launch {
            val started = System.nanoTime()
            val model =
                withContext(Dispatchers.IO) {
                    runCatching { Entity.load("file://" + modelFile.absolutePath) }
                        .onFailure { Log.e(TAG, "load failed: ${modelFile.absolutePath}", it) }
                        .getOrNull()
                } ?: return@launch
            Log.i(
                TAG,
                "loaded ${modelFile.name} (${modelFile.length()} bytes) in " +
                    "${(System.nanoTime() - started) / 1_000_000} ms, main=${Thread.currentThread().name}",
            )
            model.components.set(
                TransformComponent().apply {
                    setPosition(Vector3(0f, 0.75f, -1.5f))
                    setScaleVector(Vector3(0.8f))
                    setEulerAngles(EulerAngles(0f, 30f, 0f))
                }
            )
            model.enabled = true
            world.addChild(model)
        }
    }
}

private fun Float.pxToMeter(density: Density, converter: PhysicalLengthConverter) =
    with(density) { converter.dpToLength(this@pxToMeter.toDp(), LengthUnit.Meters) }
