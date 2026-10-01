#!/usr/bin/env bash
# acl-user-update-cross-tenant :: A-1  --  PUT /internal/users/{id} cross-tenant write
#
# Runs the SAME script in both directions; the only thing that changes between the
# red and the green run is the production code behind the endpoint. Every verdict is
# read straight out of app_user / company_user through psql, never from the HTTP body.
set -uo pipefail

MODE="${1:?usage: repro-user-update.sh red|green}"
OUT=".spec/bugs/acl-user-update-cross-tenant/harness/repro-${MODE}-http.log"
API="http://127.0.0.1:8081"
PSQL="docker exec -i atlas-usrupdate-pg psql -U atlas -d atlas_repro -tAX"

PASS="Repro@123456"
HASH="$(htpasswd -bnBC 10 "" "$PASS" | tr -d ':\n' | sed 's/^\$2y/\$2a/')"

q() { docker exec -i atlas-usrupdate-pg psql -U atlas -d atlas_repro -tAX -c "$1"; }
say() { echo "$1" | tee -a "$OUT"; }

: > "$OUT"
say "=============================================================="
say " acl-user-update-cross-tenant :: $MODE"
say " started $(date -Is)  ::  backend :8081  ::  postgres :5434/atlas_repro"
say "=============================================================="

# ------------------------------------------------------------------ [0] health
say ""
say "--- [0] health ---"
say "GET /actuator/health -> HTTP $(curl -s -o /dev/null -w '%{http_code}' $API/actuator/health)"

# ------------------------------------------------------------------ [1] seed two DISJOINT tenants
say ""
say "--- [1] two DISJOINT tenants seeded in the real DB, each with its own COMPANY_ADMIN ---"
# FIXED ids on purpose: the red and the green run must describe the very same fixture, so their
# logs are comparable line by line and the script is repeatable instead of accumulating state.
TX=a1000000-0000-4000-8000-000000000001; TY=a1000000-0000-4000-8000-000000000002
UX=a1000000-0000-4000-8000-000000000011; UY=a1000000-0000-4000-8000-000000000012
UCOLX=a1000000-0000-4000-8000-000000000013; UMULTI=a1000000-0000-4000-8000-000000000014
UORPHAN=a1000000-0000-4000-8000-000000000015
MX=a1000000-0000-4000-8000-000000000021; MY=a1000000-0000-4000-8000-000000000022
MCOLX=a1000000-0000-4000-8000-000000000023
MMULTIX=a1000000-0000-4000-8000-000000000024; MMULTIY=a1000000-0000-4000-8000-000000000025
OURS="'$UX','$UY','$UCOLX','$UMULTI','$UORPHAN'"

# FK-safe teardown, children before parents, matched by PATTERN as well as by id so that rows left
# behind by an earlier run (which used random ids) cannot collide with the unique slug/email.
docker exec -i atlas-usrupdate-pg psql -U atlas -d atlas_repro -q >/dev/null <<SQL
DELETE FROM company_user_role WHERE company_user_id IN (
  SELECT cu.id FROM company_user cu
   WHERE cu.user_id IN (SELECT id FROM app_user WHERE email LIKE 'a1-%@example.invalid')
      OR cu.company_id IN (SELECT id FROM company WHERE slug IN ('tenant-x-a1','tenant-y-a1')));
DELETE FROM company_user WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE 'a1-%@example.invalid')
    OR company_id IN (SELECT id FROM company WHERE slug IN ('tenant-x-a1','tenant-y-a1'));
UPDATE company SET created_by = NULL
 WHERE created_by IN (SELECT id FROM app_user WHERE email LIKE 'a1-%@example.invalid');
DELETE FROM app_user WHERE email LIKE 'a1-%@example.invalid';
DELETE FROM company WHERE slug IN ('tenant-x-a1','tenant-y-a1') OR id IN ('$TX','$TY');
SQL

docker exec -i atlas-usrupdate-pg psql -U atlas -d atlas_repro -q >/dev/null <<SQL
INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, main_email, address_json) VALUES
 ('$TX','Tenant X LTDA','Tenant X','FX-REPRO-A1','tenant-x-a1','ACTIVE','LEGAL_ENTITY','x-a1@example.invalid','{}'::jsonb),
 ('$TY','Tenant Y LTDA','Tenant Y','FY-REPRO-A1','tenant-y-a1','ACTIVE','LEGAL_ENTITY','y-a1@example.invalid','{}'::jsonb);

INSERT INTO app_user (id, email, username, name, password_hash, status) VALUES
 ('$UX','a1-adminx@example.invalid','a1_adminx','Tenant X Admin','$HASH','ACTIVE'),
 ('$UY','a1-victimy@example.invalid','a1_victimy','Victim Admin','$HASH','ACTIVE'),
 ('$UCOLX','a1-colx@example.invalid','a1_colx','Tenant X Colleague','$HASH','ACTIVE'),
 ('$UMULTI','a1-multi@example.invalid','a1_multi','Multi Tenant Person','$HASH','ACTIVE'),
 ('$UORPHAN','a1-orphan@example.invalid','a1_orphan','No Membership Person','$HASH','ACTIVE');

INSERT INTO company_user (id, company_id, user_id, status) VALUES
 ('$MX','$TX','$UX','ACTIVE'),
 ('$MY','$TY','$UY','ACTIVE'),
 ('$MCOLX','$TX','$UCOLX','ACTIVE'),
 ('$MMULTIX','$TX','$UMULTI','ACTIVE'),
 ('$MMULTIY','$TY','$UMULTI','ACTIVE');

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
SQL

# A half-seeded fixture makes every verdict below meaningless, so refuse to report one.
# 5 ACTIVE memberships is the correct shape: 4 users have one each, the multi-tenant person has
# two, and the orphan deliberately has none.
if ! q "SELECT COUNT(*) FROM company_user WHERE user_id IN ($OURS) AND status='ACTIVE'" | grep -qx 5; then
  say "  FATAL: fixture incomplete (expected 5 ACTIVE memberships), aborting"; exit 1
fi

say "tenant X (attacker) company=$TX user=$UX membership=$MX"
say "tenant Y (victim)   company=$TY user=$UY membership=$MY"
say "colleague of X      user=$UCOLX membership=$MCOLX"
say "multi-tenant person user=$UMULTI memberships=$MMULTIX (X) + $MMULTIY (Y)"
say "no-membership person user=$UORPHAN"

login() { # email companyId(optional) -> token
  local body
  if [ -n "${2:-}" ]; then body="{\"email\":\"$1\",\"password\":\"$PASS\",\"companyId\":\"$2\"}"
  else body="{\"email\":\"$1\",\"password\":\"$PASS\"}"; fi
  curl -s -X POST $API/internal/auth/login -H 'Content-Type: application/json' -d "$body" \
    | python3 -c 'import sys,json;d=json.load(sys.stdin);print(d.get("accessToken") or d.get("token") or "")' 2>/dev/null
}
claims() { python3 -c '
import sys,base64,json
p=sys.argv[1].split(".")[1]; p+="="*(-len(p)%4)
print("roles=%s company_id=%s sub=%s" % (json.loads(base64.urlsafe_b64decode(p))["roles"],
      json.loads(base64.urlsafe_b64decode(p)).get("company_id"), json.loads(base64.urlsafe_b64decode(p)).get("sub")))
' "$1"; }

TOKX="$(login a1-adminx@example.invalid)"
TOKY="$(login a1-victimy@example.invalid)"

# A PLATFORM_ADMIN token issued by the product. The login must name the tenant explicitly: when a
# user holds PLATFORM_ADMIN on any active membership, AuthServiceImpl.resolveLoginWithoutCompany
# returns companyUser = null, so the token comes out with company_id = null and every
# @TenantScoped route refuses it. That is the product's own platform-login shape, not a script bug.
docker exec -i atlas-usrupdate-pg psql -U atlas -d atlas_repro -q >/dev/null \
  -c "INSERT INTO company_user_role (company_user_id, role_id) SELECT '$MX', id FROM role WHERE code='PLATFORM_ADMIN';"
TOKPLAT="$(login a1-adminx@example.invalid "$TX")"

for t in TOKX TOKY TOKPLAT; do
  if [ -z "${!t}" ]; then say "  FATAL: could not mint $t; refusing to report a verdict built on 401s"; exit 1; fi
done
say "COMPANY_ADMIN(X) token: $(claims "$TOKX")"
say "COMPANY_ADMIN(Y) token: $(claims "$TOKY")"
say "PLATFORM_ADMIN    token: $(claims "$TOKPLAT")"

# ------------------------------------------------------------------ [2] ownership proof
say ""
say "--- [2] ownership proof: who belongs to which tenant, read from the DB ---"
say "  victim   app_user $UY ACTIVE memberships in tenant X: $(q "SELECT COUNT(*) FROM company_user WHERE user_id='$UY' AND company_id='$TX' AND status='ACTIVE'")"
say "  victim   app_user $UY ACTIVE memberships total:       $(q "SELECT COUNT(*) FROM company_user WHERE user_id='$UY' AND status='ACTIVE'")"
say "  multi    app_user $UMULTI memberships:                 $(q "SELECT string_agg(company_id::text,',' ORDER BY company_id) FROM company_user WHERE user_id='$UMULTI' AND status='ACTIVE'")"
say "  orphan   app_user $UORPHAN memberships:               $(q "SELECT COUNT(*) FROM company_user WHERE user_id='$UORPHAN'")"

name_of()    { q "SELECT name FROM app_user WHERE id='$1'"; }
stamp_of()   { q "SELECT updated_at FROM app_user WHERE id='$1'"; }
put()        { curl -s -o /tmp/opencode/put-body.txt -w '%{http_code}' -X PUT "$API/internal/users/$1" \
                  -H "Authorization: Bearer $2" -H 'Content-Type: application/json' \
                  -d "{\"name\":\"$3\"}"; }

# ------------------------------------------------------------------ [3] BEFORE
say ""
say "--- [3] BEFORE ---"
say "  victim   app_user $UY name=$(name_of "$UY")"
say "  colleague app_user $UCOLX name=$(name_of "$UCOLX")"
say "  multi    app_user $UMULTI name=$(name_of "$UMULTI")"
say "  orphan   app_user $UORPHAN name=$(name_of "$UORPHAN")"

# ------------------------------------------------------------------ [4] THE BREACH
say ""
say "--- [4] BREACH: COMPANY_ADMIN of tenant X renames the app_user of tenant Y ---"
say "  victim has NO membership in tenant X -> it is not X's to write"
c=$(put "$UY" "$TOKX" "HIJACKED-BY-TENANT-X")
say "  COMPANY_ADMIN(X) PUT /internal/users/{victim}    -> HTTP $c"
say "  DB app_user $UY name=$(name_of "$UY")   <<< verdict read from the DB, not from the body"

# ------------------------------------------------------------------ [5] the orphan shape
say ""
say "--- [5] app_user with NO membership in any tenant ---"
c=$(put "$UORPHAN" "$TOKX" "HIJACKED-ORPHAN")
say "  COMPANY_ADMIN(X) PUT /internal/users/{orphan}    -> HTTP $c"
say "  DB app_user $UORPHAN name=$(name_of "$UORPHAN")"

# ------------------------------------------------------------------ [6] the legitimate in-tenant update
say ""
say "--- [6] LEGITIMATE: COMPANY_ADMIN of X renames a member of its OWN tenant ---"
c=$(put "$UCOLX" "$TOKX" "Colleague Renamed By X")
say "  COMPANY_ADMIN(X) PUT /internal/users/{colleague-X} -> HTTP $c"
say "  DB app_user $UCOLX name=$(name_of "$UCOLX")"

# ------------------------------------------------------------------ [7] the multi-tenant person
say ""
say "--- [7] MULTI-TENANT person: updatable by ANY tenant the person belongs to ---"
c=$(put "$UMULTI" "$TOKX" "Renamed By Tenant X")
say "  COMPANY_ADMIN(X) PUT /internal/users/{multi}       -> HTTP $c"
say "  DB app_user $UMULTI name=$(name_of "$UMULTI")"
c=$(put "$UMULTI" "$TOKY" "Renamed By Tenant Y")
say "  COMPANY_ADMIN(Y) PUT /internal/users/{multi}       -> HTTP $c"
say "  DB app_user $UMULTI name=$(name_of "$UMULTI")"

# ------------------------------------------------------------------ [8] the platform
say ""
say "--- [8] CONTROL: PLATFORM_ADMIN keeps global reach over app_user ---"
c=$(put "$UY" "$TOKPLAT" "Renamed By Platform")
say "  PLATFORM_ADMIN  PUT /internal/users/{victim}       -> HTTP $c"
say "  DB app_user $UY name=$(name_of "$UY")"
c=$(put "$UORPHAN" "$TOKPLAT" "Renamed Orphan By Platform")
say "  PLATFORM_ADMIN  PUT /internal/users/{orphan}       -> HTTP $c"
say "  DB app_user $UORPHAN name=$(name_of "$UORPHAN")"

# ------------------------------------------------------------------ [9] anti-oracle: the shape of the 404
say ""
say "--- [9] ANTI-ORACLE: cross-tenant must be indistinguishable from 'does not exist' ---"
NONEXIST=$(uuidgen)
b1=$(curl -s -X PUT "$API/internal/users/$UY" -H "Authorization: Bearer $TOKX" \
      -H 'Content-Type: application/json' -d '{"name":"probe"}')
b2=$(curl -s -X PUT "$API/internal/users/$NONEXIST" -H "Authorization: Bearer $TOKX" \
      -H 'Content-Type: application/json' -d '{"name":"probe"}')
say "  victim of another tenant  -> $b1"
say "  id that does not exist    -> $b2"
if [ "$b1" = "$b2" ]; then say "  IDENTICAL -> the refusal does not reveal that the resource exists"
else say "  DIFFERENT -> the refusal is an oracle"; fi

# ------------------------------------------------------------------ [10] no write on refusal
say ""
say "--- [10] a refused update writes nothing: name and updated_at both pinned ---"
q "UPDATE app_user SET name='Victim Admin', updated_at=now() WHERE id='$UY'" >/dev/null
b4=$(stamp_of "$UY"); n4=$(name_of "$UY")
c=$(put "$UY" "$TOKX" "SHOULD-NOT-APPLY")
say "  COMPANY_ADMIN(X) PUT /internal/users/{victim}    -> HTTP $c"
say "  DB name:       $(name_of "$UY")   (was: $n4)"
say "  DB updated_at: $(stamp_of "$UY")   (was: $b4)"
if [ "$(stamp_of "$UY")" = "$b4" ]; then say "  updated_at UNCHANGED -> the UPDATE statement never ran"
else say "  updated_at MOVED -> the row was written"; fi

# ------------------------------------------------------------------ [11] neighbours still reachable
say ""
say "--- [11] the tenant-scoped neighbour was NOT touched by this fix ---"
c=$(put "$UY" "$TOKY" "Renamed By Owning Tenant Y")
say "  COMPANY_ADMIN(Y) PUT /internal/users/{victim}    -> HTTP $c   (victim IS a member of Y)"
say "  DB app_user $UY name=$(name_of "$UY")"

say ""
say "=== finished $(date -Is) :: $MODE ==="