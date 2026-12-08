# syntax=docker/dockerfile:1

# ---- Build: compila o jar com o Maven Wrapper (sem compilar/executar testes) ----
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q package -Dmaven.test.skip=true

# ---- Runtime: somente JRE + jar ----
FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system --no-create-home agenda
COPY --from=build /workspace/target/agenda-facil-*.jar app.jar
USER agenda
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
