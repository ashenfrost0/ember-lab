package lab.ember
import org.junit.Test
import org.junit.Assert.*
class MeasurementsTest {
    @Test fun channels() {
        assertEquals("2.4 GHz · 14", channel(2484))
        assertEquals("5 GHz · 36", channel(5180))
        assertEquals("6 GHz · 1", channel(5955))
    }
    @Test fun boundaries() {
        assertTrue(runCatching { hostName("-c 100") }.isFailure)
        assertTrue(runCatching { decodeHex("FA0") }.isFailure)
        assertArrayEquals(byteArrayOf(-1,0),decodeHex("FF 00"))
        assertEquals(3.0,rms(listOf(-3f,3f)),0.0001)
    }
    @Test fun remotes() {
        assertEquals(67,remote("NEC",0,255,false).size)
        assertEquals(135000,remote("Sony",2,5,false).sum())
        assertEquals(27*889,remote("RC5",1,3,true).sum())
        assertTrue(runCatching { remote("Sony",32,0,false) }.isFailure)
    }
}
