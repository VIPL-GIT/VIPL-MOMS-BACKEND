# Build first: ./mvnw -pl services/auth-service -am package -DskipTests
FROM eclipse-temurin:17-jre
RUN groupadd --system moms && useradd --system --gid moms --no-create-home moms
# Sign-in key folder (6 Dec 2026): user tokens are signed with an RSA key kept here (a volume, see docker-compose.yml),
# so restarts keep everyone signed in and several auth-service instances share one key.
RUN mkdir -p /var/lib/moms/keys && chown -R moms:moms /var/lib/moms && chmod 700 /var/lib/moms/keys
WORKDIR /app
COPY target/auth-service-0.1.0-SNAPSHOT.jar app.jar
USER moms
# UTC everywhere (PostgreSQL 16+ rejects the legacy "Asia/Calcutta" JVM zone name). Memory follows the container limit.
ENV TZ=UTC \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC"
EXPOSE 8081
HEALTHCHECK --interval=15s --timeout=5s --start-period=120s --retries=6 \
  CMD curl -fsS http://localhost:8081/actuator/health > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
