# syntax=docker/dockerfile:1
# OpsPilot backend image (D-048). Build from the backend folder:
#   docker build -t opspilot-backend:local backend
#
# Stage 1 builds the jar with the Maven wrapper; stage 2 is a small JRE image that only runs it.
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace
# Copy only the build files first: this layer (downloaded dependencies) is cached until pom.xml changes
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline
COPY src/ src/
# Tests run in CI against a real PostgreSQL (Testcontainers); the image build only packages
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests \
 && java -Djarmode=tools -jar target/opspilot-backend-*.jar extract --layers --launcher --destination /extracted

FROM eclipse-temurin:21-jre-alpine
# never run as root inside the container
RUN addgroup -S opspilot && adduser -S -G opspilot opspilot \
 && mkdir -p /data/uploads && chown -R opspilot:opspilot /data
WORKDIR /app
# layers ordered from "changes rarely" to "changes every commit", so a code change re-uploads only the last layer
COPY --from=build --chown=opspilot:opspilot /extracted/dependencies/ ./
COPY --from=build --chown=opspilot:opspilot /extracted/spring-boot-loader/ ./
COPY --from=build --chown=opspilot:opspilot /extracted/snapshot-dependencies/ ./
COPY --from=build --chown=opspilot:opspilot /extracted/application/ ./
# turns a platform DATABASE_URL / PORT into what Spring expects, then starts the app (see the script)
COPY --chmod=755 docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
USER opspilot
ENV SPRING_PROFILES_ACTIVE=prod \
    OPSPILOT_STORAGE_DIR=/data/uploads \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
# 8080 = API (behind the load balancer), 8081 = actuator/metrics (internal only)
EXPOSE 8080 8081
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=3 \
  CMD wget -qO- http://127.0.0.1:${SERVER_PORT:-${PORT:-8080}}/livez >/dev/null || exit 1
ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
