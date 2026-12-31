# d:\myproject\multi-agent-platform\Dockerfile
# 后端运行时镜像：只打包已构建的可执行胖 jar（上游 agent-platform/agentos 为 SNAPSHOT 本地构件，
# 干净机器无法在镜像内从 Maven 中央仓库解析，故构建 jar 必须在宿主机先完成，见 docs/deployment.md §4）。
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
RUN groupadd -r map && useradd -r -g map map
COPY target/multi-agent-platform-0.1.0-SNAPSHOT.jar app.jar
USER map
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
