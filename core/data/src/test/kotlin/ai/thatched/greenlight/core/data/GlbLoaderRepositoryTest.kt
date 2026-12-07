package ai.thatched.greenlight.core.data

import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.LoadState
import ai.thatched.greenlight.core.testing.Fixtures
import ai.thatched.greenlight.core.testing.InMemoryAssetStore
import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlbLoaderRepositoryTest {
    private val rows = InMemoryAssetStore()
    private val store =
        object : AssetStore {
            override suspend fun get(sha256: String) = rows.get(sha256)

            override suspend fun upsert(asset: AssetInfo) = rows.upsert(asset)

            override suspend fun recent(limit: Int) = rows.recent(limit)
        }
    private var now = 0L

    @Test
    fun coldThenWarmLoadIsTimedAndStored() = runTest {
        val repo = GlbLoaderRepository(store, StandardTestDispatcher(testScheduler)) { now }
        val seen = mutableListOf<File>()
        val first = repo.load(Fixtures.stress50k) { f ->
            seen += f
            now += 1_200_000_000L
            "entity"
        }
        assertNotNull(first)
        first!!
        assertEquals(1200L, first.loadMs)
        assertFalse(first.warm)
        assertEquals("entity", first.value)
        assertEquals("69749877ef4502484611fe2217ba659dba64d427095eaef30168e794392eeea0", first.asset.sha256)
        assertEquals(49_936L, first.asset.metadata.triangleCount)
        assertEquals(1200L, store.get(first.asset.sha256)?.coldLoadMs)

        val second = repo.load(Fixtures.stress50k) {
            now += 300_000_000L
            "again"
        }!!
        assertTrue(second.warm)
        assertEquals(300L, second.loadMs)
        val row = store.recent(1).single()
        assertEquals(300L, row.lastLoadMs)
        assertEquals(1200L, row.coldLoadMs)
        val state = repo.state.value as LoadState.Loaded
        assertTrue(state.warm)
        assertEquals(listOf(Fixtures.stress50k), seen)
    }

    @Test
    fun badFileReportsFailure() = runTest {
        val bad = File.createTempFile("bad", ".glb").apply {
            writeBytes(ByteArray(32))
            deleteOnExit()
        }
        val repo = GlbLoaderRepository(store, StandardTestDispatcher(testScheduler)) { now }
        assertNull(repo.load(bad, "bad") { "never" })
        val state = repo.state.value as LoadState.Failed
        assertEquals("bad", state.name)
        assertTrue(state.reason.contains("magic"))
    }

    @Test
    fun builderFailureReportsFailure() = runTest {
        val repo = GlbLoaderRepository(store, StandardTestDispatcher(testScheduler)) { now }
        assertNull(repo.load(Fixtures.cube1m) { error("engine said no") })
        assertEquals("engine said no", (repo.state.value as LoadState.Failed).reason)
        assertNull(store.get("f1eaa119b31544d91dab18a441619d3c4ba728b2a27c895941aae9d933e31399"))
    }

    @Test
    fun mappingRoundTrips() {
        val a = runRepoOnce()
        assertEquals(a, AssetMapping.toModel(AssetMapping.toEntity(a, 5L)))
        val empty = a.copy(metadata = a.metadata.copy(extensionsUsed = emptyList(), extensionsRequired = emptyList()))
        assertEquals(empty, AssetMapping.toModel(AssetMapping.toEntity(empty, 5L)))
    }

    @Test
    fun sha256OfStreamMatchesBytes() {
        val bytes = Fixtures.cube1m.readBytes()
        assertEquals(Sha256.of(bytes), Fixtures.cube1m.inputStream().use(Sha256::of))
    }

    private fun runRepoOnce(): AssetInfo {
        var out: AssetInfo? = null
        runTest {
            out = GlbLoaderRepository(store, StandardTestDispatcher(testScheduler)) { now }.load(Fixtures.stress50k) { 1 }!!.asset
        }
        return out!!
    }
}
