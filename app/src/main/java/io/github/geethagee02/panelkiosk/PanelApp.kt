package io.github.geethagee02.panelkiosk

import android.app.Application

class PanelApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.scheduler.schedulePeriodic()
    }
}
