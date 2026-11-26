package io.github.geethagee02.panelkiosk.data.sim

import io.github.geethagee02.panelkiosk.domain.FrameIds
import io.github.geethagee02.panelkiosk.domain.MachineState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.random.Random

/**
 * Basics simulator: pretends to be a machine controller on a CAN bus and emits candump-style
 * text lines (e.g. "100#01046A2A"). There is no CAN hardware involved. Operator commands change
 * the simulated machine. Every so often it raises an alarm or sends a corrupt line, so the
 * parser's error path shows up on screen too.
 */
class CanBusSimulator(
    private val tickMs: Long = 250,
    private val random: Random = Random.Default,
) {
    @Volatile private var running = false
    @Volatile private var maintenance = false
    @Volatile private var alarmCode = 0
    @Volatile private var alarmSeverity = 0
    private var rpm = 0
    private var temperature = 24
    private var parts = 0L
    private var cycleMs = 0L

    fun start() { if (alarmCode == 0) { running = true; maintenance = false } }
    fun stop() { running = false }
    fun toggleMaintenance() { maintenance = !maintenance; if (maintenance) running = false }
    fun resetAlarm() { alarmCode = 0; alarmSeverity = 0 }

    private val alarmCodes = intArrayOf(101, 205, 310, 412)

    fun lines(): Flow<String> = flow {
        while (true) {
            step()
            emit(statusLine())
            emit(counterLine())
            emit(alarmLine())
            if (random.nextInt(200) == 0) emit("100#0G") // corrupt frame on purpose
            delay(tickMs)
        }
    }

    private fun step() {
        val targetRpm = if (running && alarmCode == 0) 1200 + random.nextInt(-40, 41) else 0
        rpm += ((targetRpm - rpm) * 0.2).toInt()
        if (targetRpm == 0 && rpm < 20) rpm = 0
        val targetTemp = if (rpm > 0) 48 else 24
        if (random.nextInt(4) == 0) temperature += (targetTemp - temperature).coerceIn(-1, 1)

        if (running && alarmCode == 0) {
            cycleMs += tickMs
            if (cycleMs >= 3_000) { cycleMs = 0; parts++ }
            if (random.nextInt(600) == 0) { // roughly every 2.5 minutes of running
                alarmCode = alarmCodes[random.nextInt(alarmCodes.size)]
                alarmSeverity = 1 + random.nextInt(3)
                running = false
            }
        }
    }

    private fun state(): MachineState = when {
        alarmCode != 0 -> MachineState.ALARM
        maintenance -> MachineState.MAINTENANCE
        running -> MachineState.RUNNING
        else -> MachineState.IDLE
    }

    private fun statusLine() =
        "%03X#%02X%04X%02X".format(FrameIds.STATUS, state().ordinal, rpm.coerceIn(0, 0xFFFF), temperature.coerceIn(0, 0xFF))

    private fun counterLine() = "%03X#%08X".format(FrameIds.COUNTER, parts and 0xFFFFFFFFL)

    private fun alarmLine() = "%03X#%04X%02X".format(FrameIds.ALARM, alarmCode, alarmSeverity)
}
