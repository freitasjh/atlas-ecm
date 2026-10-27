#!/usr/bin/env bash
# l1-stage-b-default :: H3 boot helper (backend :8080)
#
# Usage: boot-backend.sh [stage]      stage = A | B | unset(default B)
#
# Boots the REAL AtlasEcmApplication of THIS project on :8080 against the disposable
# PostgreSQL database `atlas_l1qa` on :5433 (docker container `postgres`).
#
# Why the explicit jars: `dependencies/pom.xml` declares `spring-boot-starter-tomcat`
# as `provided` and NO module re-declares it, so the resolved RUNTIME classpath carries
# neither `spring-boot-web-server`/`spring-boot-tomcat` (the Boot server factory) nor
# `tomcat-embed-core`; Spring Boot then starts as a NON-web application and exits
# silently (measured in prior cycles of this repo). The jars below come from the exact
# versions already in the local repository (spring-boot-tomcat 4.1.1 == Boot version of
# this project; Tomcat 11.0.24 == the version the sibling embed-el resolves to) and
# change nothing about the application code under test. Same recipe already used by
# `.spec/bugs/acl-global-row-scope/harness/boot-harness.sh` and
# `.spec/backend/acl-root-admin-carrier-invariant/harness/h3-boot-harness.sh`.
#
# The ONLY behavioural knob of this cycle is ATLAS_ACL_L1_STAGE (ADR-001 §2-a/§2-e):
# unset => default B (application.properties:26); "A" => restrictive stage (rollback).
set -uo pipefail

STAGE="${1:-}"
BACKEND="/home/joao/fusionlf/wsProjeto/atlas-ecm/backend"
JAVA_HOME="/home/joao/.sdkman/candidates/java/21.0.8-zulu"
M2="/home/joao/.m2/repository"
LOG="/tmp/opencode/l1qa/backend-${STAGE:-default}.log"
CP_FILE="/tmp/opencode/l1qa/cp-${STAGE:-default}.txt"

mkdir -p /tmp/opencode/l1qa

( cd "$BACKEND" && JAVA_HOME="$JAVA_HOME" ./mvnw -q -pl bootstrap \
    dependency:build-classpath -Dmdep.outputFile="$CP_FILE" -DincludeScope=runtime ) || exit 1

EXTRA="$M2/org/springframework/boot/spring-boot-web-server/4.1.1/spring-boot-web-server-4.1.1.jar"
EXTRA="$EXTRA:$M2/org/springframework/boot/spring-boot-tomcat/4.1.1/spring-boot-tomcat-4.1.1.jar"
EXTRA="$EXTRA:$M2/org/apache/tomcat/embed/tomcat-embed-core/11.0.24/tomcat-embed-core-11.0.24.jar"
EXTRA="$EXTRA:$M2/org/apache/tomcat/embed/tomcat-embed-websocket/11.0.24/tomcat-embed-websocket-11.0.24.jar"
EXTRA="$EXTRA:$M2/ch/qos/logback/logback-classic/1.5.38/logback-classic-1.5.38.jar"
EXTRA="$EXTRA:$M2/ch/qos/logback/logback-core/1.5.38/logback-core-1.5.38.jar"
for jar in $(printf '%s' "$EXTRA" | tr ':' ' '); do
  [ -f "$jar" ] || { echo "FATAL: missing $jar"; exit 1; }
done

CP="$BACKEND/bootstrap/target/classes:$(cat "$CP_FILE"):$EXTRA"

cd "$BACKEND"
if [ -n "$STAGE" ]; then
  setsid nohup env \
    ATLAS_ACL_L1_STAGE="$STAGE" \
    SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:5433/atlas_l1qa" \
    SPRING_DATASOURCE_USERNAME=postgres \
    SPRING_DATASOURCE_PASSWORD=postgres \
    "$JAVA_HOME/bin/java" -cp "$CP" br.com.fusionlf.ecm.AtlasEcmApplication \
    --server.port=8080 --spring.main.web-application-type=servlet \
    > "$LOG" 2>&1 < /dev/null &
else
  setsid nohup env \
    SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:5433/atlas_l1qa" \
    SPRING_DATASOURCE_USERNAME=postgres \
    SPRING_DATASOURCE_PASSWORD=postgres \
    "$JAVA_HOME/bin/java" -cp "$CP" br.com.fusionlf.ecm.AtlasEcmApplication \
    --server.port=8080 --spring.main.web-application-type=servlet \
    > "$LOG" 2>&1 < /dev/null &
fi

for i in $(seq 1 90); do
  code=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8080/actuator/health 2>/dev/null)
  if [ "$code" = "200" ]; then
    echo "backend UP on :8080 after ${i}s (health 200) stage=${STAGE:-default(B)} pid=$(lsof -nP -iTCP:8080 -sTCP:LISTEN -t)"
    exit 0
  fi
  sleep 1
done
echo "backend did NOT come up; last 30 log lines:"
tail -30 "$LOG"
exit 1
