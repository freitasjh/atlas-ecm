# Atlas ECM — instalação on-premise single-tenant (API-only)

Este runbook instala o pacote **API-only** de C-07 em uma VM com Docker. Ele usa o compose real
`docker/docker-compose.onprem.yml` e os endpoints já versionados. Não há frontend, Nginx,
OnlyOffice, license server, quota ou RBAC novo nesta entrega.

**Tempo alvo:** ≤ 30 min desde o `docker load` até o `down -v`, incluindo as verificações abaixo.
Se qualquer etapa falhar, pare, corrija a causa e reinicie pelo `down -v`; não desative healthcheck
nem esconda erro de log.

A execução literal por operador humano na bancada é uma verificação **HITL** (caso (i) do roadmap).
O smoke automatizado `OnPremSmokeIT` já cobre o mesmo fluxo com Docker; a bancada ainda precisa ser
cronometrada e assinada por um operador quando houver disponibilidade.

## 1. Pré-requisitos

- Docker 24+ com Compose v2 (`docker compose version`).
- `curl`, `openssl`, `base64`, `python3` e acesso ao diretório do repositório na VM.
- Diretório de segredos fora do repositório, com permissão restrita (por exemplo `/secure/atlas-ecm`).
- Em ambiente sem internet: as três imagens abaixo já carregadas no daemon Docker.

As imagens que precisam ser pré-carregadas são exatamente:

- `maven:3.9-eclipse-temurin-21` (builder da imagem da API);
- `eclipse-temurin:21-jre` (runtime da imagem da API);
- `postgres:16` (banco).

Em máquina com acesso às imagens, gere o bundle e carregue na VM **antes** do `up`:

```bash
docker save -o atlas-onprem-images.tar \
  maven:3.9-eclipse-temurin-21 \
  eclipse-temurin:21-jre \
  postgres:16

# Na VM:
docker load -i atlas-onprem-images.tar
docker image inspect maven:3.9-eclipse-temurin-21 >/dev/null
docker image inspect eclipse-temurin:21-jre >/dev/null
docker image inspect postgres:16 >/dev/null
```

Sem esse pré-carregamento, o `up -d --build --wait` tentará fazer `pull` e falhará em air-gap. A falha
é de pré-requisito de imagem, não de código.

## 2. Variáveis de ambiente (sem valores reais neste documento)

O compose exige `POSTGRES_PASSWORD`, `JWT_PRIVATE_KEY` e `JWT_PUBLIC_KEY`: não há default secreto.
`ATLAS_HTTP_PORT` é opcional (default `8080`). Exemplo de `.env` local — **substitua os placeholders
e nunca commite este arquivo**:

```dotenv
POSTGRES_DB=atlas_ecm
POSTGRES_USER=atlas
POSTGRES_PASSWORD=<senha_forte_gerada_fora_do_repo>
JWT_PRIVATE_KEY=<base64_der_da_chave_privada>
JWT_PUBLIC_KEY=<base64_der_da_chave_publica>
ATLAS_HTTP_PORT=8080
```

Os placeholders `POSTGRES_PASSWORD`, `JWT_PRIVATE_KEY` e `JWT_PUBLIC_KEY` devem ser preenchidos com
valores gerados na VM. As chaves JWT podem ser informadas como PEM completo ou como o corpo base64
DER em uma linha; o aplicativo remove cabeçalhos/espaços antes de decodificar. O exemplo abaixo gera
as chaves e um `.env` com valores reais **apenas no filesystem da VM**:

```bash
mkdir -p /secure/atlas-ecm
chmod 700 /secure/atlas-ecm
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 \
  -out /secure/atlas-ecm/jwt-private.pem
openssl pkey -in /secure/atlas-ecm/jwt-private.pem -pubout \
  -out /secure/atlas-ecm/jwt-public.pem

{
  printf 'POSTGRES_DB=atlas_ecm\n'
  printf 'POSTGRES_USER=atlas\n'
  printf 'POSTGRES_PASSWORD=%s\n' "$(openssl rand -base64 32 | tr -d '\n')"
  printf 'JWT_PRIVATE_KEY=%s\n' \
    "$(openssl pkey -in /secure/atlas-ecm/jwt-private.pem -outform DER | base64 -w0)"
  printf 'JWT_PUBLIC_KEY=%s\n' \
    "$(openssl pkey -in /secure/atlas-ecm/jwt-public.pem -pubout -outform DER | base64 -w0)"
  printf 'ATLAS_HTTP_PORT=8080\n'
} > .env
chmod 600 .env
export ATLAS_HTTP_PORT=8080
export ADMIN_EMAIL='admin@atlas.local'
export ADMIN_PASSWORD="$(openssl rand -base64 18 | tr -d '\n')"
```

Não use `set -x`, não cole tokens/senhas neste documento e não exponha o `.env` no contexto de build.
Após a subida, `docker compose logs --tail=80 app` não deve conter `Failed to parse JWT keys from env`;
se contiver, as chaves não foram aceitas e o aplicativo gerou par efêmero — pare e corrija o `.env`.

## 3. Subida

Execute na raiz do repositório. O nome de projeto isolado evita colisão com outros projetos no mesmo daemon:

```bash
docker compose --project-name atlas-ecm-onprem \
  -f docker/docker-compose.onprem.yml \
  --env-file .env up -d --build --wait
```

O `up` só termina quando `postgres` fica healthy (`pg_isready`) e a app responde
`GET /actuator/health` com `"status":"UP"`. Não contorne esse portão.

## 4. Verificação passo a passo

### 4.1 Health

```bash
curl -fsS "http://127.0.0.1:${ATLAS_HTTP_PORT:-8080}/actuator/health"
```

Esperado: corpo JSON com `"status":"UP"`. Qualquer outro resultado invalida os passos seguintes.

### 4.2 Migrations

```bash
docker compose --project-name atlas-ecm-onprem \
  -f docker/docker-compose.onprem.yml \
  --env-file .env exec -T postgres \
  psql -U atlas -d atlas_ecm -tAc \
  "SELECT (SELECT COUNT(*) FROM flyway_schema_history), (SELECT COUNT(*) FROM flyway_schema_history WHERE success = true), (SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank DESC LIMIT 1);"
```

Esperado exato: `41|41|20261216001`.

### 4.3 Registro do administrador inicial

`POST /internal/registrations` — esperado `201`, corpo com `companyId`, `accessToken` e
`roles` contendo `COMPANY_ADMIN`.

```bash
BASE_URL="http://127.0.0.1:${ATLAS_HTTP_PORT:-8080}"
REG_RAW=$(curl -sS -w '\n%{http_code}' -H 'Content-Type: application/json' \
  -d '{"company":{"legalName":"Atlas On Prem Ltda","tradeName":"Atlas On Prem","document":"12345678000195","slug":"atlas-onprem"},"admin":{"name":"Admin Atlas","email":"'"$ADMIN_EMAIL"'","password":"'"$ADMIN_PASSWORD"'"}}' \
  "${BASE_URL}/internal/registrations")
REG_STATUS="${REG_RAW##*$'\n'}"
REG_BODY="${REG_RAW%$'\n'*}"
test "$REG_STATUS" = "201" || { printf 'status inesperado no registro: %s\n' "$REG_STATUS"; exit 1; }
COMPANY_ID=$(printf '%s' "$REG_BODY" | python3 -c \
  'import json,sys; d=json.load(sys.stdin); assert "COMPANY_ADMIN" in d["roles"]; print(d["companyId"])')
```

### 4.4 Login real com `companyId`

`POST /internal/auth/login` — esperado `200`, corpo com `companyId`, `accessToken` e `COMPANY_ADMIN`.
O token do registro não é reutilizado; o login prova que a credencial funciona.

```bash
LOGIN_RAW=$(curl -sS -w '\n%{http_code}' -H 'Content-Type: application/json' \
  -d '{"email":"'"$ADMIN_EMAIL"'","password":"'"$ADMIN_PASSWORD"'","companyId":"'"$COMPANY_ID"'"}' \
  "${BASE_URL}/internal/auth/login")
LOGIN_STATUS="${LOGIN_RAW##*$'\n'}"
LOGIN_BODY="${LOGIN_RAW%$'\n'*}"
test "$LOGIN_STATUS" = "200" || { printf 'status inesperado no login: %s\n' "$LOGIN_STATUS"; exit 1; }
LOGIN_TOKEN=$(printf '%s' "$LOGIN_BODY" | python3 -c \
  'import json,sys; d=json.load(sys.stdin); assert "COMPANY_ADMIN" in d["roles"]; print(d["accessToken"])')
```

### 4.5 Pasta sob a raiz

`POST /internal/folders` — esperado `201` e `id` da pasta. A raiz não aceita documento diretamente.

```bash
FOLDER_RAW=$(curl -sS -w '\n%{http_code}' \
  -H "Authorization: Bearer ${LOGIN_TOKEN}" -H 'Content-Type: application/json' \
  -d '{"name":"runbook","parentId":null}' "${BASE_URL}/internal/folders")
FOLDER_STATUS="${FOLDER_RAW##*$'\n'}"
FOLDER_BODY="${FOLDER_RAW%$'\n'*}"
test "$FOLDER_STATUS" = "201" || { printf 'status inesperado na pasta: %s\n' "$FOLDER_STATUS"; exit 1; }
FOLDER_ID=$(printf '%s' "$FOLDER_BODY" | python3 -c \
  'import json,sys; print(json.load(sys.stdin)["id"])')
```

### 4.6 Upload na pasta criada

`POST /internal/documents` — esperado `201`, com `id` e `currentVersion` igual a `1`.
`documentTypeId` e `metadataJson` são omitidos.

```bash
printf 'conteudo do runbook on-premise\n' > /tmp/atlas-runbook.txt
UPLOAD_RAW=$(curl -sS -w '\n%{http_code}' \
  -H "Authorization: Bearer ${LOGIN_TOKEN}" \
  -F 'title=Runbook' -F "parentFolderId=${FOLDER_ID}" \
  -F 'file=@/tmp/atlas-runbook.txt;type=text/plain' \
  "${BASE_URL}/internal/documents")
UPLOAD_STATUS="${UPLOAD_RAW##*$'\n'}"
UPLOAD_BODY="${UPLOAD_RAW%$'\n'*}"
test "$UPLOAD_STATUS" = "201" || { printf 'status inesperado no upload: %s\n' "$UPLOAD_STATUS"; exit 1; }
printf '%s' "$UPLOAD_BODY" | python3 -c \
  'import json,sys; d=json.load(sys.stdin); assert d["currentVersion"] == 1; print(d["id"])'
```

## 5. Descida e limpeza

```bash
docker compose --project-name atlas-ecm-onprem \
  -f docker/docker-compose.onprem.yml \
  --env-file .env down -v
rm -f .env /tmp/atlas-runbook.txt
```

**Atenção:** `down -v` remove os volumes nomeados `postgres-data` e `atlas-storage`. Isso é
**perda de dados** definitiva do banco e dos arquivos enviados. Repetir o runbook após a descida cria
um tenant novo, sem resíduo do anterior. Se quiser preservar dados, não use `-v` e faça backup antes;
o critério desta capacidade é a reinstalação limpa.

## 6. Registro da execução humana (HITL)

O operador deve anotar, fora deste arquivo: versão do Docker/Compose, horário de início e fim,
duração total, resultado de cada verificação (health, `41|41|20261216001`, registro, login,
pasta, upload) e eventual desvio. O limite é ≤ 30 min. Enquanto essa execução não for feita, o
estado do ciclo registra a pendência HITL; o green do `OnPremSmokeIT` não substitui a assinatura humana.
