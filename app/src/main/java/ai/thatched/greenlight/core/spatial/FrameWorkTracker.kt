package ai.thatched.greenlight.core.spatial

import android.os.Trace
import android.view.Choreographer

/**
 * Per-frame app work, measured. Each vsync runs [work] inside a "GreenlightFrameWork" trace
 * section split into "GL/SystemUpdate" (apply pending plane / explode / measure state) and
 * "GL/RenderSubmit" (commit + frame bookkeeping). Frame times go into a preallocated ring and a
 * "GL/frames" trace counter, so the loop allocates nothing. The SDK's own render thread is not
 * app code and is not inside these sections.
 */
class FrameWorkTracker(private val work: Work) : Choreographer.FrameCallback {
    interface Work {
        fun systemUpdate(frameTimeNanos: Long)
        fun renderSubmit(frameTimeNanos: Long)
    }

    private val ring = LongArray(RING)
    private var running = false
    var frames = 0L
        private set

    fun start() {
        if (running) return
        running = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        Trace.beginSection("GreenlightFrameWork")
        Trace.beginSection("GL/SystemUpdate")
        work.systemUpdate(frameTimeNanos)
        Trace.endSection()
        Trace.beginSection("GL/RenderSubmit")
        work.renderSubmit(frameTimeNanos)
        ring[(frames % RING).toInt()] = frameTimeNanos
        frames++
        Trace.setCounter("GL/frames", frames)
        Trace.endSection()
        Trace.endSection()
        Choreographer.getInstance().postFrameCallback(this)
    }

    /** Frame time of the n-th most recent frame (0 = latest), or 0. */
    fun recent(n: Int): Long = if (n >= frames || n >= RING) 0L else ring[((frames - 1 - n) % RING).toInt()]

    companion object {
        const val RING = 1024
    }
}
