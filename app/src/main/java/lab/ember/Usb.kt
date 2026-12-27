@file:Suppress("DEPRECATION", "MissingPermission")
package lab.ember

import android.content.*
import android.os.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import android.app.PendingIntent
import android.hardware.usb.*
import android.nfc.NdefRecord
import com.hoho.android.usbserial.driver.*
@Composable fun Usb() {
    val ctx = LocalContext.current
    val manager = ctx.getSystemService(UsbManager::class.java)?.takeIf {
        ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_USB_HOST)
    }
    fun connectedDevices() = manager?.deviceList?.values?.toList().orEmpty()
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf(connectedDevices()) }
    var port by remember { mutableStateOf<UsbSerialPort?>(null) }
    var status by remember { mutableStateOf("Disconnected") }
    var baud by rememberSaveable { mutableStateOf("115200") }
    var terminal by remember { mutableStateOf("") }
    var caps by remember { mutableStateOf(setOf<String>()) }
    var values by remember { mutableStateOf(listOf<Float>()) }
    var label by remember { mutableStateOf("") }
    var tagTarget by remember { mutableStateOf("") }
    var tagResult by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    var loop by remember { mutableStateOf("") }
    var regionMin by rememberSaveable { mutableStateOf("") }
    var regionMax by rememberSaveable { mutableStateOf("") }
    var first by rememberSaveable { mutableStateOf("433900") }
    var last by rememberSaveable { mutableStateOf("434000") }
    var sweepData by remember { mutableStateOf(mapOf<Int,Float>()) }
    var gain by rememberSaveable { mutableStateOf("1.0") }
    fun log(line: String) { terminal = (terminal+line+"\n").takeLast(10000) }
    fun close(message: String) {
        loop=""
        waiting=false
        caps=emptySet()
        tagTarget=""
        tagResult=""
        replacement=""
        runCatching { port?.close() }
        port=null
        status=message
    }
    DisposableEffect(Unit) { onDispose { close("Closed") } }
    Listen(UsbManager.ACTION_USB_DEVICE_ATTACHED,UsbManager.ACTION_USB_DEVICE_DETACHED) {
        devices=connectedDevices()
        if (port?.device !in devices) close("Disconnected")
    }
    fun send(text: String) {
        val opened = port ?: return
        runCatching {
            val bytes=frame(text)
            if (caps.isNotEmpty() && text.substringBefore(' ') != "HELLO") {
                require(text.substringBefore(' ') in caps) { "Command unavailable" }
                if (text.substringBefore(' ') in listOf("RF","BURST")) {
                    val freq=text.substringAfter(' ').toInt()
                    sweep(freq,freq,regionMin.toInt(),regionMax.toInt())
                }
            }
            if (text.substringBefore(' ') in listOf("RF","BURST") && caps.isEmpty()) error("Connect Ember first")
            waiting=true
            log("> $text")
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { opened.write(bytes,500) }
                } catch (e: Exception) { if (port === opened) close(e.note()) }
            }
        }.onFailure { loop=""; status=it.note() }
    }
    LaunchedEffect(port) {
        val opened = port ?: return@LaunchedEffect
        val lines=Lines()
        val buffer=ByteArray(512)
        try {
            while (isActive) {
                val count=withContext(Dispatchers.IO) { opened.read(buffer,150) }
                if (count <= 0) continue
                for (line in lines.accept(String(buffer,0,count,Charsets.US_ASCII))) {
                    log(line)
                    if (line.startsWith("ERR ")) { loop=""; status=line }
                    if (line.startsWith("OK ") || line.startsWith("ERR ")) waiting=false
                    if (line.startsWith("OK EMBER/")) {
                        caps=features(line)
                        status=if (caps.isEmpty()) "Version mismatch" else line
                    }
                    val parts=line.split(' ')
                    if (parts.size < 3 || parts[0] != "OK") continue
                    val kind=parts[1]
                    if (kind=="NDEF" && parts.size>=4 && parts[3].matches(Regex("[A-F0-9]{14}"))) {
                        tagTarget=parts[3]
                        tagResult=runCatching {
                            val detail=parts.getOrNull(4).orEmpty()
                            val records=if (detail.isEmpty()) "Empty message"
                            else android.nfc.NdefMessage(decodeHex(detail)).records.joinToString("\n") { record ->
                                record.toUri()?.toString() ?: if (record.type.contentEquals(NdefRecord.RTD_TEXT)) {
                                    val raw=record.payload
                                    val textStart=1+(raw[0].toInt() and 63)
                                    String(raw,textStart,raw.size-textStart,if (raw[0]<0) Charsets.UTF_16 else Charsets.UTF_8)
                                } else record.payload.hex()
                            }
                            "Type 2 · ${parts[2]}-byte declared area · $tagTarget\n$records"
                        }.getOrElse { "NDEF bytes received · see terminal" }
                    }
                    if (kind=="BURST" && parts.size==68) {
                        values=parts.drop(4).mapNotNull { it.toFloatOrNull() }
                        label="RF · ${parts[2]} kHz · ${parts[3]} µs · dBm"
                    }
                    if (kind=="IRRX" && parts.size >= 6) {
                        label="IR timings · µs"
                        values=parts.drop(5).mapNotNull { it.toFloatOrNull() }
                    }
                    if (kind !in listOf("ADC","IN","RF","LORA","LOGIC")) continue
                    val n=parts.last().toFloatOrNull()?.takeIf { it.isFinite() } ?: continue
                    if (kind=="RF") {
                        val kHz=parts.getOrNull(2)?.toIntOrNull() ?: continue
                        sweepData=sweepData + (kHz to n)
                    }
                    val unit=when(kind) {
                        "ADC" -> "ADC · scaled mV"
                        "RF","LORA" -> "$kind · dBm"
                        else -> kind
                    }
                    if (label!=unit) values=emptyList()
                    label=unit
                    values=if (kind=="LOGIC") parts.drop(2).mapNotNull { it.toFloatOrNull() }
                    else (values + if (kind=="ADC") n*(gain.toFloatOrNull()?.takeIf { it in 0.01f..100f } ?: 1f) else n).takeLast(160)
                }
            }
        } catch (e: Exception) { if (isActive && port===opened) close(e.note()) }
    }
    LaunchedEffect(waiting) {
        if (waiting) {
            delay(3500)
            waiting=false
            loop=""
            if (caps.isNotEmpty()) close("Timeout · reconnect and identify again")
        }
    }
    LaunchedEffect(loop) {
        if (loop.isEmpty()) return@LaunchedEffect
        runCatching {
            val jobs=if (loop=="RF") sweep(first.toInt(),last.toInt(),regionMin.toInt(),regionMax.toInt()).map { "RF $it" } else listOf(loop)
            var index=0
            while (isActive && loop.isNotEmpty()) {
                if (!waiting) { send(jobs[index]); index=(index+1)%jobs.size }
                delay(120)
            }
        }.onFailure { if (isActive) { loop=""; status=it.note() } }
    }
    Text(status,color=mint)
    if (port==null) {
        Field("Baud · Ember uses 115200",baud) { baud=it.take(7) }
        Action("Refresh USB", manager != null) { devices=connectedDevices() }
        if (manager == null) Text("USB host is unavailable on this device.")
        else if (devices.isEmpty()) Text("No USB devices enumerated")
        var demo by remember { mutableStateOf(false) }
        Action(if (demo) "End simulation" else "Simulate ADC input") { demo=!demo }
        if (demo) {
            var synthetic by remember { mutableStateOf(listOf<Float>()) }
            LaunchedEffect(Unit) {
                var n=0
                while (isActive) {
                    synthetic=(synthetic+(1100f+850f*kotlin.math.sin(n++/9f))).takeLast(160)
                    delay(120)
                }
            }
            Plot(synthetic,"SIMULATION · generated ADC mV")
        }
        if (manager != null) devices.forEach { device ->
            Panel {
                Section("%04X : %04X".format(device.vendorId,device.productId))
                Text("${device.productName} · class ${device.deviceClass} · ${device.interfaceCount} interfaces")
                val driver=UsbSerialProber.getDefaultProber().probeDevice(device)
                if (driver==null) Text("No supported serial driver")
                else Action("Open serial") {
                    runCatching {
                        if (!manager.hasPermission(device)) {
                            val intent=Intent("lab.ember.USB").setPackage(ctx.packageName)
                            manager.requestPermission(device,PendingIntent.getBroadcast(ctx,device.deviceId,intent,PendingIntent.FLAG_IMMUTABLE))
                            status="Allow access, then tap Open serial again"
                        } else {
                            val speed=baud.toInt()
                            require(speed in 300..1000000)
                            val candidate=driver.ports.first()
                            val connection=requireNotNull(manager.openDevice(device))
                            try {
                                candidate.open(connection)
                                candidate.setParameters(speed,8,UsbSerialPort.STOPBITS_1,UsbSerialPort.PARITY_NONE)
                                port=candidate
                                terminal=""
                                values=emptyList()
                                sweepData=emptyMap()
                                status="Serial open · $speed 8N1"
                            } catch (e: Exception) { connection.close(); throw e }
                        }
                    }.onFailure { status=it.note() }
                }
            }
        }
    } else {
        Row {
            Action("Disconnect") { close("Closed") }
            if (loop.isNotEmpty()) Action("Stop $loop") { loop="" }
            else Action("Identify Ember",!waiting) { send("HELLO") }
        }
        if (caps.isNotEmpty() && loop.isEmpty()) {
            Choices(listOf("INFO","ADC","IN","LOGIC","I2C","PN532","RC522","RDM","IRRX","NRF").filter { it in caps }) { if (!waiting) send(it) }
            if ("BLE" in caps) Action("Publish ADC over BLE until reset",!waiting) { send("BLE") }
            if ("NDEF" in caps) {
                Section("PN532 · Type 2 NDEF")
                Action("Read NDEF",!waiting) { tagTarget=""; tagResult=""; send("NDEF") }
                Text(tagResult)
                if (tagTarget.isNotBlank()) {
                    Field("Replacement text · at most 25 UTF-8 bytes",replacement) { replacement=it.take(25) }
                    val bytes=replacement.toByteArray()
                    Action("Overwrite owned tag $tagTarget", !waiting && bytes.size in 1..25) {
                        val record=android.nfc.NdefMessage(NdefRecord.createTextRecord("en",replacement)).toByteArray()
                        send("NDEF $tagTarget ${record.hex()}")
                        tagTarget=""
                        tagResult="Read the tag again to display its contents"
                    }
                }
            }
            Field("ADC multiplier · 2 for 1:1 divider",gain) { gain=it.take(8) }
            Choices(listOf("ADC","IN").filter { it in caps }.map { "Stream $it" }) { loop=it.substringAfter(' ') }
            if ("RF" in caps) {
                Section("CC1101 · receive only")
                Field("Permitted lower kHz",regionMin) { regionMin=it.take(6) }
                Field("Permitted upper kHz",regionMax) { regionMax=it.take(6) }
                Field("Start kHz",first) { first=it.take(6) }
                Field("End kHz",last) { last=it.take(6) }
                if ("BURST" in caps) Action("Capture 64 readings at start",!waiting) { send("BURST $first") }
                Action("Sweep · 25 kHz step",!waiting) { sweepData=emptyMap(); loop="RF" }
            }
        }
        var command by remember { mutableStateOf("") }
        Field("ASCII line · see protocol",command) { command=it.take(128) }
        Action("Send",loop.isEmpty() && (!waiting || caps.isEmpty())) { send(command) }
    }
    Plot(values,label)
    if (sweepData.isNotEmpty()) Plot(sweepData.toSortedMap().values.toList(),"RSSI · ${sweepData.keys.min()}–${sweepData.keys.max()} kHz")
    Panel {
        Section("Serial terminal")
        Text(terminal.takeLast(1200),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
        Report("Serial",terminal)
    }
}
