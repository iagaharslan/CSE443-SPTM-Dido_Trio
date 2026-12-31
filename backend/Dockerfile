# NFR-24: backend delivered as a container image
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -Dmaven.test.skip=true

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S sptm && adduser -S sptm -G sptm
COPY --from=build /app/target/sptm-backend-*.jar app.jar
USER sptm
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
