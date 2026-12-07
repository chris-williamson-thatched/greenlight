package ai.thatched.greenlight.feature.review

import ai.thatched.greenlight.core.model.Review
import ai.thatched.greenlight.core.model.Verdict

/**
 * Hold-to-stamp. A press must be held [holdMs] before the confirm chip appears (PendingStamp);
 * only an explicit [confirm] then stamps, through the review's compare-and-set. A short burst, a
 * second press while one is held (double trigger) and any press or duplicate confirm while the chip
 * is up are rejected, so nothing short of a deliberate hold plus confirm can stamp.
 * Pure Kotlin: the caller feeds press/release/tick with its own clock, so tests replay exact timings.
 */
class StampGestureRecognizer(
    private val holdMs: Long = HOLD_MS,
    private val log: (String) -> Unit = {}
) {
    sealed interface State {
        object Idle : State
        data class Holding(val downAt: Long) : State
        data class PendingStamp(val verdict: Verdict) : State
        data class Stamped(val verdict: Verdict) : State
    }

    var state: State = State.Idle
        private set

    var rejected = 0
        private set

    fun press(now: Long) {
        when (val s = state) {
            State.Idle -> state = State.Holding(now)
            is State.Holding -> reject("double trigger during hold") { state = State.Idle }
            is State.PendingStamp -> reject("press during pending stamp")
            is State.Stamped -> reject("already stamped")
        }.also { if (state is State.Holding) log("STAMP_HOLD start=$now") }
    }

    /** Called each frame or on release; arms the chip once the hold is long enough. */
    fun tick(now: Long, verdict: Verdict = Verdict.Greenlit) {
        val s = state
        if (s is State.Holding && now - s.downAt >= holdMs) {
            state = State.PendingStamp(verdict)
            log("STAMP_ARMED held=${now - s.downAt}")
        }
    }

    fun release(now: Long, verdict: Verdict = Verdict.Greenlit) {
        tick(now, verdict)
        val s = state
        if (s is State.Holding) {
            state = State.Idle
            log("STAMP_SHORT held=${now - s.downAt}")
        }
    }

    /** The confirm chip. Returns true only for the one confirm that moves the review to Stamped. */
    fun confirm(review: Review, now: Long): Boolean {
        val s = state
        if (s !is State.PendingStamp) {
            reject("confirm without pending stamp ($s)")
            return false
        }
        state = State.Stamped(s.verdict)
        return if (review.stamp(s.verdict, now)) {
            log("STAMPED verdict=${s.verdict.name}")
            true
        } else {
            reject("review already stamped")
            false
        }
    }

    fun cancel() {
        if (state is State.Holding || state is State.PendingStamp) state = State.Idle
    }

    fun reset() {
        state = State.Idle
        rejected = 0
    }

    private inline fun reject(why: String, then: () -> Unit = {}) {
        rejected++
        log("STAMP_REJECTED $why")
        then()
    }

    companion object {
        const val HOLD_MS = 600L
    }
}
