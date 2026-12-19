package com.example.ble_app.export

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * 同进程、非导出的绑定 Service：在 IO 调度下把 Excel 写入 app 私有 cache/exports，
 * 通过 ExportFileProvider 生成 content URI，并用仅应用内广播回报结果。
 * 文件字节只通过 LocalBinder 方法传参，不进入 Intent/Bundle。
 */
class XlsxExportService : Service() {

    inner class LocalBinder : Binder() {
        /** 通过 Binder 直接传入请求参数与字节。 */
        fun submit(requestId: String, filename: String, bytes: ByteArray) {
            exportRequest(requestId, filename, bytes)
        }

        fun cancel(requestId: String) {
            cancelRequest(requestId)
        }
    }

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val registry = ExportRequestRegistry()
    private val lock = Any()
    private val jobs = HashMap<String, Job>()

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        scope.cancel()
        synchronized(lock) { jobs.clear() }
        super.onDestroy()
    }

    private fun exportRequest(requestId: String, filename: String, bytes: ByteArray) {
        var replay: ExportOutcome? = null
        var immediateFailure: ExportOutcome? = null
        synchronized(lock) {
            when (val admission = registry.admit(requestId)) {
                ExportAdmission.Ignore -> return
                is ExportAdmission.Replay -> replay = admission.outcome
                ExportAdmission.Start -> {
                    if (bytes.isEmpty()) {
                        val outcome = ExportOutcome(
                            requestId = requestId,
                            ok = false,
                            filename = filename,
                            error = "empty"
                        )
                        registry.complete(outcome)
                        immediateFailure = outcome
                    } else {
                        val job = scope.launch { performExport(requestId, filename, bytes) }
                        jobs[requestId] = job
                    }
                }
            }
        }
        replay?.let { broadcast(it) }
        immediateFailure?.let { broadcast(it) }
    }

    private fun cancelRequest(requestId: String) {
        val job = synchronized(lock) { jobs.remove(requestId) }
        if (job != null) {
            job.invokeOnCompletion { registry.abandon(requestId) }
            job.cancel()
        } else {
            registry.abandon(requestId)
        }
    }

    private suspend fun performExport(requestId: String, filename: String, bytes: ByteArray) {
        try {
            val coroutineContext = currentCoroutineContext()
            coroutineContext.ensureActive()
            val dir = File(cacheDir, "exports")
            val target = ExportFileTransaction.write(dir, filename, requestId, bytes) {
                coroutineContext.ensureActive()
                true
            }
            val uri = ExportFileProvider.uriForFile(this, target)
            val outcome = ExportOutcome(
                requestId = requestId,
                ok = true,
                filename = filename,
                uriString = uri.toString()
            )
            registry.complete(outcome)
            broadcast(outcome)
        } catch (e: CancellationException) {
            registry.abandon(requestId)
        } catch (e: ExportCancelledException) {
            registry.abandon(requestId)
        } catch (e: Exception) {
            val outcome = ExportOutcome(
                requestId = requestId,
                ok = false,
                filename = filename,
                error = e.message ?: "export_failed"
            )
            registry.complete(outcome)
            broadcast(outcome)
        } finally {
            synchronized(lock) { jobs.remove(requestId) }
        }
    }

    private fun broadcast(outcome: ExportOutcome) {
        val intent = Intent(ExportBroadcastProtocol.ACTION_RESULT).apply {
            setPackage(packageName)
            putExtra(ExportBroadcastProtocol.EXTRA_REQUEST_ID, outcome.requestId)
            putExtra(ExportBroadcastProtocol.EXTRA_OK, outcome.ok)
            outcome.filename?.let { putExtra(ExportBroadcastProtocol.EXTRA_FILENAME, it) }
            outcome.uriString?.let { putExtra(ExportBroadcastProtocol.EXTRA_URI, it) }
            outcome.error?.let { putExtra(ExportBroadcastProtocol.EXTRA_ERROR, it) }
        }
        sendBroadcast(intent)
    }
}
