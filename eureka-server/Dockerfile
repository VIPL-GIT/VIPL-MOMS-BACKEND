# Build first: ./mvnw -pl services/eureka-server -am package -DskipTests
FROM eclipse-temurin:17-jre
RUN groupadd --system moms && useradd --system --gid moms --no-create-home moms
WORKDIR /app
COPY target/eureka-server-0.1.0-SNAPSHOT.jar app.jar
USER moms
# UTC everywhere (PostgreSQL 16+ rejects the legacy "Asia/Calcutta" JVM zone name). Memory follows the container limit.
ENV TZ=UTC \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC"
EXPOSE 8761
HEALTHCHECK --interval=15s --timeout=5s --start-period=120s --retries=6 \
  CMD curl -fsS http://localhost:8761/ > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
