FROM node:22-alpine AS frontend
WORKDIR /frontend
COPY package.json package-lock.json ./
RUN npm ci
RUN mkdir -p /output/keycloak \
    && cp node_modules/keycloak-js/lib/keycloak.js \
       node_modules/keycloak-js/lib/deprecations.js \
       node_modules/keycloak-js/LICENSE.txt /output/keycloak/

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src src
COPY --from=frontend /output/keycloak src/main/resources/static/keycloak
RUN mvn -B package -DskipTests

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache wget
COPY --from=build /app/target/app.jar /app.jar
USER 1000
ENTRYPOINT ["java","-jar","/app.jar"]
