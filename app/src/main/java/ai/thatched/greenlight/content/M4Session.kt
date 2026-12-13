package ai.thatched.greenlight.content

import ai.thatched.greenlight.core.data.AiReviewClient
import ai.thatched.greenlight.core.data.Endpoints
import ai.thatched.greenlight.core.data.GlbMetadataParser
import ai.thatched.greenlight.core.data.OfflineReviewCache
import ai.thatched.greenlight.core.data.Sha256
import ai.thatched.greenlight.core.data.VoiceNoteRecorder
import ai.thatched.greenlight.core.designsystem.BrandTokens
import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.Measurement
import ai.thatched.greenlight.core.model.NoteSource
import ai.thatched.greenlight.core.model.Point3
import ai.thatched.greenlight.core.model.Review
import ai.thatched.greenlight.core.model.ReviewNote
import ai.thatched.greenlight.core.model.ReviewStatus
import ai.thatched.greenlight.core.spatial.GazeAndRayHighlighter
import ai.thatched.greenlight.feature.review.AiReviewCards
import ai.thatched.greenlight.feature.review.StampConfirmBanner
import ai.thatched.greenlight.feature.review.StampGestureRecognizer
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.security.NetworkSecurityPolicy
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.Dispatchers
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val ACTION_DEBUG_NOTE = "ai.thatched.greenlight.DEBUG_NOTE"
const val ACTION_DEBUG_AI_REVIEW = "ai.thatched.greenlight.DEBUG_AI_REVIEW"
const val ACTION_DEBUG_AI_KEEP = "ai.thatched.greenlight.DEBUG_AI_KEEP"
private const val PIN = 0.012f

/** M4 review session: one Review per opened asset, notes pinned to the last tapped part + point, stamp, export. */
object M4Session {
    private val reviews = LinkedHashMap<String, Review>()
    var review: Review? = null
        private set
    private var lastModel: Entity? = null
    private var lastNode = ""
    private var lastPoint = Point3(0f, 0f, 0f)
    val recognizer = StampGestureRecognizer(600) { Log.i(TAG, it) }
    var armed by mutableStateOf(false)
    var stamped by mutableStateOf<String?>(null)
    var exportCount by mutableIntStateOf(0)
    var exportStatus by mutableStateOf("")
    var endpoint = "http://10.0.2.2:8787/v1/github/issues"
    var reviewEndpoint = "http://10.0.2.2:8797/review"
    var aiTick by mutableIntStateOf(0)
    var aiPart by mutableStateOf<String?>(null)

    /** [model] lets an untapped note pin at the model origin (perf run: T13 with a pin in view). */
    fun begin(asset: AssetInfo, model: Entity? = null) {
        review = Review(asset).also { reviews[asset.name] = it }
        lastModel = model
        lastNode = ""
        lastPoint = Point3(0f, 0f, 0f)
        recognizer.reset()
        armed = false
        stamped = null
        Log.i(TAG, "REVIEW_BEGIN asset=${asset.name}")
    }

    fun clear() {
        reviews.clear()
        exportCount = 0
        exportStatus = ""
    }

    fun tapped(model: Entity, node: Entity, local: Vector3) {
        lastModel = model
        lastNode = node.getName()
        lastPoint = Point3(local.x, local.y, local.z)
    }

    fun measured(label: String, cm: Float) {
        review?.addMeasurement(Measurement(label.ifEmpty { "Distance" }, cm))
    }

    fun note(text: String, source: NoteSource, keep: Boolean) {
        val r = review ?: return
        r.addNote(ReviewNote(lastNode.ifEmpty { "root" }, lastPoint, text, source, keep))
        lastModel?.addChild(
            Entity().apply {
                setName("note.pin")
                components.set(
                    ModelComponent(
                        MeshResource.createBox(Vector3(PIN, PIN, PIN), PIN * 0.5f),
                        UnlitMaterial.create().apply { setBaseColor(GazeAndRayHighlighter.token(BrandTokens.Dark.accent)) }
                    )
                )
                components.set(TransformComponent().apply { setPosition(Vector3(lastPoint.x, lastPoint.y, lastPoint.z)) })
            }
        )
        Log.i(TAG, "NOTE_PINNED node=$lastNode point=$lastPoint source=$source keep=$keep notes=${r.notes.size}")
    }

    private fun sync() {
        armed = recognizer.state is StampGestureRecognizer.State.PendingStamp
        stamped = (review?.status as? ReviewStatus.Stamped)?.verdict?.label
        exportCount = reviews.values.count { it.status is ReviewStatus.Stamped }
    }

    /** Debug: transcribes files/<wav> with the Vosk model pushed to files/vosk-model; empty text keeps the typed fallback. */
    private suspend fun voiceNote(c: Context, wav: String, keep: Boolean) {
        val dir = c.getExternalFilesDir(null) ?: return
        val text = runCatching {
            withContext(Dispatchers.IO) { VoiceNoteRecorder(File(dir, "vosk-model")).use { it.transcribeWav(File(dir, wav)) } }
        }.onFailure { Log.w("Greenlight", "VOICE_NOTE ok=false why=${it.message}") }.getOrDefault("")
        if (text.isEmpty()) {
            Log.i("Greenlight", "VOICE_NOTE ok=false fallback=typed")
            return
        }
        Log.i("Greenlight", "VOICE_NOTE ok=true text=$text")
        note(text, NoteSource.Voice, keep)
    }

    private fun usable(url: String) = Endpoints.usable(url, NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted)

    /** The AI review rail button: live Worker when this build can reach one, else the recorded Claude reply bundled per model. */
    suspend fun runReview(c: Context, file: String, select: (String) -> Unit) = aiReview(c, file, !usable(reviewEndpoint), select)

    /** Asks the review Worker about files/<file> (or the cache when offline); findings arrive proposed. */
    private suspend fun aiReview(c: Context, file: String, offline: Boolean, select: (String) -> Unit) {
        val t0 = SystemClock.uptimeMillis()
        val f = File(c.getExternalFilesDir(null), file)
        val name = f.nameWithoutExtension
        val ai = runCatching {
            withContext(Dispatchers.IO) {
                val bytes = f.readBytes()
                if (review?.asset?.name != name) {
                    withContext(Dispatchers.Main) {
                        begin(AssetInfo(name, f.path, bytes.size.toLong(), Sha256.of(bytes), GlbMetadataParser.parse(bytes)), null)
                    }
                }
                val cm = review?.measurements.orEmpty().map { it.label to it.centimetres }
                val cache = OfflineReviewCache(File(c.filesDir, "ai-review"))
                // First install with no Worker: seed the cache with the Claude reply recorded for this bundled model.
                val seeded = runCatching { c.assets.open("ai-review/$name.json").bufferedReader().use { it.readText() } }
                    .getOrNull()?.let { cache.seed(Sha256.of(bytes), it) } == true
                val client = AiReviewClient(reviewEndpoint, cache)
                client.review(name, bytes, cm, offline)
                    ?.let {
                        if (seeded && it.source.startsWith("cache")) {
                            it.copy(
                                source = it.source.replaceFirst("cache", "recorded")
                            )
                        } else {
                            it
                        }
                    }
                    .also { client.lastError?.let { Log.w(TAG, "AI_REVIEW_FALLBACK why=$it") } }
            }
        }.onFailure { Log.w(TAG, "AI_REVIEW_FAIL why=${it.message}") }.getOrNull()
        val r = review
        if (ai != null && r != null) {
            r.setAi(ai)
            aiPart = ai.findings.firstOrNull()?.part
            aiPart?.let(select)
            aiTick++
        }
        Log.i(
            TAG,
            "AI_REVIEW_DONE source=${ai?.source ?: "none"} ms=${SystemClock.uptimeMillis() - t0} " +
                "count=${ai?.findings?.size ?: 0} scale=${ai?.scale?.isNotBlank() == true} licence=${ai?.licence?.isNotBlank() == true}"
        )
    }

    private fun keepAi(i: Int) {
        val ok = review?.keepAi(i) == true
        aiTick++
        Log.i(
            TAG,
            "AI_KEEP index=$i ok=$ok " +
                "kept=${review?.aiFindings?.count { it.state == ai.thatched.greenlight.core.model.AiFindingState.Kept } ?: 0}"
        )
    }

    @Composable
    fun Rows(bounds: (String) -> Modifier, debug: Boolean, select: (String) -> Unit = {}) {
        Receivers(debug, select)
        VerdictRow(bounds)
        ExportRow(bounds)
        FindingsList(bounds, select)
    }

    /** Debug receivers (note, measure, AI review, AI keep). Compose exactly once per screen. */
    @Composable
    fun Receivers(debug: Boolean, select: (String) -> Unit = {}) {
        val scope = rememberCoroutineScope()
        val ctx = LocalContext.current
        DisposableEffect(Unit) {
            if (!debug) return@DisposableEffect onDispose { }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    i.getStringExtra("endpoint")?.let { endpoint = it }
                    if (i.hasExtra("measure_cm")) {
                        val cm = i.getFloatExtra("measure_cm", 0f)
                        measured(i.getStringExtra("label").orEmpty(), cm)
                        Log.i(TAG, "MEASURE_ADDED cm=$cm ok=${review != null}")
                    }
                    i.getStringExtra("wav")?.let { name -> scope.launch { voiceNote(c, name, i.getBooleanExtra("keep", true)) } }
                    i.getStringExtra("text")?.let {
                        note(
                            it,
                            if (i.getBooleanExtra("voice", false)) NoteSource.Voice else NoteSource.Typed,
                            i.getBooleanExtra("keep", true)
                        )
                    }
                }
            }
            val aiReceiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    i.getStringExtra("review_endpoint")?.let { reviewEndpoint = it }
                    if (i.action == ACTION_DEBUG_AI_KEEP) {
                        keepAi(i.getIntExtra("index", -1))
                        return
                    }
                    val file = i.getStringExtra("file") ?: return
                    scope.launch { aiReview(c, file, i.getBooleanExtra("offline", false), select) }
                }
            }
            val f = IntentFilter(ACTION_DEBUG_NOTE)
            val fa = IntentFilter(ACTION_DEBUG_AI_REVIEW).apply { addAction(ACTION_DEBUG_AI_KEEP) }
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED)
                ctx.registerReceiver(aiReceiver, fa, Context.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(receiver, f)
                ctx.registerReceiver(aiReceiver, fa)
            }
            onDispose {
                ctx.unregisterReceiver(receiver)
                ctx.unregisterReceiver(aiReceiver)
            }
        }
    }

    /** Hold-to-greenlight stamp and its confirm step. */
    @Composable
    fun VerdictRow(bounds: (String) -> Modifier) {
        val scope = rememberCoroutineScope()
        StampConfirmBanner(
            armed = armed,
            stampedLabel = stamped,
            onPress = {
                recognizer.press(SystemClock.uptimeMillis())
                scope.launch {
                    while (recognizer.state is StampGestureRecognizer.State.Holding) {
                        delay(16)
                        recognizer.tick(SystemClock.uptimeMillis())
                        sync()
                    }
                }
            },
            onRelease = {
                recognizer.release(SystemClock.uptimeMillis())
                sync()
            },
            onConfirm = {
                review?.let { recognizer.confirm(it, System.currentTimeMillis()) }
                sync()
            },
            onHoldAction = {
                SystemClock.uptimeMillis().let {
                    recognizer.press(it)
                    recognizer.release(it + 600)
                }
                sync()
            },
            holdModifier = bounds("stamp"),
            confirmModifier = bounds("confirm")
        )
    }

    /** Export the stamped reviews as issues. */
    @Composable
    fun ExportRow(bounds: (String) -> Modifier) {
        val scope = rememberCoroutineScope()
        val ctx = LocalContext.current
        ExportReportWindow(exportCount, exportStatus, onExport = {
            val todo = reviews.values.filter { it.status is ReviewStatus.Stamped }
            val online = usable(endpoint)
            Log.i(TAG, "EXPORT_START n=${todo.size} endpoint=$endpoint online=$online")
            scope.launch {
                var ok = 0
                var saved = 0
                for (r in todo) {
                    val (code, number) = if (!online) {
                        -1 to -1
                    } else {
                        withContext(Dispatchers.IO) { runCatching { IssueExporter.post(endpoint, r) }.getOrDefault(-1 to -1) }
                    }
                    // No Worker (or it failed): keep the issue as a Markdown file the reviewer can paste into GitHub.
                    if (code == 201) {
                        ok++
                    } else if (withContext(Dispatchers.IO) { runCatching { IssueExporter.save(ctx, r) }.getOrNull() } != null) saved++
                    Log.i(TAG, "EXPORT_ISSUE asset=${r.asset.name} status=$code number=$number")
                }
                exportStatus = if (saved == 0) {
                    "$ok/${todo.size} issues filed"
                } else if (ok == 0) {
                    "$saved/${todo.size} saved as Markdown (offline)"
                } else {
                    "$ok filed, $saved saved as Markdown"
                }
                Log.i(TAG, "EXPORT_DONE ok=$ok saved=$saved n=${todo.size}")
            }
        }, buttonModifier = bounds("export"))
    }

    /** AI findings cards with Keep. */
    @Composable
    fun FindingsList(bounds: (String) -> Modifier, select: (String) -> Unit = {}) {
        // AI cards go last: placed above Stamp and Export they pushed those off the panel.
        val tick = aiTick
        review?.ai?.let { ai ->
            key(tick) {
                AiReviewCards(
                    ai,
                    aiPart,
                    onSelect = { i ->
                        ai.findings.getOrNull(i)?.part?.let {
                            aiPart = it
                            select(it)
                        }
                    },
                    onKeep = ::keepAi,
                    keepModifier = { i -> bounds("keep$i") }
                )
            }
        }
    }
}
