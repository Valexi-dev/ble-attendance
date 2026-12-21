// 文件作用：考勤时钟配置的回归测试——验证 Clock Bean 的时区来自 application.properties 的 app.time-zone（默认 Asia/Shanghai），且外部 APP_TIME_ZONE 可覆盖。
// 测试方式：只注册 AttendanceClockConfig 的轻量 Spring 上下文，不启动 Web、不连数据库；移除宿主环境变量与系统属性 PropertySource 以保证断言可重复。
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
// 测试类：每个用例后关闭上下文释放资源。
class AttendanceClockConfigTest {

    private AnnotationConfigApplicationContext context;

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
    }

// 场景：仅加载 application.properties -> 断言 app.time-zone 为 Asia/Shanghai 且 Clock 时区一致（验证默认值未被测试环境改写）。
    @Test
    void usesBeijingTimeFromApplicationPropertiesWithoutOverride() throws Exception {
        context = contextWith(new ResourcePropertySource("classpath:application.properties"));

        assertEquals("Asia/Shanghai", context.getEnvironment().getProperty("app.time-zone"));
        assertEquals(ZoneId.of("Asia/Shanghai"), context.getBean(Clock.class).getZone());
    }

// 场景：额外注入 APP_TIME_ZONE=Asia/Tokyo -> 断言覆盖生效，Clock 时区为 Asia/Tokyo。
    @Test
    void explicitAppTimeZoneOverrideTakesEffect() throws Exception {
        // 模拟外部 APP_TIME_ZONE：宿主环境已被移除，这里的覆盖是唯一来源
        context = contextWith(
                new ResourcePropertySource("classpath:application.properties"),
                new MapPropertySource("APP_TIME_ZONE-override", Map.of("APP_TIME_ZONE", "Asia/Tokyo")));

        assertEquals(ZoneId.of("Asia/Tokyo"), context.getBean(Clock.class).getZone());
    }

// contextWith：构建隔离的轻量上下文——移除 SYSTEM_ENVIRONMENT 与 SYSTEM_PROPERTIES 两个属性源，加入传入的配置文件与最高优先级覆盖项，注册配置类并刷新。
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
