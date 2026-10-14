# P9 / B9.2 — Code Review (persistido)

> Feature: `acl-secure-by-default` · Batch: **B9.2** (Review final / security sign-off)
> Microtask: `MT-B9.2-02` (invoke fullstack code reviewer after final source/test change).
> Owner da persistência: security-engineer · Date: 2026-10-14.
> Fonte do veredito: relatório do `code-reviewer` já executado sobre **HEAD `35281d8`**
> (`35281d8ba7e72ab858f7263eb9447b4b9ec13d9a`). Este arquivo **persiste** o
> conteúdo; não re-executa nem reescreve o veredito.

---

## 1. Veredito

**APPROVED** — sobre HEAD `35281d8`, após a última alteração de código (o
`code-reviewer` foi invocado depois da última mudança do bundle).

| Severidade | Quantidade |
|---|---|
| 🔴 Crítico | **0** |
| 🟡 Atenção | **2** (detalhe §3) |
| 🟢 Sugestão | **3** |

> ⚠️ **Discrepância de contagem declarada (não maquiada).** O cabeçalho do
> relatório original resume "0 🔴, 1 🟡, 3 🟢", mas os achados **enumerados**
> são **dois** 🟡 (`🟡-1` atribuição de escopo e `🟡-2` performance/N+1) e três
> 🟢. A fonte autoritativa é a **lista enumerada** de achados, não o cabeçalho.
> Este arquivo registra **2 🟡 / 3 🟢**. Ambos os 🟡 são tratados em
> `security-review.md` §5 (`MT-B9.2-04`).

---

## 2. Atribuição do escopo revisado

- **In-scope (módulos-foco do bundle ACL):** `backend/access-control/**`,
  `backend/document/**` (ACL), `backend/security/**`,
  `backend/commons/{api,impl}/**`, `backend/bootstrap` (config/Flyway/tests ACL).
- **Estado da árvore nos módulos-foco:** **zero alteração não-commitada** —
  `git status --porcelain -- backend/access-control/ backend/document/
  backend/security/ backend/commons/` retorna **vazio**. O código da feature está
  commitado; o reviewer revisou o código real do RC, não um diff pendente.
- **Fora de escopo (declarado):** `backend/identity/**` e arquivos dos ciclos em
  andamento `acl-global-row-scope` / `acl-root-admin-carrier-invariant`. Não são
  código desta feature (ver `security-review.md` §5, achado 🟡-1).

---

## 3. Achados enumerados

### 🟡-1 — Escopo / atribuição de sujeira (11 arquivos de teste do `bootstrap`)

**Descrição.** Arquivos de teste do `bootstrap` in-scope aparecem sujos
(modificados/untracked) por **conteúdo do ciclo paralelo**
`acl-root-admin-carrier-invariant`: migrations untracked `V20261010001`,
`V20261010002`, `V20261012001` (identity) e `AclSnapshotConsistencyIT` que
**asserta `applied == 30`** (linha 351). O código de produção dos módulos-foco
(`access-control`, `document`, `security`, `commons`) **não tem alteração
não-commitada**.

**Verificação independente (security-engineer).**

```sh
git status --porcelain -- backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/
#  M .../accesscontrol/AclSnapshotConsistencyIT.java
#  M .../accesscontrol/PlatformAdminNominationBrokenTenantIT.java
#  M .../accesscontrol/TenantRootConvergenceMigrationIT.java
#  M .../identity/CompanyUserOnboardingIT.java
# ?? .../accesscontrol/TenantAdminRecoveryPortIT.java
# ?? .../identity/ActiveAdminReaderEquivalenceIT.java
# ?? .../identity/GlobalBlockBackfillCompanyIsolationIT.java
# ?? .../identity/GlobalBlockBackfillRollbackIT.java
# ?? .../identity/GlobalBlockCascadeIT.java
# ?? .../identity/SuspensionProvenanceConstraintIT.java
# (mais 1: bootstrap/schema/SchemaAlignmentTest.java, modificado, não-IT)
```

- **10 ITs** do `bootstrap` sujos (4 `M` + 6 `??`) + **1** `SchemaAlignmentTest`
  (`M`, não-IT) = **11 arquivos de teste** — reconcilia com o "11" do relatório.
- **0** arquivos sujos em `access-control/`, `document/`, `security/`, `commons/`.

**Tratamento:** RESOLVIDO quanto a esta feature — a sujeira é **fora de escopo**
(módulo `identity` + ciclos paralelos) e não toca o código ACL. Ver
`security-review.md` §5.

### 🟡-2 — Performance: N+1 proporcional à profundidade (write-path)

**Localização.**
- `backend/access-control/impl/.../service/AclManageGuard.java:88-104`
  (`ancestorChain`) — chama `inheritanceReader.ancestorIds(...)` (que já carrega
  a cadeia completa com flags via query batch `folderRepository.findByIds`),
  **descarta as flags** (`.map(node -> node.id())`) e então itera chamando
  `inheritanceReader.inheritPermissions(...)` **por ancestral**.
- `backend/document/impl/.../acl/DocumentNodeInheritanceReader.java:63-65`
  (`ancestorIds`) — `.stream().map(node -> node.id()).toList()` descarta os
  `PathNode` já montados por `AclContextAssembler.documentChain/folderChain`.
- `inheritPermissionsBatch` **existe**
  (`DocumentNodeInheritanceReader:79-95`) mas não é usado por esse caminho.

**Efeito:** N consultas linha-a-linha onde N = profundidade da pasta (cadeia de
ancestrais). Não é N+1 de lista paginada — é o caminho de autorização de escrita
de **um** nó (`requireManage` / PUT permissions / set-inheritance).

**Tratamento:** JUSTIFICADO (impacto limitado + risco aceito + follow-up). Ver
`security-review.md` §5.

### 🟢-1 — `NodeGrantRepository.findOrphanResourceIds` (`:175-193`)

`target` interpola `"folders"`/`"documents"` derivado de **enum fechado**
`ResourceType` e `limit` normalizado por `Math.max(limit, 1)` (int). **Não
injetável.** A doc do método diverge levemente do SQL (usa `NOT EXISTS` + `GROUP
BY`, não o descrito). Sugestão aceita como documentação, sem ação bloqueante.

### 🟢-2 — Imports de pacote legado `br.com.fusionlf.atlas.ecm.*`

Presentes em `access-control`/`security` (ex.: `AclManageGuard:3`
`TenantResourceNotFoundException`, `JwtAuthenticationFilter:3-4`). **Pré-existente**
(não introduzido por esta feature); refinamento de pacote fora do escopo do B9.2.

### 🟢-3 — `JwtAuthenticationFilter:59` — `log.debug("JWT authentication failed: {}", e.getMessage())`

Log de mensagem de exceção de validação JWT em `debug`. Não loga o token. Risco
residual baixo: uma mensagem de exceção de terceiro poderia, em tese, carregar
fragmento do material. Recomendação (não bloqueante): logar apenas o **tipo** da
exceção. Aceito como sugestão.

---

## 4. Escopo documental pós-implementação (B9.2 edge case)

O BDD Edge de B9.2 (TASKS linha 1252) exige que uma mudança **somente de
documentação** após a implementação **não** reutilize o status de code review
como aprovação de implementação. Este arquivo **persiste** o veredito do
`code-reviewer` sobre o código em HEAD `35281d8`; não é uma nova aprovação de
implementação. As evidências P9 (`bundle-manifest.md`, `version-and-order.md`,
este arquivo e `security-review.md`) são **documentos**, não mudanças de código.

## 5. Resultado

- `code_review_status` recomendado: **passed** (0 🔴; 2 🟡 resolvidos/justificados
  em `security-review.md` §5).
- Consumidor downstream: `security-review.md` (§5 resolve/justify por achado).
