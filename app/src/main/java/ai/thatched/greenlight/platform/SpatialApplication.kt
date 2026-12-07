package ai.thatched.greenlight.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import ai.thatched.greenlight.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
