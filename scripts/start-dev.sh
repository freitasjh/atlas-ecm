#!/usr/bin/env bash
# Usa o PostgreSQL compartilhado e sobe backend e frontend para desenvolvimento local.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="/opt/programas/docker/postgresql/docker-compose.yml"
DB_PORT=55432
PG_CONTAINER="shared-postgres-dev"
PG_ISREADY=(docker exec "$PG_CONTAINER" pg_isready -U atlas_ecm -d atlas_ecm)
LOG_DIR=""
PID_FILE="${TMPDIR:-/tmp}/opencode/atlas-ecm-start-dev.pids"
BACKEND_PID=""
FRONTEND_PID=""

informar() { echo "==> $*"; }
falhar() { echo "Erro: $*" >&2; exit 1; }
porta_aberta() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }

verificar_bash() {
  local maior="${BASH_VERSINFO[0]:-0}" menor="${BASH_VERSINFO[1]:-0}"
  if (( maior < 5 || (maior == 5 && menor < 1) )); then
    falhar "Bash >= 5.1 necessário para wait -n com PIDs (encontrado ${BASH_VERSION:-desconhecido})."
  fi
}

verificar_comandos() {
  local comando
  for comando in curl setsid mktemp; do
    command -v "$comando" >/dev/null 2>&1 || falhar "Comando obrigatório não encontrado: $comando."
  done
}

java_versao() {
  local bin="java"
  [[ -n "${JAVA_HOME:-}" ]] && bin="$JAVA_HOME/bin/java"
  command -v "$bin" >/dev/null 2>&1 || return 1
  "$bin" -version 2>&1 | head -n 1
}

java_eh_21() {
  local versao
  versao="$(java_versao 2>/dev/null)" || return 1
  [[ "$versao" == *'"21.'* ]]
}

verificar_java() {
  if ! java_eh_21 && [[ -f "$HOME/.sdkman/bin/sdkman-init.sh" ]]; then
    set +u
    # shellcheck source=/dev/null
    source "$HOME/.sdkman/bin/sdkman-init.sh"
    sdk env >/dev/null 2>&1 || true
    set -u
  fi
  java_eh_21 || falhar "JDK 21 não encontrado: defina JAVA_HOME ou use SDKMAN! (sdk env)."
  [[ -n "${JAVA_HOME:-}" ]] && export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
  informar "JDK 21 confirmado ($(java_versao))."
}

verificar_docker() {
  command -v docker >/dev/null 2>&1 || falhar "Docker não encontrado; necessário para o PostgreSQL compartilhado."
  docker info >/dev/null 2>&1 || falhar "Docker não está ativo; não foi possível acessar o PostgreSQL compartilhado."
}

verificar_node() {
  command -v node >/dev/null 2>&1 || falhar "Node.js não encontrado no PATH."
  command -v npm >/dev/null 2>&1 || falhar "npm não encontrado no PATH."
}

verificar_portas() {
  local porta
  for porta in 8080 5173; do
    if porta_aberta "$porta"; then
      falhar "Porta $porta já está em uso; encerre o processo antes de continuar."
    fi
  done
}

postgres_pronto() {
  [[ "$(docker inspect -f '{{.State.Health.Status}}' "$PG_CONTAINER" 2>/dev/null)" == "healthy" ]] || return 1
  "${PG_ISREADY[@]}" >/dev/null 2>&1 || return 1
  porta_aberta "$DB_PORT"
}
backend_pronto() {
  local corpo
  corpo="$(curl -fsS http://localhost:8080/actuator/health 2>/dev/null || true)"
  [[ "$corpo" == *'"status":"UP"'* ]]
}
frontend_pronto() { curl -fsS http://localhost:5173 >/dev/null 2>&1; }

esperar() {
  local descricao="$1" limite="$2" verificacao="$3"
  local fim=$((SECONDS + limite))
  until "$verificacao"; do
    if (( SECONDS >= fim )); then
      falhar "Tempo esgotado aguardando $descricao. Logs em $LOG_DIR."
    fi
    sleep 2
  done
  informar "$descricao disponível."
}

verificar_postgres() {
  [[ -f "$COMPOSE_FILE" ]] || falhar "Compose compartilhado não encontrado: $COMPOSE_FILE"
  docker inspect "$PG_CONTAINER" >/dev/null 2>&1 || falhar "Container $PG_CONTAINER não encontrado; suba-o com: docker compose -f $COMPOSE_FILE up -d"
  esperar "PostgreSQL compartilhado (container healthy, porta $DB_PORT)" 120 postgres_pronto
}

preparar_frontend() {
  if [[ ! -d frontend/node_modules ]]; then
    informar "Instalando dependências do frontend (node_modules ausente)..."
    (cd frontend && npm ci)
  fi
}

iniciar_backend() {
  informar "Iniciando backend (./mvnw spring-boot:run -pl bootstrap)..."
  (
    cd backend
    exec setsid ./mvnw spring-boot:run -pl bootstrap
  ) >"$LOG_DIR/backend.log" 2>&1 &
  BACKEND_PID=$!
}

iniciar_frontend() {
  informar "Iniciando frontend (npm run dev)..."
  (cd frontend && exec setsid npm run dev) >"$LOG_DIR/frontend.log" 2>&1 &
  FRONTEND_PID=$!
}

gravar_pids() {
  local tmp
  mkdir -p "$(dirname "$PID_FILE")"
  tmp="$(mktemp "${PID_FILE}.XXXXXX")"
  printf 'backend %s %s\nfrontend %s %s\n' \
    "$BACKEND_PID" "$BACKEND_PID" "$FRONTEND_PID" "$FRONTEND_PID" > "$tmp"
  mv -f "$tmp" "$PID_FILE"
}

parar_grupo() {
  local pid="$1" tentativa=0
  [[ -n "$pid" ]] || return 0
  kill -TERM -- "-$pid" 2>/dev/null || true
  while kill -0 "$pid" 2>/dev/null && (( tentativa < 25 )); do
    sleep 0.2
    tentativa=$((tentativa + 1))
  done
  kill -0 "$pid" 2>/dev/null && kill -KILL -- "-$pid" 2>/dev/null || true
  wait "$pid" 2>/dev/null || true
}

limpeza() {
  local status=$?
  trap - EXIT INT TERM
  if [[ -n "$FRONTEND_PID" || -n "$BACKEND_PID" ]]; then
    informar "Encerrando processos iniciados por este script..."
  fi
  parar_grupo "$FRONTEND_PID"
  parar_grupo "$BACKEND_PID"
  rm -f "$PID_FILE"
  exit "$status"
}
trap limpeza EXIT INT TERM

parar() {
  if [[ ! -f "$PID_FILE" ]]; then
    informar "nenhum processo registrado ($PID_FILE não existe)."
    return 0
  fi

  local papel pid pgid cmdline pgid_atual porta ocupadas=""
  local -a pids=() grupos=()
  while read -r papel pid pgid _; do
    [[ "$papel" == "backend" || "$papel" == "frontend" ]] || continue
    [[ "$pid" =~ ^[0-9]+$ && "$pgid" =~ ^[0-9]+$ ]] || continue
    [[ -r "/proc/$pid/cmdline" ]] || continue
    cmdline="$(tr '\0' ' ' < "/proc/$pid/cmdline" 2>/dev/null || true)"
    if [[ "$papel" == "backend" ]]; then
      [[ "$cmdline" == *"spring-boot:run"* || "$cmdline" == *"AtlasEcmApplication"* ]] || continue
    else
      [[ "$cmdline" == *"vite"* ]] || continue
    fi
    # setsid garante PID == PGID; grupo alheio nunca é alvo.
    [[ "$pid" == "$pgid" ]] || continue
    pgid_atual="$(sed 's/^.*) //' "/proc/$pid/stat" 2>/dev/null | awk '{print $3}' || true)"
    [[ "$pgid_atual" == "$pid" ]] || continue
    pids+=("$pid")
    grupos+=("$pgid")
  done < "$PID_FILE"

  if (( ${#pids[@]} == 0 )); then
    informar "nenhum processo registrado ($PID_FILE vazio ou PIDs inválidos)."
    rm -f "$PID_FILE"
    return 0
  fi

  informar "Encerrando processos registrados: ${pids[*]} (grupos ${grupos[*]})."
  for pgid in "${grupos[@]}"; do
    kill -TERM -- "-$pgid" 2>/dev/null || true
  done

  local tentativa=0 vivo
  while (( tentativa < 25 )); do
    vivo=0
    for pid in "${pids[@]}"; do
      if kill -0 "$pid" 2>/dev/null; then vivo=1; fi
    done
    (( vivo == 0 )) && break
    sleep 0.2
    tentativa=$((tentativa + 1))
  done

  local i
  for i in "${!grupos[@]}"; do
    pid="${pids[$i]}"
    if kill -0 "$pid" 2>/dev/null; then
      informar "PID $pid não respondeu ao TERM; escalando KILL no grupo ${grupos[$i]}."
      kill -KILL -- "-${grupos[$i]}" 2>/dev/null || true
    fi
  done
  rm -f "$PID_FILE"

  for porta in 8080 5173; do
    if porta_aberta "$porta"; then ocupadas+=" $porta"; fi
  done
  if [[ -n "$ocupadas" ]]; then
    informar "Portas ainda em uso:$ocupadas (processos alheios não foram tocados)."
  else
    informar "Portas 8080 e 5173 livres."
  fi
}

principal() {
  cd "$ROOT_DIR"
  verificar_bash
  verificar_comandos
  LOG_DIR="$(mktemp -d "${TMPDIR:-/tmp}/atlas-ecm-start-dev.XXXXXX")"
  verificar_docker
  verificar_java
  verificar_node
  verificar_portas
  verificar_postgres
  preparar_frontend
  iniciar_backend
  iniciar_frontend
  gravar_pids
  esperar "Backend (/actuator/health)" 300 backend_pronto
  esperar "Frontend (http://localhost:5173)" 120 frontend_pronto
  informar "Atlas ECM pronto: frontend em http://localhost:5173, backend em http://localhost:8080."
  informar "Logs em $LOG_DIR. Pressione Ctrl+C para encerrar."
  wait -n "$BACKEND_PID" "$FRONTEND_PID" || true
  falhar "Um dos processos encerrou; consulte os logs em $LOG_DIR."
}

case "${1:-}" in
  stop) parar; exit 0 ;;
  "") ;;
  *) falhar "Uso: $0 [stop]" ;;
esac

principal "$@"
