package com.example.ble_attendance_backend.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
