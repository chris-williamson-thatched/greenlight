package ai.thatched.greenlight.core.data

import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.InputStream

/**
 * On-device speech for review notes (Vosk, Apache-2.0). Feeds 16 kHz mono 16-bit PCM to a Vosk recognizer and
 * returns the final text; an empty result means "use the typed fallback". The app compiles against vosk-android,
 * host tests against the desktop vosk jar (same org.vosk API).
 */
class VoiceNoteRecorder(modelDir: File, private val sampleRate: Float = 16000f) : AutoCloseable {
    private val model = Model(modelDir.absolutePath)

    /** Transcribes a RIFF/WAVE file (16-bit mono PCM at [sampleRate]); the 44-byte header is skipped. */
    fun transcribeWav(wav: File): String = wav.inputStream().buffered().use { s ->
        val header = ByteArray(WAV_HEADER)
        require(s.read(header) == WAV_HEADER && String(header, 0, 4) == "RIFF") { "not a WAV file: ${wav.name}" }
        transcribe(s)
    }

    /** Transcribes raw PCM chunks, the same path the live microphone uses. */
    fun transcribe(pcm: InputStream): String = Recognizer(model, sampleRate).use { rec ->
        val buf = ByteArray(CHUNK)
        while (true) {
            val n = pcm.read(buf)
            if (n <= 0) break
            rec.acceptWaveForm(buf, n)
        }
        textOf(rec.finalResult)
    }

    override fun close() = model.close()

    companion object {
        private const val WAV_HEADER = 44
        private const val CHUNK = 4096
        private val TEXT = Regex("\"text\"\\s*:\\s*\"([^\"]*)\"")

        /** Vosk results are JSON like {"text" : "the bracket clips"}; returns the text or "". */
        fun textOf(json: String): String = TEXT.find(json)?.groupValues?.get(1)?.trim().orEmpty()
    }
}
