package com.example.ble_attendance_backend.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.support.ResourcePropertySource;

/**
 * 配置层回归测试：确认考勤业务时钟真正按 application.properties 的 app.time-zone 注入，
 * 而不是依赖测试里硬编码的时区。
 *
 * 只加载 AttendanceClockConfig，不启动 Spring Boot 全量应用、不连数据库。
 * 测试上下文会移除宿主的环境变量与系统属性 PropertySource，避免宿主 APP_TIME_ZONE / -Dapp.time-zone
 * 影响断言（只改本测试上下文，不改全局环境或系统属性）。
 */
class AttendanceClockConfigTest {

    private AnnotationConfigApplicationContext context;

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void usesBeijingTimeFromApplicationPropertiesWithoutOverride() throws Exception {
        context = contextWith(new ResourcePropertySource("classpath:application.properties"));

        assertEquals("Asia/Shanghai", context.getEnvironment().getProperty("app.time-zone"));
        assertEquals(ZoneId.of("Asia/Shanghai"), context.getBean(Clock.class).getZone());
    }

    @Test
    void explicitAppTimeZoneOverrideTakesEffect() throws Exception {
        // 模拟外部 APP_TIME_ZONE：宿主环境已被移除，这里的覆盖是唯一来源
        context = contextWith(
                new ResourcePropertySource("classpath:application.properties"),
                new MapPropertySource("APP_TIME_ZONE-override", Map.of("APP_TIME_ZONE", "Asia/Tokyo")));

        assertEquals(ZoneId.of("Asia/Tokyo"), context.getBean(Clock.class).getZone());
    }

    private static AnnotationConfigApplicationContext contextWith(PropertySource<?> applicationProperties,
                                                                 PropertySource<?>... overrides) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        MutablePropertySources propertySources = context.getEnvironment().getPropertySources();
        // 隔离宿主环境：只保留真实 application.properties 与显式测试覆盖
        propertySources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        propertySources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        propertySources.addLast(applicationProperties);
        for (PropertySource<?> override : overrides) {
            propertySources.addFirst(override);
        }
        context.register(AttendanceClockConfig.class);
        context.refresh();
        return context;
    }
}
