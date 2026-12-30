FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY .mvn .mvn
COPY mvnw ./
RUN ./mvnw -B dependency:go-offline
COPY src src
RUN ./mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre
RUN groupadd --system bebone && useradd --system --gid bebone --home-dir /app bebone
WORKDIR /app
COPY --from=build /build/target/bebone-backend-*.jar /app/app.jar
USER bebone
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
