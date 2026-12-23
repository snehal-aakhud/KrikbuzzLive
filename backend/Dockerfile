# Stage 1: Build with Maven and JDK 22
FROM maven:3.9-eclipse-temurin-22 AS build
WORKDIR /workspace

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

# Stage 2: Minimal Java 22 runtime (non-root user, no hardcoded secrets)
FROM eclipse-temurin:22-jre AS runtime
WORKDIR /app

RUN groupadd --system appgroup && useradd --system --gid appgroup --home-dir /app appuser

COPY --from=build /workspace/target/krikbuzzlive-backend-1.0.0.jar /app/app.jar
RUN chown -R appuser:appgroup /app

USER appuser

ENV PORT=8080 \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"

EXPOSE 8080

# Configure your hosting platform health check against GET /api/health
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -Dserver.port=${PORT} -jar /app/app.jar"]
