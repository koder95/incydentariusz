# syntax=docker/dockerfile:1

# --- Etap 1: build (Maven + Tailwind przez frontend-maven-plugin) ---
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY . .
RUN chmod +x mvnw
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -pl incydentariusz-starter -am package -DskipTests -Dspotless.check.skip=true \
 && java -Djarmode=tools -jar incydentariusz-starter/target/incydentariusz.jar \
        extract --layers --launcher --destination /workspace/extracted

# --- Etap 2: runtime ---
FROM eclipse-temurin:21-jre
# Stałe numery, żeby dało się nadać prawa do katalogu podpiętego z hosta.
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid app --home /app --no-create-home app \
 && install -d -o app -g app -m 0750 /data/attachments
WORKDIR /app
COPY --from=build --chown=app:app /workspace/extracted/dependencies/ ./
COPY --from=build --chown=app:app /workspace/extracted/spring-boot-loader/ ./
COPY --from=build --chown=app:app /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=app:app /workspace/extracted/application/ ./
USER app
EXPOSE 8080
VOLUME /data/attachments
ENV SPRING_PROFILES_ACTIVE=prod \
    INCYDENTARIUSZ_ATTACHMENTS_DIR=/data/attachments \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
