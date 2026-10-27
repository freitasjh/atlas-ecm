#!/usr/bin/env bash
# l1-stage-b-default :: H5 clean shutdown by PORT (never pkill -f).
#
# Usage: stop-by-port.sh 8080 [5173]
#
# Rules:
#   * only the LISTENER of the port is a candidate (`lsof -nP -iTCP:PORT -sTCP:LISTEN -t`);
#     sockets merely CONNECTED to the port (e.g. the harness Chrome) are NOT targets;
#   * the owner is confirmed with `ps -o pid,command` before any kill;
#   * a PID whose owner is not recognized as this project is DECLARED, never killed;
#   * `pkill -f` is forbidden (workflow-rules.md §5 H5.1) — it matches by command line and
#     already took down another project's stack in the past.
set -uo pipefail

for PORT in "$@"; do
  PIDS="$(lsof -nP -iTCP:"$PORT" -sTCP:LISTEN -t 2>/dev/null || true)"
  if [ -z "$PIDS" ]; then
    echo "PORT $PORT free (no listener)"
    continue
  fi
  KILLED=""
  for PID in $PIDS; do
    echo "--- owner of PID $PID listening on :$PORT ---"
    ps -o pid,command -p "$PID" | tail -n +2 | cut -c1-200
    CMD="$(ps -o command= -p "$PID" 2>/dev/null || true)"
    case "$CMD" in
      *atlas-ecm*|*AtlasEcmApplication*|*node*|*vite*)
        kill "$PID" 2>/dev/null && echo "killed PID $PID (this project)" && KILLED="$KILLED $PID"
        ;;
      *)
        echo "SKIPPED PID $PID — owner not recognized as this project; declared, not killed"
        ;;
    esac
  done
  sleep 2
  for PID in $KILLED; do
    if kill -0 "$PID" 2>/dev/null; then
      kill -9 "$PID" 2>/dev/null && echo "force-killed PID $PID"
    fi
  done
  sleep 1
  if lsof -nP -iTCP:"$PORT" -sTCP:LISTEN -t >/dev/null 2>&1; then
    echo "PORT $PORT STILL BUSY"
  else
    echo "PORT $PORT free"
  fi
done
