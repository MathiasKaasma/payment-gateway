# Build stage, so the jar builds the same on any machine
FROM gradle:8.2.1-jdk17 AS build
WORKDIR /app
COPY build.gradle settings.gradle ./
RUN gradle dependencies --no-daemon > /dev/null
COPY src src
RUN gradle bootJar --no-daemon -x test

# Run stage, only what is needed to run the jar, as a non-root user
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system app
COPY --from=build /app/build/libs/*.jar app.jar
USER app
EXPOSE 8090
ENTRYPOINT ["java", "-jar", "app.jar"]
