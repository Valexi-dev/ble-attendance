// 文件作用：Gradle 模板自带的本地单元测试示例，仅验证 JUnit 环境可用（2 + 2 = 4），不涉及业务逻辑。
package com.example.ble_app

import org.junit.Test

import org.junit.Assert.*

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
// ExampleUnitTest：占位测试类，保留用于确认 :app:testDebugUnitTest 能正常执行。
class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }
}