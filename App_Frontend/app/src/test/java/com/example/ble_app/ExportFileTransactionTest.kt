// 文件作用：ExportFileTransaction 的本地单元测试——验证导出临时文件事务的原子替换、取消/异常时保留旧文件并清理临时文件、临时文件名按请求隔离。
// 关联入口：被测对象 export/ExportFileTransaction.kt；测试目录建在 build/tmp 下并在 finally 中递归删除，不污染项目其他目录。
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

// 测试辅助：newTestDir 用纳秒时间戳创建独立临时目录；deleteRecursively 自底向上删除测试目录。
    private fun newTestDir(): File {
        val dir = File("build/tmp/export-file-transaction-test/${System.nanoTime()}")
        assertTrue("test dir should be created", dir.mkdirs())
        return dir
    }

    private fun deleteRecursively(dir: File) {
        dir.walkBottomUp().forEach { it.delete() }
    }

    @Test
// 场景：目标文件已存在，新请求正常完成 -> 预期目标内容被替换为新字节、临时文件不存在、目录只剩正式文件。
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
// 场景：写入后 stillActive 返回 false（请求已被取消）-> 预期抛 ExportCancelledException，旧文件内容不变，临时文件被清理。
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
// 场景：stillActive 回调抛出异常 -> 预期异常原样抛出，旧文件保持不变，临时文件被清理。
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
// 场景：用非空目录占用临时文件路径，强制写文件失败 -> 预期抛异常且旧文件内容不变（边界：验证失败路径不破坏正式文件）。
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
// 场景：不同 requestId 生成的临时文件名互不相同，且都位于目标目录下。
    fun tempFileNameIsUniquePerRequest() {
        val dir = File("build/tmp/export-file-transaction-test")
        val first = ExportFileTransaction.tempFile(dir, "stats.xlsx", "req-a")
        val second = ExportFileTransaction.tempFile(dir, "stats.xlsx", "req-b")
        assertFalse(first == second)
        assertEquals(dir, first.parentFile)
        assertEquals(dir, second.parentFile)
    }
}
