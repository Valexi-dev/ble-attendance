// 文件作用：仅分享路径使用的导出文件原子写入工具，保证失败/取消时不会留下半截文件，也不会破坏同名旧文件；普通“导出 Excel”保存经 CreateDocument/ContentResolver 直接写入用户选择位置，不经过本工具、Service 或广播。
// 关联入口：XlsxExportService.performExport 调用 ExportFileTransaction.write；ExportFileTransactionTest 单测覆盖。
// 【答辩定位：Excel分享】仅供分享路径使用的原子写入工具：XlsxExportService 写 cache/exports 时调用，普通保存不经过本工具。
package com.example.ble_app.export

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 导出在提交前被取消（临时文件已清理，正式文件保持不变）。 */
// 导出在提交前被取消时抛出的异常，调用方据此放弃请求。
class ExportCancelledException : RuntimeException("export cancelled")

/**
 * 导出文件事务写入：每次请求在同一目录下使用独立临时文件，成功关闭且请求仍活跃时
 * 再原子替换正式文件；失败/取消只清理本次临时文件，不触碰同名旧文件。
 */
// 事务写入：先在目标目录写隐藏临时文件 .<filename>.<requestId>.tmp，完整写入且 stillActive() 仍为 true 时才替换正式文件。
object ExportFileTransaction {
// tempFile：为每次请求生成独立临时文件名，包含 requestId 防止并发冲突。
    fun tempFile(dir: File, filename: String, requestId: String): File =
        File(dir, ".${filename}.${requestId}.tmp")

// write：参数 dir 目标目录、filename 正式文件名、requestId 请求号、bytes 文件内容、stillActive 取消检查回调；返回最终正式文件。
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
// 写入完成后再检查一次是否已取消，取消则抛异常进入 catch 清理临时文件。
            if (!stillActive()) throw ExportCancelledException()
// 优先原子移动替换正式文件；文件系统不支持 ATOMIC_MOVE 时降级为普通替换移动。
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
// 任何失败都删除本次临时文件后原样抛出异常，正式文件保持不变。
        } catch (e: Throwable) {
            try { temp.delete() } catch (_: Exception) {}
            throw e
        }
    }
}
