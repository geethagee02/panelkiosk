package io.github.geethagee02.panelkiosk.domain

/**
 * The small, made-up frame map this sample uses (not any vendor's real protocol):
 *
 * | id    | name    | bytes                                                            |
 * |-------|---------|------------------------------------------------------------------|
 * | 0x100 | STATUS  | b0 state (0 idle, 1 running, 2 alarm, 3 maintenance), b1-2 spindle rpm, b3 temperature °C |
 * | 0x101 | COUNTER | b0-3 good part count (uint32, big-endian)                        |
 * | 0x1A0 | ALARM   | b0-1 alarm code (0 = cleared), b2 severity 1..3                  |
 */
sealed interface MachineSignal {
    data class Status(val state: MachineState, val spindleRpm: Int, val temperatureC: Int) : MachineSignal
    data class Counter(val partCount: Long) : MachineSignal
    data class Alarm(val code: Int, val severity: Int) : MachineSignal
    data object AlarmCleared : MachineSignal
}

enum class MachineState { IDLE, RUNNING, ALARM, MAINTENANCE }

object FrameIds {
    const val STATUS = 0x100
    const val COUNTER = 0x101
    const val ALARM = 0x1A0
}

object MachineSignalDecoder {
    /** Returns null for ids this panel does not care about, or frames that are too short. */
    fun decode(frame: CanFrame): MachineSignal? = when (frame.id) {
        FrameIds.STATUS -> if (frame.dlc < 4) null else {
            val state = MachineState.entries.getOrNull(frame.u8(0))
            state?.let { MachineSignal.Status(it, frame.u16(1), frame.u8(3)) }
        }
        FrameIds.COUNTER -> if (frame.dlc < 4) null else MachineSignal.Counter(frame.u32(0))
        FrameIds.ALARM -> if (frame.dlc < 3) null else {
            val code = frame.u16(0)
            if (code == 0) MachineSignal.AlarmCleared
            else MachineSignal.Alarm(code, frame.u8(2).coerceIn(1, 3))
        }
        else -> null
    }
}

object AlarmCatalog {
    private val texts = mapOf(
        101 to "Spindle overload",
        205 to "Coolant level low",
        310 to "Guard door open",
        412 to "Tool wear limit reached",
    )

    fun describe(code: Int): String = texts[code] ?: "Unknown alarm"
}

data class ActiveAlarm(val code: Int, val severity: Int, val text: String, val since: Long)

data class MachineSnapshot(
    val machineId: String,
    val state: MachineState = MachineState.IDLE,
    val spindleRpm: Int = 0,
    val temperatureC: Int = 0,
    val partCount: Long = 0,
    val activeAlarm: ActiveAlarm? = null,
    val framesOk: Long = 0,
    val framesBad: Long = 0,
    val lastFrameAt: Long? = null,
) {
    fun apply(signal: MachineSignal, now: Long): MachineSnapshot {
        val counted = copy(framesOk = framesOk + 1, lastFrameAt = now)
        return when (signal) {
            is MachineSignal.Status -> counted.copy(
                state = signal.state,
                spindleRpm = signal.spindleRpm,
                temperatureC = signal.temperatureC,
            )
            is MachineSignal.Counter -> counted.copy(partCount = signal.partCount)
            is MachineSignal.Alarm ->
                if (activeAlarm?.code == signal.code) counted
                else counted.copy(
                    activeAlarm = ActiveAlarm(signal.code, signal.severity, AlarmCatalog.describe(signal.code), now),
                )
            MachineSignal.AlarmCleared -> counted.copy(activeAlarm = null)
        }
    }

    fun badFrame(): MachineSnapshot = copy(framesBad = framesBad + 1)
}

/** Feeds one line of bus text into the snapshot: parse, decode, apply. */
fun MachineSnapshot.ingest(line: String, now: Long): MachineSnapshot =
    when (val result = CanFrameParser.parse(line)) {
        is ParseResult.Error -> badFrame()
        is ParseResult.Ok -> MachineSignalDecoder.decode(result.frame)?.let { apply(it, now) } ?: this
    }
