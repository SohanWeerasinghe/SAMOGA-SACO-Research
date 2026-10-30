# ── Stage 1: Build ───────────────────────────────────────────────────────────
FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /build

# Copy pom first so dependency layer caches independently of source changes
COPY backend/pom.xml .
RUN mvn dependency:go-offline -q

# Copy SAMOGA core jar into libs/
# In CI: `docker build --build-arg SAMOGA_JAR=path/to/jar .`
ARG SAMOGA_JAR=backend/libs/samoga-framework-1.0.0.jar
COPY ${SAMOGA_JAR} libs/samoga-framework-1.0.0.jar

# Copy source and build
COPY backend/src ./src
RUN mvn clean package -DskipTests -q

# ── Stage 2: Runtime ─────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jre-alpine

WORKDIR /app

# Non-root user for security
RUN addgroup -S saco && adduser -S saco -G saco
USER saco

COPY --from=build /build/target/saco-control-plane-1.0.0.jar app.jar
COPY --from=build /build/target/libs/ libs/

EXPOSE 8080

ENV JAVA_OPTS="-Xmx2g -Xms512m"
ENV SPRING_PROFILES_ACTIVE=production

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
