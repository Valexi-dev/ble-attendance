// 文件作用：设备端组件测试——验证 AndroidManifest 中 XlsxExportService（不导出）、ExportFileProvider（具名 authority、不导出、grantUriPermissions、file_paths 元数据）的真实声明，
// 以及绑定本机 Service 写缓存文件、应用内广播回报结果、FileProvider 通过 content:// 读回字节的分享组件协作链路；测试不直接验证系统分享面板的结果。
// 关联入口：被测组件 export/XlsxExportService.kt、ExportFileProvider.kt、ExportModels.kt；对应 AndroidManifest.xml 与 res/xml/file_paths.xml。
// 【答辩定位：Service】【答辩定位：ContentProvider】【答辩定位：BroadcastReceiver】【答辩定位：Excel分享】分享组件声明与协作链路测试（普通保存不经过这些组件）。
package com.example.ble_app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ble_app.export.ExportBroadcastProtocol
import com.example.ble_app.export.ExportFileProvider
import com.example.ble_app.export.ExportOutcome
import com.example.ble_app.export.XlsxExportResultReceiver
import com.example.ble_app.export.XlsxExportService
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** 验证 Service / BroadcastReceiver / 具名 FileProvider 的实际接线与导出结果。 */
@RunWith(AndroidJUnit4::class)
class ExportComponentsTest {

// 通过 Instrumentation 获取被测应用（targetContext）上下文。
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Suppress("DEPRECATION")
// 场景：检查 PackageManager 中的组件声明——Service 存在且 exported=false；Provider 的 authority 为 <包名>.fileprovider、类名正确、exported=false、grantUriPermissions=true、元数据指向 R.xml.file_paths。
    @Test
    fun manifestDeclaresNonExportedServiceAndNamedFileProvider() {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_SERVICES or PackageManager.GET_PROVIDERS or PackageManager.GET_META_DATA
        )

        val service = packageInfo.services?.firstOrNull { it.name == XlsxExportService::class.java.name }
        assertNotNull("XlsxExportService must be declared", service)
        assertFalse("XlsxExportService must not be exported", service!!.exported)

        val provider = packageInfo.providers?.firstOrNull {
            it.authority == "${context.packageName}.fileprovider"
        }
        assertNotNull("ExportFileProvider authority must be preserved", provider)
        assertEquals(ExportFileProvider::class.java.name, provider!!.name)
        assertFalse("ExportFileProvider must not be exported", provider.exported)
        assertTrue("ExportFileProvider must grant uri permissions", provider.grantUriPermissions)
        assertEquals(
            R.xml.file_paths,
            provider.metaData?.getInt("android.support.FILE_PROVIDER_PATHS", 0)
        )
    }

    @Test
// 场景：完整分享组件协作链路——主线程注册非导出广播接收器并 bindService -> 等待 LocalBinder -> submit 请求 -> 等待本机 Service 广播结果 ->
// 断言成功、requestId/文件名一致、URI 为 content:// 且能读回原始字节、cache/exports 下文件存在且内容一致；finally 中解绑并注销接收器。
    fun boundServiceWritesCacheFileBroadcastsAndProviderServesIt() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val requestId = "it-${System.nanoTime()}"
        val filename = "export-$requestId.xlsx"
        val payload = "xlsx-bytes-$requestId".toByteArray()

        val resultLatch = CountDownLatch(1)
        val resultRef = AtomicReference<ExportOutcome?>()
        val receiver = XlsxExportResultReceiver(requestId) { outcome ->
            if (resultRef.compareAndSet(null, outcome)) resultLatch.countDown()
        }
        val binderLatch = CountDownLatch(1)
        val binderRef = AtomicReference<XlsxExportService.LocalBinder?>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                binderRef.set(service as? XlsxExportService.LocalBinder)
                binderLatch.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName?) {}
        }

        var registered = false
        var bindAttempted = false
        var bound = false
        try {
            instrumentation.runOnMainSync {
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    IntentFilter(ExportBroadcastProtocol.ACTION_RESULT),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                registered = true
                bindAttempted = true
                bound = context.bindService(
                    Intent(context, XlsxExportService::class.java),
                    connection,
                    Context.BIND_AUTO_CREATE
                )
            }

            assertTrue("bindService should succeed", bound)
            assertTrue("service should connect", binderLatch.await(5, TimeUnit.SECONDS))
            val binder = binderRef.get()
            assertNotNull("LocalBinder expected", binder)

            binder!!.submit(requestId, filename, payload)
            assertTrue("result broadcast expected", resultLatch.await(5, TimeUnit.SECONDS))
            val outcome = resultRef.get()
            assertNotNull("broadcast outcome expected", outcome)
            assertTrue("export should succeed: ${outcome?.error}", outcome!!.ok)
            assertEquals(requestId, outcome.requestId)
            assertEquals(filename, outcome.filename)

            val uri = Uri.parse(outcome.uriString)
            assertEquals("content", uri.scheme)
            val readBack = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            assertArrayEquals(payload, readBack)

            val cacheFile = File(File(context.cacheDir, "exports"), filename)
            assertTrue("cache file should exist", cacheFile.exists())
            assertArrayEquals(payload, cacheFile.readBytes())
        } finally {
            instrumentation.runOnMainSync {
                if (bindAttempted) {
                    try { context.unbindService(connection) } catch (_: Exception) {}
                }
                if (registered) {
                    try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
                }
            }
        }
    }
}
