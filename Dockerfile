# Multi-stage build for SentinelAI headless server + OpenCV + PostgreSQL JDBC
FROM maven:3.9-eclipse-temurin-25 AS builder

WORKDIR /build
COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

FROM eclipse-temurin:25-jre

RUN apt-get update && apt-get install -y --no-install-recommends \
    curl \
    libgomp1 \
    libstdc++6 \
    libgl1 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY --from=builder /build/target/sentinelai-1.0.0.jar /app/sentinelai.jar
COPY --from=builder /build/target/lib /app/lib
COPY docs /app/docs

ENV PORT=8080 \
    SENTINEL_WEB_ROOT=/app/docs \
    SENTINEL_DEMO_MODE=true \
    JAVA_TOOL_OPTIONS="-Djava.awt.headless=true"

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
    CMD curl -fsS http://localhost:8080/health || exit 1

ENTRYPOINT ["java", "-cp", "/app/sentinelai.jar:/app/lib/*", "sentinelai.SentinelServer"]
