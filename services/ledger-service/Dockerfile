FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache wget
COPY --from=build /app/target/app.jar /app.jar
USER 1000
ENTRYPOINT ["java","-jar","/app.jar"]
