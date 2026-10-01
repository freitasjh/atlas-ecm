#!/usr/bin/env bash
# acl-global-row-scope :: A-2 (cross-tenant read of app_user) + A-3 (membership-less
# global app_user) + the three scope-guard spellings.
#
# Runs the SAME script in both directions; the only thing that changes between the red
# and the green run is the production code behind the endpoints. Every verdict is read
# straight out of app_user / company_user / company through psql, never from the HTTP
# body alone. Tokens are minted by the product itself: POST /internal/auth/login
# (public, bcrypt real, real company_user_role load).
set -uo pipefail

MODE="${1:?usage: repro-global-row-scope.sh red|green}"
ROOT="/home/joao/fusionlf/wsProjeto/atlas-ecm"
OUT="$ROOT/.spec/bugs/acl-global-row-scope/harness/repro-${MODE}-http.log"
API="http://127.0.0.1:8081"
PG="docker exec -i atlas-ecm-scope-pg psql -U atlas -d atlas_scope -tAX"

PASS="Repro@123456"
HASH="$(htpasswd -bnBC 10 "" "$PASS" | tr -d ':\n' | sed 's/^\$2y/\$2a/')"

q()   { docker exec -i atlas-ecm-scope-pg psql -U atlas -d atlas_scope -tAX -c "$1"; }
say() { echo "$1" | tee -a "$OUT"; }

: > "$OUT"
say "=============================================================="
say " acl-global-row-scope :: $MODE"
say " started $(date -Is) :: backend :8081 :: postgres :5434/atlas_scope"
say "=============================================================="

# ------------------------------------------------------------------ [0] health
say ""
say "--- [0] health ---"
say "GET /actuator/health -> HTTP $(curl -s -o /dev/null -w '%{http_code}' $API/actuator/health)"

# ------------------------------------------------------------------ [1] two DISJOINT tenants
say ""
say "--- [1] two DISJOINT tenants seeded in the real DB ---"
TX=a3000000-0000-4000-8000-000000000001
TY=a3000000-0000-4000-8000-000000000002
UX=a3000000-0000-4000-8000-000000000011   # COMPANY_ADMIN of X (attacker)
UY=a3000000-0000-4000-8000-000000000012   # victim, member of Y only
UCOLX=a3000000-0000-4000-8000-000000000013 # colleague of X
UMULTI=a3000000-0000-4000-8000-000000000014 # member of X and Y
UORPHAN=a3000000-0000-4000-8000-000000000015 # no membership at all
UPLAT=a3000000-0000-4000-8000-000000000016   # PLATFORM_ADMIN, its OWN membership
MX=a3000000-0000-4000-8000-000000000021
MY=a3000000-0000-4000-8000-000000000022
MCOLX=a3000000-0000-4000-8000-000000000023
MMULTIX=a3000000-0000-4000-8000-000000000024
MMULTIY=a3000000-0000-4000-8000-000000000025
MPLAT=a3000000-0000-4000-8000-000000000027
OURS="'$UX','$UY','$UCOLX','$UMULTI','$UORPHAN','$UPLAT'"

docker exec -i atlas-ecm-scope-pg psql -U atlas -d atlas_scope -q >/dev/null <<SQL
DELETE FROM company_user_role WHERE company_user_id IN (
  SELECT cu.id FROM company_user cu
   WHERE cu.user_id IN (SELECT id FROM app_user WHERE email LIKE 'a3-%@example.invalid'
                          OR email LIKE 'h3-%@example.invalid')
      OR cu.company_id IN (SELECT id FROM company WHERE slug IN ('scope-x-a3','scope-y-a3')));
DELETE FROM company_user WHERE user_id IN (SELECT id FROM app_user
                          WHERE email LIKE 'a3-%@example.invalid' OR email LIKE 'h3-%@example.invalid')
    OR company_id IN (SELECT id FROM company WHERE slug IN ('scope-x-a3','scope-y-a3'));
DELETE FROM app_user WHERE email LIKE 'a3-%@example.invalid' OR email LIKE 'h3-%@example.invalid';
DELETE FROM folders WHERE company_id IN (SELECT id FROM company WHERE slug IN ('scope-x-a3','scope-y-a3'));
DELETE FROM company WHERE slug IN ('scope-x-a3','scope-y-a3') OR id IN ('$TX','$TY');
SQL

docker exec -i atlas-ecm-scope-pg psql -U atlas -d atlas_scope -q >/dev/null <<SQL
INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, main_email, address_json) VALUES
 ('$TX','Scope X LTDA','Scope X','FX-SCOPE-A3','scope-x-a3','ACTIVE','LEGAL_ENTITY','x-a3@example.invalid','{}'::jsonb),
 ('$TY','Scope Y LTDA','Scope Y','FY-SCOPE-A3','scope-y-a3','ACTIVE','LEGAL_ENTITY','y-a3@example.invalid','{}'::jsonb);

INSERT INTO app_user (id, email, username, name, password_hash, status) VALUES
 ('$UX','a3-adminx@example.invalid','a3_adminx','Scope X Admin','$HASH','ACTIVE'),
 ('$UY','a3-victimy@example.invalid','a3_victimy','Victim Y Secret Name','$HASH','ACTIVE'),
 ('$UCOLX','a3-colx@example.invalid','a3_colx','Scope X Colleague','$HASH','ACTIVE'),
 ('$UMULTI','a3-multi@example.invalid','a3_multi','Multi Tenant Person','$HASH','ACTIVE'),
 ('$UORPHAN','a3-orphan@example.invalid','a3_orphan','No Membership Person','$HASH','ACTIVE'),
 ('$UPLAT','a3-platform@example.invalid','a3_platform','Platform Operator','$HASH','ACTIVE');

INSERT INTO company_user (id, company_id, user_id, status) VALUES
 ('$MX','$TX','$UX','ACTIVE'),
 ('$MY','$TY','$UY','ACTIVE'),
 ('$MCOLX','$TX','$UCOLX','ACTIVE'),
 ('$MMULTIX','$TX','$UMULTI','ACTIVE'),
 ('$MMULTIY','$TY','$UMULTI','ACTIVE'),
 ('$MPLAT','$TX','$UPLAT','ACTIVE');

INSERT INTO company_user_role (company_user_id, role_id)
 SELECT '$MX', id FROM role WHERE code='COMPANY_ADMIN';
INSERT INTO company_user_role (company_user_id, role_id)
 SELECT '$MY', id FROM role WHERE code='COMPANY_ADMIN';
INSERT INTO company_user_role (company_user_id, role_id)
 SELECT '$MCOLX', id FROM role WHERE code='COMPANY_MEMBER';
INSERT INTO company_user_role (company_user_id, role_id)
 SELECT '$MMULTIX', id FROM role WHERE code='COMPANY_MEMBER';
INSERT INTO company_user_role (company_user_id, role_id)
 SELECT '$MMULTIY', id FROM role WHERE code='COMPANY_MEMBER';
INSERT INTO company_user_role (company_user_id, role_id)
 SELECT '$MPLAT', id FROM role WHERE code='PLATFORM_ADMIN';
SQL

# 6 ACTIVE memberships is the correct shape: 5 users have one each, the multi-tenant person
# has two, the orphan deliberately has none. The platform operator has its OWN membership and
# its OWN user on purpose: minting the platform token from the attacker's membership would hand
# the probe global reach and make the anti-oracle pair come out "identical" for the wrong reason
# (the trap this cycle already paid for once, in acl-user-update-cross-tenant).
if ! q "SELECT COUNT(*) FROM company_user WHERE user_id IN ($OURS) AND status='ACTIVE'" | grep -qx 6; then
  say "  FATAL: fixture incomplete (expected 6 ACTIVE memberships), aborting"; exit 1
fi
if ! q "SELECT COUNT(*) FROM app_user WHERE email LIKE 'a3-%@example.invalid'" | grep -qx 6; then
  say "  FATAL: expected exactly 6 fixture app_user rows, aborting"; exit 1
fi
if ! q "SELECT COUNT(*) FROM company_user_role cur JOIN role r ON r.id=cur.role_id WHERE cur.company_user_id='$MPLAT' AND r.code='PLATFORM_ADMIN'" | grep -qx 1; then
  say "  FATAL: the platform membership must carry PLATFORM_ADMIN", aborting; exit 1
fi
if [ "$(q "SELECT COUNT(*) FROM company_user_role cur JOIN role r ON r.id=cur.role_id WHERE cur.company_user_id='$MX' AND r.code='PLATFORM_ADMIN'")" != "0" ]; then
  say "  FATAL: the attacker's membership must NOT carry PLATFORM_ADMIN", exit 1
fi
say "  (the schema is not empty: $(q "SELECT COUNT(*) FROM app_user") app_user rows total, of which"
say "   $(q "SELECT COUNT(*) FROM app_user WHERE email NOT LIKE 'a3-%@example.invalid'") come from the"
say "   seed migration; only the a3-% rows are this fixture)"

say "tenant X (attacker) company=$TX  user=$UX  membership=$MX"
say "tenant Y (victim)   company=$TY  user=$UY  membership=$MY"
say "colleague of X      user=$UCOLX membership=$MCOLX"
say "multi-tenant person user=$UMULTI memberships=$MMULTIX (X) + $MMULTIY (Y)"
say "no-membership person user=$UORPHAN"
say "platform operator  user=$UPLAT membership=$MPLAT (PLATFORM_ADMIN, its own row)"

login() { # email [companyId] -> accessToken
  local body
  if [ -n "${2:-}" ]; then body="{\"email\":\"$1\",\"password\":\"$PASS\",\"companyId\":\"$2\"}"
  else body="{\"email\":\"$1\",\"password\":\"$PASS\"}"; fi
  curl -s -X POST $API/internal/auth/login -H 'Content-Type: application/json' -d "$body" \
    | python3 -c 'import sys,json;d=json.load(sys.stdin);print(d.get("accessToken") or "")' 2>/dev/null
}
claims() { python3 -c '
import sys,base64,json
p=sys.argv[1].split(".")[1]; p+="="*(-len(p)%4)
c=json.loads(base64.urlsafe_b64decode(p))
print("roles=%s company_id=%s sub=%s" % (c["roles"], c.get("company_id"), c.get("sub")))
' "$1"; }

TOKX="$(login a3-adminx@example.invalid "$TX")"
TOKY="$(login a3-victimy@example.invalid "$TY")"
# The platform token comes from its OWN user and its OWN membership (seeded above), so the only
# thing that differs from the attacker is the role. The login must name the tenant explicitly:
# when a user holds PLATFORM_ADMIN on any active membership, AuthServiceImpl
# .resolveLoginWithoutCompany returns companyUser = null, so the token would come out with
# company_id = null and every @TenantScoped route would refuse it. That is the product's own
# platform-login shape, not a script bug.
TOKPLAT="$(login a3-platform@example.invalid "$TX")"

for t in TOKX TOKY TOKPLAT; do
  if [ -z "${!t}" ]; then say "  FATAL: could not mint $t; refusing to report a verdict built on 401s"; exit 1; fi
done
say "COMPANY_ADMIN(X) token: $(claims "$TOKX")"
say "COMPANY_ADMIN(Y) token: $(claims "$TOKY")"
say "PLATFORM_ADMIN    token: $(claims "$TOKPLAT")"

name_of()  { q "SELECT name FROM app_user WHERE id='$1'"; }
email_of() { q "SELECT email FROM app_user WHERE id='$1'"; }
stamp_of() { q "SELECT updated_at FROM app_user WHERE id='$1'"; }
probe()    { # method path token [body] -> "STATUS<TAB>body"
  local m="$1" p="$2" tok="$3" b="${4:-}"
  local code
  if [ -n "$b" ]; then
    code=$(curl -s -o /tmp/opencode/grs-body.txt -w '%{http_code}' -X "$m" "$API$p" \
      -H "Authorization: Bearer $tok" -H 'Content-Type: application/json' -d "$b")
  else
    code=$(curl -s -o /tmp/opencode/grs-body.txt -w '%{http_code}' -X "$m" "$API$p" \
      -H "Authorization: Bearer $tok")
  fi
  printf '%s\t%s' "$code" "$(cat /tmp/opencode/grs-body.txt)"
}
field() { python3 - "$1" "$2" <<'PY'
import json,sys
raw=sys.argv[1]; key=sys.argv[2]
try:
    d=json.loads(raw)
except Exception:
    print("<unparseable>"); raise SystemExit
if key=="_leak":
    print(" | ".join("%s=%r" % (k, d.get(k)) for k in ("id","name","email","username","globalStatus","createdAt")))
elif key=="total":
    print((d.get("page") or {}).get("totalElements"))
elif key=="rows":
    print(len(d.get("content") or []))
elif key=="emails":
    print(",".join(sorted(u.get("email","?") for u in (d.get("content") or []))))
else:
    print(d.get(key))
PY
}

# ------------------------------------------------------------------ [2] ownership proof
say ""
say "--- [2] ownership proof, read from the DB ---"
say "  victim  $UY memberships in tenant X: $(q "SELECT COUNT(*) FROM company_user WHERE user_id='$UY' AND company_id='$TX'")"
say "  victim  $UY memberships total:       $(q "SELECT COUNT(*) FROM company_user WHERE user_id='$UY'")"
say "  multi   $UMULTI memberships:         $(q "SELECT string_agg(company_id::text,',' ORDER BY company_id) FROM company_user WHERE user_id='$UMULTI'")"
say "  orphan  $UORPHAN memberships:       $(q "SELECT COUNT(*) FROM company_user WHERE user_id='$UORPHAN'")"
say "  victim  app_user name in DB:        $(name_of "$UY")  email=$(email_of "$UY")"

# ------------------------------------------------------------------ [3] A-2 BY ID
say ""
say "--- [3] A-2 BREACH: COMPANY_ADMIN of tenant X READS the app_user of tenant Y ---"
r="$(probe GET "/internal/users/$UY" "$TOKX")"
say "  COMPANY_ADMIN(X) GET /internal/users/{victim-Y} -> HTTP $(printf '%s' "$r" | cut -f1)"
say "  DTO leaked: $(field "$(printf '%s' "$r" | cut -f2-)" _leak)"
if [ "$(printf '%s' "$r" | cut -f1)" = "200" ]; then
  say "  >>> LEAK: the DTO of a user with NO membership in X was served (PII: name, email, username, status)"
fi

say ""
say "--- [3b] A-2: the same DTO for a user with NO membership in ANY tenant (the orphan) ---"
r="$(probe GET "/internal/users/$UORPHAN" "$TOKX")"
say "  COMPANY_ADMIN(X) GET /internal/users/{orphan}     -> HTTP $(printf '%s' "$r" | cut -f1)"
say "  DTO leaked: $(field "$(printf '%s' "$r" | cut -f2-)" _leak)"

# ------------------------------------------------------------------ [4] A-2 FILTER
say ""
say "--- [4] A-2 BREACH: the filter pages the WHOLE global table ---"
r="$(probe GET "/internal/users/filter?size=100" "$TOKX")"
say "  COMPANY_ADMIN(X) GET /internal/users/filter -> HTTP $(printf '%s' "$r" | cut -f1)"
say "  page totalElements = $(field "$(printf '%s' "$r" | cut -f2-)" total)"
say "  rows served        = $(field "$(printf '%s' "$r" | cut -f2-)" rows)"
say "  expected for X     = $(q "SELECT COUNT(DISTINCT cu.user_id) FROM company_user cu WHERE cu.company_id='$TX'") (distinct members of X)"
say "  emails served: $(field "$(printf '%s' "$r" | cut -f2-)" emails)"
say "  app_user rows in the DATABASE that are not members of tenant X:"
q "SELECT u.email FROM app_user u WHERE u.id NOT IN (SELECT user_id FROM company_user WHERE company_id='$TX') ORDER BY u.email" \
  | sed 's/^/      /' | tee -a "$OUT"
LEAKED=$(field "$(printf '%s' "$r" | cut -f2-)" emails | tr ',' '\n' | grep -Ff <(q "SELECT u.email FROM app_user u WHERE u.id NOT IN (SELECT user_id FROM company_user WHERE company_id='$TX')") | wc -l)
say "  of those, served in the page: $LEAKED   <<< the verdict; 0 means the leak is closed"

# ------------------------------------------------------------------ [5] A-3 CREATE
say ""
say "--- [5] A-3 BREACH: COMPANY_ADMIN of tenant X CREATES a membership-less global app_user ---"
CREATED_MAIL="a3-created-by-x@example.invalid"
docker exec -i atlas-ecm-scope-pg psql -U atlas -d atlas_scope -q >/dev/null \
  -c "DELETE FROM app_user WHERE email = '$CREATED_MAIL';"
r="$(probe POST "/internal/users" "$TOKX" "{\"name\":\"Created By Tenant X\",\"email\":\"$CREATED_MAIL\",\"password\":\"Repro@123456\"}")"
say "  COMPANY_ADMIN(X) POST /internal/users     -> HTTP $(printf '%s' "$r" | cut -f1)"
say "  response: $(printf '%s' "$r" | cut -f2-)"
say "  DB app_user rows with that email: $(q "SELECT COUNT(*) FROM app_user WHERE email='$CREATED_MAIL'")"
say "  DB company_user rows for that app_user: $(q "SELECT COUNT(*) FROM company_user cu JOIN app_user u ON u.id=cu.user_id WHERE u.email='$CREATED_MAIL'")"
if [ "$(q "SELECT COUNT(*) FROM app_user WHERE email='$CREATED_MAIL'")" = "1" ]; then
  say "  >>> LEAK: a global row with ZERO membership was created by a tenant actor"
fi

say ""
say "--- [5b] A-3 CONTROL: the platform must keep creating global rows ---"
PLAT_MAIL="a3-created-by-platform@example.invalid"
docker exec -i atlas-ecm-scope-pg psql -U atlas -d atlas_scope -q >/dev/null \
  -c "DELETE FROM app_user WHERE email = '$PLAT_MAIL';"
r="$(probe POST "/internal/users" "$TOKPLAT" "{\"name\":\"Created By Platform\",\"email\":\"$PLAT_MAIL\",\"password\":\"Repro@123456\"}")"
say "  PLATFORM_ADMIN  POST /internal/users     -> HTTP $(printf '%s' "$r" | cut -f1)"
say "  DB app_user rows with that email: $(q "SELECT COUNT(*) FROM app_user WHERE email='$PLAT_MAIL'")"

say ""
say "--- [5c] A-3 NEIGHBOUR: the tenant-scoped creation path must keep working for a COMPANY_ADMIN ---"
r="$(probe POST "/internal/company-users" "$TOKX" "{\"email\":\"a3-tenant-scoped@example.invalid\",\"name\":\"Tenant Scoped Person\",\"roleIds\":[\"COMPANY_MEMBER\"]}")"
say "  COMPANY_ADMIN(X) POST /internal/company-users -> HTTP $(printf '%s' "$r" | cut -f1)"
say "  response: $(printf '%s' "$r" | cut -f2-)"
say "  DB app_user rows: $(q "SELECT COUNT(*) FROM app_user WHERE email='a3-tenant-scoped@example.invalid'")  company_user rows: $(q "SELECT COUNT(*) FROM company_user cu JOIN app_user u ON u.id=cu.user_id WHERE u.email='a3-tenant-scoped@example.invalid'")"

# ------------------------------------------------------------------ [6] grafia 3 in company
# An id-echoing refusal hides the existence leak from a naive byte comparison, because the
# two bodies differ only by the id THE CALLER SENT. So every pair is compared twice: raw
# bytes, and bytes with the probed id replaced by a placeholder. A refusal that echoes the
# id is itself reported, because echoing the probed id is the shape ADR-015 forbids.
oracle() { # labelA bodyA idA labelB bodyB idB
  local na nb
  na=$(printf '%s' "$2" | sed -E "s/$3/<PROBED_ID>/g")
  nb=$(printf '%s' "$5" | sed -E "s/$6/<PROBED_ID>/g")
  say "  $1 -> $(printf '%s' "$2")"
  say "  $4 -> $(printf '%s' "$5")"
  say "  $1 id-normalized -> $(printf '%s' "$na")"
  say "  $4 id-normalized -> $(printf '%s' "$nb")"
  if [ "$na" = "$nb" ]; then
    say "  VERDICT: indistinguishable -> this pair is NOT an oracle"
  else
    say "  VERDICT: DIFFERENT -> this pair IS an oracle"
  fi
  if [ "$2" != "$na" ] || [ "$5" != "$nb" ]; then
    say "  NOTE: a body echoes the probed id (ADR-015 violation of the anti-oracle)"
  fi
}
say ""
say "--- [6] grafia 3 (checkIdor): COMPANY_ADMIN of X probes the company row of Y ---"
r="$(probe GET "/internal/companies/$TY" "$TOKX")"
r2="$(probe GET "/internal/companies/00000000-0000-4000-8000-0000000000ff" "$TOKX")"
say "  COMPANY_ADMIN(X) GET /internal/companies/{Y}            -> HTTP $(printf '%s' "$r" | cut -f1)"
say "  COMPANY_ADMIN(X) GET /internal/companies/{nonexistent} -> HTTP $(printf '%s' "$r2" | cut -f1)"
oracle "companies/{Y}" "$(printf '%s' "$r" | cut -f2-)" "$TY" \
       "companies/{absent}" "$(printf '%s' "$r2" | cut -f2-)" "00000000-0000-4000-8000-0000000000ff"
if [ "$(printf '%s' "$r" | cut -f1)" != "404" ]; then
  say "  >>> the scope refusal answers $(printf '%s' "$r" | cut -f1), not the 404 anti-oracle the project asks for"
fi

say ""
say "--- [6b] grafia 3 by slug (same checkIdor, a DIFFERENT entry point and a DIFFERENT absent path) ---"
r="$(probe GET "/internal/companies/by-slug/scope-y-a3" "$TOKX")"
r2="$(probe GET "/internal/companies/by-slug/no-such-slug-a3" "$TOKX")"
say "  COMPANY_ADMIN(X) GET /internal/companies/by-slug/{Y}      -> HTTP $(printf '%s' "$r" | cut -f1)"
say "  COMPANY_ADMIN(X) GET /internal/companies/by-slug/{absent}  -> HTTP $(printf '%s' "$r2" | cut -f1)"
oracle "by-slug/{Y}" "$(printf '%s' "$r" | cut -f2-)" "$TY" \
       "by-slug/{absent}" "$(printf '%s' "$r2" | cut -f2-)" "no-such-slug-a3"

# ------------------------------------------------------------------ [7] controls: in-tenant + platform
say ""
say "--- [7] CONTROLS: the legitimate reads must keep working (200) ---"
r="$(probe GET "/internal/users/$UCOLX" "$TOKX")"
say "  COMPANY_ADMIN(X) GET /internal/users/{colleague-X}  -> HTTP $(printf '%s' "$r" | cut -f1)   (must stay 200)"
r="$(probe GET "/internal/users/$UY"  "$TOKY")"
say "  COMPANY_ADMIN(Y) GET /internal/users/{victim-Y}     -> HTTP $(printf '%s' "$r" | cut -f1)   (own tenant, must stay 200)"
r="$(probe GET "/internal/users/$UMULTI" "$TOKX")"
say "  COMPANY_ADMIN(X) GET /internal/users/{multi}        -> HTTP $(printf '%s' "$r" | cut -f1)   (member of X, must stay 200)"
r="$(probe GET "/internal/users/$UORPHAN" "$TOKPLAT")"
say "  PLATFORM_ADMIN  GET /internal/users/{orphan}        -> HTTP $(printf '%s' "$r" | cut -f1)   (global row, must stay 200)"
r="$(probe GET "/internal/users/$UY" "$TOKPLAT")"
say "  PLATFORM_ADMIN  GET /internal/users/{victim-Y}      -> HTTP $(printf '%s' "$r" | cut -f1)   (global reach, must stay 200)"
r="$(probe GET "/internal/companies/$TX" "$TOKX")"
say "  COMPANY_ADMIN(X) GET /internal/companies/{X}        -> HTTP $(printf '%s' "$r" | cut -f1)   (own tenant, must stay 200)"
r="$(probe GET "/internal/companies/$TY" "$TOKPLAT")"
say "  PLATFORM_ADMIN  GET /internal/companies/{Y}         -> HTTP $(printf '%s' "$r" | cut -f1)   (global reach, must stay 200)"

# ------------------------------------------------------------------ [8] anti-oracle byte pairs
say ""
say "--- [8] ANTI-ORACLE by byte comparison: 'out of scope' must equal 'does not exist' ---"
NONEXIST=a3000000-0000-4000-8000-0000000000ff
a="$(probe GET "/internal/users/$UY"       "$TOKX")"
b="$(probe GET "/internal/users/$NONEXIST" "$TOKX")"
say "  users/{victim-Y}    -> HTTP $(printf '%s' "$a" | cut -f1)"
say "  users/{nonexistent} -> HTTP $(printf '%s' "$b" | cut -f1)"
oracle "users/{victim-Y}" "$(printf '%s' "$a" | cut -f2-)" "$UY" \
       "users/{absent}"   "$(printf '%s' "$b" | cut -f2-)" "$NONEXIST"
a="$(probe GET "/internal/companies/$TY"      "$TOKX")"
b="$(probe GET "/internal/companies/$NONEXIST" "$TOKX")"
say "  companies/{Y}       -> HTTP $(printf '%s' "$a" | cut -f1)"
say "  companies/{absent}  -> HTTP $(printf '%s' "$b" | cut -f1)"
oracle "companies/{Y}" "$(printf '%s' "$a" | cut -f2-)" "$TY" \
       "companies/{absent}" "$(printf '%s' "$b" | cut -f2-)" "$NONEXIST"
say ""
say "--- [8b] the update pair closed by ef057b2 must STAY indistinguishable ---"
a="$(probe PUT "/internal/users/$UY"       "$TOKX" '{"name":"probe"}')"
b="$(probe PUT "/internal/users/$NONEXIST" "$TOKX" '{"name":"probe"}')"
say "  PUT users/{victim-Y}    -> HTTP $(printf '%s' "$a" | cut -f1)  body=$(printf '%s' "$a" | cut -f2-)"
say "  PUT users/{nonexistent} -> HTTP $(printf '%s' "$b" | cut -f1)  body=$(printf '%s' "$b" | cut -f2-)"
oracle "PUT users/{victim-Y}" "$(printf '%s' "$a" | cut -f2-)" "$UY" \
       "PUT users/{absent}"   "$(printf '%s' "$b" | cut -f2-)" "$NONEXIST"

# ------------------------------------------------------------------ [9] nothing written
say ""
say "--- [9] a refused operation writes nothing ---"
say "  victim name before: $(name_of "$UY")   updated_at: $(stamp_of "$UY")"
probe PUT "/internal/users/$UY" "$TOKX" '{"name":"HIJACKED-BY-TENANT-X"}' >/dev/null
say "  victim name after : $(name_of "$UY")   updated_at: $(stamp_of "$UY")"
probe GET "/internal/companies/$TY" "$TOKX" >/dev/null
say "  company Y trade_name after the refused read: $(q "SELECT trade_name FROM company WHERE id='$TY'")"

# ------------------------------------------------------------------ [10] DB verdict
say ""
say "--- [10] database verdict ---"
say "  app_user rows whose name was hijacked: $(q "SELECT COUNT(*) FROM app_user WHERE name LIKE 'HIJACKED%'")"
say "  app_user total: $(q "SELECT COUNT(*) FROM app_user") (2 of them from the seed migration)"
say "  membership-less app_user rows: $(q "SELECT COUNT(*) FROM app_user u WHERE NOT EXISTS (SELECT 1 FROM company_user cu WHERE cu.user_id=u.id) AND u.email NOT IN ('a3-orphan@example.invalid')")"
say ""
say "=== finished $(date -Is) :: $MODE ==="
