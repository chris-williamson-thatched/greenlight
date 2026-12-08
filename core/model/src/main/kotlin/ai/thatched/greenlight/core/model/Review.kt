package ai.thatched.greenlight.core.model

import java.util.concurrent.atomic.AtomicReference

/** The reviewer's call on one asset. */
enum class Verdict(val label: String) {
    Greenlit("Greenlit"),
    ChangesRequested("Changes requested"),
    Rejected("Rejected")
}

/** A point in model space (metres), so a pin stays on the part when the model moves or scales. */
data class Point3(val x: Float, val y: Float, val z: Float) {
    override fun toString(): String = String.format(java.util.Locale.ROOT, "(%.3f, %.3f, %.3f)", x, y, z)
}

enum class NoteSource { Voice, Typed }

/** A note pinned to one mesh node and one point on it. [keep] marks it as a defect to carry into the issue. */
data class ReviewNote(
    val nodeId: String,
    val point: Point3,
    val text: String,
    val source: NoteSource,
    val keep: Boolean = true
)

data class Measurement(val label: String, val centimetres: Float)

enum class AiFindingState { Proposed, Kept }

/**
 * A defect proposed by the AI review. It is always badged "AI-generated" and starts [AiFindingState.Proposed];
 * only a human tap on Keep moves it to Kept, and only Kept findings reach the exported issue.
 * [partKnown] is false when the model named a part the asset does not have.
 */
data class AiFinding(
    val part: String,
    val issue: String,
    val severity: String,
    val partKnown: Boolean,
    val state: AiFindingState = AiFindingState.Proposed
) {
    val aiGenerated: Boolean get() = true
}

/** The AI review result for one asset: findings plus the scale check and licence line. */
data class AiReview(val findings: List<AiFinding>, val scale: String, val licence: String, val source: String)

sealed interface ReviewStatus {
    object Open : ReviewStatus
    data class Stamped(val verdict: Verdict, val atMillis: Long) : ReviewStatus
}

/**
 * The review of one asset. Stamping is a single compare-and-set from Open, so a duplicate
 * trigger (double tap, a second confirm) can never stamp twice.
 */
class Review(val asset: AssetInfo) {
    private val state = AtomicReference<ReviewStatus>(ReviewStatus.Open)
    private val noteList = mutableListOf<ReviewNote>()
    private val measureList = mutableListOf<Measurement>()
    private val aiRef = AtomicReference<AiReview?>(null)

    val status: ReviewStatus get() = state.get()
    val notes: List<ReviewNote> get() = synchronized(noteList) { noteList.toList() }
    val measurements: List<Measurement> get() = synchronized(measureList) { measureList.toList() }
    val ai: AiReview? get() = aiRef.get()
    val aiFindings: List<AiFinding> get() = aiRef.get()?.findings.orEmpty()

    fun stamp(verdict: Verdict, atMillis: Long): Boolean =
        state.compareAndSet(ReviewStatus.Open, ReviewStatus.Stamped(verdict, atMillis))

    fun addNote(note: ReviewNote) = synchronized(noteList) { noteList.add(note) }
    fun addMeasurement(m: Measurement) = synchronized(measureList) { measureList.add(m) }

    /** Replaces the AI result; every finding is reset to Proposed whatever the caller passed. */
    fun setAi(review: AiReview) =
        aiRef.set(review.copy(findings = review.findings.map { it.copy(state = AiFindingState.Proposed) }))

    /** Human Keep on finding [index]; returns false when there is no such finding. */
    fun keepAi(index: Int): Boolean {
        while (true) {
            val cur = aiRef.get() ?: return false
            if (index !in cur.findings.indices) return false
            val next = cur.copy(findings = cur.findings.mapIndexed { i, f -> if (i == index) f.copy(state = AiFindingState.Kept) else f })
            if (aiRef.compareAndSet(cur, next)) return true
        }
    }
}
