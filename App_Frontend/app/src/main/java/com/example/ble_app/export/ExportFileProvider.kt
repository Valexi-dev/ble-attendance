// 文件作用：自定义 FileProvider，把应用私有 cache/exports 目录下的 Excel 文件包装成可临时授权的 content:// URI。
// 关联入口：AndroidManifest.xml 中注册（authorities=${applicationId}.fileprovider，exported=false）；由 XlsxExportService 调用 uriForFile 生成 URI。
// 【答辩定位：ContentProvider】四大组件之一：ExportFileProvider 继承 androidx.core.content.FileProvider，本质是系统 ContentProvider 的子类。
package com.example.ble_app.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * 导出的 Excel 缓存文件通过该具名 FileProvider 暴露给分享目标。
 * 保留原有 authority、cache/exports 路径范围、临时只读授权与 exported=false。
 */
// 【答辩定位：ContentProvider】仅提供本应用导出文件的 URI 映射，不对外导出；路径映射规则见 res/xml/file_paths.xml。
class ExportFileProvider : FileProvider() {
// 伴生对象：authority 必须与 Manifest 中 ${applicationId}.fileprovider 完全一致，否则 getUriForFile 会抛异常。
    companion object {
        fun authority(context: Context): String = "${context.packageName}.fileprovider"

// uriForFile：根据文件路径生成 content:// 形式的 Uri，供 ACTION_SEND 分享使用。
        fun uriForFile(context: Context, file: File): Uri =
            FileProvider.getUriForFile(context, authority(context), file)
    }
}
