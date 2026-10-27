#!/usr/bin/env bash
# l1-stage-b-default :: H3 API-level proof of the value flow of the wave.
#
# Usage: member-flow-api.sh <label> [outdir]
#
# Proves, with a REAL COMPANY_MEMBER token, the two writes of the wave:
#   (a) POST /internal/folders  (parentId = null -> tenant ROOT)  -> 201 under B, 403 under A
#   (b) POST /internal/documents (multipart, into the folder the member just created) -> 201 under B
#
# The script NEVER edits product code and NEVER hardcodes a status as truth: every status
# is the HTTP code returned by the running backend, echoed in the summary table.
set -uo pipefail

LABEL="${1:?usage: member-flow-api.sh <label> [outdir]}"
OUTDIR="${2:-/tmp/opencode/l1qa}"
BASE="${BASE:-http://127.0.0.1:8080}"
ENV_FILE="/tmp/opencode/l1qa/fixture.env"
mkdir -p "$OUTDIR"

[ -f "$ENV_FILE" ] || { echo "FATAL: $ENV_FILE missing — run setup-fixture.sh first"; exit 1; }
# shellcheck disable=SC1090
source "$ENV_FILE"

NEW_PASSWORD="QaHarness@2026"
MEMBER_LOGIN_PASS="$MEMBER_PASS"

echo "=== [$LABEL] member flow — $(date -Is) ==="
echo "member=$MEMBER_EMAIL company=$COMPANY_ID"

echo "--- 1) POST /internal/auth/login (member)"
LOGIN_RESP="$(curl -sS -w '\n__HTTP__%{http_code}' -X POST "$BASE/internal/auth/login" \
  -H 'Content-Type: application/json' \
  -d "{\"email\":\"${MEMBER_EMAIL}\",\"password\":\"${MEMBER_LOGIN_PASS}\"}")"
LOGIN_CODE="$(printf '%s' "$LOGIN_RESP" | tail -n1 | sed 's/.*__HTTP__//')"
LOGIN_BODY="$(printf '%s' "$LOGIN_RESP" | sed '$d')"
echo "HTTP $LOGIN_CODE"
printf '%s' "$LOGIN_BODY" > "$OUTDIR/member-login-$LABEL.json"
TOKEN="$(printf '%s' "$LOGIN_BODY" | python3 -c 'import json,sys
try:
    print(json.load(sys.stdin).get("accessToken") or "")
except Exception:
    print("")')"
if [ -z "$TOKEN" ]; then
  echo "FATAL: member login did not return a token (HTTP $LOGIN_CODE)"
  printf '%s\n' "$LOGIN_BODY"
  exit 1
fi

echo "--- 1b) POST /internal/auth/change-password (member, mandatory after direct creation)"
CHG_RESP="$(curl -sS -w '\n__HTTP__%{http_code}' -X POST "$BASE/internal/auth/change-password" \
  -H "Authorization: Bearer ${TOKEN}" -H 'Content-Type: application/json' \
  -d "{\"oldPassword\":\"${MEMBER_LOGIN_PASS}\",\"newPassword\":\"${NEW_PASSWORD}\",\"confirmPassword\":\"${NEW_PASSWORD}\"}")"
CHG_CODE="$(printf '%s' "$CHG_RESP" | tail -n1 | sed 's/.*__HTTP__//')"
echo "HTTP $CHG_CODE"
printf '%s' "$CHG_RESP" | sed '$d' > "$OUTDIR/member-changepass-$LABEL.json"
NEW_TOKEN="$(printf '%s' "$CHG_RESP" | sed '$d' | python3 -c 'import json,sys
try:
    print(json.load(sys.stdin).get("accessToken") or "")
except Exception:
    print("")')"
if [ -n "$NEW_TOKEN" ]; then
  TOKEN="$NEW_TOKEN"
  MEMBER_LOGIN_PASS="$NEW_PASSWORD"
  echo "password changed -> new token in use"
fi

echo "--- 2) POST /internal/folders (parentId=null -> ROOT)"
FOLDER_NAME="Harness-${LABEL}-$(date +%H%M%S)"
FOLDER_RESP="$(curl -sS -w '\n__HTTP__%{http_code}' -X POST "$BASE/internal/folders" \
  -H "Authorization: Bearer ${TOKEN}" -H 'Content-Type: application/json' \
  -d "{\"name\":\"${FOLDER_NAME}\",\"parentId\":null}")"
FOLDER_CODE="$(printf '%s' "$FOLDER_RESP" | tail -n1 | sed 's/.*__HTTP__//')"
FOLDER_BODY="$(printf '%s' "$FOLDER_RESP" | sed '$d')"
echo "HTTP $FOLDER_CODE"
printf '%s' "$FOLDER_BODY" > "$OUTDIR/member-folder-$LABEL.json"
FOLDER_ID="$(printf '%s' "$FOLDER_BODY" | python3 -c 'import json,sys
try:
    print(json.load(sys.stdin).get("id") or "")
except Exception:
    print("")')"

echo "--- 3) POST /internal/documents (multipart, into the folder above)"
PDF="/tmp/opencode/l1qa/harness-${LABEL}.pdf"
printf '%%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\ntrailer<</Root 1 0 R>>\n%%%%EOF\n' > "$PDF"
DOC_RESP="$(curl -sS -w '\n__HTTP__%{http_code}' -X POST "$BASE/internal/documents" \
  -H "Authorization: Bearer ${TOKEN}" \
  -F "title=Documento Harness ${LABEL}" \
  -F "description=upload do harness L1 stage B" \
  -F "parentFolderId=${FOLDER_ID}" \
  -F "file=@${PDF};type=application/pdf")"
DOC_CODE="$(printf '%s' "$DOC_RESP" | tail -n1 | sed 's/.*__HTTP__//')"
DOC_BODY="$(printf '%s' "$DOC_RESP" | sed '$d')"
echo "HTTP $DOC_CODE"
printf '%s' "$DOC_BODY" > "$OUTDIR/member-document-$LABEL.json"

echo "--- 4) GET /internal/folders (member sees the folder it created)"
LIST_RESP="$(curl -sS -w '\n__HTTP__%{http_code}' -X GET "$BASE/internal/folders?size=50" \
  -H "Authorization: Bearer ${TOKEN}")"
LIST_CODE="$(printf '%s' "$LIST_RESP" | tail -n1 | sed 's/.*__HTTP__//')"
echo "HTTP $LIST_CODE"

{
  echo "label=$LABEL"
  echo "timestamp=$(date -Is)"
  echo "member_login_http=$LOGIN_CODE"
  echo "change_password_http=$CHG_CODE"
  echo "create_folder_http=$FOLDER_CODE"
  echo "folder_id=$FOLDER_ID"
  echo "upload_document_http=$DOC_CODE"
  echo "list_folders_http=$LIST_CODE"
} | tee "$OUTDIR/member-flow-$LABEL.txt"

echo "=== [$LABEL] member-flow summary ==="
cat "$OUTDIR/member-flow-$LABEL.txt"
