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

@Composable fun Analyze(body: String) {
    var preview by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    if (!preview) {
        Action("Review for AI analysis") {
            preview=true
            report=body.take(12000)
        }
        return
    }
    Section("Optional · OpenAI")
    Text("Only the text below goes through your Windows relay to the OpenAI API. Remove identifiers and private values. API charges may apply.")
    if (body.length>12000) Text("Preview limited to the first 12,000 characters.",color=amber)
    OutlinedTextField(report,{ report=it.take(12000) },Modifier.fillMaxWidth(),enabled=!working,maxLines=10)
    Field("Windows relay code",code) { code=it.trim().take(16) }
    Action("Send preview to OpenAI",!working && code.length==16 && report.isNotBlank()) {
        val selected=report
        val token=code
        code=""
        working=true
        reply=""
        scope.launch {
            reply=withContext(Dispatchers.IO) {
                runCatching { requestAnalysis(token,selected) }.getOrElse { "Relay failed · ${it.note()}" }
            }
            working=false
        }
    }
    if (working) LinearProgressIndicator()
    if (reply.isNotBlank()) Text(reply)
    Action("Close review",!working) { preview=false; report=""; code=""; reply="" }
}
