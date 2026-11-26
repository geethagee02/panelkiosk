package io.github.geethagee02.panelkiosk

import android.content.Context
import io.github.geethagee02.panelkiosk.data.EventRepository
import io.github.geethagee02.panelkiosk.data.MachineRepository
import io.github.geethagee02.panelkiosk.data.local.PanelDatabase
import io.github.geethagee02.panelkiosk.data.remote.PanelApi
import io.github.geethagee02.panelkiosk.data.sim.CanBusSimulator
import io.github.geethagee02.panelkiosk.sync.WorkManagerSyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency wiring, kept small on purpose. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val scheduler = WorkManagerSyncScheduler(context)
    private val db = PanelDatabase.create(context)
    private val api = PanelApi.create(BuildConfig.API_BASE_URL)

    val events = EventRepository(db.eventDao(), api, scheduler, BuildConfig.MACHINE_ID)
    val machine = MachineRepository(CanBusSimulator(), BuildConfig.MACHINE_ID, appScope)
}
