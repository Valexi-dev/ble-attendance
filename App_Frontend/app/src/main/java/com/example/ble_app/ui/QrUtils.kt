// 文件作用：通用 UI 工具——ZXing 生成动态二维码位图、二维码 Composable、Excel MIME 常量、分享桥接函数与“导出/分享 Excel”按钮组。
// 关联入口：LiveSessionScreen 用 QrCodeImage 展示教师端动态二维码；StatsScreen 与 LiveSessionScreen 使用 ExcelExportControls 导出保存或分享 Excel（ClassroomDetailsScreen 未调用该控件）。
package com.example.ble_app.ui

import android.content.Context
import android.graphics.Bitmap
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
import com.example.ble_app.export.exportAndShareXlsx
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.fill
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 用 ZXing core 把动态二维码 payload 生成为真实二维码位图。 */
// generateQrBitmap：用 ZXing QRCodeWriter 把字符串编码为 size×size 的黑白 ARGB 位图；编码失败返回 null。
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
// 【答辩定位：实时看板】QrCodeImage：Composable 图片组件；remember(content) 在内容变化时才重新生成二维码，生成失败时退化显示文字 "QR"。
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

// XLSX MIME 类型：用于系统文件创建器与分享 Intent 的 type。
const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

/**
 * 把导出文件写入 app 私有 cache 并通过 ExportFileProvider 分享：
 * 由同进程非导出绑定 Service 在 Dispatchers.IO 写文件并经应用内广播回报，
 * 分享选择器回到主线程启动；空文件直接失败。
 */
// 【答辩定位：Excel分享】shareXlsx：仅“分享”按钮调用，把下载好的 Excel 字节交给 exportAndShareXlsx（绑定本机 XlsxExportService 写缓存 + 应用内广播 + 系统分享面板）；空字节直接失败；普通保存不调用此函数。
suspend fun shareXlsx(context: Context, filename: String, bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return false
    return exportAndShareXlsx(context, filename, bytes)
}

/** 下载并保存/分享 Excel 的统一按钮组。 */
// 【答辩定位：Excel保存】【答辩定位：Excel分享】ExcelExportControls：两个按钮共用同一份下载逻辑 loadFile；服务端导出接口只返回相同的 xlsx 字节，保存到手机还是分享由手机端按钮选择；保存走 CreateDocument/ContentResolver，分享才走 shareXlsx/XlsxExportService/广播/ExportFileTransaction。
// 参数 loadFile：调用方传入的下载逻辑（如 Repository.downloadClassExport / downloadSessionExport），返回（文件名, 字节）；onError：错误提示回调。
// 左按钮“导出 Excel”：调用 loadFile 下载 -> 通过系统 CreateDocument 选择器让用户选择手机上的保存位置 -> 在 IO 线程用 contentResolver 写入输出流（不经过 XlsxExportService、广播或 ExportFileTransaction），成功后显示“已保存”。
// 右按钮“分享”：调用 loadFile 下载 -> shareXlsx 绑定本机 XlsxExportService 写入应用私有 cache，经 ExportFileProvider 生成 content:// URI 后拉起系统分享面板，由用户选择目标应用；失败调用 onError，成功显示“完成”（成功仅表示面板已拉起）。
// busy 状态防止重复点击并切换按钮文案；pendingBytes 暂存下载结果等待用户选择保存位置；status 显示操作结果提示。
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

// CreateDocument 系统文件选择器回调：uri 为 null 表示用户取消；否则在 IO 线程把 pendingBytes 写入所选位置并关闭输出流。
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

// 布局：一行两个等宽按钮（导出 Excel / 分享），下方按需显示状态文案。
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
// 【答辩定位：Excel保存】导出 Excel 按钮 onClick：置忙并清状态 -> 协程调用 loadFile 下载 -> 空字节报错；否则暂存字节并在主线程拉起 CreateDocument 选择器，用户选定位置后由 ContentResolver 写入（不经过分享 Service、广播或临时文件工具）。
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
// 【答辩定位：Excel分享】分享按钮 onClick：置忙并清状态 -> 协程调用 loadFile 下载 -> 空字节报错 -> shareXlsx 分享 -> 失败 onError，成功显示完成；finally 复位 busy。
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
