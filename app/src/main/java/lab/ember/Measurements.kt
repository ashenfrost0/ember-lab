package lab.ember

import kotlin.math.*

fun channel(mhz: Int): String = when (mhz) {
    2484 -> "2.4 GHz · 14"
    in 2412..2472 -> "2.4 GHz · ${(mhz-2407)/5}"
    in 4910..4980 -> "5 GHz · ${(mhz-4000)/5}"
    in 5000..5895 -> "5 GHz · ${(mhz-5000)/5}"
    5935 -> "6 GHz · 2"
    in 5955..7115 -> "6 GHz · ${(mhz-5950)/5}"
    else -> "$mhz MHz"
}

fun decodeHex(raw: String): ByteArray {
    val digits = raw.replace(" ","")
    require(digits.matches(Regex("([a-fA-F0-9]{2})+"))) { "Enter pairs of hex digits" }
    return digits.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

fun hostName(input: String): String {
    val host = input.trim()
    require(host.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9.:-]{0,252}")) || host == "::1") { "Enter a single hostname or IP" }
    return host
}

fun rms(values: List<Float>) = sqrt(values.map { it.toDouble()*it }.average())

fun remote(protocol: String, address: Int, command: Int, toggle: Boolean): List<Int> {
    val timings = mutableListOf<Int>()
    fun pulse(mark: Boolean, duration: Int) {
        if ((timings.size % 2 == 0) == mark) timings.add(duration)
        else timings[timings.lastIndex] += duration
    }
    fun bits(value: Int, count: Int, sony: Boolean = false) {
        repeat(count) {
            val one = (value shr it) and 1 == 1
            pulse(true, if (sony) (if (one) 1200 else 600) else 560)
            pulse(false, if (sony) 600 else if (one) 1690 else 560)
        }
    }
    when (protocol) {
        "NEC" -> {
            require(address in 0..255 && command in 0..255)
            timings.addAll(listOf(9000,4500))
            for (v in listOf(address,address.inv(),command,command.inv())) bits(v,8)
            pulse(true,560)
        }
        "Sony" -> {
            require(address in 0..31 && command in 0..127)
            repeat(3) {
                val start = timings.sum()
                timings.addAll(listOf(2400,600))
                bits(command,7,true)
                bits(address,5,true)
                pulse(false,45000-(timings.sum()-start))
            }
        }
        "RC5" -> {
            require(address in 0..31 && command in 0..63)
            val frame = 0x3000 or (if (toggle) 0x800 else 0) or (address shl 6) or command
            for (i in 13 downTo 0) {
                val one = (frame shr i) and 1 == 1
                if (i != 13) pulse(!one,889)
                pulse(one,889)
            }
        }
        else -> error("Unknown protocol")
    }
    return timings
}
