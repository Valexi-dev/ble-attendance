package com.example.ble_app.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * 导出的 Excel 缓存文件通过该具名 FileProvider 暴露给分享目标。
 * 保留原有 authority、cache/exports 路径范围、临时只读授权与 exported=false。
 */
class ExportFileProvider : FileProvider() {
    companion object {
        fun authority(context: Context): String = "${context.packageName}.fileprovider"

        fun uriForFile(context: Context, file: File): Uri =
            FileProvider.getUriForFile(context, authority(context), file)
    }
}
