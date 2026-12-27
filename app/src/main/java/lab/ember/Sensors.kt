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
import androidx.core.location.LocationListenerCompat
import kotlinx.coroutines.*
import android.Manifest.permission.*
import android.hardware.*
import android.location.*
import android.media.*
import kotlin.math.*
@Composable fun Sensors() {
    val ctx = LocalContext.current
    val manager = ctx.service<SensorManager>()
    val sensors = remember { manager.getSensorList(Sensor.TYPE_ALL).filter { it.reportingMode <= Sensor.REPORTING_MODE_ON_CHANGE } }
    var selected by remember { mutableStateOf<Sensor?>(null) }
    var mode by remember { mutableStateOf("Select a source") }
    var samples by remember { mutableStateOf(listOf<Pair<Long,List<Float>>>()) }
    var status by remember { mutableStateOf("") }
    fun add(time: Long, input: List<Float>) {
        samples = (samples + (time to input)).takeLast(300)
    }
    Choices(listOf("Compass","Vibration","GNSS","Mic level","Stop")) {
        samples = emptyList()
        mode = it
        status = ""
        selected = when (it) {
            "Compass" -> manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            "Vibration" -> manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            else -> null
        }
        if (selected == null && it in listOf("Compass","Vibration")) status = "Required fusion sensor absent"
    }
    var expanded by remember { mutableStateOf(false) }
    Action("Sensor list  ·  ${sensors.size}") { expanded = !expanded }
    if (expanded) sensors.forEach { sensor ->
        Action(sensor.name) {
            expanded = false
            selected = sensor
            mode = sensor.name
            status = ""
            samples = emptyList()
        }
    }
    Section(mode)
    val sensor = selected
    if (sensor != null) DisposableEffect(sensor,mode) {
        val listener = object: SensorEventListener {
            override fun onAccuracyChanged(s: Sensor, accuracy: Int) { status = "Accuracy code $accuracy" }
            override fun onSensorChanged(e: SensorEvent) {
                val values = when (mode) {
                    "Compass" -> {
                        val rotation = FloatArray(9)
                        SensorManager.getRotationMatrixFromVector(rotation,e.values)
                        val angles = SensorManager.getOrientation(rotation,FloatArray(3)).map { Math.toDegrees(it.toDouble()).toFloat() }
                        listOf((angles[0]+360)%360,angles[1],angles[2])
                    }
                    "Vibration" -> listOf(sqrt(e.values.sumOf { it.toDouble()*it }).toFloat())
                    else -> e.values.toList()
                }
                add(e.timestamp,values)
            }
        }
        runCatching { check(manager.registerListener(listener,sensor,40000)) { "Sensor unavailable" } }
            .onFailure { status = it.note() }
        onDispose { manager.unregisterListener(listener) }
    }
    if (mode == "GNSS") Permit(ACCESS_COARSE_LOCATION,ACCESS_FINE_LOCATION) {
        DisposableEffect(Unit) {
            val gps = ctx.service<LocationManager>()
            val listener = object : LocationListenerCompat {
                override fun onLocationChanged(location: Location) {
                    status = "Lat ${location.latitude}   Lon ${location.longitude}   ±${location.accuracy} m"
                    add(location.elapsedRealtimeNanos,listOf(location.accuracy,location.latitude.toFloat(),location.longitude.toFloat()))
                }
            }
            runCatching {
                check(gps.isProviderEnabled(LocationManager.GPS_PROVIDER)) { "Enable GPS" }
                status = "Waiting for GPS fix"
                gps.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,0f,listener,Looper.getMainLooper())
            }.onFailure { status = it.note() }
            onDispose { gps.removeUpdates(listener) }
        }
    }
    if (mode == "Mic level" && !ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_MICROPHONE)) {
        Text("This device has no microphone.")
    } else if (mode == "Mic level") Permit(RECORD_AUDIO) {
        LaunchedEffect(Unit) {
            try {
                withContext(Dispatchers.IO) {
                    val size = AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
                    val mic = AudioRecord(MediaRecorder.AudioSource.MIC,16000,AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,maxOf(6400,size))
                    try {
                        val pcm = ShortArray(1600)
                        mic.startRecording()
                        while (isActive) {
                            val n = mic.read(pcm,0,pcm.size)
                            check(n > 0) { "Microphone read failed $n" }
                            val power = (0 until n).sumOf { pcm[it].toDouble()*pcm[it] }/n
                            val db = 20*log10(maxOf(sqrt(power),1.0)/32768)
                            withContext(Dispatchers.Main) { add(SystemClock.elapsedRealtimeNanos(),listOf(db.toFloat())) }
                        }
                    } finally { mic.release() }
                }
            } catch (e: Exception) { if (isActive) status = e.note() }
        }
    }
    Text(status)
    if (samples.isNotEmpty()) {
        val values = samples.map { it.second.firstOrNull() ?: 0f }
        val caption = when (mode) {
            "Compass" -> "Magnetic heading · pitch · roll (°)"
            "Vibration" -> "Linear acceleration RMS %.3f m/s²".format(rms(values))
            "GNSS" -> "Horizontal accuracy · m"
            "Mic level" -> "Digital level · dBFS"
            else -> "Channel 1 · ${sensor?.stringType}"
        }
        Text(samples.last().second.joinToString("   ") { "%.3f".format(it) })
        Plot(values,caption)
        val csv = "elapsed_ns,"+samples.last().second.indices.joinToString(",") { "v$it" }+"\n"+
            samples.joinToString("\n") { "${it.first},"+it.second.joinToString(",") }
        Report(mode.replace(Regex("[^A-Za-z0-9 ]"),"_"),csv,"csv")
    }
}
