FROM maven:3.9-eclipse-temurin-21 AS builder

WORKDIR /build
COPY . .
WORKDIR /build/backend

RUN mvn -B -DskipTests clean install
RUN mvn -B -pl bootstrap dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=/build/deps

FROM eclipse-temurin:21-jre

RUN groupadd --system atlas \
 && useradd --system --gid atlas --home-dir /app --no-create-home --shell /usr/sbin/nologin atlas \
 && mkdir -p /var/lib/atlas/storage \
 && chown -R atlas:atlas /var/lib/atlas

WORKDIR /app
COPY --from=builder /build/backend/bootstrap/target/atlas-ecm-bootstrap-*.jar /app/app.jar
COPY --from=builder /build/deps /app/deps

ENV ATLAS_STORAGE_PATH=/var/lib/atlas/storage
EXPOSE 8080
VOLUME /var/lib/atlas/storage
USER atlas:atlas

ENTRYPOINT ["java", "-cp", "/app/app.jar:/app/deps/*", "br.com.fusionlf.ecm.AtlasEcmApplication"]
