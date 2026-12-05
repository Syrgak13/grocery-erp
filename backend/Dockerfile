# Многоэтапная сборка backend (DEPLOYMENT_ARCHITECTURE §2).
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# Maven Central иногда отказывает раннерам CI на первом запросе — до 5 попыток с паузой
RUN for i in 1 2 3 4 5; do ./mvnw -B -q dependency:go-offline && exit 0; echo "попытка $i не удалась"; sleep $((i * 10)); done; exit 1
COPY src/ src/
RUN ./mvnw -B -q package -DskipTests && \
    java -Djarmode=tools -jar target/grocery-erp.jar extract --layers --launcher --destination /extracted

FROM eclipse-temurin:25-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
USER app
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-Xms256m -Xmx1g -XX:+UseG1GC -Duser.timezone=UTC -Djava.io.tmpdir=/tmp"
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=5 \
  CMD curl -fsS http://localhost:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
