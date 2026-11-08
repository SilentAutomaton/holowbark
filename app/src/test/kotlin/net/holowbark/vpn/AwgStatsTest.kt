package net.holowbark.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AwgStatsTest {

    @Test
    fun parse_readsTheThreeCounters() {
        val text = "last_handshake_time_sec=1762600000\ntx_bytes=1024\nrx_bytes=4096"
        assertEquals(AwgStats(rxBytes = 4096, txBytes = 1024, lastHandshakeSec = 1762600000),
            parseAwgStats(text))
    }

    @Test
    fun parse_stoppedDeviceGivesNothing() {
        assertNull(parseAwgStats(""))
    }

    @Test
    fun parse_noHandshakeYetIsZero() {
        assertEquals(0L, parseAwgStats("rx_bytes=0\ntx_bytes=148")!!.lastHandshakeSec)
    }
}
