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

另外注意：后端启动时会自动创建 `teacher1@~teacher10@`、`student1@~student100@` 等测试账号（密码为 `password123`）。登录接口不返回 Token，退班/删除班级及方案B新增/相关接口依赖 `HttpSession` 会话校验，原有旧接口继续兼容旧客户端。如需公网长期开放，请先移除测试数据初始化逻辑，并为所有接口补充统一的鉴权与 HTTPS。

## 方案B功能说明（教师/学生全链路）

### 1. 个人中心
- 教师/学生登录后在工作台右上角或「设置」进入个人中心，可查看/修改头像（内置头像 `cat/dog/panda/fox/koala/tiger/frog/monkey`）、真实姓名、学号/工号、专业、行政班级，页面显示当前班级数。
- 修改密码必须核验旧密码；新密码 8~120 位。接口：`GET/PUT /api/users/me`、`PUT /api/users/me/password`，身份一律取自登录会话。
- 名单、考勤记录、排行等以「姓名 + 学号/工号」为主展示；老账号缺学号/姓名时回退到邮箱前缀/邮箱。

### 2. 成员管理与班级设置
- 任课教师在班级详情进入成员管理：按姓名/学号搜索、查看成员、查看个人考勤详情、移除成员（只删成员关系，历史考勤/请假/申诉保留）。学生可用班级码重新加入。
- 教师可修改班名、重置 6 位班级码（旧码立即失效）、开关「允许自由入班」（关闭后新学生不能凭码加入；老班级 `join_open=NULL` 按开启处理）。
- 接口：`GET /api/classrooms/{classId}/members?search=`、`DELETE /api/classrooms/{classId}/members/{studentId}`、`GET /api/classrooms/{classId}/members/{studentId}/attendance`、`PATCH /api/classrooms/{classId}`、`POST /api/classrooms/{classId}/reset-code`、`PATCH /api/classrooms/{classId}/settings`。

### 3. 统计图表
- 教师端「班级统计」：班级人数、出勤/迟到/请假/缺勤计数、环图、日期范围内逐日趋势（前端提供近 7 天/近 30 天快捷筛选与自定义日期范围）、个人出勤率排行、连续缺勤预警（连续 ≥2 次缺勤）。
- 学生端「个人统计」：个人次数比例环图、到课率、月份切换与考勤月历；进行中场次未签到显示「待签到」。
- **到课率口径**：`到课率 = (出勤 + 迟到) / (出勤 + 迟到 + 请假 + 缺勤)`，**仅统计已结束场次的真实考勤记录**；进行中/未开始场次的未签到记为待签到，不计入缺勤与到课率分母；学生个人统计与教师统计采用完全一致口径（例如已结束 1 场缺勤 + 进行中 1 场已签，到课率为 0% 而不是 50%）。响应 `rateBasis` 字段同步返回该口径。
- **历史归属与成员变化**：已结束场次的统计、趋势、排行、个人月历、结束看板与 Excel 导出均按当场实际考勤记录计算；缺记录不虚构缺勤，已移除成员的历史出勤仍保留并在排行中标记「已退班（历史记录保留）」（`currentMember=false`），新加入成员不会凭空产生缺勤或预警；`memberCount` 始终为当前成员数。
- 接口：`GET /api/classrooms/{classId}/stats?from=&to=`、`GET /api/classrooms/{classId}/attendance/me/stats?month=YYYY-MM`。

### 4. 签到规则
- 教师发起签到时可选「普通 / 数字口令 / 动态二维码」，并配置日期、开始/结束时间（时长）、允许提前分钟数（0~240）、迟到阈值分钟数（0 表示不判迟到，>0 时开始后超过阈值记迟到）、是否允许补签申诉。
- 服务端时钟判定有效状态与迟到/结束：`[开始-提前, 结束)` 为可签到，结束时刻本身不可签到；教师结束立即失效。
- 首次签到时间语义：`firstCheckInAt` 只记录学生**真实首次签到**（截断到微秒，重复点击返回稳定一致时间，不因纳秒/微秒精度变化抖动）；教师手工更正、请假覆盖、补签申诉审批只写 `updatedAt/updatedBy`（更正列），不会把处理时间写入 `firstCheckInAt`；从未真实签到（ABSENT）的记录经手工更正或补签通过改为出勤时，`firstCheckInAt` 保持为空。旧数据仅在未手工更正且状态为 PRESENT/LATE 时回退 `attendanceTime`；首次手工更正旧记录前会先固化旧 `attendanceTime`，之后不可覆盖。
- 已请假（LEAVE）或已被教师手工更正（`manuallyAdjusted=true`，含手工缺勤）的记录，学生再次签到返回 HTTP 409 冲突且不改变状态、不再写库；Android 端显示红色失败提示（区分请假覆盖/教师已更正），不会显示绿色签到成功。普通重复点击已出勤/迟到记录仍幂等返回首次时间。
- 待签到（PENDING）仅为响应展示态：非结束场次未签到且未手工更正时，学生历史、教师全班明细、成员详情、实时看板、单场导出均返回/显示「待签到/PENDING」，绝不写入数据库；手工更正过的状态（如手工缺勤）例外按真实状态展示。未结束场次不会产生缺勤计数，也不可作为补签申诉对象。
- 任课教师查看 `/api/attendance/sessions/{sessionId}/records` 返回全班明细；学生调用该接口返回 403，只能通过本人历史接口查看自己的记录。教师手工更正接口 `PUT /api/attendance/sessions/{sessionId}/students/{studentId}` 的任课教师鉴权与更正在 service 同一事务内完成（`open-in-view=false` 下安全），非任课教师/学生/匿名分别返回 403/403/401。
- 口令场次旧的一键签到/旧 mark 接口会被拒绝（只能提交正确口令）；二维码场次只能提交当前有效二维码令牌。

### 5. 实时看板与场次报告
- 教师点击场次进入实时看板：约 3 秒轮询服务端，显示倒计时、动画进度条、各状态人数、已签/未签名单切换、最新签到与二维码（QR 模式约 15 秒自动刷新）；结束后自动显示本场报告（按当场真实记录统计，含缺勤人数）。轮询与二维码刷新受 Android Lifecycle 前台状态（至少 STARTED/RESUMED）约束：切后台/锁屏立即停止请求与刷新令牌，返回前台恢复，场次结束或离开页面停止并取消协程。
- 学生班级详情页支持手动「刷新」并在回到前台时自动刷新场次列表；教师开场后学生刷新即可看到最新场次与普通/口令/二维码签到方式。
- 接口：`GET /api/attendance/sessions/{sessionId}/live`、`GET /api/attendance/sessions/{sessionId}/teacher`（仅任课教师，返回口令）、`GET /api/attendance/sessions/{sessionId}/qr`（仅任课教师）。

### 6. 数字口令
- 教师在发起时填写 4 或 6 位数字口令，留空则服务端自动生成 6 位；仅教师场次接口/看板返回口令，学生场次列表响应不含 `checkInCode`。学生输入口令后由服务端严格比对，错误拒绝。

### 7. 动态二维码
- 教师看板通过 `GET /api/attendance/sessions/{sessionId}/qr` 获取令牌与 payload（`BLEATT:{sessionId}:{token}`），客户端用 ZXing 生成真实二维码；服务端每次刷新生成新令牌并使旧令牌立即失效，令牌默认 15 秒过期，且绑定场次 ID。
- 学生用应用内相机扫码（`journeyapps zxing-android-embedded`，`AndroidManifest` 已声明 CAMERA 权限），拒绝/未授权时显示说明并支持重新授权；提交时只传 token，服务端校验场次归属与有效期。学生任何接口均拿不到有效二维码令牌或数字口令。

### 8. 请假审批
- 学生选择本班、类型（事假/病假/其他）、起止时间、原因后提交，可查看并撤销待审批申请。教师审批中心可同意/驳回并填写意见，保留审批历史（界面展示审批意见、审批人及审批时间，支持中英文）。
- **并发互斥**：请假审批与撤销均在事务内先按请假申请行加悲观写锁（`findByIdForUpdate`）重新读取最新状态再写入；同一申请的并发审批只有首个成功，其余返回 409；审批与撤销互斥，已撤销后再审批返回 404/409，已审批后撤销返回 409，不会产生重复处理或 500。审批覆盖考勤记录时同样先锁考勤记录行，避免覆盖并发写入的最新状态。
- 批准后自动把该时段内已有场次对应考勤覆盖为 LEAVE（仅保留真实首次签到时间；从未签到不生成首次签到时间），并且后续新建场次落在已批准请假时段内的学生记录初始化即为 LEAVE；统计同步按请假计数。
- 接口：`POST /api/leaves`、`GET /api/leaves/mine`、`DELETE /api/leaves/{id}`、`GET /api/leaves/teacher`、`GET /api/classrooms/{classId}/leaves`、`POST /api/leaves/{id}/review`。

### 9. 补签申诉
- 学生针对本人已结束场次的异常记录（缺勤/迟到）提交原因；仅本人、本班成员、已结束且场次允许补签、无重复待审时可提交。进行中场次（包括未签到显示待签到或进行中手工缺勤）不允许申诉，Android 申诉页按 `ended && allowMakeup` 过滤候选记录。
- **并发重复防护**：提交补签在 `READ_COMMITTED` 事务内先按“同一学生+同一场次考勤记录”加行级写锁（`findBySessionIdAndStudentIdForUpdate`）串行化，再查询待审申诉；并发同时提交多个请求最多一个成功，其余返回 409，同时避免 MySQL 默认 REPEATABLE READ 等待锁后仍用旧快照漏查首个事务刚插入的待审记录。
- **并发审批防护**：审批使用申诉元数据投影 + 记录/申诉行锁（同意时先锁考勤记录、再锁申诉行，与提交锁顺序一致），加锁后重新读取最新状态；同一申诉并发审批只有一个成功，其余返回 409；已删除/不存在返回 404；同意时若记录已被批准请假覆盖（LEAVE）则返回 409，不覆盖已批请假。处理人、意见、目标状态/更正状态与考勤记录在同一事务内写入并保持一致。
- 教师在补签审批中心统一处理：同意后自动更正为出勤或迟到，保留原始状态、处理人、意见、时间等历史（界面展示审批人及审批时间，支持中英文）；申诉通过不伪造首次签到时间（`firstCheckInAt` 为空，处理时间只写入更正时间 `updatedAt`）；驳回同样留痕；已处理申诉不能重复处理，非任课教师越权返回 403。
- 接口：`POST /api/appeals`、`GET /api/appeals/mine`、`GET /api/appeals/teacher`、`POST /api/appeals/{id}/review`。

### 10. Excel 导出
- 教师可导出单场考勤（`GET /api/attendance/sessions/{sessionId}/export`）与指定日期范围班级汇总（`GET /api/classrooms/{classId}/attendance/export?from=&to=`）。导出为真正的 `.xlsx`（标准库 ZIP + OOXML，无 extra POI 依赖）：班级汇总含姓名、学号/工号、邮箱、当前在班（是/否）、各场状态列与到课率；未结束未签到显示「待签到」，已结束但无当场记录显示「未在班」（不虚构缺勤、不计入到课率分母，无已结束记录时到课率显示 `—`）；已移除成员的历史出勤仍保留在汇总行中。单场/班级导出的首次签到时间为真实首次签到，更正时间仅显示教师更正/审批时间。XML 特殊字符（`& < > " '`）与非法控制字符已转义清理。
- Android 端导出按钮通过系统文档选择器保存到用户选择位置，或写入缓存目录后经 `FileProvider` 调起系统分享。@Streaming 响应体的读取在 `Dispatchers.IO` 中进行并显式关闭流；缓存写文件（`QrUtils`）与保存到用户选择位置的写出同样在 `Dispatchers.IO` 执行，系统存储/分享选择器仍在主线程启动；空响应体/空流/空文件会提示导出失败。

### 11. 随机点名
- 教师端「随机点名」从当前班级真实成员加载名单并滚动动画，点击停止后调用 `POST /api/classrooms/{classId}/random-student` 获取服务端随机抽取的真实成员；空班给出明确提示。

### 数据库升级与兼容（重要）
- 新增增量 SQL：`Spring_Backend/ble-attendance-backend/db/migration_v2.sql`。脚本可重复执行，增加 `users` 资料列、`classrooms.join_open`、`attendance_sessions` 规则列、`attendance_records` 首次签到/更正列，并将历史 `attendance_records.status` 的 MySQL ENUM 扩充 `LEAVE`（若历史列为 VARCHAR 则保持 VARCHAR），创建 `leave_requests`、`makeup_appeals`、`session_qr_tokens` 表。
- 老数据兼容：新列均允许为空或带默认；老班级 `join_open` 为空按允许加入；老场次 `check_in_mode` 为空按 NORMAL、`allow_makeup` 为空按允许补签；脚本不批量回填 `first_check_in_at`，服务端仅在未手工更正且状态为 PRESENT/LATE 时回退旧 `attendance_time`，并在首次手工更正前固化、之后不可覆盖。`attendance_records.status` 的 MySQL ENUM 只扩充 `LEAVE`，`PENDING` 仅用于响应展示、不写入数据库。
- 删班外键/清理顺序：`makeup_appeals` / `session_qr_tokens` / `leave_requests` → `attendance_records` → `attendance_sessions` → `classroom_members` → `classrooms`（`ClassroomService.deleteClassroom` 已按此顺序在单个事务内执行）。
- 升级步骤建议：备份数据库 → 停止旧后端 → 执行 `migration_v2.sql` → 部署并启动新后端（JPA `ddl-auto=update` 继续兜底）→ 启动新版 Android 客户端。若先启动后端让 Hibernate 建新表/列，请确认历史 status 枚举已扩充 LEAVE 后再写入请假数据。

### 新增自动化测试
- 后端：`AttendanceRulesServiceTest`（口令/二维码/迟到阈值/提前窗口/首次签到不可变与微秒稳定/手工更正与请假覆盖返回冲突且不改状态/旧数据真实首次固化/手工/补签不伪造首次签到/旧接口拦截/新场次请假覆盖）、`LeaveAppealServiceTest`（请假提交校验、审批覆盖与保留首次时间、行锁查询调用、防重复处理、审批/撤销互斥与已撤销后审批 404、申诉不能覆盖已批准请假、权限、进行中/不允许补签不可申诉、申诉条件与审批历史、补签通过不生成首次签到时间）、`AnalyticsAndExportTest`（到课率仅已结束真实记录且师生一致、进行中待签到不计缺勤、移除学生历史保留且新成员不虚构缺勤、结束看板按当场记录、Excel 未在班/当前在班/未在班不虚构缺勤、xlsx ZIP 结构与 XML 转义）、`AttendancePresentationTest`（教师明细/学生历史/实时看板 PENDING 展示且不落库、手工更正例外、结束报告归属、手工更正事务鉴权）、`AttendanceSecurityApiTest`（学生 GET 全班明细 403、匿名 401、非任课教师 403、任课教师 PUT 手工更正 200 且鉴权在 service 事务内）、`ProfileAndManagementApiTest`（会话鉴权 401/403、资料与班级数、旧密码核验、成员搜索/移除/改班名/重置班级码/入班开关/随机点名与空班）。
- Android：`FeatureStringsTest`（方案B状态/场次/请假/签到方式/班级数在中英文下的映射；中文/英文文案已按组拆分，避免单个构造器/复制方法超过 JVM 255 参数限制）。

### 方案B验收清单
1. 教师/学生登录后进入个人中心修改头像、姓名、学号/工号、专业、行政班级并保存；错误旧密码改密失败、正确旧密码成功；班级数正确。
2. 教师班级详情：改班名、重置班级码（旧码搜索/加入失败）、关闭自由入班后学生加入被拒、开启后可加入；成员搜索、移除后历史记录仍在、个人考勤详情可查；空班随机点名提示。
3. 发起 CODE 场次：教师看板显示口令，学生未输/输错口令失败、旧普通签到失败、正确口令成功；发起 QR 场次：教师二维码约 15 秒刷新，学生扫码成功后旧码/过期码失败；拒绝相机权限有提示。
4. 普通场次重复点击不改变首次结果且首次时间稳定；教师手工更正为请假/缺勤后学生再次签到被拒且 Android 显示红色提示（非绿色成功）；未结束未签到在明细/历史/看板/导出显示「待签到」且审批/更正前不落库；允许提前与迟到阈值按服务端时钟生效。
5. 实时看板约 3 秒刷新、倒计时与进度正常、可切换已签/未签、显示最新签到；切后台停止轮询/二维码刷新，返回前台恢复，结束后停止并展示按当场记录统计的本场报告；学生班级页可手动/回前台刷新获取新开场次及签到方式。
6. 学生提交请假（跨已结束场次及未来场次），教师同意后已有记录变请假（真实首次签到保留、未签到不生成首次签到时间）、新发起场次该生初始为请假，统计按请假统计且不计缺勤；驳回/撤销流程正常。
7. 学生对已结束且允许补签的异常记录提交补签申诉（进行中/不允许补签不可选），教师同意后记录更正为出勤且原始状态/处理人/意见/更正时间保留、`firstCheckInAt` 不伪造为审批时间；重复提交/重复审批/非任课教师审批被拒。
8. 教师导出单场 `.xlsx` 与日期范围班级汇总 `.xlsx`，文件可被 Excel 打开，姓名学号、各场状态、到课率正确，特殊字符姓名不破坏文件；Android 可保存/分享。
9. 教师统计切换近7天/近30天/自定义日期，环图/趋势/排行/预警与数据一致；学生个人统计与月历显示待签到且到课率按已结束场次与教师一致；移除档案学生/后加入学生的历史统计与导出不丢历史、不虚构缺勤。
10. 学生调用全班考勤明细接口返回 403；任课教师在 `open-in-view=false` 下手工更正各状态成功，非任课教师/学生/匿名被拒；中英文文案拆分后 Android 单测可正常加载。
11. 并发验收：同一学生对同一已结束异常场次并发提交 4 个补签只产生 1 条 PENDING，其余 409；对同一申诉并发审批只成功 1 次，其余 409；请假并发审批只成功 1 次；撤销与审批互斥（已撤销后审批 404/409、已审批后撤销 409）；补签审批不能覆盖已批准请假；审批人/意见/时间与考勤记录一致；Android 导出下载/写文件在 IO 线程且空文件提示失败，审批历史展示审批人及时间。
12. 回归原有注册、登录、普通一键签到、手工更正、退出/删除班级（含退班后重新入班，join_open 开启/关闭校验）、中英文切换与图标保持正常。
