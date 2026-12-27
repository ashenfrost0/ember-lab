package lab.ember
import org.junit.Test
import org.junit.Assert.*
class BridgeIntegrationTest {
    @Test fun fragmentedSerialConversation() {
        val lines = Lines()
        assertEquals("HELLO\n",frame("HELLO").decodeToString())
        assertTrue(lines.accept("OK EMB").isEmpty())
        val reply = lines.accept("ER/1 devkit ADC PWM\r\nOK ADC 153\n")
        assertEquals(setOf("ADC","PWM"),features(reply.first()))
        assertEquals("OK ADC 153",reply.last())
        assertTrue(features("OK EMBER/2 devkit ADC").isEmpty())
        assertEquals(listOf("ERR frame too long","OK"),lines.accept("x".repeat(2049)+"\nOK\n"))
        assertTrue(runCatching { frame("ADC\nPWM 1") }.isFailure)
    }
    @Test fun receiveWindow() {
        assertEquals(listOf(433100,433125),sweep(433100,433148,433100,433200))
        assertTrue(runCatching { sweep(433050,433150,433100,433200) }.isFailure)
    }
}
