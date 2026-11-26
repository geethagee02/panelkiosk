package io.github.geethagee02.panelkiosk.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.geethagee02.panelkiosk.data.EventRepository
import io.github.geethagee02.panelkiosk.data.MachineRepository
import io.github.geethagee02.panelkiosk.domain.EventType
import io.github.geethagee02.panelkiosk.domain.MachineSnapshot
import io.github.geethagee02.panelkiosk.domain.MachineState
import io.github.geethagee02.panelkiosk.domain.PanelEvent
import io.github.geethagee02.panelkiosk.domain.Validation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PanelUiState(
    val machine: MachineSnapshot,
    val events: List<PanelEvent> = emptyList(),
    val pendingSync: Int = 0,
    val apiOnline: Boolean? = null,
    val kioskActive: Boolean = false,
    val inputError: String? = null,
)

private data class LocalUi(val apiOnline: Boolean? = null, val kioskActive: Boolean = false, val inputError: String? = null)

class PanelViewModel(
    private val machine: MachineRepository,
    private val events: EventRepository,
) : ViewModel() {

    private val local = MutableStateFlow(LocalUi())

    /** One live state for the screen: machine frames, the Room log and sync status, all as Flows. */
    val ui: StateFlow<PanelUiState> = combine(
        machine.snapshot,
        events.recent(),
        events.pendingCount,
        local,
    ) { snapshot, log, pending, l ->
        PanelUiState(snapshot, log, pending, l.apiOnline, l.kioskActive, l.inputError)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PanelUiState(machine.snapshot.value))

    init {
        // Log alarms raised or cleared by the machine itself.
        viewModelScope.launch {
            machine.snapshot.map { it.activeAlarm?.code }.distinctUntilChanged().drop(1).collect { code ->
                val alarm = machine.snapshot.value.activeAlarm
                if (code != null && alarm != null) {
                    events.log(EventType.ALARM, "E${alarm.code} ${alarm.text}", alarm.severity)
                } else {
                    events.log(EventType.STATE, "Alarm cleared", 0)
                }
            }
        }
        // Log state changes (idle, running, maintenance).
        viewModelScope.launch {
            machine.snapshot.map { it.state }.distinctUntilChanged().drop(1).collect { state ->
                if (state != MachineState.ALARM) events.log(EventType.STATE, "State: ${state.name.lowercase()}", 0)
            }
        }
        // Check the API every 10 s. When it comes back, nudge WorkManager to flush the queue.
        viewModelScope.launch {
            var wasOnline = false
            while (true) {
                val online = events.isApiUp()
                local.update { it.copy(apiOnline = online) }
                if (online && !wasOnline && ui.value.pendingSync > 0) events.syncNowIfQueued()
                wasOnline = online
                delay(10_000)
            }
        }
    }

    fun start() = machine.start()
    fun stop() = machine.stop()
    fun toggleMaintenance() = machine.toggleMaintenance()
    fun resetAlarm() = machine.resetAlarm()

    fun raiseAlarm(message: String) = submit(EventType.ALARM, message, severity = 2)
    fun addNote(message: String) = submit(EventType.NOTE, message, severity = 0)

    fun clearInputError() = local.update { it.copy(inputError = null) }
    fun setKioskActive(active: Boolean) = local.update { it.copy(kioskActive = active) }

    private fun submit(type: EventType, message: String, severity: Int) {
        viewModelScope.launch {
            val result = events.log(type, message, severity)
            local.update { it.copy(inputError = (result as? Validation.Rejected)?.reason) }
        }
    }
}
