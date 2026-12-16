package com.example.ble_app.ui

/**
 * 注册表单的本地校验规则，与服务端保持一致：邮箱只要是常见合法格式即可，
 * 不绑定前缀或域名；密码 8~120 位且不能是纯空白。
 *
 * 域名部分要求每个点号分隔的标签都非空，最后一段不含点号且至少 2 个字符，
 * 因此 xy@sub.school.c、xy@sub..test.com 无效，xy@campus.example.edu.cn 有效。
 */
private val REGISTRATION_EMAIL_PATTERN = Regex("^[^\\s@]+@([^\\s@.]+\\.)+[^\\s@.]{2,}$")

/** 两端空格的邮箱按去掉空格后的结果判断，合法时提交的也是去掉空格后的邮箱。 */
fun isValidRegistrationEmail(email: String): Boolean =
    REGISTRATION_EMAIL_PATTERN.matches(email.trim())

fun isValidRegistrationPassword(password: String): Boolean =
    password.length in 8..120 && password.isNotBlank()
