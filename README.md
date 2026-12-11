# BLE 蓝牙考勤系统

一套基于蓝牙低功耗（BLE）的课堂考勤系统，包含 Android 客户端与 Spring Boot / MySQL 后端。教师可以创建班级和考勤任务，学生加入班级后通过蓝牙完成签到核验。客户端支持中英文界面切换（默认中文）。

## 仓库结构

- `App_Frontend/` —— Android 客户端，使用 Kotlin + Jetpack Compose + Gradle 构建。
- `Spring_Backend/ble-attendance-backend/` —— Spring Boot REST 接口，数据存储使用 MySQL。
- `Spring_Backend/DemoFIlter/` —— 仓库中保留的另一个独立 Maven 工程。

## 环境要求

- Android Studio，Android SDK 36，兼容 Java 11 的 Android 工具链。
- Java 21，用于运行 Spring Boot 后端。
- MySQL 8 或兼容的 MySQL 服务。
- 支持蓝牙的实体 Android 设备或模拟器。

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

## 配置与安全

请勿提交密码、API Key、本地数据库配置、构建产物或与本机相关的 IDE 文件。后端数据库凭据通过环境变量（本地）或 `.env`（Docker）提供；与具体设备相关的 Android 接口地址修改，除非是要随版本发布的配置，否则建议保留在本地。

另外注意：后端启动时会自动创建 `teacher1@~teacher10@`、`student1@~student100@` 等测试账号（密码为 `password123`），且当前登录流程不含 Token 鉴权。如需公网长期开放，请先移除测试数据初始化逻辑并补充鉴权与 HTTPS。
