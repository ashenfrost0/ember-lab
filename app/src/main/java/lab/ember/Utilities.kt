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
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.*
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.security.MessageDigest
import java.util.Base64
fun qr(image: Bitmap): String {
    val pixels = IntArray(image.width*image.height)
    image.getPixels(pixels,0,image.width,0,0,image.width,image.height)
    val source = RGBLuminanceSource(image.width,image.height,pixels)
    return runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text }
        .getOrElse { "QR unreadable · try a tightly cropped image" }
}

@Composable fun Utilities() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by rememberSaveable { mutableStateOf("") }
    var data by rememberSaveable { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    val camera = rememberLauncherForActivityResult(TakePicturePreview()) { image ->
        if (image != null) result = qr(image)
    }
    val picture = rememberLauncherForActivityResult(GetContent()) { uri ->
        if (uri != null) scope.launch {
            result = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(ctx.contentResolver,uri)
                    qr(ImageDecoder.decodeBitmap(source) { decoder,info,_ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setTargetSampleSize((maxOf(info.size.width,info.size.height)/1200).coerceAtLeast(1))
                    })
                }.getOrElse { it.note() }
            }
        }
    }
    val file = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            result = "Reading…"
            result = withContext(Dispatchers.IO) {
                runCatching {
                    val digest = MessageDigest.getInstance("SHA-256")
                    requireNotNull(ctx.contentResolver.openInputStream(uri)).use { stream ->
                        val buf = ByteArray(65536)
                        while (true) {
                            ensureActive()
                            val n = stream.read(buf)
                            if (n < 0) break
                            digest.update(buf,0,n)
                        }
                    }
                    "SHA-256\n"+digest.digest().hex()
                }.getOrElse { it.note() }
            }
        }
    }
    Choices(listOf("Hash file","QR image","QR camera")) {
        runCatching {
            when (it) {
                "Hash file" -> file.launch(arrayOf("*/*"))
                "QR image" -> picture.launch("image/*")
                else -> camera.launch(null)
            }
        }.onFailure { result = it.note() }
    }
    Field("UTF-8 or encoded data",data) { data = it.take(4096) }
    Choices(listOf("Base64","From Base64","Hex","From hex")) { mode ->
        result = runCatching {
            when (mode) {
                "Base64" -> Base64.getEncoder().encodeToString(data.toByteArray())
                "From Base64" -> Base64.getDecoder().decode(data).decodeToString(throwOnInvalidSequence=true)
                "Hex" -> data.toByteArray().hex()
                else -> decodeHex(data).decodeToString(throwOnInvalidSequence=true)
            }
        }.getOrElse { it.note() }
    }
    Panel {
        Section("Local output")
        androidx.compose.foundation.text.selection.SelectionContainer { Text(result) }
    }
    Panel {
        Section("Password check · offline")
        OutlinedTextField(secret,{ secret = it.take(256) },singleLine=true,visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password), label={ Text("Test phrase") })
        Text(when {
            secret.isEmpty() -> "Length and repetition heuristic only"
            secret.length < 12 -> "Short"
            secret.toSet().size < 6 || Regex("(?i)password|qwerty|123456|(.{2,})\\1{2,}").containsMatchIn(secret) -> "Predictable pattern"
            secret.length < 16 -> "Moderate length"
            else -> "Long · uniqueness unknown"
        })
        Action("Clear") { secret = "" }
    }
}
