package io.github.geethagee02.panelkiosk.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanFrameParserTest {

    private fun ok(line: String): CanFrame {
        val result = CanFrameParser.parse(line)
        assertTrue("expected Ok for '$line' but got $result", result is ParseResult.Ok)
        return (result as ParseResult.Ok).frame
    }

    private fun error(line: String): String {
        val result = CanFrameParser.parse(line)
        assertTrue("expected Error for '$line' but got $result", result is ParseResult.Error)
        return (result as ParseResult.Error).reason
    }

    @Test fun `parses a standard frame`() {
        val frame = ok("100#01046A2A")
        assertEquals(0x100, frame.id)
        assertFalse(frame.extended)
        assertEquals(4, frame.dlc)
        assertEquals(0x046A, frame.u16(1))
    }

    @Test fun `parses candump log prefix`() {
        val frame = ok("(1732600000.123456) can0 1A0#00650200")
        assertEquals(0x1A0, frame.id)
        assertEquals(101, frame.u16(0))
    }

    @Test fun `parses an extended id`() {
        val frame = ok("18FEF100#FFFF")
        assertTrue(frame.extended)
        assertEquals(0x18FEF100, frame.id)
    }

    @Test fun `accepts zero data bytes and lower case hex`() {
        assertEquals(0, ok("7ff#").dlc)
        assertEquals(0xAB, ok("123#ab").u8(0))
    }

    @Test fun `round trips through toString`() {
        assertEquals("1A0#00650200", ok("1a0#00650200").toString())
    }

    @Test fun `rejects malformed frames`() {
        assertEquals("missing '#' separator", error("100 01 02"))
        assertEquals("empty id", error("#0102"))
        error("10#01")                      // wrong id length
        assertEquals("standard id above 0x7FF", error("800#00"))
        assertEquals("extended id above 0x1FFFFFFF", error("20000000#00"))
        assertEquals("id is not hex", error("1G0#00"))
        assertEquals("data has an odd number of hex digits", error("100#123"))
        assertEquals("more than 8 data bytes", error("100#000102030405060708"))
        assertEquals("data is not hex", error("100#ZZ"))
        assertEquals("remote frames are not supported", error("100#R"))
    }

    @Test fun `decodes status counter and alarm signals`() {
        assertEquals(
            MachineSignal.Status(MachineState.RUNNING, 1130, 42),
            MachineSignalDecoder.decode(ok("100#01046A2A")),
        )
        assertEquals(MachineSignal.Counter(70000), MachineSignalDecoder.decode(ok("101#00011170")))
        assertEquals(MachineSignal.Alarm(101, 2), MachineSignalDecoder.decode(ok("1A0#006502")))
        assertEquals(MachineSignal.AlarmCleared, MachineSignalDecoder.decode(ok("1A0#000000")))
    }

    @Test fun `ignores unknown ids short frames and bad states`() {
        assertNull(MachineSignalDecoder.decode(ok("2FF#01020304")))
        assertNull(MachineSignalDecoder.decode(ok("100#01")))
        assertNull(MachineSignalDecoder.decode(ok("100#09000000")))
    }

    @Test fun `snapshot ingests lines and counts bad frames`() {
        val s = MachineSnapshot("CNC-01")
            .ingest("100#01046A2A", now = 1)
            .ingest("1A0#019A03", now = 2)
            .ingest("garbage", now = 3)
        assertEquals(MachineState.RUNNING, s.state)
        assertEquals(410, s.activeAlarm?.code)
        assertEquals("Unknown alarm", s.activeAlarm?.text)
        assertEquals(2, s.framesOk)
        assertEquals(1, s.framesBad)
        assertNull(s.ingest("1A0#000000", now = 4).activeAlarm)
    }
}
