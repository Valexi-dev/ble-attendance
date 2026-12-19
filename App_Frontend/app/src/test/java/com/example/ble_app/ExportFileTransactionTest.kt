package com.example.ble_app

import com.example.ble_app.export.ExportCancelledException
import com.example.ble_app.export.ExportFileTransaction
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** 导出临时文件事务：成功原子替换、取消/异常保留旧文件并清理临时文件。 */
class ExportFileTransactionTest {

    private fun newTestDir(): File {
        val dir = File("build/tmp/export-file-transaction-test/${System.nanoTime()}")
        assertTrue("test dir should be created", dir.mkdirs())
        return dir
    }

    private fun deleteRecursively(dir: File) {
        dir.walkBottomUp().forEach { it.delete() }
    }

    @Test
    fun replacesExistingTargetAndLeavesNoTempFile() {
        val dir = newTestDir()
        try {
            val oldBytes = "old-xlsx".toByteArray()
            val newBytes = "new-xlsx-content".toByteArray()
            val target = File(dir, "stats.xlsx").apply { writeBytes(oldBytes) }

            val result = ExportFileTransaction.write(dir, "stats.xlsx", "req-1", newBytes) { true }

            assertEquals(target, result)
            assertArrayEquals(newBytes, target.readBytes())
            assertFalse(ExportFileTransaction.tempFile(dir, "stats.xlsx", "req-1").exists())
            assertEquals(listOf("stats.xlsx"), dir.list()!!.toList())
        } finally {
            deleteRecursively(dir)
        }
    }

    @Test
    fun inactiveRequestKeepsOldFileAndCleansTempFile() {
        val dir = newTestDir()
        try {
            val oldBytes = "old-xlsx".toByteArray()
            val target = File(dir, "stats.xlsx").apply { writeBytes(oldBytes) }

            try {
                ExportFileTransaction.write(dir, "stats.xlsx", "req-cancel", "new".toByteArray()) { false }
                fail("expected ExportCancelledException")
            } catch (e: ExportCancelledException) {
                // expected
            }

            assertArrayEquals(oldBytes, target.readBytes())
            assertFalse(ExportFileTransaction.tempFile(dir, "stats.xlsx", "req-cancel").exists())
            assertEquals(listOf("stats.xlsx"), dir.list()!!.toList())
        } finally {
            deleteRecursively(dir)
        }
    }

    @Test
    fun activeCheckFailureKeepsOldFileAndCleansTempFile() {
        val dir = newTestDir()
        try {
            val oldBytes = "old-xlsx".toByteArray()
            val target = File(dir, "stats.xlsx").apply { writeBytes(oldBytes) }

            try {
                ExportFileTransaction.write(dir, "stats.xlsx", "req-error", "new".toByteArray()) {
                    throw IllegalStateException("cancelled")
                }
                fail("expected IllegalStateException")
            } catch (e: IllegalStateException) {
                assertEquals("cancelled", e.message)
            }

            assertArrayEquals(oldBytes, target.readBytes())
            assertFalse(ExportFileTransaction.tempFile(dir, "stats.xlsx", "req-error").exists())
            assertEquals(listOf("stats.xlsx"), dir.list()!!.toList())
        } finally {
            deleteRecursively(dir)
        }
    }

    @Test
    fun writeFailureKeepsOldFile() {
        val dir = newTestDir()
        try {
            val oldBytes = "old-xlsx".toByteArray()
            val target = File(dir, "stats.xlsx").apply { writeBytes(oldBytes) }
            // 用非空目录占住本次请求的临时文件路径，强制打开临时文件失败
            val blockedTemp = ExportFileTransaction.tempFile(dir, "stats.xlsx", "req-io-fail")
            assertTrue(blockedTemp.mkdirs())
            File(blockedTemp, "blocker").writeText("x")
            assertTrue(File(blockedTemp, "blocker").exists())

            try {
                ExportFileTransaction.write(dir, "stats.xlsx", "req-io-fail", "new".toByteArray()) { true }
                fail("expected write failure")
            } catch (e: Exception) {
                // expected
            }

            assertArrayEquals(oldBytes, target.readBytes())
        } finally {
            deleteRecursively(dir)
        }
    }

    @Test
    fun tempFileNameIsUniquePerRequest() {
        val dir = File("build/tmp/export-file-transaction-test")
        val first = ExportFileTransaction.tempFile(dir, "stats.xlsx", "req-a")
        val second = ExportFileTransaction.tempFile(dir, "stats.xlsx", "req-b")
        assertFalse(first == second)
        assertEquals(dir, first.parentFile)
        assertEquals(dir, second.parentFile)
    }
}
