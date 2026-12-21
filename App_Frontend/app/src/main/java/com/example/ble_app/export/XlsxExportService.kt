// 文件作用：应用内绑定式 Service，仅用于分享路径：在 IO 协程中把 Excel 字节写入 cache/exports，并通过 ExportFileProvider 生成分享 URI；普通保存不经过本 Service。
// 关联入口：AndroidManifest.xml 注册（exported=false）；由 XlsxExportClient.kt 的 exportAndShareXlsx 绑定并调用 LocalBinder.submit。
// 注意区分：这里是 Android 四大组件中的 Service；后端 Spring 的 *Service 是业务层 Bean，二者完全不同。
// 【答辩定位：Service】四大组件之一（同进程绑定式 Service）；【答辩定位：Excel分享】仅分享时把字节写入私有缓存并生成可分享 URI；结果广播由本机 XlsxExportClient.kt 中动态注册的 XlsxExportResultReceiver 接收。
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
// 【答辩定位：Service】XlsxExportService：继承 android.app.Service，同进程绑定模式；不导出，文件字节只经 Binder 方法参数传递，不放进 Intent。
class XlsxExportService : Service() {

// LocalBinder：返回给客户端（XlsxExportClient）的 Binder，提供提交导出与取消两个方法。
    inner class LocalBinder : Binder() {
        /** 通过 Binder 直接传入请求参数与字节。 */
// submit：客户端传入 requestId（用于去重与广播匹配）、文件名与文件字节，异步触发导出。
        fun submit(requestId: String, filename: String, bytes: ByteArray) {
            exportRequest(requestId, filename, bytes)
        }

// cancel：客户端取消/超时时调用，取消对应协程并释放 requestId 占用。
        fun cancel(requestId: String) {
            cancelRequest(requestId)
        }
    }

// 服务内部状态：scope 绑定 IO 调度器；registry 做 requestId 去重；lock + jobs 管理进行中的导出任务。
    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val registry = ExportRequestRegistry()
    private val lock = Any()
    private val jobs = HashMap<String, Job>()

// onBind：返回 LocalBinder，客户端通过 onServiceConnected 拿到它。
    override fun onBind(intent: Intent?): IBinder = binder

// onDestroy：Service 销毁时取消所有协程任务并清空任务表，避免泄漏。
    override fun onDestroy() {
        scope.cancel()
        synchronized(lock) { jobs.clear() }
        super.onDestroy()
    }

// exportRequest：线程安全地做请求准入判断——重复进行中忽略；已完成则重放旧结果；新请求空字节直接失败，否则启动 IO 协程写文件。
    private fun exportRequest(requestId: String, filename: String, bytes: ByteArray) {
        var replay: ExportOutcome? = null
        var immediateFailure: ExportOutcome? = null
// 临界区内只做状态判断与任务登记；广播放在锁外执行，避免在锁内触发回调。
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

// cancelRequest：移除并取消正在执行的协程；若任务尚未结束，在完成回调里释放 active 标记。
    private fun cancelRequest(requestId: String) {
        val job = synchronized(lock) { jobs.remove(requestId) }
        if (job != null) {
            job.invokeOnCompletion { registry.abandon(requestId) }
            job.cancel()
        } else {
            registry.abandon(requestId)
        }
    }

// performExport：实际导出流程——检查协程仍活跃 -> 用 ExportFileTransaction 原子写入 cache/exports/<filename> -> 生成 FileProvider URI -> 记录结果并广播。
// 取消/ExportCancelledException 时放弃请求不广播；其他异常包装为失败结果广播；finally 清理 jobs 表。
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
// 协程被取消或写入前发现已取消：释放 active 标记，不发送成功广播。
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

// broadcast：发送以 setPackage(packageName) 限定包名的应用内广播（未指定具体接收组件，由本应用内动态注册且 action 匹配的接收器接收），只携带 requestId/是否成功/文件名/URI/错误信息。
// 对应的 XlsxExportResultReceiver 在 XlsxExportClient.kt 中运行时 registerReceiver 注册、finally 注销，用于通知分享流程继续；Manifest 中没有静态 receiver 声明。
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
