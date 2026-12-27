package lab.ember
import org.junit.Test
import org.junit.Assert.*
class RelayIntegrationTest {
    @Test fun windowsRelay() {
        val python=System.getenv("EMBER_PYTHON") ?: "python"
        val mock=ProcessBuilder(python,"-B","../tools/mock_relay.py").redirectErrorStream(true).start()
        try {
            val port=mock.inputStream.bufferedReader().readLine().toInt()
            val result=requestAnalysis("0123456789abcdef","SIMULATION · -42 dBFS",port)
            assertEquals("Mock received selected text",result)
        } finally { mock.destroyForcibly() }
    }
}
