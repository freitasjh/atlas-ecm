# P9 / B9.1 — Version & Order Evidence

> Feature: `acl-secure-by-default` · Batch: **B9.1** (Release/Bundle)
> Microtasks: `MT-B9.1-02` (checksums/versions/global order), `MT-B9.1-03`
> (no placeholder migration, no phase-only deploy path).
> Owner: developer-engineer · Date: 2026-10-14.
>
> Scope: inventário + validação. ZERO alteração de código, migration, config,
> frontend. Nenhuma migration foi criada ou editada nesta batch.

## 1. Fonte de verdade consultada

| Fonte | Uso |
|---|---|
| `backend/bootstrap/src/main/resources/application.properties` | `spring.flyway.locations` (6 locations) |
| `backend/bootstrap/pom.xml` | dependências de todos os `*-dbupdate` |
| `backend/pom.xml` | módulos do reator |
| `.spec/backend/acl-secure-by-default/SPEC.md` §7.2/§13.2 | ordem lógica e ownership |
| `.spec/backend/acl-secure-by-default/TASKS.md` §7 B9.1 | critério de aceite |

## 2. Ordem lógica obrigatória `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`

| ID lógico | Versão física | Arquivo | Owner path | DDL efetiva |
|---|---|---|---|---|
| ACL-PROC | `V20260924001` | `acl_provenance_manifest.sql` | `access-control/dbupdate` | `ALTER node_grant ADD grant_origin` + CHECK + `CREATE node_grant_seed_manifest` |
| ACL-AUDIT | `V20260924002` | `create_acl_audit.sql` | `access-control/dbupdate` | `CREATE acl_audit_operation` + `acl_audit_event` + FKs/CHECKs/índices |
| DOC-ROOT | `V20260924003` | `normalize_doc_roots.sql` | `document/dbupdate` | `UPDATE folders SET inherit_permissions = FALSE ...` (raízes) |
| ACL-REV | `V20260924004` | `acl_seed_reversal.sql` | `access-control/dbupdate` | captura manifest + remove somente seed legado |

**Veredito:** `20260924001 < 20260924002 < 20260924003 < 20260924004` ✅ — a ordem
física confere com a ordem lógica exigida pela SPEC §13.2/§7.2.

Prova por leitura direta do conteúdo (não só do nome):
- `V20260924001` → `ALTER TABLE ... node_grant ADD COLUMN grant_origin` + `chk_node_grant_origin` (MANUAL/ROOT_SEEDER/LEGACY_SEED) + `node_grant_seed_manifest`.
- `V20260924002` → `acl_audit_operation` + `acl_audit_event`, `retention_until` `INTERVAL '7 years'`, `chk_acl_audit_event_subject_action`.
- `V20260924003` (document) → único `UPDATE folders SET inherit_permissions = FALSE`; fecha raízes.
- `V20260924004` → `INSERT INTO node_grant_seed_manifest ... JOIN folders root ... code='ROOT'` com `source_migration='V20260912006__backfill_root_grants.sql'`, depois delete.

## 3. Ownership `folders` (DOC-ROOT exclusivo)

- **DOC-ROOT é o único escritor de `folders.inherit_permissions`.** Grep em todo
  `backend/*/dbupdate/src/main/resources/db/migration/**`:
  - `access-control` → **2 arquivos** referenciam `folders` (`V20260912006__backfill_root_grants.sql`, `V20260924004__acl_seed_reversal.sql`) e ambos são **leitura** (`SELECT ... FROM folders`, `JOIN folders`). Nenhum `ALTER TABLE folders` / `UPDATE folders` / `DELETE FROM folders` em access-control.
  - Único `UPDATE folders SET inherit_permissions` no reator: `V20260924003__normalize_doc_roots.sql` (document).
- **Veredito:** ownership SPEC §7.2 respeitado ✅.

Comando (reproduzível):
```sh
grep -rin "folders" backend/access-control/dbupdate/src/main/resources/db/migration/
grep -rln "UPDATE folders" backend/*/dbupdate/src/main/resources/db/migration/
```

## 4. Sequência global de versões (30 arquivos, sem colisão)

Locations (`application.properties`):
`company, identity, organization, metadata, document, access-control` — todas
carregadas pelo mesmo Flyway do `bootstrap`.

| # | Versão | Domínio | # | Versão | Domínio |
|---|---|---|---|---|---|
| 1 | `V20260903001` | company | 16 | `V20260912002` | document |
| 2 | `V20260903002` | identity | 17 | `V20260912006` | access-control |
| 3 | `V20260905001` | company | 18 | `V20260912007` | access-control |
| 4 | `V20260905002` | identity | 19 | `V20260912008` | identity |
| 5 | `V20260906001` | identity | 20 | **`V20260924001`** | access-control (ACL-PROC) |
| 6 | `V20260907001` | identity | 21 | **`V20260924002`** | access-control (ACL-AUDIT) |
| 7 | `V20260909001` | organization | 22 | **`V20260924003`** | document (DOC-ROOT) |
| 8 | `V20260910001` | organization | 23 | **`V20260924004`** | access-control (ACL-REV) |
| 9 | `V20260910002` | metadata | 24 | `V20260925001` | identity |
| 10 | `V20260910003` | document | 25 | `V20260926001` | access-control |
| 11 | `V20260910004` | document | 26 | `V20260927001` | document |
| 12 | `V20260910005` | document | 27 | `V20260928001` | document |
| 13 | `V20260910006` | document | 28 | `V20261010001` | identity |
| 14 | `V20260911001` | identity | 29 | `V20261010002` | identity |
| 15 | `V20260912001` | access-control | 30 | `V20261012001` | identity |

- **Duplicatas de versão:** nenhuma (prova: `... | sed 's/__.*//' | sort | uniq -d` → vazio).
- **Placement Load:** cada versão aparece em exatamente uma location.
- Totais por domínio: company 2, identity 10, organization 2, metadata 1,
  document 8, access-control 7 = **30 migrations**.

> **Nota de estado (ver `bundle-manifest.md` §4):** a SPEC/TASKS declaram o
> baseline "25 migrations aplicadas (2026-09-27)". A contagem real de arquivos
> nunca foi 25: no commit E1 (`200dbf1`) e no HEAD (`35281d8`) o repo tem **27**
> `V*.sql`; a árvore atual soma **3 untracked** (`V20261010001/2`,
> `V20261012001`, identity) → **30**. O "25" é contagem de
> `flyway_schema_history` de um banco, não do bundle. Os 3 untracked vêm dos
> ciclos em andamento `acl-global-row-scope` / `acl-root-admin-carrier-invariant`.
> Não é artefato ausente — é o bundle real do RC, adiante do baseline
> declarado. Declarado, não maquiado.

## 5. Prova de AUSÊNCIA de migration placeholder

Critério (SPEC §7.2/§7.3, PLAN §44/§176): **nenhuma versão placeholder** é
reservada, nenhuma migration é comentário puro ou consome versão sem efeito de
schema.

Método: para cada `V*.sql`, contam-se linhas não-vazias/não-comentário e
comandos DDL/DML. Placeholder = arquivo sem DDL com versão reservada.

```sh
for f in $(find backend -path '*/src/main/resources/db/migration/*' -name '*.sql'); do
  lines=$(grep -cvE '^\s*(--.*)?$' "$f")
  ddl=$(grep -ciE 'create|alter|insert|update|delete|drop|select|grant|set ' "$f")
  printf '%-95s nonblank=%-5s ddl=%s\n' "$(basename $f)" "$lines" "$ddl"
done
```

Resultado: **30/30** arquivos com `nonblank ≥ 1` **e** `ddl ≥ 1`. Nenhum arquivo
vazio (prova de tamanho: `find ... -size -10c` → vazio). Nenhum keyword
`placeholder/TODO/FIXME/XXX/NOOP` em qualquer migration (grep → sem hits). Os
`.gitkeep` existentes (`document`, `metadata`) **não** são `V*.sql` e não
consomem versão Flyway.

**Veredito:** zero migration placeholder ✅.

## 6. Prova de AUSÊNCIA de caminho de deploy fase-única

Critério (SPEC §12.3/§13.2, PLAN §10/§161/§325, TASKS §8 D2): produção recebe o
**bundle completo**; P0–P9 **não** são deploys isolados; não existe artefato
"bypass-only".

Evidências verificadas:
1. **`bootstrap/pom.xml` agrega TODOS os `*-dbupdate`** — `company-dbupdate`,
   `identity-dbupdate`, `organization-dbupdate`, `metadata-dbupdate`,
   `document-dbupdate`, `access-control-dbupdate`. Um deploy do `bootstrap`
   carrega, por construção, todas as 6 locations de migration. Não há artefato
   que exclua um domínio.
2. **`application.properties` único** — um só arquivo, com as 6 locations. Não
   existe `application-{phase}.properties` nem perfil que reduza locations.
3. **Único perfil Maven = `integration`** (teste). Nenhum perfil `deploy`/
   `release`/`phase` que recorte o bundle (grep `<profile>` no reator).
4. **Sem artefato de deploy por fase** — nenhum `Dockerfile`, nenhum script de
   deploy, nenhum CI job. `docker/docker-compose-postgresql.yml` é Postgres
   local de dev/H3 (comentário no topo declara explicitamente que os ITs não o
   usam). Não há pipeline que aplique ACL-PROC sozinho, ACL-AUDIT sozinho, etc.
5. **D0–D4 são gates operacionais separados** (TASKS §8), fora do reator de
   build; `D2` aplica as 4 migrations na ordem e "deploy complete bundle ...
   no phase-only artifact" (`MT-D2-04`). Nada disso é executado nesta batch.

**Veredito:** não existe caminho de deploy fase-única/bypass-only ✅.

## 7. Resultado G9A (parcial — bundle manifest completo exigido)

| Checagem | Resultado |
|---|---|
| Ordem `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV` | ✅ |
| Owner `folders` = DOC-ROOT exclusivo | ✅ |
| Versões globais sem colisão | ✅ |
| Migration placeholder | ✅ nenhuma |
| Caminho fase-única / bypass-only | ✅ nenhum |
| Números maquiados | ✅ nenhum (discrepância 25→30 declarada em §4) |

G9A **completo** somente com `bundle-manifest.md` (checksums + H1) anexado.
