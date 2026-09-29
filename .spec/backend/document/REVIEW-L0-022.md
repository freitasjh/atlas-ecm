# REVIEW-L0-022 — Code review do lote **L0** (feature 022)

> **Tipo:** revisão de código (read-only). **Data:** 2026-09-28.
> **Lote:** L0 — coluna de dono no schema + D-B aplicado ao texto, **sem comportamento observável**.
> **Base:** `TASKS-022` §1 (L0-01..L0-07) · `SPEC-022` RF-05, INV-01, INV-04, INV-05, M-12 ·
> `PLAN-022` §2.1 + D-B · `DELTA-SPEC-022.md` (criado em L0-06).
> **Motivo da revisão:** o review externo foi tentado pelo dev e **falhou por limite de subagente**;
> H6 estava insatisfeito. Esta é a revisão que fecha H6.
> **Natureza:** o revisor **não** escreveu nem alterou código. Todas as manipulações de arquivo foram
> mutações temporárias com backup por checksum, **restauradas e verificadas** (ver §7).

---

## 🛡️ Resumo da Revisão

| Campo | Valor |
|---|---|
| **Status** | `CHANGES_REQUIRED` |
| **Severidade** | 🟡 Importante (1 achado 🟡 de segurança, 0 🔴) |
| **Match com a Spec** | **Sim**, com uma ressalva de escopo de decisão (ver §4.1) |
| 🔴 Crítico | **0** |
| 🟡 Atenção | **2** |
| 🟢 Sugestão | **5** |

**Veredito em uma linha:** o lote fez o trabalho difícil corretamente — a prova por mutação do gate
foi executada de verdade e mata as três mutações, e a IT prova que a unicidade vem do índice e não de
Java — mas o `ON DELETE RESTRICT` que você suspeitou ser um deadlock **não é** deadlock, e o
problema real que o lote tem é **outro**: o schema aceita dono de outro tenant, e isso não está
registrado em nenhum artefato.

---

## 1. Veredito sobre a assimetria de `ON DELETE` (item 1 — prioridade)

### 1.1 A premissa do pedido, verificada

Confirmei as quatro pernas no schema real:

| Fato | Verificado | Onde |
|---|---|---|
| `folders.created_by` é `ON DELETE SET NULL` | ✅ | `V20260910005__create_folders.sql:19` |
| `folders.parent_id` é `ON DELETE RESTRICT` | ✅ | `V20260910005__create_folders.sql:14` |
| `company_user.company_id` é `ON DELETE RESTRICT` | ✅ | `V20260903002__create_identity.sql:55` |
| `company_user.user_id` é `ON DELETE CASCADE` | ✅ | `V20260903002__create_identity.sql:56` |
| `company_user_role.company_user_id` é `ON DELETE CASCADE` | ✅ | `V20260903002__create_identity.sql:78` |

### 1.2 Veredito: é **(i) proteção desejada**, não (ii) deadlock lógico

**Não é deadlock.** A razão é factual e verificável: **não existe caminho de runtime que apague
`company_user` ou `app_user`**.

Varri o código de produção inteiro:

```
grep -rn "DELETE FROM app_user|deleteUser|removeUser" --include=*.java backend/   → 0 ocorrências
grep -rn "\.delete(|deleteById|void delete" --include=*.java backend/identity/     → só CompanyUserRoleRepository
CompanyServiceImpl.delete()  → throw new IllegalArgumentException("Company cannot be deleted, only deactivated")
```

E o ponto decisivo, já que existe um `@DeleteMapping("/{id}")` em
`identity/web/internal/.../CompanyUserController.java:258` que poderia sugerir um caminho de
deleção物理: ele é **soft**. `CompanyUserServiceImpl.remove()` (linha 634) faz
`entity.setStatus(CompanyUserStatus.REMOVED)` — um `UPDATE`, exatamente como o pedido pressupõe. A
linha continua lá. Logo, em runtime **a remoção é `UPDATE` de status, nunca `DELETE`**, e o `RESTRICT`
nada impede.

**A leitura de "proteção desejada" se sustenta, e é a correta.** Cruzeando com RF-10/INV-12: o ADR
§3.3.3 diz que o usuário removido **continua sendo `company_user` referenciado por
`folders.owner_company_user_id`** e que apagar seria perda de dado sem trilha de auditoria. O
`RESTRICT` é coerente com essa decisão: ele garante que a referência de identidade de dono não possa
ser destruída por um caminho acidental, sem impor nada ao caminho que o produto realmente usa.

**Consequência operacional honesta e desejável:** se alguém rodar `DELETE FROM app_user` na mão (via
`user_id ON DELETE CASCADE`), a cascata passa a **falhar alto** em vez de orfanar a área pessoal em
silêncio. Isso é uma **melhora**, não uma regressão. O comentário da migration diz exatamente isso, e
a IT `whenPersonalAreaOwnerIsDeleted_thenRestrictRejectsTheMembershipDeletion` prova o comportamento
em banco real.

### 1.3 Mas há um furo residual que ninguém registrou 🟡

O `RESTRICT` protege contra deleção, mas **não** protege contra **atribuição cross-tenant do dono**,
e essa é a lacuna real. Verifiquei empiricamente em PostgreSQL 16 (schema de sondagem, já removido):

```
company   A, B
company_user  M pertence a A
folders   (company_id = B, owner_company_user_id = M)   →  ACEITO
```

O índice `UNIQUE (company_id, owner_company_user_id)` **não** impede isso: como o par inclui
`company_id`, ele só garante unicidade **dentro** do tenant, e uma pasta do tenant B apontando para um
dono do tenant A é uma linha perfectamente válida. E a FK `REFERENCES company_user(id)` é simples —
ela valida que o `company_user` existe, **não** que ele é do mesmo `company_id`.

**Por que isso importa para o lote:** a SPEC já estabeleceu precedente explícito para essa classe
de problema — R-2 / dívida 13, "pai cross-tenant representável, detectado e nomeado, não impedido",
com IT-49 no gate G-01. A simetria exige o mesmo tratamento para o dono. Hoje **não existe** IT-49
equivalente para o owner, e o grep por `owner` + `outra empresa` / `cross-tenant` em SPEC/ADR/PLAN
**não retorna nada**. Ou seja: é um **débido não registrado**, não uma violação do que foi pedido.

**Gravidade: 🟡, não 🔴.** Não bloqueia o L0 porque (a) o lote é schema puro e a única forma de criar
a linha é por código que ainda não existe (L3), (b) a SPEC não promete unicidade cross-tenant de
dono em lugar nenhum — logo não há contrato violado, e (c) é exatamente a classe que a SPEC já trata
como dívida detectável. Mas **deve ser registrado antes de L3**, porque depois que L2/L3 preencherem a
coluna, a correção passa a exigir backfill — o mesmorazonamento que o próprio DELTA-SPEC §7 usa para o
rollback.

**Remédio que verifiquei funcionar** (não é cascata, é unicidade composta já existente):

```sql
-- 1) company_user precisa de unicidade (company_id, id) para ser referenciada composta
ALTER TABLE company_user ADD CONSTRAINT uq_cu_company_id UNIQUE (company_id, id);
-- 2) a FK simples é trocada pela composta
ALTER TABLE folders DROP CONSTRAINT folders_owner_company_user_id_fkey;
ALTER TABLE folders ADD CONSTRAINT fk_owner_same_tenant
    FOREIGN KEY (company_id, owner_company_user_id)
    REFERENCES company_user (company_id, id) ON DELETE RESTRICT;
```

Testei: após aplicar, a inserção cross-tenant é **rejeitada com 23503**. Custo: uma constraint extra
em `company_user` e uma FK que passa a *cobrir* `company_id` (o que é coerente — `folders.company_id`
já é `NOT NULL`). A alternativa alinhada ao precedente R-2 é **não** impedir, e sim registrar como
dívida + adicionar a query de detecção ao G-01 em L7. **As duas são defensáveis; o que não é
defensável é seguir em silêncio.** A escolha é do arquiteto, e por isso este é 🟡 com decisão
pendente, não uma correção que eu possa ditar.

**Nota de método:** o `DROP SCHEMA ... CASCADE` limpou a sondagem; confirmei `rv_probe = 0` e o
`atlas_ecm` de desenvolvimento não foi tocado.

---

## 2. O índice está correto para o modelo? (item 2)

### 2.1 A redundância de `company_id` é **justificável** — e é a escolha certa 🟢

O pedido perguntou se o índice deveria ser só em `owner_company_user_id`. **Não**, e por dois motivos
independentes:

1. **Precedente normativo.** O ADR §3.2.2 escolheu **literalmente** esta forma e a justificou por
   coerência com o que já está em produção: `uq_folders_root ON folders(company_id) WHERE code='ROOT'`.
   O lote seguiu a decisão ao pé da letra. Desviar agora seria o dev re-litigando D-B por conta própria.
2. **Cobertura da consulta de leitura.** O predicado derivado de D-B é consultado como
   `(company_id, owner)`. Com `company_id` na **primeira** posição, o índice é usado direto para a
   leitura "minha área pessoal". Um índice só em `owner_company_user_id` exigiria varredura do índice
   e filtro posterior de `company_id` — pior para o caminho quente.

Sobre a leitura de que `company_id` é "redundante para unicidade": **é verdade e irrelevante**. A
redundância que economizaria não existe de todo jeito, porque afk cross-tenant do §1.3 é justamente
o que o `company_id` leader **deixa passar**. Se um dia alguém "simplificar" o índice para
`owner_company_user_id` solo, ele ganha a proteção cross-tenant **por acidente** e quebra a
coerência com `uq_folders_root`. Vale uma linha no comentário da migration alertando que remover
`company_id` **não** é uma otimização. 🟢

### 2.2 O teste reescrito ("same owner in two tenants") está **correto** 🟢

Julguei o mérito e o dev está certo, e o direito é mais forte do que parece. A reescrita é
**honestidade de teste**, não racionalização:

- O modelo **não representa** "mesmo owner em dois tenants": `company_user` tem
  `CONSTRAINT uq_company_user_company_user UNIQUE (company_id, user_id)` e pertence a **uma**
  empresa só. Um `company_user` em dois tenants são **duas linhas distintas** com ids distintos. O
  teste antigo, se tivesse passado, teria provado que duas linhas de `company_user` diferentes são
  "o mesmo owner" — ou seja, teria medido a coisa errada com sucesso verde.
- O substituto faz o que o nome diz: (a) lê `pg_indexes.indexdef` e **pina a forma da chave** com
  regex sobre `(company_id, owner_company_user_id)` **e** o predicado `WHERE (... IS NOT NULL)`;
  (b) prova por construção que duas áreas pessoais em **dois tenants distintos** coexistem sem
  esbarrar no índice.
- O nome é autodescritivo e o javadoc diz explicitamente que a construção original *"não é
  representável neste modelo"*.

**Sim, o teste novo prova que o índice é keyed per tenant** — pela forma do catálogo, não por
tentativa-e-erro, que é a forma correta de pinar esse fato. Julgamento **aprovado**.

---

## 3. Os dois testes novos provam o que dizem? (item 3)

### 3.1 `FolderOwnerMappingTest` — **provam** 🟢 (com uma ressalva menor)

Executei: **8 testes, 0 falhas** (`document/impl`, `BUILD SUCCESS`).

Cobre: round-trip com dono presente e nulo, `copyToEntity` presente e nulo, `FolderConverter.copy`
presente e nulo, `null` = pasta corporativa (com `code = CUSTOM`, e não só a raiz), e
`isPersonalFolder()` = exatamente o predicado `owner != null`.

Dois pontos de mérito real:

- `whenDomainHasNoOwner_thenCopyToEntityWritesNull` **semeia um dono residual** (`target.set...randomUUID()`)
  antes de copiar `null`. Isso fixa que `copyToEntity` **sobrescreve** e não **preserva** — a armadilha
  clássica de update parcial. É o tipo de assert que a maioria dos testes de mapper não faz.
- `personalFolderIsExactlyTheNonNullOwnerPredicate` fixa que o discriminador de D-B é `owner`, **não**
  `code`, incluindo o caso `code = ROOT` com dono presente. Isso é a D-B sendo **executada** e não só
  citada em comentário.

**Ressalva 🟢:** `copyToEntity` não copia `inheritPermissions` — e o VO `Folder` **nem tem esse
campo** (`grep -c inheritPermissions Folder.java` → `0`). Isso é **pré-existente**, não do L0 (o VO
não tinha o campo antes), e `toDomain` também não o copia, então é consistente. Mas quando L3
precisar escrever a área pessoal com `inherit_permissions = FALSE` (exigido por RF-05/VETO-1), o
mapper **não tem por onde carregar esse valor** — e a falha vai aparecer como constraint violada em
banco, não como bug de mapeamento. Vale registrar como alerta para L3, não corrigir agora.

### 3.2 `FolderOwnerUniquenessIT` — **provam, e a prova é robusta** 🟢

Executei contra PostgreSQL real via Testcontainers: **5 testes, 0 falhas** (`BUILD SUCCESS`).

**Sobre a pergunta central — "prova que a unicidade vem do índice e não de checagem em Java?" —
sim, e o desenho é o que a SPEC (ADR §3.2.2 / armadilha de L0-05) exigia.** Quatro propriedades, todas
verificadas no código:

1. **Escrita crua** por `JdbcTemplate` — nenhum serviço, nenhum repositório, nenhum
   `FolderServiceImpl`. Se houvesse checagem em Java, ela estaria **ausente** do caminho.
2. **Transação própria já commitada** por `TransactionTemplate` em cada `insertPersonalArea` — a
   armadilha é `SELECT`-then-`INSERT` dentro da mesma transação, que enxergaria a linha anterior. Aqui
   a segunda escrita **não consegue** ver a primeira por leitura de aplicação.
3. **Asserção de SQLSTATE `23505` + nome do índice** `uq_folders_personal_owner` na mensagem. Isso é o
   que amarra a falha **àconstraint específica** e não a "deu erro qualquer".
4. **Contagem pós-falha** (`isOne()`) — prova que a segunda escrita não entrou parcialmente.

O teste do índice parcial (`whenOwnerIsNull_thenPartialIndexDoesNotConstrainCorporateFolders`) também
está correto e é o negativo que fecha o cerco: prova que `owner IS NULL` (toda a árvore corporativa)
**não** é restringida, revertendo para a semântica de NULL do Postgres.

**Sobre `whenPersonalAreaOwnerIsDeleted_thenRestrictRejectsTheMembershipDeletion` ser escopo de L0 ou
invasão de RF-10: está no escopo, e é a prova que fecha o raciocínio do lote.** O argumento é o
contraponto exato do que o §1 mostra: RF-10 diz que a área **sobrevive a `REMOVED`**, e `REMOVED` é
`UPDATE` — então RF-10 **não** é testável por deleção. O que este teste afirma é o outro lado da
mesma moeda: a deleção **física** é barrada. São afirmações complementares, e só juntas dão o
quadro completo que o cabeçalho da migration promete. Testar isso em L0 é correto; testá-lo em L3
seria tarde, porque até L3 a coluna está vazia e o teste seria trivial. Julgamento **aprovado**.

---

## 4. Os quatro julgamentos declarados pelo dev

### 4.1 `FolderOwnerUniquenessIT` é IT, não UT, apesar da matriz dizer `UT-L0-02` — **APROVADO** 🟢

O mérito é real e o TASKS autorizou, ainda que implicitamente. Três razões:

1. **A matriz autorizou pelo tipo, não pelo rótulo.** `TASKS` L0-05 diz: *"UT da unicidade […] É o que
   prova que INV-01 é garantida por banco e não só por transação"*, e a armadilha é literalmente
   *"se a falha vier de `SELECT`-then-`INSERT` dentro da transação, o teste está medindo a errado"*.
   Um UT com mock **não consegue** satisfazer esse critério de aceite — ele mediria precisamente a
   checagem em Java que a SPEC rejeita. O critério de aceite manda; o rótulo `UT-` é bookkeeping.
2. **A linha 345 do próprio `TASKS` reconhece isso**: *"Ambos são **gate de schema/constraint**
   traduzido para UT, e nenhum dos dois é lógica de aplicação."* A tradução correta de "gate de schema"
   em projeto que proíbe H2 e exige PostgreSQL real (`.agents/rules/backend-integration-tests.md`) é
   IT. O dev leu isso e agiu.
3. **A localização está certa.** `bootstrap/src/test/.../it/document/`, seguindo o padrão que o
   `AGENTS.md` descreve parawhen o módulo `integration-test` ainda não existe.

O único reparo que resta é **documental** 🟢: o ID `UT-L0-02` na matriz agora nomeia um artefato cujo
nome de arquivo é `FolderOwnerUniquenessIT`. A divergência rótulo↔arquivo vai acumular e a
rastreabilidade §3.8 do `sdd-workflow-standard` (RF→Task→Code ≥80%) vai_medir errado. O javadoc da
classe já explica o porquê em 6 linhas — só falta o mesmo registro no `DELTA-SPEC`, para o Archive
não herdar a ambiguidade.

### 4.2 `Folder.isPersonalFolder()` sem call site de produção — **APROVADO, e é melhor que "preparatory"** 🟢

Não é API acidental nem speculative generality. É **materialização nomeada de D-B**, e o `PLAN`
§2.1 a pede explicitamente: o lote L0 existe *"para que nenhum lote posterior implemente RF-05/INV-04
como se houvesse coluna `shareable`"*. O predicado de D-B precisa de **um nome no domínio** para que
L3/L4 **consultem** em vez de cada um re-derivar `owner != null` — e é exatamente o argumento que o
ADR usa para rejeitar a coluna `visibility`: *estado que ninguém consulta diverge*. Um predicado
anônimo reabriria a mesma classe de dívida, uma camada acima.

Três reforços no código que mostram que não ésurface-level:

- O javadoc do método **explica por que não existe coluna**, não só o que ele faz.
- `isRoot()` já existe como precedente de accessor derivado no mesmo VO — consistência de estilo.
- O teste `personalFolderIsExactlyTheNonNullOwnerPredicate` fixa o `code = ROOT` + dono presente, o
  que impede alguém de "simplificar" o predicado para `code == CUSTOM && owner != null` depois.

Mantido. (Ver §5 para a questão de escopo, que é a mesma pergunta vista pelo ângulo do lote.)

### 4.3 `AclSnapshotConsistencyIT` pin 25→26 — **APROVADO** 🟢

Verifiquei a aritmética de forma independente:

```
find backend -path '*src/main/resources/db/migration*' -name 'V*.sql' | wc -l   → 26
```

26 migrations, e `V20260928001` é a única de 20260928 em qualquer contexto — **sem colisão de versão**.
O pin está correto. E a mudança é **justificada por desenho**, não por conveniência: o teste é uma
**armadilha de contagem exata deliberada** (o próprio comentário do teste: *"a silent extra or missing
migration is a greenfield defect (the demo tenant was born without a root precisely because no one
counted)"*). Uma migration nova **tem** que mudar esse número, e o comentário de 4 linhas explica
**quais** duas foram adicionadas e por quê. É o comportamento que o teste existe para ter.

Observação factual: o arquivo **não é pré-existente no git** — `backend/bootstrap/src/test/.../it/`
inteiro está untracked (`?? backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/`). Ou
sea, "mudança de teste pré-existente" é verdade no sentido de *lote anterior*, não no sentido de
*commit anterior*. Não muda o mérito, mas muda o que "reverter" significaria se o pin precisasse
voltar.

### 4.4 `FolderConverter.copyToEntity` sem call site de produção — **APROVADO como preparatory** 🟢

Confirmei por grep: `copyToEntity` só aparece na própria classe, na classe irmã
`DocumentDomainMapper`, e no teste. `FolderConverter` só aparece em si mesmo e no teste. Ambos sem
call site de produção — **o devELY WeeksILYaccurato e略微 subestima**: `copyToEntity` está em
`FolderDomainMapper` (impl), não em `FolderConverter` (api). `FolderConverter` tem só `copy`.

Por que manter em vez de deletar:

- O padrão do projeto **já exige** mapper nos dois sentidos. `toDomain` está em uso em 9 pontos de
  `FolderServiceImpl`; o par `copyToEntity`/`copy` é o形状 canônico e está especificado em
  `backend-coding-standards.md` ("métodos: `toEntity(domain)`, `toDomain(entity)`").
- L3 vai precisar do caminho de escrita (`PersonalFolderProvisioner` cria a linha). Deletar agora
  significa reescrever em L3, e o teste de round-trip de L0 seria o que valida a reescrita.
- O custo de manter é zero: código morto **verificado por teste** é inerte; a dívida real seria código
  morto **não testado**, que diverge sem ninguém ver.

Veredicto: **manter**, e o nome "preparatory" é o termo certo. 🟢

---

## 5. Escopo: `isPersonalFolder()` é invasão de L4?

**Não. É materialização legítima de D-B, e o TASKS a cobre dentro do próprio L0.**

O argumento contra invasão seria: L4 é o lote de "não compartilhável" (`RF-07`, `INV-04`), então um
accessor de "pessoal" em L0 seria adiantar L4. Mas:

- **L0-02** lista, textualmente, como escopo: *"Campo de dono em `FolderEntity` e no VO `Folder`, com
  conversores/mapeadores"*, com critério de aceite *"conversor faz round-trip com dono presente e com
  dono nulo"*. O VO é escopo nomeado do lote.
- **L0-04** exige o teste que fixa *"a invariante de que `null` = pasta corporativa, não = área
  pessoal inválida"*. Essa invariante **precisa** de um predicado nomeado para ser expressa em teste.
- **O que seria invasão** de L4 é a **recusa por tipo de sujeito** (`PermissionApplicationServiceImpl`
  consultando o predicado) — e isso **não** está no diff. O predicado é *disponível*; ninguém *age*
  sobre ele. Disponibilidade não é comportamento.

Distinção que vale registrar: L0 entrega o **vocabulário** (`owner`, predicado derivado), L4 entrega a
**política** (recusa por tipo). O lote entregou o vocabulário e parou. Correto.

---

## 6. Achados

### 🔴 Críticos (bloqueiam)

**Nenhum.** O lote está tecnicamente sólido: gate com prova por mutação real, IT que prova a
constraint certa, mapeamento completo nos dois sentidos, D-B respeitada sem coluna `shareable`.

### 🟡 Atenção

**🟡-1 — Dono cross-tenant é representável e o débito não está registrado** (o achado do §1.3).
`folders(company_id = B, owner_company_user_id = <membership de A>)` é aceito pelo schema. O índice
leader em `company_id` é justamente o que **não** impede. Precedente direto: R-2/dívida 13 para
`parent_id`, com IT-49 no G-01 — o tratamento análogo para `owner` não existe em nenhum artefato.
**Ação:** registrar como dívida + adicionar a query de detecção ao G-01 em L7 (caminho alinhado ao
precedente), **ou** aplicar a FK composta que testei e que fecha em banco. Decisão do arquiteto.
**Prazo:** antes de L3, porque depois de L2/L3 a correção passa a exigir backfill.

**🟡-2 — Rótulo `UT-L0-02` vs. arquivo `FolderOwnerUniquenessIT`** (§4.1). O mérito está certo e
aprovo, mas a divergência entre o ID da matriz e o nome do artefato vaiumulative-corromper a
rastreabilidade §3.8. **Ação:** uma linha no `DELTA-SPEC` §6 registrando que `UT-L0-02` foi
materializado como IT, com a justificativa (gate de schema, PostgreSQL real obrigatório). Sem mudança
de código.

### 🟢 Sugestões

**🟢-1** — Migration: uma linha de aviso de que remover `company_id` do índice **não** é otimização
(quebra a coerência com `uq_folders_root` e só "ganha" proteção cross-tenant por acidente). Ver §2.1.

**🟢-2** — `copyToEntity` / VO `Folder` não carregam `inherit_permissions` (§3.1). Pré-existente,
mas L3 vai precisar escrever `FALSE` ali (RF-05/VETO-1) e a falha apareceria como constraint violada
em banco. Registrar como alerta para L3.

**🟢-3** — `AclPerformanceIT` reporta **`Tests run: 0`** com 8+ métodos `@Test` presentes e **não** há
`@Disabled`/`assumeTrue` no arquivo. Isto **não é do lote L0** (é pré-existente, e a suíte total está
verde), mas é exatamente a classe de "débito disfarçado" que o H2.1 proíbe. Vale investigation
separada. A suíte total que rodei: **581 testes, 0 falhas, 0 erros, 0 skipped**.

**🟢-4** — O gate G-05 faz `doesNotContainPattern("(?i)shareable")` sobre **todas** as migrations
concatenadas. Funciona (verifiquei: a palavra aparece em 7 arquivos, todos em comentário/javadoc, e
`stripComments` a remove antes da comparação — a mutação 3 matou o gate). Mas aMatching é
`(?i)` sobre o corpus inteiro, então um comentário futuro que **mencione** `shareable` fora de
comentário `--` quebraria o build. Aceitável; registrar para quem editar.

**🟢-5** — `FolderOwnerUniquenessIT` usa UUIDs `SECOND_*` fixos no topo da classe. Funciona porque
`resetDatabase()` trunca tudo, mas mistura constants de fixture (`AbstractIT`) com constants locais
de IT. Estilo, não defeito.

---

## 7. Evidência de execução

Nenhum arquivo do lote foi alterado. As duas mutações que rodei foram em cópia com backup por md5:

| Verificação | Resultado |
|---|---|
| `SchemaAlignmentTest` (6 testes) | ✅ verde |
| `FolderOwnerMappingTest` (8 testes) | ✅ `BUILD SUCCESS` |
| `FolderOwnerUniquenessIT` (5 testes, PostgreSQL 16 Testcontainers) | ✅ `BUILD SUCCESS` |
| Suíte de integração completa (`failsafe-reports`, 67 classes) | ✅ **581 testes, 0 falhas, 0 erros, 0 skipped** |
| **Mutação 1** — remover a coluna da migration | ✅ gate **FALHA** (3 falhas, msg "the owner column must be declared once") |
| **Mutação 2** — `ON DELETE SET NULL` | ✅ gate **FALHA** (msg cita a linha exata) |
| **Mutação 3** — reintroduzir coluna `shareable` | ✅ gate **FALHA** (msg D-B) |
| Restauração pós-mutação | ✅ md5 `5ef82b89eec6c68c6cf0cf6774eff270` idêntico ao original; gate verde |
| Sonda de schema cross-tenant | ✅ removida (`rv_probe = 0`); DB de dev intacto |

**Sobre a prova por mutação (L0-03):** o critério de aceite exigia prova, e ela é **real** — as três
mutações matam o gate com mensagens que apontam a linha e o motivo, não apenas "build quebrado". Este
é o ponto mais forte do lote.

---

## 8. Portão

```json
{
  "review_id": "REVIEW-L0-022",
  "lote": "L0",
  "feature": "022",
  "approval_status": "CHANGES_REQUIRED",
  "critical_issues_count": 0,
  "attention_issues_count": 2,
  "suggestion_issues_count": 5,
  "on_delete_asymmetry": "PROTECTION (not deadlock) — no runtime path deletes app_user/company_user; CompanyUserServiceImpl.remove is an UPDATE to REMOVED. Real gap is cross-tenant owner, recorded as ATTENTION-1",
  "declared_judgments": {
    "j1_it_not_ut": "APPROVED — TASKS L0-05 criterion demands database proof; a mock UT would measure the Java check the ADR rejects",
    "j2_isPersonalFolder_no_prod_callsite": "APPROVED — named predicate is D-B materialization, PLAN 2.1 asks for it",
    "j3_migration_pin_25_to_26": "APPROVED — 26 migrations verified, no version collision, exact-count trap by design",
    "j4_copyToEntity_dead_code": "APPROVED as preparatory — (note: it lives in FolderDomainMapper, not FolderConverter)"
  },
  "scope_isPersonalFolder": "IN SCOPE — L0-02 names the VO; policy (refusal by subject type) stays in L4 and is absent from the diff",
  "must_fix_before_done": [
    "Register cross-tenant owner as debt (mirroring R-2/debt 13) or apply the composite FK (company_id, owner_company_user_id) -> company_user(company_id, id), before L3",
    "Record in DELTA-SPEC that UT-L0-02 was materialized as FolderOwnerUniquenessIT (IT), for traceability"
  ],
  "h6_code_review": "satisfied by this document"
}
```

**H6**: satisfeito por este relatório. **Contagens**: 0 🔴 · 2 🟡 · 5 🟢.
**Bloqueios para fechar o lote**: os 2 itens 🟡 acima (um de decisão de arquitetura, um documental).
