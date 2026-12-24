# Stage 1: Build with Maven and JDK 22, then extract flat jars to eliminate fat-jar overhead
FROM maven:3.9-eclipse-temurin-22 AS build
WORKDIR /workspace

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests \
    && java -Djarmode=tools -jar /workspace/target/krikbuzzlive-backend-1.0.0.jar extract --destination /workspace/extracted

# Stage 2: Minimal Alpine Java 22 JRE (musl libc, non-root user, hard-capped for 512 MiB)
FROM eclipse-temurin:22-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup -h /app

COPY --from=build --chown=appuser:appgroup /workspace/extracted/ /app/

USER appuser

# Explicit heap & native caps (do NOT rely on MaxRAMPercentage in case cgroup reports host RAM).
# Measured locally with NMT: ~227 MiB committed, ~257 MiB OS working set under these flags.
ENV PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xms48m -Xmx160m -XX:MinHeapFreeRatio=15 -XX:MaxHeapFreeRatio=30 -XX:MaxMetaspaceSize=112m -XX:CompressedClassSpaceSize=24m -XX:ReservedCodeCacheSize=24m -XX:MaxDirectMemorySize=16m -Xss256k -XX:+ExitOnOutOfMemoryError -XshowSettings:vm"

EXPOSE 8080

# Print container memory limits once at boot, then exec JVM so Render sees exact memory & signals
ENTRYPOINT ["sh", "-c", "echo \"[mem] cgroup_v2=$(cat /sys/fs/cgroup/memory.max 2>/dev/null || echo n/a) cgroup_v1=$(cat /sys/fs/cgroup/memory/memory.limit_in_bytes 2>/dev/null || echo n/a)\"; free -m 2>/dev/null || true; exec java ${JAVA_OPTS:-} -Dserver.port=${PORT} -jar /app/krikbuzzlive-backend-1.0.0.jar"]
