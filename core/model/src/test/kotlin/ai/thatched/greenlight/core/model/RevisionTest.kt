package ai.thatched.greenlight.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RevisionTest {
    @Test fun labelIsVersionNumber() = assertEquals("v2", Revision.BUNDLED[1].label)

    @Test fun lookupIgnoresCase() = assertEquals(1, Revision.of("DIFF-V1.GLB")?.version)

    @Test fun unknownFileHasNoRevision() {
        assertNull(Revision.of("nope.glb"))
        assertNull(Revision.previousOf("nope.glb"))
    }

    @Test fun previousOfSecondIsFirstAndFirstHasNone() {
        assertEquals("diff-v1.glb", Revision.previousOf("diff-v2.glb")?.file)
        assertNull(Revision.previousOf("diff-v1.glb"))
    }
}
