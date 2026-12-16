package com.example.ble_app

import com.example.ble_app.ui.isValidRegistrationEmail
import com.example.ble_app.ui.isValidRegistrationPassword
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 注册表单本地校验的回归测试：教师/学生都可用常见邮箱，非法输入在本地就被拦下。 */
class RegistrationRulesTest {

    @Test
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
    fun enforcesPasswordLengthAndNonBlank() {
        assertFalse(isValidRegistrationPassword(""))
        assertFalse(isValidRegistrationPassword("short"))
        assertFalse(isValidRegistrationPassword("        "))
        assertTrue(isValidRegistrationPassword("Pa55word"))
        assertTrue(isValidRegistrationPassword("x".repeat(120)))
        assertFalse(isValidRegistrationPassword("x".repeat(121)))
    }
}
