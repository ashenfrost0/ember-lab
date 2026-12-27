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
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import java.io.*
import java.net.*
@Composable fun Waterfall(rows: List<List<Float>>) {
    if (rows.isEmpty()) return
    Canvas(Modifier.fillMaxWidth().height(150.dp).background(Color.Black)) {
        val w=size.width/128
        val h=size.height/48
        rows.forEachIndexed { y,row ->
            for (x in 0 until 128) {
                var power= -120f
                for (bin in x*8 until x*8+8) power=maxOf(power,row[bin])
                val v=((power+85)/75).coerceIn(0f,1f)
                drawRect(Color(v,v*v*0.8f,0.12f+v*0.15f),Offset(x*w,y*h),androidx.compose.ui.geometry.Size(w+1,h+1))
            }
        }
    }
}
private fun speaker()=AudioTrack.Builder()
    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
    .setBufferSizeInBytes(38400).build().apply { play() }

@Composable fun Radio() {
    val ctx=LocalContext.current
    var center by rememberSaveable { mutableStateOf("100000000") }
    var reference by rememberSaveable { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var audioMode by remember { mutableStateOf("Mute") }
    var status by remember { mutableStateOf("Receiver stopped") }
    var current by remember { mutableStateOf<Spectrum?>(null) }
    var rows by remember { mutableStateOf(listOf<List<Float>>()) }
    var timing by remember { mutableStateOf(listOf<Float>()) }
    var collecting by remember { mutableStateOf(false) }
    var ready by rememberSaveable { mutableStateOf(false) }
    val capture=java.io.File(ctx.cacheDir,"ember.cu8")
    val export=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
        if (uri!=null) runCatching {
            requireNotNull(ctx.contentResolver.openOutputStream(uri)).use { out -> capture.inputStream().use { it.copyTo(out) } }
        }.onFailure { status=it.note() }
    }
    val launch=rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val supported=result.data?.getIntArrayExtra("supportedTcpCommands")
        if (result.resultCode!=android.app.Activity.RESULT_OK) status="Driver cancelled or unavailable"
        else if (supported!=null && (1 !in supported || 2 !in supported)) status="Incompatible driver commands"
        else source="Local driver"
    }
    LaunchedEffect(source) {
        if (source.isEmpty()) return@LaunchedEffect
        val simulation=source=="Simulation"
        val hz=center.toIntOrNull() ?: 0
        val mode=source
        label=if (simulation) "SIMULATION · generated tone" else "Local IQ stream · requested $hz Hz"
        current=null
        rows=emptyList()
        timing=emptyList()
        status="Starting…"
        try {
            if (simulation) {
                status="Synthetic sweep"
                var n=0
                while (isActive) {
                    val iq=tone(60000*kotlin.math.sin(n++/12.0))
                    val spec=spectrum(iq)
                    current=spec
                    rows=(listOf(spec.db)+rows).take(48)
                    delay(120)
                }
            } else withContext(Dispatchers.IO) {
                Socket().use { socket ->
                    socket.soTimeout=2500
                    socket.connect(InetSocketAddress("127.0.0.1",1234),2000)
                    DataOutputStream(socket.getOutputStream()).tune(hz)
                    val stream=DataInputStream(BufferedInputStream(socket.getInputStream()))
                    stream.mark(12)
                    val header=ByteArray(12)
                    stream.readFully(header)
                    if (String(header,0,4,Charsets.US_ASCII)!="RTL0") stream.reset()
                    val block=ByteArray(24000)
                    val decoder=AudioDecoder()
                    val recording=ByteArrayOutputStream()
                    var audio: AudioTrack?=null
                    var frame=0
                    try {
                        while (isActive) {
                            stream.readFully(block)
                            if (collecting) {
                                recording.write(block)
                                if (recording.size()>=rate*2) {
                                    capture.writeBytes(recording.toByteArray())
                                    recording.reset()
                                    withContext(Dispatchers.Main) { ready=true; collecting=false }
                                }
                            }
                            if (audioMode!="Mute") {
                                if (audio==null) audio=speaker()
                                val pcm=decoder.decode(block,audioMode=="FM")
                                check(audio.write(pcm,0,pcm.size)>=0) { "Audio unavailable" }
                            } else if (audio!=null) { audio.release(); audio=null }
                            if (++frame%2==0) {
                                val spec=spectrum(block)
                                val envelope=List(256) {
                                    val x=(block[2*it].toInt() and 255)-127.5
                                    val y=(block[2*it+1].toInt() and 255)-127.5
                                    kotlin.math.hypot(x,y).toFloat()
                                }
                                withContext(Dispatchers.Main) {
                                    current=spec
                                    timing=envelope
                                    rows=(listOf(spec.db)+rows).take(48)
                                    status="Streaming · 240 kS/s requested"
                                }
                            }
                        }
                    } finally { audio?.release() }
                }
            }
        } catch (e: Exception) {
            if (isActive && source==mode) { status=e.note(); source=""; collecting=false }
        }
    }
    if (source.isEmpty()) {
        Field("Center frequency · Hz",center) { center=it.take(10); current=null; rows=emptyList(); timing=emptyList() }
        Choices(listOf("USB driver","Local 1234","Simulation")) { choice ->
            val hz=center.toIntOrNull()
            when {
                choice=="Simulation" -> source=choice
                hz==null || hz !in 1..1800000000 -> status="Invalid frequency"
                choice=="USB driver" -> runCatching {
                    launch.launch(Intent(Intent.ACTION_VIEW,Uri.parse("iqsrc://-a 127.0.0.1 -p 1234 -s $rate -f $hz")))
                }.onFailure { status="Install an iqsrc compatible RTL-SDR driver" }
                else -> source=choice
            }
        }
    } else Action("Stop receiver") { source=""; status="Stopped"; collecting=false; audioMode="Mute" }
    Text(status)
    Section(label)
    if (source.isNotEmpty() && source!="Simulation") {
        Choices(listOf("Mute","AM","FM")) { audioMode=it }
        Text("Audio · $audioMode")
        Action(if (collecting) "Recording…" else "Record 1 s IQ",!collecting && current!=null) {
            ready=false
            collecting=true
        }
    }
    if (ready && capture.exists()) Action("Export recorded IQ") { export.launch("Ember-240ksps.cu8") }
    current?.let { spec ->
        Text("Peak offset %.1f Hz   ·   %.1f dBFS\n%s".format(spec.offset,spec.db.max(),spec.hint))
        Field("Reference carrier · Hz",reference) { reference=it.take(12) }
        reference.toDoubleOrNull()?.let {
            val shift=(center.toDoubleOrNull() ?: 0.0)+spec.offset-it
            Text("Apparent shift %.1f Hz · includes oscillator drift".format(shift))
        }
        Plot(spec.db,"FFT · ±120 kHz")
        Waterfall(rows)
        Plot(timing,"IQ magnitude · 1.067 ms window")
        Report("Spectrum","source,offset_Hz,dBFS\n"+spec.db.mapIndexed { i,v -> "$label,${(i-bins/2)*rate.toDouble()/bins},$v" }.joinToString("\n"),"csv")
    }
}
