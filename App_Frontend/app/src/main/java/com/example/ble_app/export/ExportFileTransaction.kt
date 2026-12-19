package com.example.ble_app.export

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 导出在提交前被取消（临时文件已清理，正式文件保持不变）。 */
class ExportCancelledException : RuntimeException("export cancelled")

/**
 * 导出文件事务写入：每次请求在同一目录下使用独立临时文件，成功关闭且请求仍活跃时
 * 再原子替换正式文件；失败/取消只清理本次临时文件，不触碰同名旧文件。
 */
object ExportFileTransaction {
    fun tempFile(dir: File, filename: String, requestId: String): File =
        File(dir, ".${filename}.${requestId}.tmp")

    fun write(
        dir: File,
        filename: String,
        requestId: String,
        bytes: ByteArray,
        stillActive: () -> Boolean
    ): File {
        dir.mkdirs()
        val target = File(dir, filename)
        val temp = tempFile(dir, filename, requestId)
        try {
            if (temp.exists()) temp.delete()
            FileOutputStream(temp).use { out ->
                out.write(bytes)
                out.flush()
            }
            if (!stillActive()) throw ExportCancelledException()
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            return target
        } catch (e: Throwable) {
            try { temp.delete() } catch (_: Exception) {}
            throw e
        }
    }
}
