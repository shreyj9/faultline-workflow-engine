FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -B clean package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 faultline
COPY --from=build /workspace/target/faultline-workflow-engine-0.1.0.jar app.jar
USER faultline
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
