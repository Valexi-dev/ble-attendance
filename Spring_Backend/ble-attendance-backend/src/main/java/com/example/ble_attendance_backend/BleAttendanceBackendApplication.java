// 文件作用：Spring Boot 后端启动入口类，@SpringBootApplication 开启自动配置与组件扫描（扫描本包及子包）。
// 关联入口：Dockerfile ENTRYPOINT 运行打包后的 jar 时执行 main；启动后加载 application.properties，自动建表并初始化测试账号（TestUserDataInitializer）。
package com.example.ble_attendance_backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

// @SpringBootApplication：组合 @Configuration + @EnableAutoConfiguration + @ComponentScan；
// 扫描 controller / service / repository / config 等 Bean，并通过 Spring Data JPA 生成 Repository 代理。
@SpringBootApplication
public class BleAttendanceBackendApplication {

// main：启动内嵌 Web 服务器（默认 8080 端口），前端 Android 通过 API_BASE_URL 访问本服务的 REST 接口。
	public static void main(String[] args) {
		SpringApplication.run(BleAttendanceBackendApplication.class, args);
	}

}
