# --- Stage 1: Build Spring Boot JAR with Java 21 ---
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app

COPY pom.xml mvnw ./
COPY .mvn .mvn
RUN chmod +x mvnw
RUN ./mvnw -B dependency:go-offline

COPY src src
RUN ./mvnw -B clean package -DskipTests

# --- Stage 2: Minimal JRE runtime (non-root user) ---
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S cryohrm && adduser -S cryohrm -G cryohrm
COPY --from=build /app/target/*.jar app.jar
RUN chown cryohrm:cryohrm app.jar
USER cryohrm

EXPOSE 8080
ENV PORT=8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0"

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
  CMD wget -qO- "http://localhost:${PORT}/api/health" | grep -q '"UP"' || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
