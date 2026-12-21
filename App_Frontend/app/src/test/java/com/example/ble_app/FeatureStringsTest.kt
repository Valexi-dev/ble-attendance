// 文件作用：国际化文案映射的本地单元测试——验证考勤状态、场次状态、请假状态/类型、签到模式在中英文下的文案，以及占位符填充。
// 关联入口：被测对象 i18n/Localization.kt 的扩展函数与 AppStrings。
package com.example.ble_app

import com.example.ble_app.i18n.AppLanguage
import com.example.ble_app.i18n.attendanceStatus
import com.example.ble_app.i18n.checkInModeLabel
import com.example.ble_app.i18n.fill
import com.example.ble_app.i18n.leaveStatus
import com.example.ble_app.i18n.leaveTypeLabel
import com.example.ble_app.i18n.sessionStatus
import com.example.ble_app.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Test

/** 方案B 新增状态/枚举/文案在中文与英文下的本地化映射测试。 */
class FeatureStringsTest {
    @Test
// 场景：PRESENT/LATE/LEAVE/ABSENT/PENDING 五种考勤状态在中文和英文下均映射到对应文案。
    fun attendanceStatusSupportsAllSchemeBStates() {
        val zh = stringsFor(AppLanguage.CHINESE)
        val en = stringsFor(AppLanguage.ENGLISH)
        assertEquals(zh.statusPresent, zh.attendanceStatus("PRESENT"))
        assertEquals(zh.statusLate, zh.attendanceStatus("LATE"))
        assertEquals(zh.statusLeave, zh.attendanceStatus("LEAVE"))
        assertEquals(zh.statusAbsent, zh.attendanceStatus("ABSENT"))
        assertEquals(zh.statusPending, zh.attendanceStatus("PENDING"))
        assertEquals(en.statusLate, en.attendanceStatus("LATE"))
        assertEquals(en.statusLeave, en.attendanceStatus("LEAVE"))
        assertEquals(en.statusPending, en.attendanceStatus("PENDING"))
    }

    @Test
// 场景：场次状态、请假状态、签到模式（含 null 回退 NORMAL）、请假类型的中英文映射；断言的是具体枚举值对应的文案。
    fun sessionLeaveAndModeLabelsAreLocalized() {
        val zh = stringsFor(AppLanguage.CHINESE)
        val en = stringsFor(AppLanguage.ENGLISH)
        assertEquals(zh.statusActive, zh.sessionStatus("ACTIVE"))
        assertEquals(zh.statusEnded, zh.sessionStatus("INACTIVE"))
        assertEquals(en.statusScheduled, en.sessionStatus("SCHEDULED"))
        assertEquals(zh.leavePending, zh.leaveStatus("PENDING"))
        assertEquals(en.leaveApproved, en.leaveStatus("APPROVED"))
        assertEquals(zh.modeCode, zh.checkInModeLabel("CODE"))
        assertEquals(en.modeQr, en.checkInModeLabel("QR"))
        assertEquals(en.modeNormal, en.checkInModeLabel(null))
        assertEquals(zh.leaveSick, zh.leaveTypeLabel("SICK"))
        assertEquals(en.leavePersonal, en.leaveTypeLabel("PERSONAL"))
    }

    @Test
// 场景：classCountLine 模板 {0} 占位符在中英文下都能被 fill(3) 正确替换。
    fun classCountTemplateFormatsBothLanguages() {
        val zh = stringsFor(AppLanguage.CHINESE)
        val en = stringsFor(AppLanguage.ENGLISH)
        assertEquals("班级数：3", zh.classCountLine.fill(3))
        assertEquals("Classes: 3", en.classCountLine.fill(3))
    }
}
