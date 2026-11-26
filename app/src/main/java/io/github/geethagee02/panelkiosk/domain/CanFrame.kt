package io.github.geethagee02.panelkiosk.domain

/**
 * A classic CAN 2.0 data frame: an 11-bit standard (or 29-bit extended) identifier and 0..8 data bytes.
 *
 * This is a basics simulator for learning the frame format. The app does not talk to real CAN
 * hardware; frames come from [io.github.geethagee02.panelkiosk.data.sim.CanBusSimulator] as text.
 */
class CanFrame(val id: Int, val extended: Boolean, data: ByteArray) {
    private val bytes = data.copyOf()

    val dlc: Int get() = bytes.size

    /** Unsigned value of byte [index] (0..255). */
    fun u8(index: Int): Int = bytes[index].toInt() and 0xFF

    /** Big-endian unsigned 16-bit value starting at [index]. */
    fun u16(index: Int): Int = (u8(index) shl 8) or u8(index + 1)

    /** Big-endian unsigned 32-bit value starting at [index]. */
    fun u32(index: Int): Long =
        (u8(index).toLong() shl 24) or (u8(index + 1).toLong() shl 16) or
            (u8(index + 2).toLong() shl 8) or u8(index + 3).toLong()

    fun data(): ByteArray = bytes.copyOf()

    override fun equals(other: Any?): Boolean =
        other is CanFrame && id == other.id && extended == other.extended && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = 31 * (31 * id + extended.hashCode()) + bytes.contentHashCode()

    override fun toString(): String {
        val idHex = if (extended) "%08X".format(id) else "%03X".format(id)
        return idHex + "#" + bytes.joinToString("") { "%02X".format(it) }
    }
}

sealed interface ParseResult {
    data class Ok(val frame: CanFrame) : ParseResult
    data class Error(val reason: String) : ParseResult
}

/**
 * Parses frames written in the text format used by Linux `candump -L` / `cansend`:
 *
 * ```
 * 100#01046A2A
 * (1732600000.123456) can0 1A0#00650200
 * 18FEF100#FFFF            <- 8 hex digits = extended 29-bit id
 * ```
 */
object CanFrameParser {
    const val MAX_STANDARD_ID = 0x7FF
    const val MAX_EXTENDED_ID = 0x1FFFFFFF
    const val MAX_DATA_BYTES = 8

    fun parse(line: String): ParseResult {
        val token = line.trim().split(Regex("\\s+")).lastOrNull { '#' in it }
            ?: return ParseResult.Error("missing '#' separator")
        val hash = token.indexOf('#')
        val idHex = token.substring(0, hash)
        val dataHex = token.substring(hash + 1)

        if (idHex.isEmpty()) return ParseResult.Error("empty id")
        val extended = when (idHex.length) {
            3 -> false
            8 -> true
            else -> return ParseResult.Error("id must be 3 (standard) or 8 (extended) hex digits")
        }
        if (!idHex.isHex()) return ParseResult.Error("id is not hex")
        val id = idHex.toLong(16)
        if (!extended && id > MAX_STANDARD_ID) return ParseResult.Error("standard id above 0x7FF")
        if (extended && id > MAX_EXTENDED_ID) return ParseResult.Error("extended id above 0x1FFFFFFF")

        if (dataHex.startsWith("R")) return ParseResult.Error("remote frames are not supported")
        if (dataHex.length % 2 != 0) return ParseResult.Error("data has an odd number of hex digits")
        if (dataHex.length / 2 > MAX_DATA_BYTES) return ParseResult.Error("more than 8 data bytes")
        if (dataHex.isNotEmpty() && !dataHex.isHex()) return ParseResult.Error("data is not hex")

        val data = ByteArray(dataHex.length / 2) { i -> dataHex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        return ParseResult.Ok(CanFrame(id.toInt(), extended, data))
    }

    private fun String.isHex(): Boolean = all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}
