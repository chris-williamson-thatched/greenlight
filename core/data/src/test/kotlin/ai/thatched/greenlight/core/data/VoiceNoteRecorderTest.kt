package ai.thatched.greenlight.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class VoiceNoteRecorderTest {
    @Test
    fun parsesVoskResultText() {
        assertEquals("filter cap clips the bracket", VoiceNoteRecorder.textOf("{\n  \"text\" : \"filter cap clips the bracket\"\n}"))
        assertEquals("", VoiceNoteRecorder.textOf("{\"text\" : \"\"}"))
        assertEquals("", VoiceNoteRecorder.textOf("{}"))
    }

    /** Feeds a recorded 16 kHz WAV through the real Vosk small English model (-Dvosk.model=<dir>). */
    @Test
    fun recordedWavBecomesNoteText() {
        val dir = System.getProperty("vosk.model")?.let(::File)
        assumeTrue("set -Dvosk.model to the unpacked vosk-model-small-en-us-0.15", dir?.isDirectory == true)
        val wav = File(javaClass.getResource("/note-bracket.wav")!!.toURI())
        val text = VoiceNoteRecorder(dir!!).use { it.transcribeWav(wav) }
        println("VOSK_TEXT $text")
        val words = text.split(" ").toSet()
        assertTrue("got '$text'", words.containsAll(listOf("bracket", "through")))
    }
}
