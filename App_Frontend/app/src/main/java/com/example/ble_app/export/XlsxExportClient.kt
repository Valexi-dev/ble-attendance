// 文件作用：分享路径的客户端协调逻辑——只有“分享”按钮经 shareXlsx 调用 exportAndShareXlsx 才进入本文件：动态注册应用内广播接收器、绑定本机 XlsxExportService、等待本机 Service 广播结果并在主线程拉起系统分享面板；普通“导出 Excel”保存走 CreateDocument/ContentResolver，不经过本文件。
// 关联入口：QrUtils.shareXlsx 调用 exportAndShareXlsx；被 ExportComponentsTest 覆盖组件协作；返回 true 只代表系统分享面板已拉起，用户在分享面板点取消不代表协程被取消。
// 【答辩定位：BroadcastReceiver】XlsxExportResultReceiver 继承 BroadcastReceiver，在 exportAndShareXlsx 中运行时 registerReceiver 动态注册（Manifest 无静态 receiver 声明），仅接收本机 XlsxExportService 发送的应用内广播；【答辩定位：Excel分享】为分享准备缓存文件和 content:// URI。
package com.example.ble_app.export

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.ble_app.ui.XLSX_MIME
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

// 导出各阶段等待超时时间（毫秒）：绑定服务、等待结果都最多等 15 秒。
private const val EXPORT_TIMEOUT_MS = 15_000L

/** 限于当次导出的应用内广播接收器：仅消费匹配 requestId 的结果。 */
// 【答辩定位：BroadcastReceiver】XlsxExportResultReceiver：不是 Manifest 静态注册，而是由下方 exportAndShareXlsx 在运行时 registerReceiver。
// 只接收 action 匹配且 requestId 与本次请求一致的广播，防止拿到上一次/其他请求的结果。
class XlsxExportResultReceiver(
    private val expectedRequestId: String,
    private val onResult: (ExportOutcome) -> Unit
) : BroadcastReceiver() {
// onReceive：校验 action 和 requestId 后组装 ExportOutcome，回调给 CompletableDeferred 唤醒等待方。
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent == null || intent.action != ExportBroadcastProtocol.ACTION_RESULT) return
        val requestId = intent.getStringExtra(ExportBroadcastProtocol.EXTRA_REQUEST_ID)
        if (!ExportBroadcastProtocol.matches(expectedRequestId, requestId)) return
        onResult(
            ExportOutcome(
                requestId = requestId!!,
                ok = intent.getBooleanExtra(ExportBroadcastProtocol.EXTRA_OK, false),
                filename = intent.getStringExtra(ExportBroadcastProtocol.EXTRA_FILENAME),
                uriString = intent.getStringExtra(ExportBroadcastProtocol.EXTRA_URI),
                error = intent.getStringExtra(ExportBroadcastProtocol.EXTRA_ERROR)
            )
        )
    }
}

/**
 * 绑定同进程非导出 Service 完成缓存写入与分享准备：
 * 先注册本请求专属接收器，再绑定并触发导出；服务通过应用内广播回报结果，
 * 最后在主线程启动原 ACTION_SEND chooser。取消/超时/异常均会释放绑定与接收器。
 */
// exportAndShareXlsx：完整导出分享流程。
// 1) 空字节直接返回 false；生成唯一 requestId；2) 注册应用内广播接收器（RECEIVER_NOT_EXPORTED）；
// 3) 在主线程 bindService 绑定 XlsxExportService；4) 等待 LocalBinder，调用 submit 传入文件名与字节；
// 5) 等待广播结果（成功且带 URI）；6) 主线程用 ACTION_SEND + FLAG_GRANT_READ_URI_PERMISSION 启动系统分享面板。
// 返回 true 只表示系统分享面板已成功拉起（无法得知用户是否在面板中取消，面板取消不会取消本协程）；超时/绑定失败/异常/协程被取消均返回 false，并在 finally 中安全解绑、取消任务、注销接收器。
internal suspend fun exportAndShareXlsx(context: Context, filename: String, bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return false
    val appContext = context.applicationContext
    val mainDispatcher = Dispatchers.Main.immediate
    val requestId = UUID.randomUUID().toString()
    val result = CompletableDeferred<ExportOutcome>()
    val receiver = XlsxExportResultReceiver(requestId) { outcome ->
        result.complete(outcome)
    }

    var registered = false
    var bindAttempted = false
    var connection: ServiceConnection? = null
    var binder: XlsxExportService.LocalBinder? = null
    var shared = false

    try {
// binderReady：等待 onServiceConnected 回调拿到 LocalBinder；result：等待服务端广播的最终结果。
        val binderReady = CompletableDeferred<XlsxExportService.LocalBinder?>()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val local = service as? XlsxExportService.LocalBinder
                binderReady.complete(local)
                if (local == null) {
                    result.complete(ExportOutcome.failure(requestId, "invalid_binder"))
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                binderReady.complete(null)
                result.complete(ExportOutcome.failure(requestId, "service_disconnected"))
            }

            override fun onBindingDied(name: ComponentName?) {
                binderReady.complete(null)
                result.complete(ExportOutcome.failure(requestId, "binding_died"))
            }

            override fun onNullBinding(name: ComponentName?) {
                binderReady.complete(null)
                result.complete(ExportOutcome.failure(requestId, "null_binding"))
            }
        }
        connection = conn

// 先注册接收器再绑定服务，确保服务广播结果时接收器已就绪；bindService 返回 false 表示绑定失败。
        val didBind = withContext(mainDispatcher) {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                IntentFilter(ExportBroadcastProtocol.ACTION_RESULT),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            registered = true
            bindAttempted = true
            appContext.bindService(
                Intent(appContext, XlsxExportService::class.java),
                conn,
                Context.BIND_AUTO_CREATE
            )
        }
        if (!didBind) return false

// 等待 Binder 就绪（最多 15 秒），超时或绑定异常返回 false。
        val localBinder = withTimeoutOrNull(EXPORT_TIMEOUT_MS) { binderReady.await() } ?: return false
        binder = localBinder

        // 接收器已注册、绑定已建立后再触发导出；字节仅通过 LocalBinder 方法传参
// 通过 Binder 直接提交 requestId、文件名与字节；字节不经过 Intent。
        localBinder.submit(requestId, filename, bytes)

// 等待服务端导出结果广播；失败、超时或无 URI 都返回 false。
        val outcome = withTimeoutOrNull(EXPORT_TIMEOUT_MS) { result.await() } ?: return false
        if (!outcome.ok) return false
        val uriString = outcome.uriString ?: return false
        val shareName = outcome.filename ?: filename

// 在主线程启动系统分享面板：XLSX MIME 类型 + 临时读 URI 授权，把 content:// URI 交给用户选择的目标应用（微信/文件管理等）。
        shared = withContext(mainDispatcher) {
            try {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = XLSX_MIME
                    putExtra(Intent.EXTRA_STREAM, Uri.parse(uriString))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(sendIntent, shareName))
                true
            } catch (e: Exception) {
                false
            }
        }
        return shared
    } catch (e: CancellationException) {
        // 调用方取消：释放资源后明确返回失败
        return false
    } catch (e: Exception) {
        return false
// finally 清理：未成功分享时通知服务取消该请求，然后解绑 Service、注销广播接收器；使用 NonCancellable 保证即使协程被取消也能清理。
    } finally {
        withContext(NonCancellable + mainDispatcher) {
            val activeConnection = connection
            // 只要主线程尝试过 bindService（包括返回 false/抛错/随后取消），就异常安全地解绑一次
            if (bindAttempted && activeConnection != null) {
                if (!shared) {
                    try { binder?.cancel(requestId) } catch (_: Exception) {}
                }
                try { appContext.unbindService(activeConnection) } catch (_: Exception) {}
                bindAttempted = false
            }
            if (registered) {
                try { appContext.unregisterReceiver(receiver) } catch (_: Exception) {}
                registered = false
            }
        }
    }
}
