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

    val status: ReviewStatus get() = state.get()
    val notes: List<ReviewNote> get() = synchronized(noteList) { noteList.toList() }
    val measurements: List<Measurement> get() = synchronized(measureList) { measureList.toList() }

    fun stamp(verdict: Verdict, atMillis: Long): Boolean =
        state.compareAndSet(ReviewStatus.Open, ReviewStatus.Stamped(verdict, atMillis))

    fun addNote(note: ReviewNote) = synchronized(noteList) { noteList.add(note) }
    fun addMeasurement(m: Measurement) = synchronized(measureList) { measureList.add(m) }
}
