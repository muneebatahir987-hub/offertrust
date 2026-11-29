# ---- build ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# ---- run ----
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system --uid 1001 offertrust
COPY --from=build /app/target/offertrust.jar app.jar
USER offertrust
# Render / Railway / Fly.io inject PORT; the app reads DATABASE_URL (or SPRING_DATASOURCE_*), JWT_SECRET,
# CORS_ALLOWED_ORIGINS, ADAPTION_AI_API_KEY / ADAPTION_AI_URL / ADAPTION_AI_MODEL and GEMINI_API_KEY.
ENV PORT=8080 JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC"
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
