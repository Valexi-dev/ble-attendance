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

private const val EXPORT_TIMEOUT_MS = 15_000L

/** 限于当次导出的应用内广播接收器：仅消费匹配 requestId 的结果。 */
class XlsxExportResultReceiver(
    private val expectedRequestId: String,
    private val onResult: (ExportOutcome) -> Unit
) : BroadcastReceiver() {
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

        val localBinder = withTimeoutOrNull(EXPORT_TIMEOUT_MS) { binderReady.await() } ?: return false
        binder = localBinder

        // 接收器已注册、绑定已建立后再触发导出；字节仅通过 LocalBinder 方法传参
        localBinder.submit(requestId, filename, bytes)

        val outcome = withTimeoutOrNull(EXPORT_TIMEOUT_MS) { result.await() } ?: return false
        if (!outcome.ok) return false
        val uriString = outcome.uriString ?: return false
        val shareName = outcome.filename ?: filename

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
