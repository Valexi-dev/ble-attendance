# 构建阶段：用 Maven + JDK 21 打包 Spring Boot 应用
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# 使用阿里云 Maven 镜像，避免国内服务器拉依赖过慢
COPY settings.xml /root/.m2/settings.xml

# 先只拷贝 pom.xml 并下载依赖，利用 Docker 层缓存
COPY pom.xml .
RUN mvn -B -Dmaven.test.skip=true dependency:go-offline

COPY src ./src
RUN mvn -B -Dmaven.test.skip=true clean package

# 多阶段构建说明：build 阶段用 Maven 镜像编译打包（跳过测试、使用阿里云镜像加速）；运行阶段仅保留 JRE 与 app.jar，暴露 8080 端口。
# 运行阶段：只保留 JRE，镜像更小
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
