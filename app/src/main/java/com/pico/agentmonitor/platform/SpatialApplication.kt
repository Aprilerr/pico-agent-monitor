package com.pico.agentmonitor.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.agentmonitor.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
