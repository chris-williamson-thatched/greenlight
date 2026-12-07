package ai.thatched.greenlight.platform

import ai.thatched.greenlight.core.data.AssetStore
import ai.thatched.greenlight.core.data.GlbLoaderRepository
import ai.thatched.greenlight.core.data.GlbMetadataParser
import ai.thatched.greenlight.core.data.Sha256
import ai.thatched.greenlight.core.data.dataModule
import ai.thatched.greenlight.mainApp
import android.app.Application
import android.util.Log
import com.pico.spatial.ui.foundation.dsl.launch
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin

class SpatialApplication : Application() {
    private val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@SpatialApplication)
            modules(dataModule(this@SpatialApplication))
        }
        prewarm()
        launch(::mainApp)
    }

    /**
     * Pre-warm the load path while the stage starts: open Room, load the parser and hash
     * classes, and pull the model file into the page cache, so the first open is not cold disk.
     */
    private fun prewarm() {
        prewarmScope.launch {
            val started = System.nanoTime()
            runCatching {
                val koin = GlobalContext.get()
                koin.get<GlbLoaderRepository>()
                koin.get<AssetStore>().recent(1)
                val file = File(getExternalFilesDir(null), "model.glb")
                if (file.isFile) {
                    val bytes = file.readBytes()
                    Sha256.of(bytes)
                    GlbMetadataParser.parse(bytes)
                }
            }.onFailure { Log.w(TAG, "prewarm failed", it) }
            Log.i(TAG, "PREWARM done in ${(System.nanoTime() - started) / NANOS_PER_MS} ms")
        }
    }

    private companion object {
        const val TAG = "Greenlight"
        const val NANOS_PER_MS = 1_000_000L
    }
}
