package lab.ember

import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

fun requestAnalysis(code: String, text: String, port: Int = 18765): String {
    require(code.matches(Regex("[0-9a-f]{16}"))) { "Enter the 16-character relay code" }
    val data=text.toByteArray()
    require(data.size in 1..48000)
    val mac=Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(code.toByteArray(),"HmacSHA256"))
    return Socket().use { socket ->
        socket.connect(InetSocketAddress("127.0.0.1",port),2500)
        socket.soTimeout=5000
        val input=java.io.DataInputStream(socket.getInputStream())
        val output=java.io.DataOutputStream(socket.getOutputStream())
        val challenge=java.security.SecureRandom().generateSeed(16)
        output.write(challenge)
        val nonce=ByteArray(16).also { input.readFully(it) }
        val proof=ByteArray(32).also { input.readFully(it) }
        check(MessageDigest.isEqual(proof,mac.doFinal(challenge+nonce))) { "Wrong relay code" }
        output.write(mac.doFinal(nonce+challenge+data))
        output.writeInt(data.size)
        output.write(data)
        socket.soTimeout=65000
        val size=input.readInt()
        require(size in 1..65536)
        ByteArray(size).also { input.readFully(it) }.decodeToString()
    }
}
