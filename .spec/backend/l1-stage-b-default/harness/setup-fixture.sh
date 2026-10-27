#!/usr/bin/env bash
# l1-stage-b-default :: H3 fixture (greenfield) on the disposable DB `atlas_l1qa`.
#
# Creates, through the REAL public API of this project:
#   1) a company + its COMPANY_ADMIN (POST /internal/registrations) — tenant root is
#      provisioned by the product itself (TenantRootProvisioner), not by SQL;
#   2) a COMPANY_MEMBER inside that company (POST /internal/company-users) with the
#      product's default password (Atlas@123) and must_change_password = true.
#
# Writes the credentials to /tmp/opencode/l1qa/fixture.env for the later steps.
set -uo pipefail

BASE="${BASE:-http://127.0.0.1:8080}"
OUT="/tmp/opencode/l1qa/fixture.env"
mkdir -p /tmp/opencode/l1qa

STAMP="$(date +%H%M%S)"
ADMIN_EMAIL="admin.l1qa.${STAMP}@atlas.local"
MEMBER_EMAIL="membro.l1qa.${STAMP}@atlas.local"
ADMIN_PASS="Atlas@123"
MEMBER_PASS="Atlas@123"

REGISTER_BODY=$(cat <<JSON
{
  "company": {
    "legalName": "L1 QA Harness Ltda",
    "tradeName": "L1 QA Harness",
    "document": "11222333000181",
    "slug": "l1-qa-harness-${STAMP}",
    "type": "LEGAL_ENTITY",
    "mainEmail": "${ADMIN_EMAIL}",
    "phone": "11999999999",
    "address": {
      "street": "Rua QA",
      "number": "1",
      "neighborhood": "Centro",
      "city": "Sao Paulo",
      "state": "SP",
      "zipCode": "01001000",
      "country": "BR"
    },
    "website": "https://l1qa.local",
    "description": "Harness L1 stage B default",
    "industry": "Tecnologia",
    "timezone": "America/Sao_Paulo",
    "locale": "pt-BR"
  },
  "admin": {
    "name": "Admin QA Harness",
    "email": "${ADMIN_EMAIL}",
    "password": "${ADMIN_PASS}"
  }
}
JSON
)

echo "### 1) POST /internal/registrations"
REG_RESP="$(curl -sS -w '\n__HTTP__%{http_code}' -X POST "$BASE/internal/registrations" \
  -H 'Content-Type: application/json' -d "$REGISTER_BODY")"
REG_CODE="$(printf '%s' "$REG_RESP" | tail -n1 | sed 's/.*__HTTP__//')"
REG_BODY="$(printf '%s' "$REG_RESP" | sed '$d')"
echo "HTTP $REG_CODE"
printf '%s' "$REG_BODY" > /tmp/opencode/l1qa/registrations-response.json
[ "$REG_CODE" = "201" ] || { echo "FATAL: registration failed: $REG_BODY"; exit 1; }

COMPANY_ID="$(printf '%s' "$REG_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["companyId"])')"
ADMIN_TOKEN="$(printf '%s' "$REG_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["accessToken"])')"
echo "companyId=$COMPANY_ID"

echo "### 2) POST /internal/company-users (COMPANY_MEMBER)"
MEM_RESP="$(curl -sS -w '\n__HTTP__%{http_code}' -X POST "$BASE/internal/company-users" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" -H 'Content-Type: application/json' \
  -d "{\"name\":\"Membro QA Harness\",\"email\":\"${MEMBER_EMAIL}\",\"roleIds\":[\"COMPANY_MEMBER\"]}")"
MEM_CODE="$(printf '%s' "$MEM_RESP" | tail -n1 | sed 's/.*__HTTP__//')"
MEM_BODY="$(printf '%s' "$MEM_RESP" | sed '$d')"
echo "HTTP $MEM_CODE"
printf '%s' "$MEM_BODY" > /tmp/opencode/l1qa/member-created.json
[ "$MEM_CODE" = "201" ] || { echo "FATAL: member creation failed: $MEM_BODY"; exit 1; }

MEMBER_UUID="$(printf '%s' "$MEM_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')"
echo "memberId=$MEMBER_UUID"

cat > "$OUT" <<EOF
BASE=$BASE
COMPANY_ID=$COMPANY_ID
ADMIN_EMAIL=$ADMIN_EMAIL
ADMIN_PASS=$ADMIN_PASS
MEMBER_EMAIL=$MEMBER_EMAIL
MEMBER_PASS=$MEMBER_PASS
MEMBER_UUID=$MEMBER_UUID
EOF
echo "### fixture written to $OUT"
cat "$OUT"
