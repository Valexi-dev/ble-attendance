# AGENTS.md

本文件适用于在本仓库中工作的所有 AI agent / 自动化脚本 / 构建流程。

## 硬性规则

**任何需要下载的依赖、包、缓存、构建产物，一律只能落在项目目录内，禁止写入全局目录或 C 盘（`%USERPROFILE%`、`~`、`/root`、系统临时目录等）。**

具体包括但不限于：

- Gradle 分发包、依赖缓存、wrapper 缓存
- Maven 本地仓库（`~/.m2`）
- npm / pnpm / yarn 缓存与 `node_modules`
- pip / conda 缓存与虚拟环境
- 其他包管理器的下载目录

## 统一缓存位置

项目内所有缓存统一放在仓库根目录的 `.cache/` 下（已被 `.gitignore` 忽略）：

```
.cache/
├── gradle/        # GRADLE_USER_HOME
├── maven-repo/    # Maven 本地仓库
├── npm/           # npm 缓存
└── pip/           # pip 缓存
```

## 各工具的具体做法

### Gradle（`App_Frontend/`）

设置 `GRADLE_USER_HOME` 指向项目内目录后再执行构建：

```powershell
# PowerShell
$env:GRADLE_USER_HOME = "$PWD\.cache\gradle"
.\gradlew.bat :app:assembleDebug
```

```bash
# bash
export GRADLE_USER_HOME="$PWD/.cache/gradle"
./gradlew :app:assembleDebug
```

### Maven（`Spring_Backend/ble-attendance-backend/`）

用 `-Dmaven.repo.local` 指定项目内的本地仓库：

```powershell
.\mvnw.cmd -Dmaven.repo.local="$PWD\..\..\.cache\maven-repo" spring-boot:run
```

```bash
./mvnw -Dmaven.repo.local="$PWD/../../.cache/maven-repo" spring-boot:run
```

### npm / pip

```bash
npm install --cache ./.cache/npm
pip install --cache-dir ./.cache/pip -r requirements.txt
```

### Android SDK / JDK

Android SDK 与 JDK 属于**预装环境**，只读取现有安装（`local.properties` 中的 `sdk.dir`、`JAVA_HOME`），不要重新下载、不要升级、不要改动全局安装位置。

### Docker

- 镜像与构建缓存由服务器上的 Docker daemon 管理，构建必须在服务器或本机 Docker 中完成，不要在项目目录内落 `docker save` 的镜像 tar 包。
- 构建镜像时使用的依赖下载发生在容器内的 `/root/.m2`，属于容器内文件系统，不要挂载到宿主机全局目录。

## 临时文件

- 临时脚本、日志、调试输出放在项目内 `.cache/tmp/`，任务结束后删除。
- 不要使用 `%TEMP%`、`/tmp` 存放需要长期保留的中间产物。

## 提交前自检

1. `git status` 中不出现 `.cache/`、`build/`、`target/`、`local.properties`、`.env` 等本地产物。
2. 没有新增指向 C 盘或用户主目录的绝对路径配置。
3. 若确实需要例外（例如系统已安装且无法迁移的 SDK），必须在提交说明中写清原因。
