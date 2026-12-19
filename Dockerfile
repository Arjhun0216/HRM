# ==============================================================================
# CryoHRM — Single Combined Docker Image (React Frontend + Spring Boot Backend)
# Build from repository root:  docker build -t cryohrm .
# ==============================================================================

# --- Stage 1: Build React + Vite frontend into static assets ---
FROM node:22-alpine AS frontend-build
WORKDIR /frontend

COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci

COPY frontend/ ./
# Same-origin /api because Spring Boot serves the frontend directly (zero CORS!)
ENV VITE_API_BASE_URL=/api
RUN npm run build

# --- Stage 2: Bundle frontend dist/ into Spring Boot JAR ---
FROM eclipse-temurin:21-jdk-alpine AS backend-build
WORKDIR /backend

COPY backend/pom.xml backend/mvnw ./
COPY backend/.mvn .mvn
RUN chmod +x mvnw
RUN ./mvnw -B dependency:go-offline

COPY backend/src src
COPY --from=frontend-build /frontend/dist src/main/resources/static
RUN ./mvnw -B clean package -DskipTests

# --- Stage 3: Minimal non-root Java 21 runtime ---
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S cryohrm && adduser -S cryohrm -G cryohrm
COPY --from=backend-build /backend/target/*.jar app.jar
RUN chown cryohrm:cryohrm app.jar
USER cryohrm

EXPOSE 8080
ENV PORT=8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0"

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
  CMD wget -qO- "http://localhost:${PORT}/api/health" | grep -q '"UP"' || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
