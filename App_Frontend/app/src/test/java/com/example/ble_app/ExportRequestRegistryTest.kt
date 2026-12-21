// 文件作用：ExportRequestRegistry 与 ExportBroadcastProtocol 的本地单元测试——验证按 requestId 去重、完成结果重放、取消释放、空 id 忽略、并发准入与广播匹配。
// 关联入口：被测对象 export/ExportModels.kt；对应 XlsxExportService 的请求准入与 XlsxExportResultReceiver 的结果过滤逻辑。
package com.example.ble_app

import com.example.ble_app.export.ExportAdmission
import com.example.ble_app.export.ExportBroadcastProtocol
import com.example.ble_app.export.ExportOutcome
import com.example.ble_app.export.ExportRequestRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** 导出服务按 requestId 去重、取消释放与结果广播匹配的离线回归测试。 */
class ExportRequestRegistryTest {

    @Test
// 场景：同一 requestId 进行中重复提交 -> 第二次返回 Ignore，不重复启动；不同 id 可并行开始。
    fun duplicateInFlightRequestIsIgnored() {
        val registry = ExportRequestRegistry()
        assertEquals(ExportAdmission.Start, registry.admit("req-1"))
        assertTrue(registry.isActive("req-1"))
        assertEquals(ExportAdmission.Ignore, registry.admit("req-1"))
        assertEquals(ExportAdmission.Start, registry.admit("req-2"))
    }

    @Test
// 场景：请求完成后再次提交同一 id -> 返回 Replay 缓存结果，且 active 标记已释放。
    fun completedRequestReplaysResultWithoutRestartingWrite() {
        val registry = ExportRequestRegistry()
        assertEquals(ExportAdmission.Start, registry.admit("req-1"))
        val outcome = ExportOutcome(
            requestId = "req-1",
            ok = true,
            filename = "stats.xlsx",
            uriString = "content://com.example.ble_app.fileprovider/exports/stats.xlsx"
        )
        registry.complete(outcome)

        assertFalse(registry.isActive("req-1"))
        assertEquals(ExportAdmission.Replay(outcome), registry.admit("req-1"))
    }

    @Test
// 场景：失败结果同样会被缓存并重放，避免重复写文件。
    fun failedRequestAlsoReplaysRecordedOutcome() {
        val registry = ExportRequestRegistry()
        assertEquals(ExportAdmission.Start, registry.admit("req-fail"))
        val failure = ExportOutcome(requestId = "req-fail", ok = false, filename = "a.xlsx", error = "disk")
        registry.complete(failure)

        assertEquals(ExportAdmission.Replay(failure), registry.admit("req-fail"))
    }

    @Test
// 场景：取消/放弃请求后释放 active 槽位，同一 requestId 可重新 Start。
    fun abandonedRequestReleasesActiveSlotForRetry() {
        val registry = ExportRequestRegistry()
        assertEquals(ExportAdmission.Start, registry.admit("req-cancel"))
        registry.abandon("req-cancel")
        assertFalse(registry.isActive("req-cancel"))
        assertEquals(ExportAdmission.Start, registry.admit("req-cancel"))
    }

    @Test
// 场景：空字符串或纯空白 requestId 一律 Ignore。
    fun blankRequestIdIsIgnored() {
        val registry = ExportRequestRegistry()
        assertEquals(ExportAdmission.Ignore, registry.admit(""))
        assertEquals(ExportAdmission.Ignore, registry.admit("   "))
        assertFalse(registry.isActive(""))
    }

    @Test
// 场景：8 个线程用 CountDownLatch 同时抢同一 requestId -> 预期只有 1 个线程拿到 Start（验证 @Synchronized 原子性）。
    fun concurrentAdmissionStartsOnlyOnce() {
        val registry = ExportRequestRegistry()
        val threads = 8
        val pool = Executors.newFixedThreadPool(threads)
        val gate = CountDownLatch(1)
        val starts = AtomicInteger(0)
        try {
            val futures = (1..threads).map {
                pool.submit {
                    gate.await()
                    if (registry.admit("req-concurrent") == ExportAdmission.Start) {
                        starts.incrementAndGet()
                    }
                }
            }
            gate.countDown()
            futures.forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
        assertEquals(1, starts.get())
        assertTrue(registry.isActive("req-concurrent"))
    }

    @Test
// 场景：广播结果只匹配完全相同的非空 requestId；不同 id、null、空串均不匹配，防止串单。
    fun broadcastResultOnlyMatchesItsOwnRequestId() {
        assertTrue(ExportBroadcastProtocol.matches("req-1", "req-1"))
        assertFalse(ExportBroadcastProtocol.matches("req-1", "req-2"))
        assertFalse(ExportBroadcastProtocol.matches("req-1", null))
        assertFalse(ExportBroadcastProtocol.matches("req-1", ""))
        assertFalse(ExportBroadcastProtocol.matches("", ""))
    }
}
