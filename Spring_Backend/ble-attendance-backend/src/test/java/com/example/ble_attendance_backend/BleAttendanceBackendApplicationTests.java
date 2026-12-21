// 文件作用：Spring Boot 上下文冒烟测试，验证应用配置、Bean 扫描与 JPA 仓库能正常启动。
// 说明：@SpringBootTest 会加载完整上下文（需要可用的数据库连接，由测试配置/本地 MySQL 提供）；contextLoads 为空方法，启动成功即通过。
package com.example.ble_attendance_backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class BleAttendanceBackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
