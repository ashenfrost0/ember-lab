package lab.ember
import org.junit.Test
import org.junit.Assert.*
class DspIntegrationTest {
    @Test fun receiverLoopback() {
        val socket=java.net.ServerSocket(0,1,java.net.InetAddress.getLoopbackAddress())
        socket.use {
            java.net.Socket(it.inetAddress,it.localPort).use { client ->
                client.soTimeout=2000
                it.accept().use { server ->
                    server.soTimeout=2000
                    java.io.DataOutputStream(client.getOutputStream()).tune(100000000)
                    val commands=java.io.DataInputStream(server.getInputStream())
                    assertEquals(2,commands.readUnsignedByte())
                    assertEquals(rate,commands.readInt())
                    assertEquals(1,commands.readUnsignedByte())
                    assertEquals(100000000,commands.readInt())
                    server.getOutputStream().write(tone(-15000.0))
                    val iq=client.getInputStream().readNBytes(bins*2)
                    val result=spectrum(iq)
                    assertEquals(-15000.0,result.offset,0.01)
                    assertTrue(result.db.max() in -3f..-2f)
                }
            }
        }
    }
    @Test fun demodulator() {
        val iq=ByteArray(48000) { 128.toByte() }
        for (fm in listOf(true,false)) {
            val pcm=AudioDecoder().decode(iq,fm)
            assertEquals(4800,pcm.size)
            assertTrue(kotlin.math.abs(pcm.last().toInt())<4)
        }
    }
    @Test fun classification() {
        val iq=tone(15000.0)
        tone(-15000.0).copyInto(iq,bins,0,bins)
        assertEquals("Possible 2-FSK",spectrum(iq).hint)
        iq.fill(128.toByte(),0,bins)
        assertEquals("Possible OOK",spectrum(iq).hint)
    }
}
