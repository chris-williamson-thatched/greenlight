package ai.thatched.greenlight.core.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndpointsTest {
    @Test fun httpsIsUsableEvenWithoutCleartext() = assertTrue(Endpoints.usable("https://w.example.dev/review", false))

    @Test fun httpNeedsCleartext() {
        assertFalse(Endpoints.usable("http://10.0.2.2:8797/review", false))
        assertTrue(Endpoints.usable("http://10.0.2.2:8797/review", true))
    }

    @Test fun blankOrOddIsOffline() {
        assertFalse(Endpoints.usable("", true))
        assertFalse(Endpoints.usable("https://", true))
        assertFalse(Endpoints.usable("file:///x", true))
    }
}
