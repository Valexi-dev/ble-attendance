package com.example.ble_app.export

/** 一次 Excel 导出请求的终态；URI 以字符串形式传递，不携带文件字节。 */
data class ExportOutcome(
    val requestId: String,
    val ok: Boolean,
    val filename: String? = null,
    val uriString: String? = null,
    val error: String? = null
) {
    companion object {
        fun failure(requestId: String, reason: String): ExportOutcome =
            ExportOutcome(requestId = requestId, ok = false, error = reason)
    }
}

/** 应用内导出结果广播协议：只传递 requestId / 文件名 / FileProvider URI 字符串 / 错误信息。 */
object ExportBroadcastProtocol {
    const val ACTION_RESULT = "com.example.ble_app.action.XLSX_EXPORT_RESULT"
    const val EXTRA_REQUEST_ID = "request_id"
    const val EXTRA_OK = "ok"
    const val EXTRA_FILENAME = "filename"
    const val EXTRA_URI = "uri"
    const val EXTRA_ERROR = "error"

    fun matches(expectedRequestId: String, resultRequestId: String?): Boolean =
        expectedRequestId.isNotBlank() && resultRequestId == expectedRequestId
}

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
class ExportRequestRegistry {
    private val active = HashSet<String>()
    private val completed = HashMap<String, ExportOutcome>()

    @Synchronized
    fun admit(requestId: String): ExportAdmission {
        if (requestId.isBlank()) return ExportAdmission.Ignore
        if (active.contains(requestId)) return ExportAdmission.Ignore
        completed[requestId]?.let { return ExportAdmission.Replay(it) }
        active.add(requestId)
        return ExportAdmission.Start
    }

    @Synchronized
    fun complete(outcome: ExportOutcome) {
        active.remove(outcome.requestId)
        completed[outcome.requestId] = outcome
    }

    @Synchronized
    fun abandon(requestId: String) {
        active.remove(requestId)
    }

    @Synchronized
    fun isActive(requestId: String): Boolean = active.contains(requestId)
}
