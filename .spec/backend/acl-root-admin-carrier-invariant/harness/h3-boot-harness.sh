#!/usr/bin/env bash
# SPEC B loop 2 :: H3 (A-1) :: boot the REAL AtlasEcmApplication on :8081 against a
# disposable PostgreSQL on :5434/atlas_specb.
#
# Same packaging workaround as .spec/bugs/acl-global-row-scope/harness/boot-harness.sh:
# `dependencies/pom.xml` declares `spring-boot-starter-tomcat` as `provided` and no module
# re-declares it, so the resolved RUNTIME classpath carries neither the Boot server factory
# nor tomcat-embed-core, and no SLF4J provider is declared. The jars below come from the exact
# versions already in the local repository and change nothing about the application code under
# test (reported as the P2 packaging finding; out of scope for this loop).
set -uo pipefail

BACKEND="/home/joao/fusionlf/wsProjeto/atlas-ecm/backend"
JAVA_HOME="/home/joao/.sdkman/candidates/java/21.0.8-zulu"
M2="/home/joao/.m2/repository"
LOG="/tmp/opencode/specb-boot.log"
CP_FILE="/tmp/opencode/specb-cp.txt"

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
setsid nohup env \
  SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:5434/atlas_specb" \
  SPRING_DATASOURCE_USERNAME=atlas \
  SPRING_DATASOURCE_PASSWORD=atlas \
  "$JAVA_HOME/bin/java" -cp "$CP" br.com.fusionlf.ecm.AtlasEcmApplication \
  --server.port=8081 --spring.main.web-application-type=servlet \
  > "$LOG" 2>&1 < /dev/null &

for i in $(seq 1 90); do
  code=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8081/actuator/health 2>/dev/null)
  if [ "$code" = "200" ]; then
    echo "backend UP on :8081 after ${i}s (health 200) pid=$(lsof -nP -iTCP:8081 -sTCP:LISTEN -t)"
    exit 0
  fi
  sleep 1
done
echo "backend did NOT come up; last 30 log lines:"
tail -30 "$LOG"
exit 1
