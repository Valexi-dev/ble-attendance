package com.example.ble_app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.fill
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** 用 ZXing core 把动态二维码 payload 生成为真实二维码位图。 */
fun generateQrBitmap(content: String, size: Int = 512): Bitmap? {
    return try {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val offset = y * size
            for (x in 0 until size) {
                pixels[offset + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, size, 0, 0, size, size)
        }
    } catch (e: Exception) {
        null
    }
}

@Composable
fun QrCodeImage(content: String, modifier: Modifier = Modifier) {
    val bitmap = remember(content) { generateQrBitmap(content) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "QR",
            modifier = modifier
        )
    } else {
        Text("QR")
    }
}

const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

/**
 * 把导出文件写入 app 私有 cache 并通过 FileProvider 分享：
 * 文件写入与流关闭放在 Dispatchers.IO；分享选择器回到主线程启动；空文件直接失败。
 */
suspend fun shareXlsx(context: Context, filename: String, bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return false
    return try {
        val uri: Uri = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, filename)
            FileOutputStream(file).use { it.write(bytes) }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        withContext(Dispatchers.Main) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = XLSX_MIME
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, filename))
        }
        true
    } catch (e: Exception) {
        false
    }
}

/** 下载并保存/分享 Excel 的统一按钮组。 */
@Composable
fun ExcelExportControls(
    loadFile: suspend () -> Pair<String, ByteArray>,
    onError: (String) -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }

    val createDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(XLSX_MIME)
    ) { uri ->
        val data = pendingBytes
        pendingBytes = null
        if (uri == null) {
            busy = false
        } else if (data == null || data.isEmpty()) {
            busy = false
            onError(strings.exportFailed)
        } else {
            // 写入用户选择的位置属于磁盘 IO，切到 IO 线程并确保输出流关闭；选择器已由主线程启动
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        val out = context.contentResolver.openOutputStream(uri)
                        if (out == null) false else out.use {
                            it.write(data)
                            true
                        }
                    } catch (e: Exception) {
                        false
                    }
                }
                if (ok) {
                    status = strings.savedFile
                } else {
                    onError(strings.exportFailed)
                }
                busy = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    if (busy) return@OutlinedButton
                    busy = true
                    status = null
                    scope.launch {
                        try {
                            val (name, bytes) = loadFile()
                            if (bytes.isEmpty()) {
                                busy = false
                                onError(strings.exportFailed)
                            } else {
                                pendingBytes = bytes
                                busy = false
                                // 存储选择器必须在主线程启动
                                withContext(Dispatchers.Main) { createDocLauncher.launch(name) }
                            }
                        } catch (e: Exception) {
                            busy = false
                            onError(e.message ?: strings.exportFailed)
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = !busy
            ) {
                Text(if (busy) strings.saving else strings.exportExcel)
            }
            OutlinedButton(
                onClick = {
                    if (busy) return@OutlinedButton
                    busy = true
                    status = null
                    scope.launch {
                        try {
                            val (name, bytes) = loadFile()
                            if (bytes.isEmpty()) {
                                onError(strings.exportFailed)
                            } else {
                                val ok = shareXlsx(context, name, bytes)
                                if (!ok) onError(strings.exportFailed) else status = strings.done
                            }
                        } catch (e: Exception) {
                            onError(e.message ?: strings.exportFailed)
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = !busy
            ) {
                Text(strings.share)
            }
        }
        status?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}
