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
import android.Manifest.permission.*
import android.net.*
import android.net.wifi.*
import java.net.*
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.*
@Composable fun RadioSettings(label: String, action: String) {
    val context = LocalContext.current
    Action(label) {
        try {
            context.startActivity(Intent(action))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
        }
    }
}

@Composable fun Wifi() {
    RadioSettings("Wi-Fi settings", android.provider.Settings.ACTION_WIFI_SETTINGS)
    Text("Turn Wi-Fi on or off in Settings. To share your network, select it and tap Share or the QR icon if available.")
    val ctx = LocalContext.current
    val wifi = ctx.applicationContext.getSystemService(WifiManager::class.java)
    if (wifi == null || !wifi.isWifiEnabled) { Text("Wi-Fi absent or switched off"); return }
    Permit(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION) {
        var results by remember { mutableStateOf(emptyList<ScanResult>()) }
        var status by remember { mutableStateOf("Cached scan · enable Location for updates") }
        var trace by remember { mutableStateOf(listOf<Float>()) }
        var link by remember { mutableStateOf("") }
        fun reload() {
            runCatching { results = wifi.scanResults.sortedByDescending { it.level }.take(100) }
                .onFailure { status = it.note() }
        }
        Listen(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
            status = if (it.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED,false)) "Scan updated" else "Cached scan"
            reload()
        }
        LaunchedEffect(Unit) {
            reload()
            while (true) {
                val info = runCatching { wifi.connectionInfo }.getOrNull()
                if (info != null && info.rssi in -126..0) {
                    val name = "${info.ssid} · ${info.bssid} · ${channel(info.frequency)}"
                    if (name != link) trace = emptyList()
                    link = name
                    trace = (trace + info.rssi.toFloat()).takeLast(90)
                } else { link = "No active Wi-Fi link"; trace = emptyList() }
                delay(1000)
            }
        }
        Text(link)
        Plot(trace,"Connected RSSI · dBm")
        Action("Request scan") {
            status = runCatching { if (wifi.startScan()) "Requested…" else "Throttled or disabled · cached" }.getOrElse { it.note() }
        }
        Text(status)
        val counts = results.groupingBy { channel(it.frequency) }.eachCount().entries.sortedByDescending { it.value }
        Section("Access points per primary channel")
        Text(counts.joinToString("\n") { "${it.key}    × ${it.value}" })
        val rows = results.map {
            val age = (SystemClock.elapsedRealtime()-it.timestamp/1000)/1000
            "${it.SSID.ifBlank { "(hidden)" }}   ${it.level} dBm\n${it.BSSID}   ${channel(it.frequency)}\n${it.capabilities} · ${age}s ago"
        }
        Report("WiFi", "$link\nRSSI $trace\n"+rows.joinToString("\n"))
        rows.forEach { Panel { Text(it) } }
    }
}

fun inventory(ctx: Context): String = buildString {
    val net = ctx.service<ConnectivityManager>()
    net.allNetworks.forEach { network ->
        val info = net.getLinkProperties(network) ?: return@forEach
        appendLine("${info.interfaceName} · ${info.linkAddresses.joinToString()}")
        appendLine("DNS  ${info.dnsServers.joinToString { it.hostAddress.orEmpty() }}")
        info.routes.filter { it.isDefaultRoute }.forEach { appendLine("Gateway  ${it.gateway?.hostAddress}") }
        val caps = net.getNetworkCapabilities(network)
        appendLine("VPN  ${caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)}")
        appendLine("Validated  ${caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)}")
        appendLine("Private DNS  ${info.isPrivateDnsActive}")
    }
    if (isEmpty()) append("No visible networks")
}

fun lookup(type: String, target: String): String {
    val host = hostName(target)
    return when (type) {
        "DNS" -> InetAddress.getAllByName(host).joinToString("\n") { it.hostAddress.orEmpty() }
        "TLS" -> Socket().use { socket ->
            socket.connect(InetSocketAddress(host,443),5000)
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (factory.createSocket(socket,host,443,true) as SSLSocket).use { ssl ->
                ssl.soTimeout = 5000
                ssl.sslParameters = ssl.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                ssl.startHandshake()
                val session = ssl.session
                session.protocol+" · "+session.cipherSuite+"\n"+session.peerCertificates.joinToString("\n") {
                    val cert = it as X509Certificate
                    "${cert.subjectX500Principal}\nIssuer ${cert.issuerX500Principal}\n${cert.notBefore} — ${cert.notAfter}\nSHA-256 ${MessageDigest.getInstance("SHA-256").digest(cert.encoded).hex()}"
                }
            }
        }
        else -> {
            val args = if (type == "Ping") listOf("/system/bin/ping","-c","4","-W","2",host)
            else listOf("/system/bin/traceroute","-m","12","-q","1","-w","1",host)
            val process = ProcessBuilder(args).redirectErrorStream(true).start()
            try {
                check(process.waitFor(20, TimeUnit.SECONDS)) { "Timed out" }
                process.inputStream.bufferedReader().readText().ifBlank { "No response" }
            } finally { process.destroyForcibly() }
        }
    }
}
@Composable fun Network() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf(inventory(ctx)) }
    var host by rememberSaveable { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    Panel { Text(info); Action("Refresh interfaces") { info = inventory(ctx) } }
    Field("Authorized host or IP",host) { host = it.take(253) }
    if (running) LinearProgressIndicator() else Choices(listOf("DNS","Ping","TLS","Traceroute")) { mode ->
        val target = host
        running = true
        scope.launch {
            result = "$mode · $target\n" + withContext(Dispatchers.IO) {
                runCatching { lookup(mode,target) }.getOrElse { it.note() }
            }
            running = false
        }
    }
    Text(result)
    Report("Network",info+"\n"+result)
}
