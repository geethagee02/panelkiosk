package io.github.geethagee02.panelkiosk.data

import io.github.geethagee02.panelkiosk.data.sim.CanBusSimulator
import io.github.geethagee02.panelkiosk.domain.MachineSnapshot
import io.github.geethagee02.panelkiosk.domain.ingest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn

/** Turns the simulated bus text into a live machine snapshot, shared by everyone who collects it. */
class MachineRepository(
    private val simulator: CanBusSimulator,
    machineId: String,
    scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val initial = MachineSnapshot(machineId)

    val snapshot: StateFlow<MachineSnapshot> = simulator.lines()
        .runningFold(initial) { state, line -> state.ingest(line, clock()) }
        .conflate()
        .stateIn(scope, SharingStarted.Eagerly, initial)

    fun start() = simulator.start()
    fun stop() = simulator.stop()
    fun toggleMaintenance() = simulator.toggleMaintenance()
    fun resetAlarm() = simulator.resetAlarm()
}
