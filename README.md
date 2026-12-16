# 课堂考勤系统

一套课堂考勤系统，包含 Android 客户端与 Spring Boot / MySQL 后端。教师可以创建班级、按时间窗发起签到；学生加入班级后在班级详情点击「立即签到」，由服务端确认本班是否存在进行中的签到并直接写出勤，不使用蓝牙、定位或人脸核验。客户端支持中英文界面切换（默认中文）。

## 仓库结构

- `App_Frontend/` —— Android 客户端，使用 Kotlin + Jetpack Compose + Gradle 构建。
- `Spring_Backend/ble-attendance-backend/` —— Spring Boot REST 接口，数据存储使用 MySQL。

## 环境要求

- Android Studio，Android SDK 36，兼容 Java 11 的 Android 工具链。
- Java 21，用于运行 Spring Boot 后端。
- MySQL 8 或兼容的 MySQL 服务。
- Android 8.0（API 26）及以上的设备或模拟器，无需蓝牙硬件。

## 运行后端

### 方式一：本地直接启动

1. 创建名为 `ble_attendence` 的 MySQL 数据库。
2. 启动前设置数据库环境变量：

   ```powershell
   $env:DB_URL = "jdbc:mysql://localhost:3306/ble_attendence"
   $env:DB_USERNAME = "root"
   $env:DB_PASSWORD = "你的数据库密码"
   ```

3. 进入 `Spring_Backend/ble-attendance-backend` 启动服务：

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

后端默认监听 `8080` 端口，启动时会通过 JPA 自动创建/更新数据表，无需手动导入 SQL。

### 方式二：Docker 部署（推荐用于云服务器）

后端目录内已提供 `Dockerfile` 与 `docker-compose.yml`，镜像构建为两阶段（Maven 编译 + JRE 运行），并已内置阿里云 Maven 镜像以加速国内构建。

1. 在服务器上准备好 MySQL 8，并创建数据库与专用账号：

   ```sql
   CREATE DATABASE IF NOT EXISTS ble_attendence CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   CREATE USER 'ble'@'%' IDENTIFIED BY '强密码';
   GRANT ALL PRIVILEGES ON ble_attendence.* TO 'ble'@'%';
   FLUSH PRIVILEGES;
   ```

2. 在后端目录创建 `.env`（该文件已被 `.gitignore` 忽略，不会提交）：

   ```ini
   DB_HOST=127.0.0.1
   DB_PORT=3306
   MYSQL_DATABASE=ble_attendence
   MYSQL_USER=ble
   MYSQL_PASSWORD=强密码
   API_PORT=8080
   ```

   > `docker-compose.yml` 使用 host 网络模式直连宿主机的 MySQL，因此 `DB_HOST` 填 `127.0.0.1`；容器内存限制为 512MB，适合 2G 内存的小型服务器。

3. 构建并启动：

   ```bash
   docker compose up -d --build
   docker compose logs -f api
   ```

4. 验证接口是否正常：

   ```bash
   curl -i -X POST http://127.0.0.1:8080/api/auth/login \
     -H "Content-Type: application/json" \
     -d '{"email":"teacher1@gmail.com","password":"password123"}'
   ```

## 考勤流程与接口

### 教师发起 / 结束签到

- 教师进入班级详情，点击「发起签到」，选择日期与开始/结束时间（`POST /api/attendance/sessions`，请求体 `{"classId": 10, "date": "2026-12-13", "startTime": "08:00", "endTime": "09:00", "teacherId": 1}`）。服务端会校验提交的 `teacherId` 是该班级的任课教师，学生或其他教师发起的请求会被拒绝。
- 场次状态由服务器判定：未到开始时间为「未开始」，处于 `[开始, 结束)` 为「进行中」，教师结束或到达结束时间后为「已结束」。是否可签到不再依赖手机持续广播，离开界面或重进班级看到的都是服务器上的准确状态。
- 进行中的场次可在班级详情点击「结束签到」：`POST /api/attendance/sessions/{sessionId}/stop`，请求体 `{"teacherId": 1}`，仅该班级的任课教师可操作。教师端列表提供「刷新」按钮，便于查看自然开始/结束后的状态变化。

### 学生签到

`POST /api/classes/{classId}/attendance/check-in`，请求体 `{"studentId": 100}`，服务端在一次事务内完成：

1. 校验班级存在、用户角色为 STUDENT、且是该班成员；
2. 以 `classId` + `date` + `status=ACTIVE` 做**加锁查询**（首次读取即 `SELECT ... FOR UPDATE`，按 id 倒序），在 Java 中用注入的北京时间 Clock 判断 `[开始, 结束)`，多场重叠时取 id 最大（最新发起）的一场；
3. 锁定该场次后读取或补建出勤记录并置为 PRESENT。重复点击幂等；教师发起签到后才加入班级的学生也能直接签到，不依赖预建记录。

该事务显式使用 `READ_COMMITTED` 隔离级别，并先锁场次行、再锁记录行，教师结束签到使用同一把场次行锁，因此并发点击/多端同时签到不会触发 `uk_session_student` 唯一约束冲突。

成功时返回 `sessionId/classId/studentId/date/startTime/endTime/status`。本班当前没有进行中的签到（未发起、未开始、已结束、教师已结束）返回 **409**；班级不存在、非本班成员返回 404；角色不符返回 400。客户端只提交 classId 与当前登录学生 ID，不提交 `sessionId`，也不做蓝牙、定位、人脸或等待逻辑；Android 端会把 409 显示为「本班当前没有进行中的签到」的中英文提示，而不是直接展示服务器英文消息。

时间统一按 `app.time-zone`（默认 `Asia/Shanghai`，北京时间）解释，结束时刻本身不可签到（左闭右开）。

旧接口 `POST /api/attendance/sessions/{sessionId}/students/{studentId}/mark` 保留兼容，但同样要求场次为 ACTIVE 且处于时间窗内。

### 学生退出班级 / 教师删除班级

- 学生退出：`DELETE /api/classrooms/{classId}/membership`，无请求体，成功返回 `204`。只删除当前登录学生在该班的成员关系，历史考勤记录保留。退出后不能在该班签到或查看个人历史；使用仍然有效的班级码重新加入后，原有考勤记录仍可查询。非成员重复退出返回 `404`；退班采用限定 `classroom.id` 与 `student.id` 的条件删除并根据影响行数判定，并发重复退班只有一笔成功，其余返回 `404`。
- 教师删除：`DELETE /api/classrooms/{classId}`，无请求体，成功返回 `204`。仅班级创建者可操作，事务内按「考勤记录 → 签到场次 → 成员关系 → 班级」的顺序清理（`AttendanceRecord` 的 `session_id` 外键最先处理），不删除用户账号，也不影响该教师的其它班级，班级码立即失效。删除他人班级返回 `403`，班级不存在或重复删除返回 `404`。
- 身份校验：登录成功时后端把账号 ID 写入 Spring `HttpSession`（登录响应体保持不变）。上述两个删除接口只信任会话中的账号，不接受客户端传入或可伪造的用户 ID；未登录返回 `401`，角色或归属不符返回 `403`。Android 端在内存中保存登录 Cookie，退出登录或切换账号时清空，避免串用上一个账号的会话。

## 运行 Android 客户端

1. 用 Android Studio 打开 `App_Frontend/`。
2. 修改 `App_Frontend/app/src/main/java/com/example/ble_app/data/Network.kt` 中的 `NetworkConfig.API_BASE_URL`，指向你的模拟器/真机可以访问到的后端地址，**地址必须以 `/` 结尾**。
3. 在 Android 8.0 及以上的设备或模拟器上构建并运行 `app` 配置。

如果后端跑在本机：Android 模拟器一般使用 `http://10.0.2.2:8080/`；真机需要填写电脑的局域网 IP，并保证手机能访问到 `8080` 端口。若后端部署在云服务器，则填写 `http://公网IP:8080/`，并在云厂商安全组中放通 `8080` 端口。

## 界面语言切换

应用默认中文。在首页底部或教师/学生工作台右上角进入「设置」，选择「语言 / Language」即可在「中文」和「English」之间切换，切换立即生效并在下次启动后保持。

## 测试

运行后端测试：

```powershell
Set-Location Spring_Backend/ble-attendance-backend
.\mvnw.cmd test
```

运行 Android 单元测试（也可直接在 Android Studio 中执行）：

```powershell
Set-Location App_Frontend
.\gradlew.bat test
```

后端回归测试覆盖：北京时间与其他时区的判定、`[开始, 结束)` 边界、班级隔离、无进行中场次（409）、重复签到幂等、教师发起后入班、教师发起者校验、结束签到与角色校验，分别见 `AttendanceServiceCheckInTest`、`AttendanceServiceTimeWindowTest`、`AttendanceClockConfigTest`。退班/删除班级的登录会话鉴权、401/403/404、退班后再入班、带考勤关联的删除顺序见 `ClassroomRemovalApiTest`、`ClassroomServiceRemovalTest`。

### 验收建议

1. 教师账号创建班级并「发起签到」，把时间窗设为当前时间前后；学生账号在该班级点击「立即签到」，应成功并在「我的考勤历史」中看到 PRESENT。
2. 教师点击「结束签到」后学生再签，应提示没有进行中的签到；时间窗结束后签到同样失败。
3. 同一学生加入多个班级时，在本班签到只影响本班场次；教师发起签到后才入班的学生无需预建记录也能签到。
4. 连续点击「立即签到」只产生一条出勤记录（服务端幂等）；并发多端同时签到也应全部成功且只有一条记录。断网或未发起签到时应出现可重试的提示，未发起时显示「本班当前没有进行中的签到」。
5. 教师退出再进入班级，场次状态与学生签到结果保持一致；教师仍可在历史场次中手动查看和修改出勤。教师可用「刷新」查看自然开始/结束后的状态。

## 配置与安全

请勿提交密码、API Key、本地数据库配置、构建产物或与本机相关的 IDE 文件。后端数据库凭据通过环境变量（本地）或 `.env`（Docker）提供；与具体设备相关的 Android 接口地址修改，除非是要随版本发布的配置，否则建议保留在本地。

另外注意：后端启动时会自动创建 `teacher1@~teacher10@`、`student1@~student100@` 等测试账号（密码为 `password123`）。登录接口不返回 Token，退班/删除班级依赖 `HttpSession` 会话校验，其余接口仍沿用原有请求参数中的用户 ID 以兼容旧客户端。如需公网长期开放，请先移除测试数据初始化逻辑，并为所有接口补充统一的鉴权与 HTTPS。
