// 文件作用：仅分享路径使用的数据模型与去重登记表——结果对象、应用内广播协议常量、请求准入状态、按 requestId 去重的注册表；普通保存不经过这些模型。
// 关联入口：XlsxExportService / XlsxExportClient / ExportRequestRegistryTest 共同使用。
// 【答辩定位：Excel分享】分享结果、本机 Service 广播协议与请求去重模型。
package com.example.ble_app.export

/** 一次 Excel 导出请求的终态；URI 以字符串形式传递，不携带文件字节。 */
// ExportOutcome：一次导出的最终结果；成功时带 uriString（content:// 字符串），失败时带 error 原因。
data class ExportOutcome(
    val requestId: String,
    val ok: Boolean,
    val filename: String? = null,
    val uriString: String? = null,
    val error: String? = null
) {
// 失败结果的快捷构造方法。
    companion object {
        fun failure(requestId: String, reason: String): ExportOutcome =
            ExportOutcome(requestId = requestId, ok = false, error = reason)
    }
}

/** 应用内导出结果广播协议：只传递 requestId / 文件名 / FileProvider URI 字符串 / 错误信息。 */
// 应用内广播协议：action 与各 extra key 集中定义，服务端发送与客户端接收共用同一份常量。
object ExportBroadcastProtocol {
    const val ACTION_RESULT = "com.example.ble_app.action.XLSX_EXPORT_RESULT"
    const val EXTRA_REQUEST_ID = "request_id"
    const val EXTRA_OK = "ok"
    const val EXTRA_FILENAME = "filename"
    const val EXTRA_URI = "uri"
    const val EXTRA_ERROR = "error"

// matches：要求期望 requestId 非空且与结果中的 requestId 完全相等，防止串单。
    fun matches(expectedRequestId: String, resultRequestId: String?): Boolean =
        expectedRequestId.isNotBlank() && resultRequestId == expectedRequestId
}

// 请求准入结果：Start 开始新导出；Ignore 忽略（空 id 或正在执行）；Replay 重放已完成结果。
sealed interface ExportAdmission {
    data object Start : ExportAdmission
    data object Ignore : ExportAdmission
    data class Replay(val outcome: ExportOutcome) : ExportAdmission
}

/**
 * 服务端按 requestId 去重：
 * - 同一请求进行中重复提交 -> Ignore，不重复启动写入
 * - 同一请求已结束重复提交 -> Replay 原结果，不重复写文件
 * - 取消/放弃后释放 active 标记
 */
// ExportRequestRegistry：内存去重表，active 记录进行中的请求，completed 缓存已完成结果；所有方法用 @Synchronized 保证线程安全。
class ExportRequestRegistry {
    private val active = HashSet<String>()
    private val completed = HashMap<String, ExportOutcome>()

    @Synchronized
// admit：检查空 requestId、进行中重复、已完成重放，否则登记为 active 并允许开始。
    fun admit(requestId: String): ExportAdmission {
        if (requestId.isBlank()) return ExportAdmission.Ignore
        if (active.contains(requestId)) return ExportAdmission.Ignore
        completed[requestId]?.let { return ExportAdmission.Replay(it) }
        active.add(requestId)
        return ExportAdmission.Start
    }

    @Synchronized
// complete：把请求从 active 移入 completed 并缓存结果。
    fun complete(outcome: ExportOutcome) {
        active.remove(outcome.requestId)
        completed[outcome.requestId] = outcome
    }

    @Synchronized
// abandon：取消/失败时只释放 active 标记，不缓存结果，允许同一 requestId 重新尝试。
    fun abandon(requestId: String) {
        active.remove(requestId)
    }

    @Synchronized
// isActive：查询某请求是否仍在进行中（供测试/状态检查使用）。
    fun isActive(requestId: String): Boolean = active.contains(requestId)
}
