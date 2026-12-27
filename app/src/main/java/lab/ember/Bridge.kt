package lab.ember

class Lines {
    private val pending = StringBuilder()
    private var overflow = false
    fun accept(chunk: String): List<String> = buildList {
        for (c in chunk) when {
            c == '\n' -> {
                if (overflow) add("ERR frame too long")
                else if (pending.isNotEmpty()) add(pending.toString())
                pending.clear()
                overflow = false
            }
            c == '\r' -> Unit
            pending.length >= 2048 -> overflow = true
            else -> pending.append(c)
        }
    }
}
fun frame(text: String): ByteArray {
    require(text.length in 1..128 && text.all { it.code in 32..126 }) { "One printable ASCII line, max 128" }
    return (text+"\n").toByteArray()
}
fun features(line: String) = if (line.startsWith("OK EMBER/1 ")) line.split(' ').drop(3).toSet() else emptySet()

fun sweep(start: Int,end: Int,low: Int,high: Int): List<Int> {
    require(low in 433050..434790 && high in low..434790) { "Set local limits within hardware profile, kHz" }
    require(start in low..high && end in start..high) { "Outside selected profile" }
    return (start..end step 25).toList()
}
