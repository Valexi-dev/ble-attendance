// 文件作用：注册表单校验规则的本地单元测试——验证合法邮箱、非法邮箱、密码长度与空白边界。
// 关联入口：被测对象 ui/RegistrationRules.kt；对应 RegisterScreen 点击注册时的本地校验。
package com.example.ble_app

import com.example.ble_app.ui.isValidRegistrationEmail
import com.example.ble_app.ui.isValidRegistrationPassword
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 注册表单本地校验的回归测试：教师/学生都可用常见邮箱，非法输入在本地就被拦下。 */
class RegistrationRulesTest {

    @Test
// 场景：常见邮箱（QQ/163/多级域名/带 + 标签/纯数字/两端空格）应判定为合法。
    fun acceptsCommonMailboxes() {
        listOf(
            "teacher1@qq.com",
            "wang.li@163.com",
            "li.lei@school.edu.cn",
            "a_b+tag@example.com",
            "123456789@qq.com",
            "xy@campus.example.edu.cn"
        ).forEach { assertTrue(it, isValidRegistrationEmail(it)) }

        // 两端空格会被自动忽略
        assertTrue(isValidRegistrationEmail("  student@qq.com  "))
    }

    @Test
// 场景：空串、缺 @、缺域名、含空格、无点域名、末段仅 1 位、空域名标签等应判定为非法。
    fun rejectsMalformedMailboxes() {
        listOf(
            "",
            "no-at-sign",
            "user@",
            "@example.com",
            "user name@example.com",
            "user@nodot",
            "user@site.c",
            // 多级域名末段只有一位，或域名标签为空
            "xy@sub.school.c",
            "xy@sub..test.com"
        ).forEach { assertFalse(it, isValidRegistrationEmail(it)) }
    }

    @Test
// 场景：密码边界——空、过短、纯空格非法；8 位与 120 位合法；121 位非法。
    fun enforcesPasswordLengthAndNonBlank() {
        assertFalse(isValidRegistrationPassword(""))
        assertFalse(isValidRegistrationPassword("short"))
        assertFalse(isValidRegistrationPassword("        "))
        assertTrue(isValidRegistrationPassword("Pa55word"))
        assertTrue(isValidRegistrationPassword("x".repeat(120)))
        assertFalse(isValidRegistrationPassword("x".repeat(121)))
    }
}
