# Builds the SACO backend. The console runs in its own container, see docker-compose.yml.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY backend/pom.xml .
COPY backend/libs ./libs
COPY backend/src ./src
RUN mvn package -DskipTests -q

FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system saco
USER saco
COPY --from=build /build/target/saco-control-plane-1.0.0.jar app.jar
EXPOSE 8080
ENV JAVA_OPTS="-Xmx2g"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
