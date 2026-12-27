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
import android.app.KeyguardManager
import android.database.sqlite.*
import android.hardware.*
import android.hardware.usb.UsbManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontFamily
import java.util.Date
val amber = Color(0xffffb447)
val coal = Color(0xff090b0d)
val slate = Color(0xff191c20)
val mint = Color(0xff8edac4)

inline fun <reified T> Context.service(): T = requireNotNull(getSystemService(T::class.java))
fun Throwable.note() = message ?: javaClass.simpleName
fun ByteArray.hex() = joinToString("") { "%02X".format(it) }

@Composable fun Action(label: String, enabled: Boolean = true, click: () -> Unit) {
    FilledTonalButton(onClick = click, enabled = enabled) { Text(label) }
}
@Composable fun Field(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}
@Composable fun Section(label: String) {
    Text(label, color = amber, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
}
@Composable fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(slate, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
@Composable fun Choices(items: List<String>, select: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (item in items) Action(item) { select(item) }
    }
}
@Composable fun Permit(vararg permissions: String, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var check by remember { mutableIntStateOf(0) }
    val launch = rememberLauncherForActivityResult(RequestMultiplePermissions()) { check++ }
    val missing = remember(check, permissions.toList()) { permissions.filter { ctx.checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED } }
    if (missing.isEmpty()) content() else {
        Text("Permission needed · " + missing.joinToString { it.substringAfterLast('.') })
        Action("Request access") { launch.launch(arrayOf(*permissions)) }
    }
}
@Composable fun Plot(samples: List<Float>, caption: String) {
    if (samples.isEmpty()) return
    val low = samples.min()
    val high = samples.max()
    Panel {
        Section(caption)
        Canvas(Modifier.fillMaxWidth().height(108.dp)) {
            for (i in 0..4) {
                val y = size.height * i / 4
                drawLine(Color.DarkGray, Offset(0f,y), Offset(size.width,y))
            }
            fun point(i: Int) = Offset(size.width*i / samples.lastIndex.coerceAtLeast(1),
                size.height * (1f - (samples[i]-low) / (high-low).coerceAtLeast(0.00001f)))
            for (i in 1..samples.lastIndex) drawLine(amber, point(i-1), point(i), 4f)
        }
        Text("Min %.2f     Max %.2f     Latest %.2f".format(low, high, samples.last()))
    }
}
@Composable fun Listen(vararg actions: String, receive: (Intent) -> Unit) {
    val ctx = LocalContext.current
    val latest by rememberUpdatedState(receive)
    DisposableEffect(actions.toList()) {
        val receiver = object: BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = latest(intent)
        }
        val filter = IntentFilter().apply { actions.forEach { addAction(it) } }
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else ctx.registerReceiver(receiver, filter)
        onDispose { ctx.unregisterReceiver(receiver) }
    }
}

class Archive(ctx: Context): SQLiteOpenHelper(ctx, "lab.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) = db.execSQL("CREATE TABLE log(id INTEGER PRIMARY KEY, title TEXT, body TEXT)")
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
}
@Composable fun Report(title: String, body: String, ext: String = "txt") {
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action("Save snapshot", body.isNotBlank()) {
            val status = runCatching {
                Archive(ctx).use { db ->
                    db.writableDatabase.execSQL("INSERT INTO log(title,body) VALUES (?,?)", arrayOf("$title · ${Date()}", body))
                }
                "Saved on device"
            }.getOrElse { it.note() }
            Toast.makeText(ctx, status, Toast.LENGTH_SHORT).show()
        }
        Action("Export", body.isNotBlank()) {
            (ctx as MainActivity).exportText("${title.take(24)}-${System.currentTimeMillis()}.$ext",body)
        }
    }
}
@Composable fun History() {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val entries = remember(refresh) {
        Archive(ctx).use { db ->
            db.readableDatabase.rawQuery("SELECT * FROM log ORDER BY id DESC", null).use { cursor ->
                buildList { while (cursor.moveToNext()) add(Triple(cursor.getLong(0), cursor.getString(1),cursor.getString(2))) }
            }
        }
    }
    if (entries.isEmpty()) Text("Save a snapshot in a tool to see it here.")
    for ((id,title,body) in entries) key(id) {
        Panel {
            Section(title)
            var open by remember { mutableStateOf(false) }
            Action(if (open) "Collapse" else "Inspect") { open = !open }
            if (open) {
                Text(body)
                Report("Experiment-$id",body)
                Analyze(body)
                Action("Delete this snapshot") {
                    Archive(ctx).use { it.writableDatabase.delete("log","id=?",arrayOf(id.toString())) }
                    refresh++
                }
            }
        }
    }
}
fun capabilities(ctx: Context): String = buildString {
    appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
    val pm = ctx.packageManager
    for (feature in listOf("wifi","bluetooth","bluetooth_le","location.gps","microphone","camera.any","usb.host","nfc","consumerir")) {
        appendLine("$feature   " + if (pm.hasSystemFeature("android.hardware.$feature")) "present" else "unsupported")
    }
    appendLine("NFC adapter · " + (NfcAdapter.getDefaultAdapter(ctx)?.let { if (it.isEnabled) "enabled" else "off" } ?: "absent"))
    appendLine("IR emitter · " + (ctx.getSystemService(ConsumerIrManager::class.java)?.hasIrEmitter() == true))
    appendLine("Screen lock · " + ctx.service<KeyguardManager>().isDeviceSecure)
    appendLine("Security patch · ${Build.VERSION.SECURITY_PATCH}")
    ctx.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { battery ->
        val mv=battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE,-1)
        val decic=battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE)
        val power=battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)
        if (mv>0) appendLine("Battery voltage · $mv mV")
        if (decic!=Int.MIN_VALUE) appendLine("Battery temperature · ${decic/10.0} °C")
        appendLine("External power · ${power!=0}")
    }
    appendLine("Location enabled · ${ctx.service<LocationManager>().isLocationEnabled}")
    appendLine("Wi-Fi enabled · ${ctx.getSystemService(WifiManager::class.java)?.isWifiEnabled}")
    ctx.service<SensorManager>().getSensorList(Sensor.TYPE_ALL).forEach { appendLine("• ${it.name} · ${it.stringType}") }
}
@Composable fun Mascot() {
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { delay(5800); blink = true; delay(160); blink = false } }
    Canvas(Modifier.size(40.dp)) {
        val d = size.width / 11
        val rows = listOf("01000000010","00111111100","01111111110","11000000011",
            if (blink) "11000000011" else "11011011011","11000000011","01111111110","00100000100")
        rows.forEachIndexed { y,line -> line.forEachIndexed { x,c ->
            if (c == '1') drawRect(amber, Offset(x*d,(y+1)*d), androidx.compose.ui.geometry.Size(d,d))
        } }
    }
}
class MainActivity: ComponentActivity() {
    private val snapshot get() = java.io.File(cacheDir,"pending-export")
    private val document = registerForActivityResult(CreateDocument("text/plain")) { uri ->
        try {
            if (uri != null) {
                requireNotNull(contentResolver.openOutputStream(uri)).use { output ->
                    snapshot.inputStream().use { it.copyTo(output) }
                }
                Toast.makeText(this,"Exported",Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this,e.note(),Toast.LENGTH_LONG).show()
        } finally { snapshot.delete() }
    }
    fun exportText(filename: String, body: String) {
        runCatching {
            snapshot.writeText(body)
            document.launch(filename)
        }.onFailure { Toast.makeText(this,it.note(),Toast.LENGTH_LONG).show() }
    }
    private var active by mutableStateOf(false)
    override fun onStart() { super.onStart(); active = true }
    override fun onStop() { active = false; super.onStop() }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary=amber, background=coal, surface=coal,
                secondaryContainer=Color(0xff402b13), onSecondaryContainer=amber)) {
                Surface(Modifier.fillMaxSize()) {
                    var page by rememberSaveable { mutableStateOf("Dashboard") }
                    val holder = rememberSaveableStateHolder()
                    BackHandler(page != "Dashboard") { page = "Dashboard" }
                    if (active) holder.SaveableStateProvider(page) {
                        Column(Modifier.safeDrawingPadding().padding(horizontal=16.dp)) {
                            var battery by remember { mutableIntStateOf(service<BatteryManager>().getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)) }
                            val usbManager = getSystemService(UsbManager::class.java)
                            var usb by remember { mutableIntStateOf(usbManager?.deviceList?.size ?: 0) }
                            Listen(Intent.ACTION_BATTERY_CHANGED,UsbManager.ACTION_USB_DEVICE_ATTACHED,UsbManager.ACTION_USB_DEVICE_DETACHED) {
                                battery = service<BatteryManager>().getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                                usb = usbManager?.deviceList?.size ?: 0
                            }
                            Row(Modifier.fillMaxWidth().padding(vertical=10.dp), verticalAlignment=Alignment.CenterVertically) {
                                Mascot()
                                Text("  EMBER  /  LAB", Modifier.weight(1f), color=amber, fontFamily=FontFamily.Monospace)
                                val batteryLabel = if (battery in 0..100) "  ·  $battery%" else ""
                                Text("USB $usb$batteryLabel", color=mint)
                            }
                            if (page != "Dashboard") TextButton({ page = "Dashboard" }) { Text("‹   Dashboard     /     $page") }
                            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom=24.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                val tools = linkedMapOf<String,@Composable () -> Unit>(
                                    "Device health" to { val caps = remember { capabilities(this@MainActivity) }; Report("Health",caps); Text(caps) },
                                    "Wi-Fi" to { Wifi() },
                                    "Network" to { Network() },
                                    "Sensors" to { Sensors() },
                                    "Local utilities" to { Utilities() },
                                    "Bluetooth" to { Bluetooth() },
                                    "USB & ESP32" to { Usb() },
                                    "NFC & RFID" to { Tags() },
                                    "Infrared" to { Infrared() },
                                    "SDR receiver" to { Radio() },
                                    "Vending demo" to { VendingDemo() },
                                    "Experiments" to { History() }
                                )
                                if (page == "Dashboard") {
                                    Section("Workbench")
                                    val columns = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600) 3 else 2
                                    tools.keys.chunked(columns).forEach { row ->
                                        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                            row.forEach { label ->
                                                Surface(onClick={ page=label }, modifier=Modifier.weight(1f).heightIn(min=88.dp),
                                                    shape=RoundedCornerShape(14.dp),color=slate) {
                                                    Column(Modifier.padding(14.dp)) { Section("›"); Text(label) }
                                                }
                                            }
                                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                    val action = Intent("lab.ember.TOOL")
                                    val extensions = remember { packageManager.queryIntentActivities(action,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY) }
                                    if (extensions.isNotEmpty()) Section("Installed tools")
                                    extensions.filter { it.activityInfo.exported }.forEach { tool ->
                                        val info = tool.activityInfo
                                        Action("${tool.loadLabel(packageManager)} · ${info.packageName}") {
                                            runCatching { startActivity(Intent(action).setClassName(info.packageName,info.name)) }
                                                .onFailure { Toast.makeText(this@MainActivity,it.note(),Toast.LENGTH_LONG).show() }
                                        }
                                    }
                                } else tools[page]?.invoke()
                            }
                        }
                    }
                }
            }
        }
    }
}
