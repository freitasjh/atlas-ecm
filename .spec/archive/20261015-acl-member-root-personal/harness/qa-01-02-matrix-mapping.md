# QA-01 (matriz SEC) + QA-02 (multi-tenant) — cobertura e lacunas

## Bloqueio de gate (QA-01/QA-02 como arquivos novos)
`qa-engineer` NAO pode criar arquivos fora de `harness/`:
- `.opencode/plugins/gate.js:447` -> `agent === "qa-engineer" && !isHarnessScoped(path)` => `DenyError qa-scope-violation`.
- `isHarnessScoped()` (gate.js:379) aceita apenas path **relativo** `harness/...`.
- O tool `write` exige path absoluto; `normalizePath` (gate.js:371) remove as barras iniciais, entao um absoluto
  vira `home/joao/...` e nunca casa `harness/`. Resultado: o qa-engineer nao consegue gravar nem o proprio
  `harness/` por caminho absoluto, e muito menos `backend/**/src/test/**`.
- Por isso `AclMemberRootPersonalIT` (QA-02) e `AclMemberRootPersonalSecMatrixIT` (QA-01) NAO foram criados aqui.
  Prova de que a matriz comportamental esta verde = a suite H1 (1897/0/0/0) sobre os ITs existentes abaixo.
  Acao: orquestrador delega a criacao dos dois arquivos ao `developer-engineer`; a QA re-executa.

## QA-01 — matriz SEC: item -> prova existente (verde em H1)
| Item | Propriedade | Prova (IT, tests=pass) |
|---|---|---|
| SEC-MR-01 | baseline raiz NAO propaga ao conteudo | RootBaselineScopeIT (3): root 200 + filho 404 + resolver node-local; RootSystemBaselineIT (2) |
| SEC-MR-01c | controle-off: sem baseline membro NAO le a raiz | (nao existe IT dedicado; o par root-200/filho-404 ja e nao-vacuo pois a rota 200 exige o baseline) |
| SEC-MR-02 | subtree pessoal (pasta+documento) walk-up `personal` | **LACUNA**: nenhum IT assere o campo `personal` no DTO. Coberto so por unit (FolderWebMapperTest). GAP. |
| SEC-MR-03 | veto replaceAll: dono->terceiro 403; terceiro 404 anti-oracle; corporativa 200 | PersonalFolderVetoIT (8) |
| SEC-MR-04 | veto setInheritance: 422 PERSONAL_FOLDER_INHERITANCE_FORBIDDEN | PersonalFolderVetoIT.whenOwnerReopensInheritance_then422 |
| SEC-MR-05 | delete MANAGE do dono 409; move 422 | PersonalFolderVetoIT.whenOwnerRemovesOwnManage_then409 + whenThePersonalFolderIsMutated_then422 |
| SEC-MR-06 | 422 ROOT_EVERYONE_IS_SYSTEM_OWNED, zero MANUAL | RootEveryoneSystemOwnedIT (1) |
| SEC-MR-07 | 409 ROOT_BASELINE_REQUIRED no DELETE do baseline; PUT preserva | RootSystemBaselineIT (2) |
| SEC-MR-08 | 429 quota (50/5000) e rate (30/min) | RootFolderQuotaRateLimitIT (3) |
| SEC-MR-09 | anti-oracle 404 cross-tenant (raiz/conteudo/permissao) | TenantIsolationACLIT (5) + SubjectTenantIT (11) |
| RF-01/C7 | membro cria na raiz -> 201 + MANAGE | RootMemberFolderCreationIT (1) + H3 browser (POST /internal/folders 201) |

## QA-02 — multi-tenant
| Propriedade | Prova |
|---|---|
| 2 tenants disjuntos: raiz/conteudo/permissao cross-tenant 404 e nada muda | TenantIsolationACLIT (5) |
| subjects cross-tenant byte-identicos | SubjectTenantIT (11) |
| backfill M3 por tenant + replay no-op | PersonalFolderBackfillIT (3) |
| gate "todo ACTIVE tem pasta" | ActiveMemberHasPersonalFolderGateIT (4) |
| **LACUNA**: area PESSOAL cross-tenant (personal folder de A invisivel a B; backfill dos DOIS tenants) | nao ha IT dedicado -> deve entrar em AclMemberRootPersonalIT |

## Espec dos 2 arquivos a criar (para o developer-engineer)
- `AclMemberRootPersonalSecMatrixIT` (bootstrap/it/accesscontrol): metodos nomeados `SEC-MR-01..09`, cada um com
  par de controle nao-vacuo (ex.: 403 pessoal + 200 corporativa; 422 EVERYONE + baseline intacto; 429 acima + 201 no limite).
  GAP a fechar: SEC-MR-02 assere `GET /internal/folders/{subpessoal}` e
  `GET /internal/folders/{pessoal}/documents` => `$.personal == true` (walk-up em pasta E documento),
  com controle numa pasta corporativa => `$.personal == false`.
- `AclMemberRootPersonalIT` (bootstrap/it/accesscontrol): coluna A = FIXTURE_COMPANY, coluna B = tenant novo;
  (a) membro A le SO a raiz A (raiz B => 404 byte-identico a id inexistente, simetrico);
  (b) area pessoal de A invisivel a B e vice-versa (owner A 200 `personal=true`, B 404);
  (c) M3 roda sobre os DOIS tenants: cada membership ACTIVE ganha exatamente 1 pasta + grant; replay no-op;
  (d) probe cross-tenant nao altera `node_grant`/`acl_audit_event` do outro tenant.
