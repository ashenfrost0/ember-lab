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
import android.bluetooth.*
import android.bluetooth.le.*
@Composable fun Bluetooth() {
    RadioSettings("Bluetooth settings", android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
    val ctx = LocalContext.current
    val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
    if (adapter == null) { Text("Bluetooth unsupported"); return }
    val permissions = if (Build.VERSION.SDK_INT >= 31)
        arrayOf(BLUETOOTH_SCAN,BLUETOOTH_CONNECT,ACCESS_COARSE_LOCATION,ACCESS_FINE_LOCATION)
        else arrayOf(ACCESS_COARSE_LOCATION,ACCESS_FINE_LOCATION)
    Permit(*permissions) {
        if (!adapter.isEnabled) { Text("Enable Bluetooth and reopen this tool"); return@Permit }
        var device by remember { mutableStateOf<BluetoothDevice?>(null) }
        if (device != null) {
            Action("Return to discovery") { device = null }
            Explorer(requireNotNull(device))
        } else Discovery(adapter) { device = it }
    }
}

@Composable fun Discovery(adapter: BluetoothAdapter, select: (BluetoothDevice) -> Unit) {
    val found = remember { mutableStateMapOf<String,String>() }
    val traces = remember { mutableStateMapOf<String,List<Float>>() }
    var selected by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Scan for 12 seconds") }
    fun add(device: BluetoothDevice, signal: Int, details: String) {
        val address = device.address
        if (found.size >= 64 && address !in found) return
        found[address] = "${device.name ?: "Unnamed"}   $signal dBm\n$address\n$details"
        traces[address] = (traces[address].orEmpty()+signal.toFloat()).takeLast(100)
    }
    Listen(BluetoothDevice.ACTION_FOUND) { intent ->
        if (mode == "Classic") runCatching {
            val dev = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return@runCatching
            add(dev,intent.getShortExtra(BluetoothDevice.EXTRA_RSSI,0).toInt(),"Class ${dev.bluetoothClass}")
        }
    }
    val scan = remember { object: ScanCallback() {
        override fun onScanFailed(errorCode: Int) { status = "BLE scan error $errorCode"; mode = "" }
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (mode != "BLE") return
            val record = result.scanRecord
            runCatching { add(result.device,result.rssi,
                "BLE  ${record?.deviceName.orEmpty()}  ${record?.serviceUuids.orEmpty()}\n${record?.bytes?.hex().orEmpty().take(256)}") }
        }
    } }
    LaunchedEffect(mode) {
        if (mode.isEmpty()) return@LaunchedEffect
        val ble = mode == "BLE"
        status = "Scanning · $mode"
        try {
            if (ble) requireNotNull(adapter.bluetoothLeScanner).startScan(scan)
            else check(adapter.startDiscovery()) { "Discovery unavailable" }
            delay(12000)
            status = "Scan complete"
            mode = ""
        } catch (e: Exception) { if (isActive) { status=e.note(); mode="" } }
        finally { runCatching { if (ble) adapter.bluetoothLeScanner?.stopScan(scan) else adapter.cancelDiscovery() } }
    }
    if (mode.isEmpty()) Choices(listOf("Classic","BLE","Paired")) { choice ->
        found.clear()
        traces.clear()
        selected = ""
        if (choice == "Paired") {
            adapter.bondedDevices.forEach { found[it.address] = "${it.name} · ${it.address}\nClass ${it.bluetoothClass}" }
            status = "Paired devices"
        } else mode = choice
    } else Action("Stop") { mode = ""; status = "Stopped" }
    Text(status)
    Plot(traces[selected].orEmpty(),"RSSI · $selected")
    for ((address,line) in found.toMap()) Panel {
        Text(line)
        Row {
            Action("Graph") { selected=address }
            Action("Open GATT") { select(adapter.getRemoteDevice(address)) }
        }
    }
}

@Composable fun Explorer(device: BluetoothDevice) {
    val ctx = LocalContext.current
    var status by remember { mutableStateOf("Connecting…") }
    var gatt by remember { mutableStateOf<BluetoothGatt?>(null) }
    var services by remember { mutableStateOf(listOf<BluetoothGattService>()) }
    var selected by remember { mutableStateOf<BluetoothGattCharacteristic?>(null) }
    var trace by remember { mutableStateOf(listOf<Float>()) }
    var poll by remember { mutableStateOf(false) }
    var payload by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val main = remember { Handler(Looper.getMainLooper()) }
    DisposableEffect(device) {
        val callback = object: BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, code: Int, state: Int) {
                main.post {
                    if (g != gatt) return@post
                    if (code == 0 && state == BluetoothProfile.STATE_CONNECTED) {
                        status = if (g.discoverServices()) "Discovering…" else "Discovery failed"
                    } else {
                        services = emptyList()
                        selected = null
                        poll = false
                        status = "Disconnected · $code"
                    }
                }
            }
            override fun onServicesDiscovered(g: BluetoothGatt, code: Int) {
                main.post {
                    if (code == 0) services = g.services
                    status = "Service discovery · $code"
                }
            }
            override fun onCharacteristicRead(g: BluetoothGatt,c: BluetoothGattCharacteristic,code: Int) {
                val bytes = c.value?.copyOf() ?: byteArrayOf()
                main.post {
                    busy = false
                    if (code != 0) { status = "Read failed · $code"; poll = false }
                    else if (selected == c) {
                        status = bytes.hex()
                        if (bytes.isNotEmpty()) {
                            val n = (bytes[0].toInt() and 255) + ((bytes.getOrNull(1)?.toInt()?.and(255) ?: 0) shl 8)
                            trace = (trace+n.toFloat()).takeLast(100)
                        }
                    }
                }
            }
            override fun onCharacteristicWrite(g: BluetoothGatt,c: BluetoothGattCharacteristic,code: Int) {
                main.post { busy=false; status="Write result · $code" }
            }
        }
        runCatching { gatt=device.connectGatt(ctx,false,callback,BluetoothDevice.TRANSPORT_LE) }
            .onFailure { status=it.note() }
        onDispose { gatt?.close(); gatt=null; main.removeCallbacksAndMessages(null) }
    }
    LaunchedEffect(busy) {
        if (busy) {
            delay(7000)
            if (busy) {
                gatt?.close()
                gatt=null
                services=emptyList()
                selected=null
                busy=false
                poll=false
                status="Timed out · return and reconnect"
            }
        }
    }
    Text(device.address)
    Text(status)
    val chosen = selected
    if (chosen != null) {
        Section(chosen.uuid.toString())
        fun read() {
            if (!busy) {
                busy = runCatching { gatt?.readCharacteristic(chosen) == true }.getOrDefault(false)
                if (!busy) { poll=false; status="Read rejected" }
            }
        }
        if (chosen.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) {
            Row {
                Action("Read",!busy) { read() }
                Action(if (poll) "Pause" else "Poll 1 Hz") { poll = !poll }
            }
            LaunchedEffect(poll,chosen) { while (poll) { read(); delay(1000) } }
            Plot(trace,"First bytes · uint8 / uint16 LE")
        }
        if (chosen.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) {
            Field("Owned device · hex, max 20 bytes",payload) { payload=it.take(40) }
            Action("Write selected value", !busy && !poll) {
                runCatching {
                    chosen.value = decodeHex(payload)
                    chosen.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    check(gatt?.writeCharacteristic(chosen)==true)
                    busy=true
                }.onFailure { status=it.note() }
            }
        }
    }
    services.forEach { service ->
        Panel {
            Section(service.uuid.toString())
            service.characteristics.forEach { c ->
                Action("${c.uuid} · flags 0x${c.properties.toString(16)}",!busy) {
                    poll=false
                    selected=c
                    trace=emptyList()
                }
            }
        }
    }
}
