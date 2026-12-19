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
    fun duplicateInFlightRequestIsIgnored() {
        val registry = ExportRequestRegistry()
        assertEquals(ExportAdmission.Start, registry.admit("req-1"))
        assertTrue(registry.isActive("req-1"))
        assertEquals(ExportAdmission.Ignore, registry.admit("req-1"))
        assertEquals(ExportAdmission.Start, registry.admit("req-2"))
    }

    @Test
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
    fun failedRequestAlsoReplaysRecordedOutcome() {
        val registry = ExportRequestRegistry()
        assertEquals(ExportAdmission.Start, registry.admit("req-fail"))
        val failure = ExportOutcome(requestId = "req-fail", ok = false, filename = "a.xlsx", error = "disk")
        registry.complete(failure)

        assertEquals(ExportAdmission.Replay(failure), registry.admit("req-fail"))
    }

    @Test
    fun abandonedRequestReleasesActiveSlotForRetry() {
        val registry = ExportRequestRegistry()
        assertEquals(ExportAdmission.Start, registry.admit("req-cancel"))
        registry.abandon("req-cancel")
        assertFalse(registry.isActive("req-cancel"))
        assertEquals(ExportAdmission.Start, registry.admit("req-cancel"))
    }

    @Test
    fun blankRequestIdIsIgnored() {
        val registry = ExportRequestRegistry()
        assertEquals(ExportAdmission.Ignore, registry.admit(""))
        assertEquals(ExportAdmission.Ignore, registry.admit("   "))
        assertFalse(registry.isActive(""))
    }

    @Test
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
    fun broadcastResultOnlyMatchesItsOwnRequestId() {
        assertTrue(ExportBroadcastProtocol.matches("req-1", "req-1"))
        assertFalse(ExportBroadcastProtocol.matches("req-1", "req-2"))
        assertFalse(ExportBroadcastProtocol.matches("req-1", null))
        assertFalse(ExportBroadcastProtocol.matches("req-1", ""))
        assertFalse(ExportBroadcastProtocol.matches("", ""))
    }
}
