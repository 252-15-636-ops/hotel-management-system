# Build the web application (Java 25, Maven) and run it on a small Java 25 runtime.
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app/target/hotel-web-1.0.0.jar app.jar
# Railway sets PORT automatically; the app reads it.
ENV PORT=8080
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
