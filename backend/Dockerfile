# Stage 1: Build with Maven and JDK 22
FROM maven:3.9-eclipse-temurin-22 AS build
WORKDIR /workspace

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

# Stage 2: Minimal Java 22 runtime tuned for 512 MiB containers (non-root user, no hardcoded secrets)
FROM eclipse-temurin:22-jre AS runtime
WORKDIR /app

RUN groupadd --system appgroup && useradd --system --gid appgroup --home-dir /app appuser

COPY --from=build /workspace/target/krikbuzzlive-backend-1.0.0.jar /app/app.jar
RUN chown -R appuser:appgroup /app

USER appuser

# Single source of truth for JVM memory tuning via JAVA_TOOL_OPTIONS so platform
# overrides in Render work cleanly without being shadowed by command-line flags.
# - UseSerialGC: saves ~35-70 MiB native RSS vs G1GC on small single-vCPU containers
# - TieredStopAtLevel=1: C1-only cuts peak startup RAM and CodeCache footprint
# - MaxRAMPercentage=40.0: ~205 MiB max heap on 512 MiB (scales automatically on larger plans)
# - MALLOC_ARENA_MAX=2: curbs glibc native arena fragmentation
ENV PORT=8080 \
    MALLOC_ARENA_MAX=2 \
    JAVA_TOOL_OPTIONS="-XX:+UseContainerSupport -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:MaxRAMPercentage=40.0 -XX:InitialRAMPercentage=15.0 -XX:MinHeapFreeRatio=15 -XX:MaxHeapFreeRatio=30 -XX:MaxMetaspaceSize=120m -XX:CompressedClassSpaceSize=32m -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=32m -Xss384k -XX:+ExitOnOutOfMemoryError"

EXPOSE 8080

# Configure your hosting platform health check against GET /api/health
ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:-} -Dserver.port=${PORT} -jar /app/app.jar"]
