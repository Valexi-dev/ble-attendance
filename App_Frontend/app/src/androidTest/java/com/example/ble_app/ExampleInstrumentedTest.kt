// 文件作用：Gradle 模板自带的设备端（androidTest）测试示例，验证测试目标包名为 com.example.ble_app。
// 说明：需连接真机或模拟器运行 connectedDebugAndroidTest；属于模板占位测试。
package com.example.ble_app

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4

import org.junit.Test
import org.junit.runner.RunWith

import org.junit.Assert.*

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
// ExampleInstrumentedTest：使用 AndroidJUnit4 在设备上执行，读取 targetContext 包名并断言。
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        // Context of the app under test.
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.example.ble_app", appContext.packageName)
    }
}