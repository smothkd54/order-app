# syntax=docker/dockerfile:1
# Lab 10: multi-stage build.
#   build   - Gradle 8 + JDK 17 produce build/libs/app.jar (the Shadow fat JAR).
#   runtime - Eclipse Temurin 17 JRE only; no compiler, no Gradle, no sources.
FROM gradle:8-jdk17 AS build

WORKDIR /app

# .dockerignore keeps build/, logs/, .git/ and other local artifacts out of the context.
COPY . .
# BuildKit cache: downloaded Gradle dependencies survive source-only rebuilds.
RUN --mount=type=cache,target=/root/.gradle gradle shadowJar --no-daemon --console=plain

FROM eclipse-temurin:17-jre

# curl backs the HEALTHCHECK below and the Lab 10 curl verification.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# The Shadow JAR is self-contained: Ktor, Exposed, HikariCP, PostgreSQL driver,
# Logback JSON encoder and Micrometer are all inside app.jar.
COPY --from=build /app/build/libs/app.jar app.jar

EXPOSE 8080

HEALTHCHECK --interval=10s --timeout=3s --start-period=15s --retries=5 \
    CMD curl -fsS http://localhost:8080/health || exit 1

# Exec form: java becomes PID 1 in the container and receives SIGTERM directly.
ENTRYPOINT ["java", "-jar", "app.jar"]
