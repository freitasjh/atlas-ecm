#!/usr/bin/env bash
# acl-global-row-scope :: harness boot helper
#
# Boots the REAL AtlasEcmApplication of THIS project on :8081 against the disposable
# PostgreSQL on :5434/atlas_scope.
#
# Why the explicit jars: `dependencies/pom.xml` declares
# `spring-boot-starter-tomcat` as `provided` in dependencyManagement and NO module
# re-declares it, so the resolved RUNTIME classpath carries neither
# `spring-boot-web-server`, `spring-boot-tomcat` (the Spring Boot server factory) nor
# `tomcat-embed-core`.
# Spring Boot then starts as a non-web application and `main` returns silently
# (measured: "DestroyJavaVM" in the thread dump, nothing listening, no error logged).
# The jars below come from the exact versions already in the local repository
# (spring-boot-tomcat 4.1.1 == the Boot version of this project, Tomcat 11.0.24 ==
# the version the sibling embed-el resolves to) and change nothing about the
# application code under test. Reported as a packaging finding in the REPORT.
set -uo pipefail

MODE="${1:?usage: boot-harness.sh red|green}"
BACKEND="/home/joao/fusionlf/wsProjeto/atlas-ecm/backend"
JAVA_HOME="/home/joao/.sdkman/candidates/java/21.0.8-zulu"
M2="/home/joao/.m2/repository"
LOG="/tmp/opencode/boot-${MODE}.log"

CP_FILE="/tmp/opencode/cp-${MODE}.txt"
( cd "$BACKEND" && JAVA_HOME="$JAVA_HOME" ./mvnw -q -pl bootstrap \
    dependency:build-classpath -Dmdep.outputFile="$CP_FILE" -DincludeScope=runtime ) || exit 1

TOMCAT="$M2/org/springframework/boot/spring-boot-web-server/4.1.1/spring-boot-web-server-4.1.1.jar"
TOMCAT="$TOMCAT:$M2/org/springframework/boot/spring-boot-tomcat/4.1.1/spring-boot-tomcat-4.1.1.jar"
TOMCAT="$TOMCAT:$M2/org/apache/tomcat/embed/tomcat-embed-core/11.0.24/tomcat-embed-core-11.0.24.jar"
TOMCAT="$TOMCAT:$M2/org/apache/tomcat/embed/tomcat-embed-websocket/11.0.24/tomcat-embed-websocket-11.0.24.jar"
# No SLF4J provider is declared either, so the application logs NOTHING without these
# two jars (measured: "SLF4J(W): No SLF4J providers were found", every Spring line lost).
TOMCAT="$TOMCAT:$M2/ch/qos/logback/logback-classic/1.5.38/logback-classic-1.5.38.jar"
TOMCAT="$TOMCAT:$M2/ch/qos/logback/logback-core/1.5.38/logback-core-1.5.38.jar"
for jar in $(printf '%s' "$TOMCAT" | tr ':' ' '); do
  [ -f "$jar" ] || { echo "FATAL: missing $jar"; exit 1; }
done

CP="$BACKEND/bootstrap/target/classes:$(cat "$CP_FILE"):$TOMCAT"

cd "$BACKEND"
setsid nohup env \
  SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:5434/atlas_scope" \
  SPRING_DATASOURCE_USERNAME=atlas \
  SPRING_DATASOURCE_PASSWORD=atlas \
  "$JAVA_HOME/bin/java" -cp "$CP" br.com.fusionlf.ecm.AtlasEcmApplication --server.port=8081 --spring.main.web-application-type=servlet \
  > "$LOG" 2>&1 < /dev/null &

for i in $(seq 1 60); do
  code=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8081/actuator/health 2>/dev/null)
  if [ "$code" = "200" ]; then
    echo "backend UP on :8081 after ${i}s (health 200) pid=$(lsof -nP -iTCP:8081 -sTCP:LISTEN -t)"
    exit 0
  fi
  sleep 1
done
echo "backend did NOT come up; last 25 log lines:"
tail -25 "$LOG"
exit 1
