# syntax=docker/dockerfile:1

# One Dockerfile for every service. Compose passes two build arguments:
#   SERVICE = the Maven module to build (e.g. order-service)
#   PORT    = the port it listens on (used by EXPOSE and the health check)

# ================= Stage 1: build =================
FROM maven:3.9-eclipse-temurin-21 AS BUILD
ARG SERVICE
WORKDIR /workspace

COPY . .

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl ${SERVICE} -am package -DskipTests

# Split the jars into layers. The jar is renamed first, so every service extracts
# to the same layout.

RUN cp ${SERVICE}/target/${SERVICE}.jar application.jar \
    && java -Djarmode=tools -jar application.jar extract --layers --destination /extracted

# ================= Stage 2: run ================= \
FROM eclipse-temurin:21-jre-alpine
ARG PORT
WORKDIR /app

RUN addgroup -S app && adduser -S app -G app

COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./

USER app

ENV SERVER_PORT=${PORT}
EXPOSE ${PORT}

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=3 \
  CMD wget -qO- http://localhost:${SERVER_PORT}/actuator/health/readiness || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar application.jar"]