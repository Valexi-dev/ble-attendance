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
    fun classCountTemplateFormatsBothLanguages() {
        val zh = stringsFor(AppLanguage.CHINESE)
        val en = stringsFor(AppLanguage.ENGLISH)
        assertEquals("班级数：3", zh.classCountLine.fill(3))
        assertEquals("Classes: 3", en.classCountLine.fill(3))
    }
}
