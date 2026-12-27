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
import android.hardware.ConsumerIrManager
import android.nfc.*
import android.nfc.tech.Ndef
fun readTag(tag: Tag, write: String?): String = buildString {
    appendLine("ID ${tag.id.hex()}")
    appendLine(tag.techList.joinToString { it.substringAfterLast('.') })
    val ndef=Ndef.get(tag)
    if (ndef==null) { appendLine("No NDEF interface"); return@buildString }
    ndef.use {
        it.connect()
        appendLine("${it.type} · ${it.maxSize} bytes NDEF · writable ${it.isWritable}")
        if (write!=null) {
            val msg=NdefMessage(NdefRecord.createTextRecord("en",write))
            check(it.isWritable && msg.toByteArray().size<=it.maxSize) { "Locked or too small" }
            it.writeNdefMessage(msg)
            check(msg==it.ndefMessage) { "Readback differs" }
            appendLine("Write verified")
        }
        it.ndefMessage?.records?.forEach { record ->
            val p=record.payload
            val value=if (record.tnf==NdefRecord.TNF_WELL_KNOWN && record.type.contentEquals(NdefRecord.RTD_TEXT) && p.isNotEmpty()) {
                val start=1+(p[0].toInt() and 63)
                String(p,start,p.size-start,if (p[0]<0) Charsets.UTF_16 else Charsets.UTF_8)
            } else record.toUri()?.toString() ?: p.hex()
            appendLine(value)
        }
    }
}
@Composable fun Tags() {
    val activity=LocalContext.current as android.app.Activity
    val adapter=NfcAdapter.getDefaultAdapter(activity)
    if (adapter==null || !adapter.isEnabled) {
        Text(if (adapter==null) "No NFC adapter" else "NFC switched off")
        Text("For external test tags, open USB & ESP32 and identify the bridge. Choose PN532, RC522 or RDM.")
        return
    }
    var output by remember { mutableStateOf("Hold an owned tag near the reader") }
    var text by remember { mutableStateOf("") }
    var armed by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val busy=remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    DisposableEffect(adapter) {
        adapter.enableReaderMode(activity,{ tag ->
            if (busy.compareAndSet(false,true)) scope.launch {
                val pending=if (armed) text else null
                armed=false
                try {
                    output=withContext(Dispatchers.IO) { runCatching { readTag(tag,pending) }.getOrElse { it.note() } }
                } finally { busy.set(false) }
            }
        },NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V,null)
        onDispose { adapter.disableReaderMode(activity) }
    }
    Text(output)
    Report("Tag",output)
    Field("Replacement text",text) { armed=false; text=it.take(512) }
    Action(if (armed) "Disarm write" else "Overwrite next owned NDEF tag",text.isNotBlank()) { armed=!armed }
    if (armed) Text("Armed · tap once to replace all records",color=amber)
}

@Composable fun Infrared() {
    val ctx=LocalContext.current
    val prefs=remember { ctx.getSharedPreferences("ir",Context.MODE_PRIVATE) }
    val emitter=ctx.getSystemService(ConsumerIrManager::class.java)
    val scope=rememberCoroutineScope()
    var protocol by rememberSaveable { mutableStateOf("NEC") }
    var address by rememberSaveable { mutableStateOf("0") }
    var command by rememberSaveable { mutableStateOf("0") }
    var name by rememberSaveable { mutableStateOf("") }
    var profiles by remember { mutableStateOf(prefs.all.keys.sorted()) }
    var result by remember { mutableStateOf("") }
    var toggle by remember { mutableStateOf(false) }
    val available=emitter?.hasIrEmitter()==true
    Text(if (available) "Android IR emitter detected" else "No internal emitter · use the USB bridge")
    Choices(profiles) { key ->
        val parts=prefs.getString(key,"").orEmpty().split(" ")
        if (parts.size==3) { name=key; protocol=parts[0]; address=parts[1]; command=parts[2] }
    }
    Choices(listOf("NEC","Sony","RC5")) { protocol=it }
    Section(protocol)
    Field("Address · decimal",address) { address=it.take(3) }
    Field("Command · decimal",command) { command=it.take(3) }
    val pattern=runCatching { remote(protocol,address.toInt(),command.toInt(),toggle) }.getOrNull()
    if (pattern==null) { Text("Check protocol ranges"); return }
    val spec="$protocol $address $command"
    Field("Profile / button name",name) { name=it.take(40) }
    Action("Save button",name.isNotBlank()) {
        prefs.edit().putString(name,spec).apply()
        profiles=prefs.all.keys.sorted()
    }
    val carrier=when(protocol) { "Sony" -> 40000; "RC5" -> 36000; else -> 38000 }
    Action("Send · ${carrier/1000} kHz",available) {
        toggle=!toggle
        scope.launch {
            result=withContext(Dispatchers.IO) {
                runCatching { emitter!!.transmit(carrier,pattern.toIntArray()); "Transmit request completed" }.getOrElse { it.note() }
            }
        }
    }
    Text(result)
    Text("USB command   IR $spec\nUse IRRX on the bridge to capture timings.")
    Plot(pattern.map { it.toFloat() },"Alternating mark / space · µs")
}
