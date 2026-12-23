# Builds two images: "backend" for docker-compose.yml, and "online", which also
# holds the console and is what a hosting service such as Render runs.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY backend/pom.xml .
COPY backend/libs ./libs
COPY backend/src ./src
RUN mvn package -DskipTests -q

FROM node:20-alpine AS console
WORKDIR /console
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/index.html frontend/vite.config.js ./
COPY frontend/src ./src
RUN npm run build

FROM eclipse-temurin:17-jre AS backend
WORKDIR /app
RUN useradd --system saco
USER saco
COPY --from=build /build/target/saco-control-plane-1.0.0.jar app.jar
EXPOSE 8080
ENV JAVA_OPTS="-Xmx2g"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

# The online version starts from unpacked jars, which a small server reads faster.
FROM build AS unpacked
RUN mkdir -p app/lib && cd app && jar xf ../target/saco-control-plane-1.0.0.jar \
    && mv BOOT-INF/lib/* lib/ && jar cf app.jar -C BOOT-INF/classes . \
    && rm -r BOOT-INF META-INF org

# One address for the console and the backend, on a small public server.
FROM eclipse-temurin:17-jre AS online
WORKDIR /app
RUN useradd --system saco
COPY --from=unpacked /build/app ./
COPY --from=console /console/dist ./console
ENV JAVA_OPTS="-XX:MaxRAMPercentage=50 -XX:+UseSerialGC -XX:TieredStopAtLevel=1" \
    SACO_ONLINE=true \
    SPRING_WEB_RESOURCES_STATIC_LOCATIONS=file:/app/console/
# Starts the backend once and keeps the loaded classes, which nearly halves the start time.
RUN java $JAVA_OPTS -XX:ArchiveClassesAtExit=classes.jsa -Dspring.context.exit=onRefresh \
    -Xlog:cds=off -Xlog:cds+dynamic=off -cp "app.jar:lib/*" com.saco.SacoApplication
USER saco
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -XX:SharedArchiveFile=classes.jsa -cp 'app.jar:lib/*' com.saco.SacoApplication --server.port=${PORT:-8080}"]
