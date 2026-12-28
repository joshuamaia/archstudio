# syntax=docker/dockerfile:1
FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /src
# Optional corporate or antivirus certificates, trusted only while building. See infrastructure/docker/certs/README.md.
COPY --from=certs / /certs/
RUN for c in /certs/*.crt; do [ -f "$c" ] && keytool -importcert -noprompt -cacerts -storepass changeit -alias "$(basename "$c")" -file "$c"; done; true
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY src src
RUN --mount=type=cache,target=/root/.m2 sh mvnw -B -q -DskipTests package \
 && java -Djarmode=tools -jar target/archstudio.jar extract --layers --launcher --destination /layers

FROM eclipse-temurin:25-jre-alpine
# Security fixes published after the base image. The extra certificates only serve this download.
RUN --mount=type=bind,from=certs,target=/certs cp /etc/ssl/certs/ca-certificates.crt /tmp/ca.crt \
 && { cat /certs/*.crt >> /etc/ssl/certs/ca-certificates.crt 2>/dev/null || true; } \
 && apk upgrade --no-cache \
 && cat /tmp/ca.crt > /etc/ssl/certs/ca-certificates.crt && rm /tmp/ca.crt
RUN addgroup -S app && adduser -S -G app app
WORKDIR /app
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
USER app
ENV JAVA_TOOL_OPTIONS="-Xms128m -Xmx768m -XX:+UseSerialGC -XX:MaxMetaspaceSize=256m -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --start-interval=2s --retries=5 \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
