// 文件作用：考勤业务时钟配置——提供固定时区的 java.time.Clock Bean，供签到时间窗、迟到判定、二维码过期等使用。
// 关联入口：AttendanceService / LeaveService 等通过构造注入 Clock；时区来自 application.properties 的 app.time-zone（默认 Asia/Shanghai）。
package com.example.ble_attendance_backend.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// @Configuration：注册 attendanceClock Bean；测试可通过 @TestConfiguration 或属性覆盖注入可控时钟。
@Configuration
public class AttendanceClockConfig {

    /**
     * 考勤时间窗按 app.time-zone 解释（application.properties 中默认 Asia/Shanghai）。
     * 使用固定时区的 Clock，避免服务器或 JVM 默认时区（例如 UTC）影响判定。
     */
    @Bean
    public Clock attendanceClock(@Value("${app.time-zone}") String timeZone) {
        return Clock.system(ZoneId.of(timeZone));
    }
}
