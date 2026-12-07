# ---------- Etapa 1: compilar ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---------- Etapa 2: ejecutar ----------
FROM eclipse-temurin:17-jre
WORKDIR /app
ENV TZ=America/Lima \
    JAVA_OPTS="-XX:MaxRAMPercentage=70"
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
# Render define la variable PORT; la aplicación la lee (server.port=${PORT:8080})
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
