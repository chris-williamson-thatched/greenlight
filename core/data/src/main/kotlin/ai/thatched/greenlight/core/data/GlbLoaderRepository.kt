package ai.thatched.greenlight.core.data

import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.LoadState
import ai.thatched.greenlight.core.model.LoadStep
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Opens a GLB: reads it, hashes it, parses its metadata, then hands the file to [build]
 * (the SDK loader in :app) on the IO dispatcher. Progress goes to [state]; the measured
 * time is stored with the asset. The first load of a file in this process is "cold",
 * later ones are "warm" (the engine has the file cached).
 */
class GlbLoaderRepository(
    private val store: AssetStore,
    private val io: CoroutineDispatcher,
    private val clock: () -> Long = System::nanoTime
) {
    private val _state = MutableStateFlow<LoadState>(LoadState.Idle)
    val state: StateFlow<LoadState> = _state.asStateFlow()
    private val loadedThisRun = mutableSetOf<String>()

    class Result<T>(val asset: AssetInfo, val value: T, val loadMs: Long, val warm: Boolean)

    suspend fun <T> load(file: File, name: String = file.nameWithoutExtension, build: suspend (File) -> T): Result<T>? {
        val started = clock()
        return try {
            val (bytes, sha) =
                withContext(io) {
                    step(name, LoadStep.READ)
                    val b = file.readBytes()
                    step(name, LoadStep.HASH)
                    b to Sha256.of(b)
                }
            step(name, LoadStep.PARSE)
            val meta = withContext(io) { GlbMetadataParser.parse(bytes) }
            step(name, LoadStep.BUILD)
            val value = withContext(io) { build(file) }
            step(name, LoadStep.PLACE)
            val ms = (clock() - started) / NANOS_PER_MS
            val warm = !loadedThisRun.add(sha)
            val previous = store.get(sha)
            val asset =
                AssetInfo(
                    name = name,
                    path = file.absolutePath,
                    sizeBytes = bytes.size.toLong(),
                    sha256 = sha,
                    metadata = meta,
                    lastLoadMs = ms,
                    coldLoadMs = if (warm) previous?.coldLoadMs ?: ms else ms
                )
            store.upsert(asset)
            _state.value = LoadState.Loaded(asset, ms, warm)
            Result(asset, value, ms, warm)
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            _state.value = LoadState.Failed(name, e.message ?: e.javaClass.simpleName)
            null
        }
    }

    private fun step(name: String, step: LoadStep) {
        _state.value = LoadState.Loading(name, step, step.fraction)
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
    }
}
