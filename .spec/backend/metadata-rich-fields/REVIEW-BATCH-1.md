# REVIEW — Batch 1 · `metadata-rich-fields` (C-03)

> **Ciclo**: `.spec/backend/metadata-rich-fields/` · **Onda**: C-03 · **Batch**: 1 (`BE-02`, `BE-03`, `BE-04`, `BE-05` — F0 restante + F1)
> **Autor do código**: `developer-engineer` · **Revisor**: `code-reviewer` (somente leitura; nenhum arquivo de código tocado)
> **Data**: 2026-10-28 · **Base**: `git diff` + untracked da árvore de trabalho sobre `master@9e4ab7b`

---

## 1. Veredito

**APROVADO COM RESSALVAS** — **zero 🔴**, **1 🟠**, **6 🟢**.

O núcleo do batch (entidade + migration + dois pinos) está **correto e é reproduzível**: a migration é transcrição literal da SPEC §2.1, aplica limpa em PostgreSQL 16 **com linhas preexistentes**, e os dois gates que o batch toca foram reexecutados nesta revisão e estão verdes. Nenhuma condição de bloqueio foi encontrada.

As ressalvas são de **rastreabilidade e de precisão de prosa**, não de correção:

- **F-1 (🟠)** — `AclSnapshotConsistencyIT` foi alterado e a **SPEC §8.4 não declara** essa mudança (a tabela lista 3 arquivos; este é o 4º).
- **F-2 (🟢)** — a justificativa registrada para o inicializador de `valueRules` ("senão estoura `NOT NULL` nos ITs existentes") **não é verdadeira**: nenhum IT persiste `metadata_definition` hoje. O código está certo e a normalização a jusante está planejada (BE-07/BE-12); o texto é que pode induzir alguém a cortar essa prova.

---

## 2. Método (o que foi reexecutado, não apenas lido)

| Prova | Comando | Resultado |
|---|---|---|
| Gate entidade×migration | `./mvnw test -pl bootstrap -Dtest=SchemaAlignmentTest` | `Tests run: 7, Failures: 0` → **BUILD SUCCESS** (árvore atual, JDK 21.0.8-zulu) |
| Pino de migrations 35 | `./mvnw verify -pl bootstrap -Dit.test=AclSnapshotConsistencyIT` | `Tests run: 12, Failures: 0` → **BUILD SUCCESS** (Testcontainers PG 16, Flyway aplica 35) |
| Migration contra tabela **com linhas** | `postgres:16-alpine` + DDL exato de `V20260910002:8-41` + 4 linhas (`TEXT`, `NUMBER`, `DATE`, `ENUM`) + aplicação do arquivo real | 12 statements **OK**; linhas preservadas com defaults |
| Efeito comportamental das constraints | `INSERT` de controle após a migration | `BOOLEAN` **aceito** (CHECK antigo morreu); 4 CHECKs + `NOT NULL` + FK `RESTRICT` **rejeitam** exatamente o que C2..C7 prometem |
| Paridade SPEC × arquivo | `difflib` entre o bloco de código da SPEC §2.1 (`SPEC.md:166-199`) e o SQL | **única diferença = a cerca de código de fechamento** (27 vs 26 linhas normalizadas) |

Container de prova removido ao final (`docker rm -f rev-c03-pg`); nenhuma porta do projeto foi aberta.

**Não reexecutado**: a suíte completa de 1997 testes (BE-01/BATCH-1 já a registram; os dois gates que o batch toca foram reconferidos individualmente). Isto é declarado — contraprova é consistência, não cobertura.

**Escopo verificado**: `git status --porcelain` ⇒ exatamente 4 arquivos versionados modificados + 1 novo + o diretório de harness.

| Arquivo | No batch? |
|---|---|
| `backend/metadata/impl/.../entity/MetadataDefinitionEntity.java` | ✅ BE-03 |
| `backend/metadata/dbupdate/.../V20261029001__metadata_rich_fields.sql` (**novo**) | ✅ BE-04 |
| `backend/bootstrap/.../schema/SchemaAlignmentTest.java` (+1) | ✅ BE-05 |
| `backend/bootstrap/.../it/accesscontrol/AclSnapshotConsistencyIT.java` (+9/−1) | ✅ consequência obrigatória de BE-04 (ver F-1) |
| `.spec/backend/metadata-rich-fields/harness/*.txt` (5 arquivos) | ✅ evidência declarada nas DoD de BE-01..BE-05 |
| `workflow-state.json` | ⚠️ **não atribuído ao autor** — conteúdo é governança do orquestrador (`current_phase`, `overrides[]` do adiantamento de janela). Sem ação. |

**Nenhum escopo indevido atribuível ao `developer-engineer`.**

---

## 3. Questão 1 — Entidade == SPEC §3.2 / ADR §3.1 (coluna por coluna)

Fonte do código: `MetadataDefinitionEntity.java:44-61`. Fontes de contrato: `SPEC.md:322-329`, `ADR.md:89-96`.

| Coluna | DDL congelado (ADR §3.1 / SPEC §2.1) | Entidade (`arquivo:linha`) | Veredito |
|---|---|---|---|
| `is_multi` | `BOOLEAN NOT NULL DEFAULT FALSE` | `boolean multi` + `@Column(name="is_multi", nullable=false)` — `:44-45` | ✅ tipo, nome e nulabilidade batem (primitivo ⇒ nunca nulo) |
| `ordinal` | `INTEGER NOT NULL DEFAULT 0` | `int ordinal` + `@Column(name="ordinal", nullable=false)` — `:47-48` | ✅ |
| `group_key` | `VARCHAR(60) NULL` | `String groupKey` + `@Column(name="group_key", length=60)` — `:50-51` | ✅ largura 60 = 60 |
| `searchable` | `BOOLEAN NOT NULL DEFAULT FALSE` | `boolean searchable` + `@Column(name="searchable", nullable=false)` — `:53-54` | ✅ |
| `lookup_type_id` | `UUID NULL` | `UUID lookupTypeId` + `@Column(name="lookup_type_id")` — `:56-57` | ✅ |
| `value_rules` | `JSONB NOT NULL DEFAULT '{}'` | `Map<String,Object>` + `@JdbcTypeCode(SqlTypes.JSON)` + `@Column(name="value_rules", nullable=false, columnDefinition="JSONB")` — `:59-61` | ✅ (padrão idêntico ao precedente `DocumentVersionEntity.java:38-40`) |

**Divergências de tipo: nenhuma.** Os 6 nomes Java seguem o contrato (`multi`, não `isMulti` — `SPEC.md:337-338`), getters/setters manuais (sem Lombok), `serialVersionUID` preservado, `BaseEntity` intocado, nenhum enum novo.

**Limite declarado do gate (não é defeito deste batch, é teto da ferramenta)**: `SchemaAlignmentTest.entityColumnsOf` (`SchemaAlignmentTest.java:415-440`) compara **nomes**, nunca tipos — uma divergência `int` × `BIGINT` passaria verde. A paridade de tipo acima é resultado de **leitura humana**, e é o que a revisão está afirmando; nenhum mecanismo a garante hoje.

---

## 4. Questão 2 — Migration == ADR §3.1 / SPEC §2.1

### 4.1 Forma (6 statements)

`V20261029001:12-17` — **6** `ALTER TABLE ... ADD COLUMN IF NOT EXISTS`, um por statement, exatamente como `SPEC.md:169-174` prescreve. O motivo declarado está **correto e é verificável no código**: `ALTER_ADD_COLUMN` (`SchemaAlignmentTest.java:547-548`) exige `ALTER TABLE <t> ADD COLUMN <c>` por correspondência, logo um `ALTER` único com seis cláusulas registraria **1** coluna e reprovaria as outras 5.

> ⚠️ Divergência **de forma** com o ADR: `ADR.md:118-124` mostra o DDL em **um único** `ALTER TABLE` com seis `ADD COLUMN`. A SPEC §2.1 (`SPEC.md:164`) mudou a forma por causa de F11, e o batch seguiu a SPEC. Objetos e semântica são idênticos ⇒ **não é defeito**, mas o ADR precisa registrar a resolução no `archive` (F-6).

### 4.2 Objetos

| Item | Exigido (`SPEC.md` / `ADR.md`) | Arquivo | Veredito |
|---|---|---|---|
| 6 colunas | `:169-174` / `:89-96` | `:12-17` | ✅ |
| `field_type` 4 → **5** literais, CHECK antigo **substituído** | `:176-180` / `:100-101` | `DROP ... :20` + `ADD ... :21-23` | ✅ `('TEXT','NUMBER','DATE','ENUM','BOOLEAN')` — 5 literais |
| `ck_metadata_definition_ordinal` | `:182-184` | `:26-27` | ✅ `ordinal >= 0` |
| `ck_metadata_definition_group_key` | `:185-186` | `:28-29` | ✅ `NULL OR ~ '^[A-Z0-9_]{2,60}$'` |
| `ck_metadata_definition_lookup_type` | `:187-188` | `:30-31` | ✅ `NULL OR field_type = 'TEXT'` |
| `ck_metadata_definition_value_rules` | `:189-190` | `:32-33` | ✅ `jsonb_typeof = 'object'` |
| FK `fk_metadata_definition_lookup_type` + `ON DELETE RESTRICT` | `:192-194` / `:140-141` | `:35-37` | ✅ **nome exato**, `document_type(id)`, `RESTRICT` |
| `idx_metadata_definition_type_ordinal` | `:196-197` | `:39-40` | ✅ `(document_type_id, ordinal, field_key)` |
| `idx_metadata_definition_lookup_type_id` | `:198-199` | `:41-42` | ✅ |
| `IF NOT EXISTS` em colunas e índices | `SPEC.md:294` | `:12-17, :39, :41` | ✅ |
| `NOT VALID` **proibido** | `ADR.md:109-113` | — | ✅ nenhuma ocorrência |
| `company_id` **não** entra (EX-01) | `SPEC.md:208` / `:283-284` | — | ✅ |
| Backfill **nenhum** | `ADR.md:474-475` | — | ✅ |

**Contagem de "4 CHECK nomeadas" (`SPEC.md:291`)**: o arquivo adiciona **5** `ADD CONSTRAINT ck_*` — as 4 novas *mais* a substituição de `field_type`. O rótulo da SPEC conta 4 porque `field_type` é reposição, não adição. **Não é divergência**; está registrado aqui só para que um leitor futuro não conte 5 e conclua erro.

### 4.3 Prova contra PostgreSQL real (com linhas preexistentes)

O ponto de risco que a pergunta 2 levanta — "`NOT NULL` novo sem default em tabela com linhas" — **não existe** neste DDL: os 3 `NOT NULL` (`is_multi`, `ordinal`, `value_rules`) têm default constante, e `searchable` também. Confirmado por execução real sobre uma tabela com 4 linhas (`TEXT`, `NUMBER`, `DATE`, `ENUM` — todos os literais legados):

```
ALTER TABLE ×12 ................. OK   (nenhum erro, nenhuma revalidação falha)
linhas preservadas .............. CPF/TEXT, VALOR/NUMBER, DATA/DATE, TIPO/ENUM
                                   is_multi=f, ordinal=0, group_key=null, searchable=f,
                                   lookup_type_id=null, value_rules={}
pg_constraint ................... metadata_definition_field_type_check  AUSENTE  ← drop efetivo
                                   ck_metadata_definition_{field_type,ordinal,group_key,
                                   lookup_type,value_rules} + fk_metadata_definition_lookup_type  PRESENTES
INSERT field_type='BOOLEAN' ..... ACEITO (o CHECK antigo não bloqueia mais)
INSERT lookup em ENUM ........... 23514 ck_metadata_definition_lookup_type
INSERT value_rules='[]' ......... 23514 ck_metadata_definition_value_rules
INSERT value_rules=NULL ......... 23502 not-null violation
INSERT group_key='lower' ........ 23514 ck_metadata_definition_group_key
INSERT ordinal=-1 ............... 23514 ck_metadata_definition_ordinal
INSERT field_type='SELECT' ...... 23514 ck_metadata_definition_field_type
DELETE tipo referenciado ........ 23503 fk_metadata_definition_lookup_type
```

Isto prova C2..C7 (`SPEC.md:220-225`) **no banco**, não só no texto. O nome do CHECK inline gerado (`metadata_definition_field_type_check`) confere com o `DROP` em `:20` — o risco de R-06 (CHECK antigo sobrevivendo) **está fechado por medição**, não por suposição.

### 4.4 C8 / Q-04 — o que o banco **não** garante (declarado, aceito)

`lookup_type_id` referencia `document_type(id)` **global**, sem `company_id` (`SPEC.md:226`, `:967`; `ADR.md:157`): a FK não impede apontar para tipo de **outro tenant**. É decisão congelada (EX-01 + Q-04), com mitigação na aplicação (`INV-E10`) e prova futura em `MetadataDefinitionTenantIT` (`SPEC.md:1011`). **Correto não tentar resolver isso no DDL deste ciclo** — e é importante que nenhum leitor futuro leia as 4 CHECKs como garantia de tenancy.

---

## 5. Questão 3 — `value_rules` inicializado no campo: correto? mascara conversor?

`MetadataDefinitionEntity.java:59-61` — `private Map<String,Object> valueRules = new LinkedHashMap<>();`

**Está correto como default de entidade**, e é coerente com o contrato do domínio (`SPEC.md:329`: "**nunca nulo**; `{}` é o vazio"; `INV-E4` em `SPEC.md:961`). Sem ele, `INSERT` sem `@DynamicInsert` enviaria `value_rules = null` e receberia `23502` — medido acima. O `LinkedHashMap` (em vez de `HashMap`) preserva ordem de chave, o que também ajuda o determinismo da serialização que C-04 vai hashear.

**Mas a justificativa registrada pelo autor não se sustenta**, e isso importa:

1. **"estoura `NOT NULL` nos ITs existentes"** — **nenhum IT persiste `metadata_definition` hoje**. O único IT que toca o domínio é `DocumentTypeControllerIT` e ele é **mock-only** (`DocumentTypeControllerIT.java:46-47`, `@MockitoBean DocumentTypeService`); os outros dois que citam a tabela são estáticos (`AclSnapshotConsistencyIT`) ou refletivos (`SchemaAlignmentTest:76`). A suíte ficaria verde **com ou sem** o inicializador. A justificativa é plausível na teoria e falsa no fato.
2. Por consequência, o mapeamento novo `Map<String,Object> ⇄ jsonb` está provado **apenas estaticamente** (pino de `@JdbcTypeCode`, `SchemaAlignmentTest.java:358`). Nenhuma linha deste batch exercita gravação/leitura real dessa coluna via Hibernate. O primeiro IT que o fará é `MetadataFieldTypeIT` (`SPEC.md:1009`), em fase posterior.
3. **No nível da entidade o guard é meio guard**: `setValueRules(null)` (`:158-160`) aceita `null` e leva ao `23502` medido, porque o inicializador só vale enquanto ninguém escrever no campo. **Mas o plano fecha isso a jusante**: `TASKS.md:410-416` (BE-07) faz `MetadataDefinition.getValueRules()` normalizar `null` → `Map.of()`, e `TASKS.md:588-600` (BE-12) exige que `toEntity` nunca mande `null` ao banco, com o teste nomeado `whenValueRulesEmpty_thenEntityReceivesEmptyMap`. Logo o inicializador é a **terceira** cinta (default + domínio + conversor), não a única.

**Não mascara conversor nenhum** — o conversor ainda não existe e a task que o cria (`BE-12`) traz a prova explícita. O que precisa de correção é a **prosa** que fundamenta o inicializador (ver **F-2**).

---

## 6. Questão 4 — a prova do gate é genuína?

| Evidência | O que afirma | Veredito |
|---|---|---|
| `harness/BE-03-gate-red.txt:7-13` | vermelho com **exatamente 6** colunas nomeadas, `Failures: 1` | ✅ **Genuína.** As 6 mensagens (`is_multi`, `ordinal`, `group_key`, `searchable`, `lookup_type_id`, `value_rules`) são byte a byte as `@Column` de `MetadataDefinitionEntity.java:44-61`, e a mensagem é a do único `assertThat(missing).isEmpty()` (`SchemaAlignmentTest.java:149-151`) — não há outro caminho que emita esse texto. (A lista aparece **duas vezes** no artefato, `:8-13` e `:14-19` — é a mesma lista de 6 impressa duas vezes, não 12 colunas.) |
| `harness/BE-04-gate-green.txt:6-11` | `grep -c 'ADD COLUMN IF NOT EXISTS'` = **6** e gate 7/7 verde | ✅ **Genuína.** Reconferida por mim: 7/7 verde hoje, e as linhas 12-17 citadas no artefato são as linhas reais do arquivo. |
| `harness/BE-05-jsonb-pin-mutation.txt:11-21` | mutação (anotação removida) ⇒ vermelho nomeando `valueRules`; restaurado ⇒ verde | ✅ **Genuína por construção**: `assertJsonField` (`SchemaAlignmentTest.java:361-370`) falha deterministicamente em `annotation == null` e em `value() != SqlTypes.JSON`. Sem a anotação não existe caminho verde. As linhas citadas (`:355`, `:357`, `:358`, `:361`) conferem com o arquivo atual. |
| `harness/BATCH-1-suite-after.txt` | 1997 execuções, 0 falhas; "Successfully applied 35 migrations" | ⚠️ **Consistente, não reconferida integralmente.** Reconferi os dois gates que o batch toca (7/7 e 12/12) e a contagem de fontes (`find` ⇒ 35). |

Nada nesta seção é prosa sem lastro: as três provas têm mensagem que só um mecanismo real produz.

**Uma lacuna de evidência que o batch não fechou** (e que eu fechei fora da suíte): os artefatos provam que a migration **aplica**, não que o **CHECK antigo morreu** — `ADD CONSTRAINT` com dados compatíveis passa mesmo se o `DROP` tiver errado o nome. A prova de que `BOOLEAN` é aceito hoje existe **nesta revisão** (§4.3), não no batch; `TASKS.md:317` (Failure Mode *b*) já aponta `BE-32` como o momento de cobrar isso.

---

## 7. Questão 5 — o pino novo em `SchemaAlignmentTest` é legítimo?

`SchemaAlignmentTest.java:358` — `assertJsonField(MetadataDefinitionEntity.class, "valueRules");`

✅ **Legítimo e não enfraquecido.**

- Está **dentro** do teste que já existia (`whenJsonbColumnsMapped_thenJdbcTypeCodeJsonPresent`, `:351-359`), reusa o helper privado `assertJsonField` (`:361-370`) — nenhum assert foi afrouxado, nenhum `@Disabled`, nenhum `assumeTrue`.
- O pin de colunas críticas **não** foi tocado: `CRITICAL_COLUMNS.get("metadata_definition")` continua `{field_key, field_type, is_required}` (`:99`), exatamente como `SPEC.md:1022` exige ("pino `:99` preservado") e `TASKS.md:370` repete.
- O pino é **recomendado pela SPEC** (`SPEC.md:333-336`, `:1023`) e fecha lacuna declarada — não é over-engineering.

---

## 8. Questão 6 — o pino 34 → 35 em `AclSnapshotConsistencyIT` é legítimo?

✅ **Legítimo. Não é afrouxamento.**

- `AclSnapshotConsistencyIT.java:370-371` — `34` → `35`, com comentário que **nomeia a origem** (`C-03 (ADR-001 §9)`, `V20261029001`).
- **A asserção por versão existe e é nova**: `:351-353` (query `version = '20261029001' AND success`) e `:404-406` (`.isOne()` com `as(...)`), exatamente o protocolo que o próprio bloco documenta (`:364-370`: "a bump has to say WHICH migration moved").
- **Nada foi removido**: o diff é `+9/−1`, e a única linha removida é a do valor `34`. Todas as asserções anteriores (incl. `rootParentHardening`, `rootParentConstraint`, `auditTable`, `revisionTable`) permanecem.
- **Medido, não assumido**: `mvn verify -Dit.test=AclSnapshotConsistencyIT` ⇒ `Tests run: 12, Failures: 0`. A contagem real bate com 35 (`find ... -name 'V*.sql' | wc -l` ⇒ 35).
- Uma ressalva de **documentação**, não de mecânica: o parágrafo acima do assert enumera 23..32 e salta para 35 sem nomear 33 e 34 (F-3).

---

## 9. Questão 7 — `V20260910002` intocada?

✅ **Sim.** `git status --porcelain backend/metadata/dbupdate/` ⇒ apenas `?? .../V20261029001__metadata_rich_fields.sql`. Nenhuma migration aplicada foi editada; o `CHECK` de `field_type` foi substituído por `DROP`+`ADD` **no arquivo novo** (`V20261029001:20-23`), conforme `ADR.md:467-471` e `.agents/rules/db-migration-flyway.md`. `ddl-auto=none` e `spring.flyway.locations` intocados (verde em `SchemaAlignmentTest.java:383-398`).

---

## 10. Questão 8 — 6 campos "mortos" até BE-06+: aceitável?

✅ **Aceitável, e o risco declarado é menor do que parece.**

- O caminho de escrita **não existe**: `DocumentTypeDomainMapper.toEntity` (`DocumentTypeDomainMapper.java:51-63`) não copia os 6 campos, e `DocumentTypeServiceImpl.addField` (`:249-252`) só persiste o que o mapper montou. As colunas ficam com os defaults do banco.
- O caminho de **entrada** também não existe: `FieldSaveDTO` (`backend/metadata/web/internal/.../dto/FieldSaveDTO.java`) continua com `key/label/fieldType/required/options`; o domínio `MetadataDefinition` (`metadata/api/.../domain/MetadataDefinition.java:14-20`) continua com 6 campos. **Nenhum cliente consegue enviar `searchable` e receber 200** — não há como alguém "assumir que já grava", porque a API não finge que grava.
- É aditivo e reversível: as 6 colunas nascem com defaults, sem backfill, sem consumidor. O `schemaHash` continua ignorando-as (`SPEC.md:302-305`, F21) e isso já está declarado como estado atual, não como regressão.
- **Único risco residual**: quem ler a entidade e não o mapper pode achar que a persistência está pronta. Mitigação barata: a pendência já está registrada pelo autor e as tasks de F2 (`BE-07..`) são o elo. **Não exige ação neste batch.**

---

## 11. Achados

### 🟠 F-1 — Mudança em `AclSnapshotConsistencyIT` não declarada na SPEC §8.4

- **Código**: `AclSnapshotConsistencyIT.java:351-353`, `:370-371`, `:404-406`
- **Contrato**: `SPEC.md:1025-1031` — a tabela "Mudanças em testes existentes (declaradas, não 'afrouxadas')" lista **3** arquivos (`DocumentControllerIT`, `DocumentTypeSecurityIT`, `DocumentTypeControllerIT`) e **não** este.
- **Problema**: a alteração é necessária (sem ela o IT falha) e é boa (ganhou asserção por versão), mas a SPEC — que é o SSoT do ciclo — não a previu. O `verify`/`archive` vai precisar reconciliar; se ninguém reconciliar, o próximo ciclo herda uma tabela §8.4 que já nasceu incompleta.
- **Impacto**: rastreabilidade. Nenhum efeito de runtime.
- **Correção sugerida** (dono: orquestrador, não o autor): adicionar a linha à tabela de `SPEC.md:1025-1031` — arquivo, mudança (`34 → 35` + query por versão `20261029001`), razão (migration nova de C-03; o próprio teste exige nomear a versão que moveu).

### 🟢 F-2 — `valueRules`: a justificativa registrada não é a que o repositório sustenta

- **Código**: `MetadataDefinitionEntity.java:59-61` (inicializador), `:158-160` (`setValueRules` aceita `null`)
- **Contrato**: `SPEC.md:329` ("**nunca nulo**"), `SPEC.md:224` (C6), `SPEC.md:961` (INV-E4)
- **O que está certo**: o mecanismo citado é real — sem inicializador, `INSERT` sem `@DynamicInsert` manda `NULL` e recebe `23502` (medido, §4.3). E a normalização a jusante **já está planejada**: `TASKS.md:410-416` (BE-07 — `getValueRules()` normaliza `null` → `Map.of()`) e `TASKS.md:588-600` (BE-12 — `toEntity` nunca manda `null` ao banco, com o teste nomeado `whenValueRulesEmpty_thenEntityReceivesEmptyMap`). O inicializador é a **terceira** cinta, não a única.
- **O que não se sustenta**: "sem isso estoura `NOT NULL` nos **ITs existentes**" — **nenhum IT persiste `metadata_definition` hoje** (`DocumentTypeControllerIT.java:46-47` é `@MockitoBean`; `AclSnapshotConsistencyIT` e `SchemaAlignmentTest` não gravam). A suíte ficaria verde dos dois jeitos.
- **Risco concreto do texto, não do código**: quem ler "o inicializador resolve o `null`" pode considerar a prova de BE-12 redundante e cortá-la; aí o `null` atravessa (o setter aceita `null`) e vira `23502`. O guard da entidade, sozinho, **não** é garantia.
- **Sugestão**: manter o inicializador (é o default correto e determinístico), corrigir a justificativa para "default da coluna/entidade, coerente com INV-E4" e **não** usá-lo como dispensa do `whenValueRulesEmpty_thenEntityReceivesEmptyMap` de BE-12.

### 🟢 F-3 — comentário do pino não nomeia 33 e 34

- **Código**: `AclSnapshotConsistencyIT.java:365-371` — o parágrafo enumera 23..32 e a linha nova diz "adds 35".
- **Contrato**: a regra que o próprio bloco enuncia em `:366-369` ("a bump has to say WHICH migration moved").
- **Sugestão**: estender a frase com `33 = V20261014004` / `34 = ...` antes de `35`. Barato, e é a única coisa que o comentário existe para fazer.

### 🟢 F-4 — ordem de evidência inverte a dependência declarada de BE-02/BE-03

- **Evidência**: `harness/BE-03-gate-red.txt:2` = `09:59:55` **antes** de `harness/BE-02-baseline-numbers.txt:2` = `10:00:07`.
- **Contrato**: `TASKS.md:273` (`BE-03` **Depends on** `BE-02`) e `TASKS.md:241` (`BE-02` **Depends on** `BE-01`).
- **Impacto**: **nenhum material** — o que protege é a ordem "versão livre **antes** de escrever a migration", e o arquivo nasceu às `10:00:36` (`BE-04-gate-green.txt:2`), depois da medição.
- **Sugestão**: corrigir o carimbo (ou anotar a ordem real) — evidência com timestamp trocado é o tipo de coisa que corrói a confiança no resto do artefato.

### 🟢 F-5 — `idx_metadata_definition_type_id` ficou redundante

- **Código**: `V20260910002:41` (`(document_type_id)`) × `V20261029001:39-40` (`(document_type_id, ordinal, field_key)`).
- **Contrato**: `SPEC.md:196-199` congela os 2 índices novos e **não** manda remover o antigo (e remover migration aplicada é proibido).
- **Sugestão**: registrar como observação de performance (o índice novo cobre o antigo como prefixo). **Não** dropar neste ciclo — fora do congelado, e custo atual desprezível.

### 🟢 F-6 — ADR §3.1 mostra `ALTER` único; o arquivo tem 6 statements

- **Código**: `V20261029001:12-17`. **ADR**: `ADR.md:118-124`. **Resolução**: `SPEC.md:164` (F11) + `TASKS.md:309`.
- **Sugestão**: no `archive`, anotar no ADR §3.1 que a forma vigente é 6 statements (e por quê: o gate lê 1 `ADD COLUMN` por statement). Sem isso, um leitor futuro compara ADR com o arquivo e conclui divergência onde houve decisão.

### 🟢 F-7 — "a reaplicação é no-op" (TASKS BE-04 Edge Case) é impreciso

- **Contrato**: `TASKS.md:322` afirma que, com `IF NOT EXISTS` e constraints nomeadas, "a reaplicação é no-op". `ADD CONSTRAINT` **não** tem `IF NOT EXISTS` no PostgreSQL: reaplicar o arquivo a um schema já migrado falharia em `ck_metadata_definition_field_type` (já existente).
- **Impacto**: nenhum — o Flyway nunca reaplica (versão + checksum). Mas a frase, se alguém a tomar como contrato, cria expectativa errada.
- **Sugestão**: reescrever como "a idempotência efetiva vem do Flyway (versão + checksum); colunas/índices são `IF NOT EXISTS` e as constraints têm nome próprio para que rollback/replay manual seja diagnosticável".

---

## 12. O que está certo (registro explícito)

1. **Migration literal**: `difflib` entre `SPEC.md:166-199` e o arquivo devolve **uma** diferença — a cerca de fechamento. Nenhuma reinterpretação, nenhum "melhoramento" silencioso.
2. **Ordem entidade→migration respeitada** com prova de sensibilidade do gate (`BE-03` vermelho antes de `BE-04`) — é o que impede um gate decorativo.
3. **`DROP CONSTRAINT IF EXISTS` com o nome real** e prova de que o CHECK antigo morreu + `BOOLEAN` aceito (§4.3). O risco R-06 que `TASKS.md:317` nomeia é real e foi tratado.
4. **`ON DELETE RESTRICT`** na FK de lookup, com nome exato e rejeição de delete medida (`23503`).
5. **Nenhuma coluna `NOT NULL` sem default** em tabela populada; defaults determinísticos, sem backfill por `field_key` (`ADR.md:474-475`).
6. **Padrões do repo seguidos**: sem Lombok, sem `@Autowired`, getters/setters manuais, `BaseEntity` intocado, `@JdbcTypeCode(SqlTypes.JSON)` no precedente exato (`DocumentVersionEntity.java:38-40`), entidade só em `metadata/impl`.
7. **`AclSnapshotConsistencyIT`**: bump acompanhado de asserção por versão — a forma **correta** de mover um pino, e o oposto de afrouxar.
8. **Escopo disciplinado**: nenhum arquivo fora do declarado, nenhuma migration aplicada editada, nenhum DTO/domínio alterado "de passagem".

---

## 13. Se houvesse 🔴 (não há)

Nada a devolver ao `developer-engineer` por bloqueio. A 🟠 cabe em retrabalho curto:

- **F-1** → `SPEC.md:1025-1031` (dono: orquestrador — declarar a mudança em `AclSnapshotConsistencyIT`).
- **F-2** → prosa do batch + `VERIFY` (corrigir a justificativa do inicializador; não dispensar o teste de BE-12).
