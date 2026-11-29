# Single-service image: React frontend + Spring Boot API on one URL (Render / Railway / Cloud Run / Fly.io).

# ---- 1. build the frontend ----
FROM node:20-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
# No VITE_API_URL: the SPA calls the API on its own origin.
RUN npm run build

# ---- 2. build the backend with the frontend bundled as static files ----
FROM maven:3.9-eclipse-temurin-17 AS api
WORKDIR /app
COPY backend/pom.xml .
RUN mvn -B -q dependency:go-offline
COPY backend/src ./src
COPY --from=web /web/dist ./src/main/resources/static
RUN mvn -B -q -DskipTests package

# ---- 3. run ----
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system --uid 1001 offertrust
COPY --from=api /app/target/offertrust.jar app.jar
USER offertrust
# The platform injects PORT. Configure DATABASE_URL, JWT_SECRET, ADAPTION_AI_API_KEY (and optionally GEMINI_API_KEY).
ENV PORT=8080 JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Xss512k"
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
