# 通用 Java 服务镜像：构建参数 MODULE 对应 services/ 下的模块目录。
# 构建上下文为仓库根，需先完成 `services/mvnw.cmd -B -DskipTests package`（Linux/macOS 用 ./mvnw）。
FROM eclipse-temurin:25-jre
ARG MODULE
WORKDIR /app
COPY services/${MODULE}/target/${MODULE}-0.1.0-SNAPSHOT.jar /app/service.jar
RUN mkdir -p /app/data && chown -R 10001:10001 /app
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/service.jar"]