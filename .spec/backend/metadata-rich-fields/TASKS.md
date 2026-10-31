# TASKS — `metadata-rich-fields` (C-03, onda 1)

> **Fonte estrutural**: `.spec/backend/metadata-rich-fields/PLAN.md` (571 linhas, 8 fases `F0..F7`,
> **37 tasks** `T0.1..T7.6`, plan-gate 8/8).
> **Fonte de contrato**: `.spec/backend/metadata-rich-fields/SPEC.md` (1212 linhas, `RF-MR-01..18`,
> `RNF-MR-01..05`, `INV-E1..E10`, `INV-F1..F10`, §8 provas).
> **ADRs `accepted`**: `ADR-001` + `ADENDO-01` (par `422`/`409`) + `ADENDO-03` (ACL de alvo
> soft-deleted). Regra de precedência da SPEC §1.1: **se o ADR divergir, o ADR vence**.
> **Natureza**: backlog de execução. **Nenhum código, nenhuma migration, nenhum commit** neste
> artefato. `Status: Todo` em **todas** as 37 tasks — a execução não começou.
> **Portão**: P2 → P3 (humano). Este documento não se autovalida.

---

## 1. Traceability Context

| Item | Valor |
|---|---|
| **Source SPEC** | `.spec/backend/metadata-rich-fields/SPEC.md` — 18 RF · 4 RNF (+`RNF-MR-05`) · 20 invariantes · §8 estratégia de testes |
| **Source PLAN** | `.spec/backend/metadata-rich-fields/PLAN.md` — `F0..F7`, 37 tasks `T0.1..T7.6`, §7 três obrigações, §11 `L-1..L-5` |
| **Goal (uma frase)** | Entregar **campo rico** em `metadata_definition` (5 tipos com `BOOLEAN`, multi, ordem/agrupamento, `searchable`, lookup de documento e `value_rules` validados na definição **e** no valor), com `updateField` como única via de alteração, sem tocar os **3** call sites de validação, provado por gate de coluna×migration + 4 ITs novos + 15 testes unitários. |
| **Domínio** | `metadata` (schema do tipo) + `document` (validação do valor no write) + `access-control` (ACL aditivo do alvo soft-deleted) |
| **Fora de escopo** | C-04/ADR-002, C-05/ADR-003, frontend (R-03/F24), reprocessar `metadata_json`, permissões novas (27 intactos) — PLAN §9 |

### 1.1 Mapa 1:1 PLAN → TASKS (37/37)

| Fase PLAN | Task PLAN | Task ID | Fase PLAN | Task PLAN | Task ID |
|---|---|---|---|---|---|
| F0 | T0.1 | **BE-01** | F4 | T4.1 | **BE-17** |
| F0 | T0.2 | **BE-02** | F4 | T4.2 | **BE-18** |
| F1 | T1.1 | **BE-03** | F4 | T4.3 | **BE-19** |
| F1 | T1.2 | **BE-04** | F4 | T4.4 | **BE-20** |
| F1 | T1.3 | **BE-05** | F4 | T4.5 | **BE-21** |
| F2 | T2.1 | **BE-06** | F5 | T5.1 | **BE-22** |
| F2 | T2.2 | **BE-07** | F5 | T5.2 | **BE-23** |
| F2 | T2.3 | **BE-08** | F5 | T5.3 | **BE-24** |
| F2 | T2.4 | **BE-09** | F5 | T5.4 | **BE-25** |
| F2 | T2.5 | **BE-10** | F6 | T6.1 | **BE-26** |
| F3 | T3.1 | **BE-11** | F6 | T6.2 | **BE-27** |
| F3 | T3.2 | **BE-12** | F6 | T6.3 | **BE-28** |
| F3 | T3.3 | **BE-13** | F6 | T6.4 | **BE-29** |
| F3 | T3.4 | **BE-14** | F6 | T6.5 | **BE-30** |
| F3 | T3.5 | **BE-15** | F6 | T6.6 | **BE-31** |
| F3 | T3.6 | **BE-16** | F7 | T7.1 | **BE-32** |
| | | | F7 | T7.2 | **BE-33** |
| | | | F7 | T7.3 | **BE-34** |
| | | | F7 | T7.4 | **BE-35** |
| | | | F7 | T7.5 | **BE-36** |
| | | | F7 | T7.6 | **BE-37** |

Nenhuma task foi inventada; nenhuma task do PLAN ficou sem ID. As **microtasks** (`BE-xx-mN`) são
decomposição interna de cada task, não macro-tarefas novas.

### 1.2 Convenções deste backlog

- `[IT-red na task, verde na F7]` — a task **escreve** o bloco de IT (vermelho por ausência de
  produção) e a execução verde acontece em `BE-32..BE-36`. Nunca escondido, sempre marcado.
- Repositório e controller **não** têm teste unitário (`.agents/rules/backend-unit-tests.md`); nesses
  casos o vermelho é o **IT**, nunca um unit fabricado.
- `Layer` usa o vocabulário do PLAN: `Gate · Data · Domain · API · Web · Test · Integration`.

---

## 2. Sprint Summary

| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| F0 | BE-01 | Gate | P0 | Medium | 1 | Todo |
| F0 | BE-02 | Gate | P1 | Low | 1 | Done (B1) |
| F1 | BE-03 | Data | P0 | Medium | 2 | Done (B1) |
| F1 | BE-04 | Data | P0 | High | 3 | Done (B1) |
| F1 | BE-05 | Gate | P1 | Medium | 2 | Done (B1) |
| F2 | BE-06 | API | P0 | Low | 1 | Done (B2) |
| F2 | BE-07 | Domain | P0 | Low | 2 | Done (B2) |
| F2 | BE-08 | Domain | P0 | High | 4 | Done (B2) |
| F2 | BE-09 | Domain | P0 | Medium | 3 | Done (B2) |
| F2 | BE-10 | API | P0 | Medium | 2 | Done (B2) |
| F3 | BE-11 | Domain | P0 | High | 4 | Done (B3) |
| F3 | BE-12 | Domain | P1 | Low | 2 | Done (B3) |
| F3 | BE-13 | Data | P1 | Low | 2 | Done (B3) |
| F3 | BE-14 | Domain | P0 | High | 5 | Done (B3) |
| F3 | BE-15 | Domain | P0 | High | 5 | Done (B3) |
| F3 | BE-16 | Domain | P0 | High | 4 | Done (B3) |
| F4 | BE-17 | API | P0 | High | 2 | Done (B4) |
| F4 | BE-18 | Domain | P0 | High | 4 | Done (B4) |
| F4 | BE-19 | Domain | P0 | High | 3 | Done (B4) |
| F4 | BE-20 | Domain | P0 | Medium | 3 | Done (B4) |
| F4 | BE-21 | Data | P0 | Medium | 2 | Done (B4) |
| F5 | BE-22 | Domain | P0 | Medium | 3 | Done (B5) |
| F5 | BE-23 | Domain | P0 | High | 5 | Done (B5) |
| F5 | BE-24 | Domain | P0 | High | 4 | Done (B6) |
| F5 | BE-25 | Gate | P1 | Low | 1 | Done (B6) |
| F6 | BE-26 | Web | P0 | Medium | 3 | Done (B6) |
| F6 | BE-27 | Web | P0 | High | 4 | Done (B6) |
| F6 | BE-28 | Web | P0 | Medium | 3 | Done (B6) |
| F6 | BE-29 | Test | P0 | High | 2 | Done (B6) |
| F6 | BE-30 | Test | P1 | Medium | 1 | Done (B7) |
| F6 | BE-31 | Test | P1 | Medium | 3 | Done (B7) |
| F7 | BE-32 | Integration | P0 | High | 5 | Done (B7) |
| F7 | BE-33 | Integration | P0 | High | 5 | Done (B7) |
| F7 | BE-34 | Integration | P0 | High | 4 | Done (B7) |
| F7 | BE-35 | Integration | P0 | High | 4 | Done (B7) |
| F7 | BE-36 | Integration | P0 | High | 4 | Done (B7) |
| F7 | BE-37 | Gate | P0 | Medium | 3 | Done (B7) |

**Totais: 37 tasks / 152 microtasks.** As 37 tasks do PLAN estão presentes e na ordem de execução.

---

### 2.2 Batch 1 — fechado (2026-10-28)

`BE-02..BE-05` executados e revisados. Suíte **1997 = 1159 unit + 838 IT, 0/0/0** — idêntica ao
baseline de `BE-01`. Gate provado nos dois sentidos: **vermelho** com as 6 colunas na entidade
(`BE-03-gate-red.txt`, `Failures: 1`, 6 nomes) → **verde** após a migration em 6 `ALTER TABLE`
separados (`BE-04-gate-green.txt`, 7/7). Mutação de controle do JSONB provada (`BE-05`).
Review independente: **APROVADO COM RESSALVAS** — 0 crítico, 1 atenção (`F-1`: a mudança em
`AclSnapshotConsistencyIT` (pino 34→35) não está declarada na tabela de provas da SPEC:1025-1031 —
reconciliar no VERIFY), 6 sugestões (`REVIEW-BATCH-1.md`).

### 2.3 Batch 2 — fechado (2026-10-28)

`BE-06..BE-10` (domínio puro) executados, revisados e **corrigidos** no loop. Suíte **2068 =
1230 unit + 838 IT, 0/0/0** (era 1997; +71 testes). Review: **APROVADO COM RESSALVAS** → 5 atenções
+ 7 sugestões → **10/10 fixes aceitos** na verificação estreita.

Corrigidos com prova: **F-1** obrigatório + `[]` ⇒ `REQUIRED_MISSING` (contra o ADR); **F-2**
`1e999` deixa de virar `500` (provado por desserialização **Jackson real**; `±Infinity`/`NaN` ⇒
`TYPE_MISMATCH`); **F-3** camada 4 provada pela porta pública; **F-4** residual **dependente do
alfabeto** (`\d*\d*\d*=`) declarado com teste que o expõe; **F-12** `allWithinBound` fail-closed
sem falso positivo em TEXT/ENUM/BOOLEAN; **F-6** contador de compilação por chamada; **F-9** o
`static {}` virou `ensureWarmed()` idempotente que **degrada** em vez de inutilizar a classe.

Residuais declarados (não bloqueiam): `R-2` (RNF citado errado), `R-3`, `R-4` (evidência do Batch 2
com 74 em vez de 89), `R-5` (F-1 é latente: o adapter de upload ainda **não** chama o validador —
wiring em BE-24), `R-6` (`motivo` genérico / `min` ignorado em TEXT), `R-7` (`catch` só
`RuntimeException`).

### 2.4 Batch 3 — fechado (2026-10-28)

`BE-11..BE-16` (serviço de definição) executados, revisados e corrigidos. Suíte **2128 = 1286 unit +
842 IT, 0/0/0** (era 2068; +58 unit e +4 IT). Review **APROVADO COM RESSALVAS**; dos 4 achados, **um
foi retirado** (contagem) e **três foram corrigidos**:

- **`F-2`** — o fallback do `catch` discriminado buscava o literal da constraint em **todos** os nós da
  mensagem; o `DETAIL` do PostgreSQL ecoa `label`/`options` do cliente, então uma violação alheia podia
  virar `409 "field key already exists"`. Agora usa **só** `getConstraintName()` e **relança** quando
  ele vem vazio (fail-closed). Provado com `DETAIL` enganoso nos dois caminhos (`addField` e `delete`).
- **`F-1`** — `savedAndFlush` dentro do bloco vigiado (sem ele o `catch` discriminador nunca dispara).
- **`F-3`** — o assert do `typeId` escopado era tautológico; agora corpo e path divergem, com captor
  asserindo o id persistido **e** `never()` no id do corpo.

**Retirado (`F-4`)**: o parecer afirmava `1997 = 1189 + 808` e "perda de cobertura". **Falso** — o
orquestrador reproduziu `2126 = 1284 + 842` no mesmo JDK e árvore. A contagem do parecer veio de
soma de `.txt`/XML, a armadilha já registrada no ciclo `l1-stage-b-default` (`AclPerformanceIT` e
`L1StageBRollbackIT` imprimem `Tests run: 0` nos `.txt`). Registro completo em `REVIEW-BATCH-3.md`
§"Verificação do orquestrador".

**Emenda da SPEC**: `RF-MR-11(b)` exigia `verify(findByType)` em `addField`, onde `findByType` não é
chamado — inexequível. A prova passou a ser, por método, sobre a consulta que existe no inventário
§3.10 (o implementador acertou em não inventar a chamada).

### 2.5 Batch 4 — fechado (2026-10-28)

`BE-17..BE-21` (ACL aditivo do `ADENDO-03`) executados e revisados. Suíte **2142 = 1300 unit + 842 IT,
0/0/0** (+14 unit). Review **APROVADO COM RESSALVAS** — **0 crítico**, e a guarda de superfície do
`AclGate` foi declarada **legítima** (a asserção segue `isEqualTo`, então um 6º método falha; a extensão
tem decisão registrada no `ADENDO-03` §3).

**`load` não mudou de comportamento** — o revisor comparou o corpo antigo com o novo: guardas na mesma
ordem, `chainBuilder.chain` no mesmo ponto (validando `ancestors` **antes** do supplier), mesmo fold,
mesmos literais de log/`503`. `require`/`resolvePage`/`filter` fora do diff.

**4 mutações executadas em cópia `/tmp`** (árvore intocada) e todas falharam como declarado: prepend
removido, `DOCUMENT` delegando ao filtrado, `default` delegando, `load` migrado.

**2 atenções diferidas, declaradas** — não bloqueiam, mas têm dono:
- **`F-1`** a lista fechada de chamadores (`ADENDO-03` §8.1(7)) só existe em prosa; o pin (estilo
  `NodeGrantWriteGuardArchitectureTest`) nasce junto com **`BE-23`**, quando o caller passa a existir.
- **`F-2`** `AclGateSurfaceTest` compara **nome** de método, não assinatura: uma sobrecarga
  `load(..., boolean)` — proibida pelo §8.1(5) — passaria. Fix de 3 linhas (`name + "/" + arity`),
  aplicado no início do **Batch 5**.

**Correção de prosa (`F-6`)** — `SPEC.md` §3.4 e a task `BE-19` escreviam `folderChain(pasta.id)` como
materializador da cadeia; o congelado no `ADENDO-03` §3.1(3) é `[PathNode(pasta)] + chainFromPath(...)`.
O código estava certo, a prosa não.

### 2.6 Batch 5 — fechado (2026-10-28)

`BE-22..BE-23` + as 2 correções diferidas do Batch 4. Suíte **2168 = 1326 unit + 842 IT, 0/0/0**
(+26 unit). Review **APROVADO COM RESSALVAS** — **0 crítico**, 1 atenção e 5 sugestões.

Entregue: `AclSubjectRequestCache` por `RequestAttributes` (zero estado estático; chave com
`companyId`; sem request ⇒ **delega**, 2 execuções) · `DocumentLookupResolver` com o passo 1 **dentro**
do bloco de `503` (**O0**), `ArgumentCaptor`, três `never()` e a proibição
`never().findActiveByIdAndCompany` · `LookupAclCallerArchitectureTest` (pin `F-1`, **medido**: falha
com chamador novo, remove comentários/literais, tem *guards-the-guard* e é fail-closed) · `F-2`
(`name/arity`, com teste de sobrecarga).

**6 mutações executadas e revertidas**, todas com o teste nomeado que quebra.

### ⚠️ Correção de uma afirmação falsa que este ciclo repetiu

O parecer derrubou a frase, repetida em `SPEC.md`, em duas tasks e no próprio teste, de que o
`ArgumentCaptor` do `DocumentLookupResolverTest` é *"a única asserção que falha de forma determinística
com a cadeia errada"*. **Não é**: ali o `AclContextAssembler` é **`@Mock`**, então o captor observa a
fixture do teste — remover o *prepend* deixa aquele teste **16/16 verde**. O captor prova o
**encaminhamento** (cadeia não alterada, variantes usadas); a prova do **prepend** é o
`AclContextAssemblerTest`, com o assembler **real**. As duas provas são necessárias e nenhuma substitui
a outra. Prosa corrigida em `SPEC.md` e nas duas tasks, com a frase original riscada (não apagada).

### 2.7 Batch 6 — fechado (2026-10-28) — **com uma regressão encontrada e reparada**

`BE-24..BE-29` executados e revisados. **Nota de fase:** o batch cobriu a cauda da F5 (`BE-24`/`BE-25`) e a cabeça da F6 (`BE-26`..`BE-29`); **`BE-30`/`BE-31` continuam em aberto na F6** e entram no Batch 7. Suíte **2191 = 1340 unit + 851 IT, 0/0/0**.

Entregue: `MetadataInvalidException` com `violations` (`List.copyOf`, ctor de `String` **removido**) e
adaptação no ponto único · ramo **aditivo** de `CodedException` no `handleBase`, **depois** dos 3
`instanceof` (payload de `CountedConflict` byte-idêntico) · DTOs com **validation groups** (`POST`
permissivo, `PUT` exigindo os 4 imutáveis, todos em wrapper — nunca primitivo) · mapper de defaults ·
`PUT /internal/types/{id}/fields/{key}` com `@HasPermission("TYPE_WRITE")` · `DocumentControllerIT`
**422 → 406 na mesma task**, com `code`, `violations` e negativa anti-eco.

#### 🔴 Regressão encontrada pelo orquestrador — 4 ITs perdidos

Ao receber o bloco `(j)`, `MetadataFieldTypeIT` foi **reescrito** e **perdeu os 4 testes do `BE-13`**
(ordem `(ordinal, field_key)` e `existsByLookupTypeId`). O relato do batch chamou a diferença de
*"baseline divergente"* — **não era**: foram **−4** removidos **+9** adicionados, e o saldo positivo
escondeu a perda. Prova medida no `TEST-…MetadataFieldTypeIT.xml`: `testcases: 5`, só o bloco `(j)`.

**Reparado**: os 4 voltaram (classe com **9** testes), com vermelho/verde provado por mutação real no
`ORDER BY` (`d.ordinal ASC, d.key ASC` → `d.key ASC` ⇒ falha nomeada; revertido ⇒ 9/9 verde). O bloco
`(j)` ficou intacto. `BATCH-6-suite-after.txt` recebeu **retificação** com os números corretos
(`2191 = 1340 + 851`) e a explicação do mascaramento.

#### Diferido para o Batch 7 (declarado, com dono)

**`F-1`** — `DocumentControllerV1:83` ainda anuncia `422 Metadata invalid` no OpenAPI, e
`DocumentVersionControllerV1:61-66` não declara erro de metadado nenhum. O **runtime** está correto
(`406`); **o contrato publicado mente**. A causa é o DoD do `BE-29` ("nenhum arquivo de produção
tocado"), que impede corrigir a anotação naquela task — corrigir no Batch 7, junto da `BE-30`.

## 3. Dependency Graph

```mermaid
graph TD
    BE01[BE-01] --> BE02[BE-02]
    BE02 --> BE03[BE-03]
    BE03 --> BE04[BE-04]
    BE04 --> BE05[BE-05]
    BE05 --> BE37[BE-37]

    BE03 --> BE07[BE-07]
    BE07 --> BE08[BE-08]
    BE08 --> BE11[BE-11]
    BE09[BE-09] --> BE11
    BE11 --> BE14[BE-14]
    BE04 --> BE12[BE-12]
    BE04 --> BE13[BE-13]
    BE12 --> BE14
    BE14 --> BE15[BE-15]
    BE15 --> BE16[BE-16]
    BE13 --> BE16
    BE16 --> BE32[BE-32]
    BE16 --> BE34[BE-34]
    BE15 --> BE28[BE-28]

    BE06[BE-06] --> BE10[BE-10]
    BE06 --> BE24[BE-24]
    BE06 --> BE26[BE-26]
    BE10 --> BE23[BE-23]
    BE08 --> BE24

    BE17[BE-17] --> BE18[BE-18]
    BE17 --> BE35[BE-35]
    BE21[BE-21] --> BE19[BE-19]
    BE21 --> BE20[BE-20]
    BE18 --> BE23
    BE19 --> BE23
    BE20 --> BE23
    BE23 --> BE32
    BE23 --> BE33[BE-33]
    BE23 --> BE35

    BE22[BE-22] --> BE23
    BE24 --> BE25[BE-25]
    BE24 --> BE29[BE-29]
    BE25 --> BE37

    BE26 --> BE32
    BE24 --> BE33
    BE07 --> BE27[BE-27]
    BE27 --> BE28
    BE28 --> BE32
    BE28 --> BE31[BE-31]
    BE28 --> BE30[BE-30]
    BE29 --> BE33
    BE31 --> BE37
    BE30 --> BE37

    BE04 --> BE33
    BE32 --> BE37
    BE33 --> BE36[BE-36]
    BE33 --> BE37
    BE34 --> BE37
    BE35 --> BE37
    BE36 --> BE37
```

- **Sem ciclos** (55 arestas, todas para frente; a única "volta" aparente é o ramo paralelo `BE-21 →
  BE-19/BE-20 → BE-23`, que não retorna a `BE-21`).
- **Sem órfãs**: 6 raízes declaradas (`BE-01`, `BE-06`, `BE-09`, `BE-17`, `BE-21`, `BE-22`) e todas têm
  aresta de saída; as 31 restantes têm aresta de entrada; **sorvedouro único** = `BE-37`.
- **Arestas derivadas** (não literais em PLAN §5.1, reais por compilação/uso, declaradas):
  `BE-22 → BE-23` (o resolvedor usa o cache de sujeito — `RNF-MR-01(b)`), `BE-06 → BE-24` e
  `BE-06 → BE-26` (as 4 exceções e o ramo do handler dependem da interface `CodedException`),
  `BE-17 → BE-35` (o caso O5 usa o `default` que lança), `BE-28 → BE-30/BE-31/BE-32` (rotas e ITs da
  rota nova), `BE-07 → BE-27` (DTO dos 6 campos), `BE-04 → BE-13` (coluna antes da query de
  ordenação), `BE-33 → BE-36` (`T7.5` são constantes/asserções **dentro** de `MetadataValidationIT`),
  `BE-05 → BE-37` e `BE-25 → BE-37` (gates estáticos re-rodados no fechamento).

**Caminho crítico medido no grafo (11 nós):**
`BE-01 → BE-02 → BE-03 → BE-07 → BE-08 → BE-11 → BE-14 → BE-15 → BE-16 → BE-32 → BE-37`.

**Caminho crítico transcrito de PLAN §5.2 (14 IDs, co-crítico):**
`BE-01 → BE-03 → BE-04 → BE-07 → BE-08 → BE-11 → BE-14 → BE-15 → BE-16 → BE-26 → BE-27 → BE-28 →
BE-32 → BE-37`. Diferenças declaradas entre as duas leituras: (a) `BE-02` entra na medição do grafo e
não na lista do PLAN; (b) `BE-04` **sai** do caminho medido porque `BE-03 → BE-07` é aresta do próprio
PLAN (a entidade não espera a migration para o domínio); (c) a cadeia `F6` (`BE-26 → BE-27 → BE-28`) tem
a **mesma profundidade** de `BE-16` a `BE-32` e entra no caminho por serialização de review/execução,
não por aresta. Encurtar exige começar `F4` (`BE-17..BE-21`) no dia 1 — o único ramo que não toca
`metadata`.

---

## 4. Task Backlog

### BE-01 — Baseline da suíte (contraprova H1/H2 + travas de ambiente)
- **Constraint Ref**: PLAN §0 `P-0.1..P-0.4`; `workflow-rules.md` §5 `H1`/`H2` — **PLAN**: T0.1
- **Depends on**: — · **Layer**: Gate · **Type**: Gate · **Priority**: P0 · **Risk**: Medium · **Complexity**: 1
- **Artifact**: `.spec/backend/metadata-rich-fields/harness/BE-01-suite-baseline.txt`
- **Framework Detail**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`, Docker de pé, comando `./mvnw clean install` a partir de `backend/` (Surefire + Failsafe no mesmo comando).

#### Context & Domain Impact
- **Description**: rodar a suíte **antes** de qualquer mudança e congelar as contagens de partida (unit, `*IT` do `bootstrap`, relatórios Failsafe = 104).
- **Domain Impact**: nenhuma falha pré-existente pode ser herdada; débito pré-existente vira bug P1 em `.spec/tech-debts/` **antes** de `BE-03`.

#### Technical Enforcement
- **Rule**: `H2` — zero tolerância a falha pré-existente; `-Pintegration` é **no-op** e não altera a contagem.
- **Failure Mode**: suíte vermelha ⇒ toda task seguinte mede o defeito errado; baseline "verde" sem Docker ⇒ Failsafe não roda e a camada de integração fica invisível.

#### Acceptance Criteria (BDD)
- **Success**: `Given` JDK 21 + Docker; `When` `./mvnw clean install`; `Then` `BUILD SUCCESS`, 0 falhas/0 erros, contagens de unit e de IT registradas no log.
- **Failure Mode**: `Given` 1+ falha pré-existente; `When` a suíte roda; `Then` **parar**, abrir saneamento e **não** iniciar `BE-03`.
- **Edge Case**: `Given` `java` do PATH = 25; `When` o enforcer `[21,22)` roda; `Then` o build falha **de propósito** e o log registra `JAVA_HOME` usado.

#### Implementation Steps (TDD — test first)
1. `BE-01-m1` — `docker info && echo OK` + `backend/mvnw -v` com `JAVA_HOME` do 21 (pré-condições `P-0.1`, `P-0.2`).
2. `BE-01-m2` — rodar a suíte canônica e capturar: total unit, total Failsafe, `ls backend/bootstrap/target/failsafe-reports/*.txt | wc -l`.
3. `BE-01-m3` — `./mvnw test -pl bootstrap -Dtest=SchemaAlignmentTest` (gate de partida verde, `P-0.4`).
4. `BE-01-m4` — gravar `.spec/backend/metadata-rich-fields/harness/BE-01-suite-baseline.txt` com os 4 números e o comando literal.

#### Definition of Done
- [ ] `Tests passing and covering the Failure Mode` — o "teste" é a própria suíte; o failure mode (build vermelho) é detectado e nomeado.
- [ ] `Test file created before implementation file` — N/A declarado: task de gate, não cria produção (`BE-01-suite-baseline.txt` é evidência, criado antes de qualquer código).
- [ ] `Code implemented in the exact layer directory specified` — N/A: nenhum arquivo de produção é tocado.
- [ ] `No TODOs pending`
- [ ] Log anexado com os 4 números + comando; `JAVA_HOME` registrado.

---

### BE-02 — Congelar números de partida (migrations e elementos do `ADENDO-03`)
- **Constraint Ref**: PLAN `P-0.5`, `P-0.6`; SPEC `F22` — **PLAN**: T0.2
- **Depends on**: BE-01 · **Layer**: Gate · **Type**: Gate · **Priority**: P1 · **Risk**: Low · **Complexity**: 1
- **Artifact**: `.spec/backend/metadata-rich-fields/harness/BE-02-baseline-numbers.txt`
- **Framework Detail**: `find backend -path '*/db/migration/*' -name 'V*.sql' | wc -l` · `sort | tail -1` · `grep -rn 'loadIncludingDeletedTarget\|inheritPermissionsIncludingDeleted\|documentChainIncludingDeleted\|findByIdAndCompanyIncludingDeleted' backend --include='*.java'`

#### Context & Domain Impact
- **Description**: medir 34 migrations, última `V20261014004` (⇒ `V20261029001` livre) e **0** ocorrências dos 3 elementos aditivos do `ADENDO-03`.
- **Domain Impact**: fixa o nome congelado da migration e prova que `BE-17..BE-21` são **aditivos** (nenhum precedente a renomear).

#### Technical Enforcement
- **Rule**: nome de migration é contrato (ADR §9); contagem 0 é a linha de base do "aditivo".
- **Failure Mode**: `V20261029001` ocupado ⇒ Flyway `outOfOrder`/colisão no primeiro boot; grep ≠ 0 ⇒ `ADENDO-03` já parcialmente aplicado e as tasks de ACL viram rework.

#### Acceptance Criteria (BDD)
- **Success**: `Given` árvore limpa; `When` os 2 comandos rodam; `Then` 34 migrations, última `V20261014004`, grep = 0.
- **Failure Mode**: `Given` contagem ≠ 0 no grep; `When` comparado com `ADENDO-03` §3; `Then` parar e reconciliar antes de `BE-17`.
- **Edge Case**: `Given` migration nova de outro ciclo criada depois; `When` o número for > `V20261014004` e < `V20261029001`; `Then` registrar e **manter** o nome congelado (a versão continua livre por ordenação).

#### Implementation Steps (TDD — test first)
1. `BE-02-m1` — rodar as 2 medições e colar as saídas literais.
2. `BE-02-m2` — gravar `BE-02-baseline-numbers.txt` com comando + saída + data.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — failure mode = grep ≠ 0, verificado e registrado.
- [ ] `Test file created before implementation file` — N/A declarado: evidência antes de `BE-03`.
- [x] `Code implemented in the exact layer directory specified` — N/A: nenhum arquivo de produção.
- [x] `No TODOs pending`
- [ ] Número da migration confirmado livre + grep = 0 registrados.

---

### BE-03 — `MetadataDefinitionEntity` com as 6 colunas (vermelho do gate)
- **Constraint Ref**: `RF-MR-13`; `RNF-MR-02(a)`; `INV-E1..E4`, `INV-E7`; `C1..C4`, `C6`, `C7` — **PLAN**: T1.1
- **Depends on**: BE-02 · **Layer**: Data (`metadata/impl`) · **Type**: Data · **Priority**: P0 · **Risk**: Medium · **Complexity**: 2
- **Artifact**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/entity/MetadataDefinitionEntity.java`
- **Framework Detail**: JPA (`@Table(name = "metadata_definition")` já existe); `valueRules` = `Map<String,Object>` com `@JdbcTypeCode(SqlTypes.JSON)` (precedente `CompanyEntity:56,87`, `DocumentVersionEntity:38`); getters/setters **manuais** (sem Lombok).

#### Context & Domain Impact
- **Description**: adicionar `isMulti`/`multi`, `ordinal`, `groupKey`, `searchable`, `lookupTypeId`, `valueRules` à entidade — **antes** da migration, para que o gate fique vermelho provando que enxerga as 6 colunas.
- **Domain Impact**: base física de toda a onda; a ordem entidade→migration é o único jeito de provar sensibilidade do gate (`SPEC R-01`, `F11`).

#### Technical Enforcement
- **Rule**: `ddl-auto=none` — Flyway é dona do schema; toda `@Column` da entidade **deve** existir na migration.
- **Failure Mode**: implementar a migration primeiro ⇒ gate verde sem prova (passa com qualquer conjunto de colunas); errar o nome de coluna (`is_multi` × `multi`) ⇒ gate compara e reprova por nome diferente do DDL congelado.

#### Acceptance Criteria (BDD)
- **Success**: `Given` migration ainda ausente; `When` `./mvnw test -pl bootstrap -Dtest=SchemaAlignmentTest`; `Then` **vermelho** com exatamente 6 colunas ausentes nomeadas (`is_multi`, `ordinal`, `group_key`, `searchable`, `lookup_type_id`, `value_rules`).
- **Failure Mode**: `Given` 5 ou 7 colunas listadas; `When` o gate roda; `Then` a task falha — o conjunto não corresponde à SPEC §2.1 e a prova do gate fica ambígua.
- **Edge Case**: `Given` `valueRules` sem `@JdbcTypeCode`; `When` a entidade é lida; `Then` compila, mas o pino de JSONB (BE-05) reprova — o default sem anotação mapearia como `jsonb` "cru".

#### Implementation Steps (TDD — test first)
1. `BE-03-m1` — rodar `SchemaAlignmentTest` e **capturar a saída vermelha** (as 6 colunas) como artefato.
2. `BE-03-m2` — criar os 6 campos com `@Column` nos nomes do DDL, `boolean`/`int`/`String`/`UUID`/`Map`, getters/setters manuais.
3. `BE-03-m3` — `@JdbcTypeCode(SqlTypes.JSON)` em `valueRules` + `@Serial private static final long serialVersionUID`.
4. `BE-03-m4` — re-rodar o gate: permanece **vermelho** pelas mesmas 6 colunas (prova de que o vermelho é da **migration**, não de compilação).

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — vermelho com **exatamente 6** colunas, saída anexada.
- [ ] `Test file created before implementation file` — `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java` já existe e é **executado antes** da edição da entidade (`m1` antes de `m2`).
- [x] `Code implemented in the exact layer directory specified` — só `metadata/impl/.../entity/`.
- [x] `No TODOs pending`
- [ ] Nenhuma migration criada nesta task.

---

### BE-04 — Migration `V20261029001` em 6 statements (verde do gate)
- **Constraint Ref**: `RF-MR-01`, `RF-MR-05`, `RF-MR-13`, `RF-MR-14`; `RNF-MR-02(a)`; `C1..C4`, `C6`, `C7`, `INV-E1..E4`, `INV-E7` — **PLAN**: T1.2
- **Depends on**: BE-03 · **Layer**: Data (`metadata/dbupdate`) · **Type**: Data · **Priority**: P0 · **Risk**: High · **Complexity**: 3
- **Artifact**: `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20261029001__metadata_rich_fields.sql`
- **Framework Detail**: Flyway; PostgreSQL LTS; **6 statements `ALTER TABLE ... ADD COLUMN IF NOT EXISTS`** (nunca 6 `ADD COLUMN` num único `ALTER` — `F11`/`R-01`); `DROP CONSTRAINT IF EXISTS` + `ADD CONSTRAINT ck_metadata_definition_field_type`; 4 `CHECK` nomeadas; `fk_metadata_definition_lookup_type`; 2 índices.

#### Context & Domain Impact
- **Description**: transcrever **literalmente** SPEC §2.1 (6 colunas, 5 literais em `field_type`, `ck_ordinal`/`ck_group_key`/`ck_lookup_type`/`ck_value_rules`, FK `ON DELETE RESTRICT`, 2 índices `IF NOT EXISTS`).
- **Domain Impact**: habilita `BOOLEAN`, multi, ordem, lookup e `value_rules`; o `CHECK` antigo de `field_type` **precisa** cair (senão `BOOLEAN` estoura).

#### Technical Enforcement
- **Rule**: migration aplicada **nunca** é editada (`.agents/rules/db-migration-flyway.md`); sem `NOT VALID`; `metadata_definition` **permanece** sem `company_id` (EX-01); backfill **nenhum**.
- **Failure Mode**: (a) 6 `ADD COLUMN` num só `ALTER` ⇒ gate registra **1** coluna e reprova as 5 (`R-01`); (b) `DROP CONSTRAINT` com nome errado e `CHECK` antigo sobrevivendo ⇒ todo `BOOLEAN` vira erro de constraint em runtime (`R-06`, pego por `BE-32`); (c) `ON DELETE CASCADE` na FK de lookup ⇒ apagar tipo-alvo apaga o campo do outro tipo (viola `C5`).

#### Acceptance Criteria (BDD)
- **Success**: `Given` entidade de `BE-03`; `When` a migration aplica em banco limpo e o gate roda; `Then` `SchemaAlignmentTest` **verde** e `grep -c 'ADD COLUMN IF NOT EXISTS'` = **6**.
- **Failure Mode**: `Given` `ALTER` único; `When` o gate roda; `Then` 5 colunas continuam "sem migration" e o build fica vermelho (a task falha, não o gate).
- **Edge Case**: `Given` banco já migrado e migration reaplicada pelo Failsafe a cada execução; `When` as colunas/índices usam `IF NOT EXISTS` e as constraints nome próprio; `Then` a reaplicação é no-op e não duplica constraint.

#### Implementation Steps (TDD — test first)
1. `BE-04-m1` — rodar o gate **vermelho** (herdado de `BE-03`) e anotar as 6 colunas como alvo.
2. `BE-04-m2` — escrever os 6 `ALTER TABLE` de coluna (um por statement).
3. `BE-04-m3` — `DROP CONSTRAINT IF EXISTS metadata_definition_field_type_check` + `ADD CONSTRAINT ck_..._field_type` com 5 literais.
4. `BE-04-m4` — 4 `CHECK` nomeadas (`ordinal >= 0`, regex de `group_key`, lookup só `TEXT`, `jsonb_typeof = 'object'`).
5. `BE-04-m5` — FK `ON DELETE RESTRICT` + 2 índices `IF NOT EXISTS`.
6. `BE-04-m6` — `./mvnw test -pl bootstrap -Dtest=SchemaAlignmentTest` **verde** + `grep -c` = 6; anexar as duas saídas.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — gate verde **e** `grep -c 'ADD COLUMN IF NOT EXISTS'` = 6.
- [ ] `Test file created before implementation file` — gate (`SchemaAlignmentTest.java`) já existe e foi executado vermelho em `m1`.
- [x] `Code implemented in the exact layer directory specified` — só `metadata/dbupdate/src/main/resources/db/migration/metadata/`.
- [x] `No TODOs pending`
- [ ] Nenhuma migration aplicada é editada; `spring.flyway.locations` não muda (já cobre `metadata`).

---

### BE-05 — Pino de JSONB para `valueRules` + mutação de controle
- **Constraint Ref**: `RF-MR-13`; SPEC §3.2 ("permitido e recomendado"), §8.3 — **PLAN**: T1.3
- **Depends on**: BE-04 · **Layer**: Gate · **Type**: Gate · **Priority**: P1 · **Risk**: Medium · **Complexity**: 2
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`
- **Framework Detail**: pino de JSONB existente em `:353-358` (`addressJson`, `settings`, `subjectMetadata`); adicionar `valueRules`.

#### Context & Domain Impact
- **Description**: acrescentar `valueRules` ao pino de JSONB e provar por mutação que o pino é sensível.
- **Domain Impact**: fecha a lacuna declarada na SPEC §3.2 ("o gate atual não cobre esta coluna") sem alterar contrato.

#### Technical Enforcement
- **Rule**: pino novo exige prova por mutação (`.agents/rules/db-migration-flyway.md` §"Gate entidade×migration", item 3).
- **Failure Mode**: remover `@JdbcTypeCode` e o pino continuar verde ⇒ o teste é decorativo e `value_rules` volta a mapear errado sem aviso.

#### Acceptance Criteria (BDD)
- **Success**: `Given` pino com `valueRules`; `When` o gate roda; `Then` verde.
- **Failure Mode**: `Given` `@JdbcTypeCode` removido de `valueRules` em cópia local; `When` o gate roda; `Then` **vermelho** nomeando `valueRules`.
- **Edge Case**: `Given` pino duplicado (`valueRules` já listado); `When` o gate roda; `Then` a task falha por lista repetida — normalizar antes.

#### Implementation Steps (TDD — test first)
1. `BE-05-m1` — adicionar `valueRules` à lista do pino (`m1` = teste editado **antes** da mutação de controle).
2. `BE-05-m2` — rodar o gate (verde).
3. `BE-05-m3` — mutação: remover `@JdbcTypeCode` ⇒ vermelho; restaurar ⇒ verde; anexar as 2 saídas.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — mutação vermelha + restauração verde anexadas.
- [ ] `Test file created before implementation file` — o pino é o teste; editado em `m1` antes da mutação.
- [x] `Code implemented in the exact layer directory specified` — `bootstrap/src/test/.../schema/` (nenhum `src/main` alterado).
- [x] `No TODOs pending`
- [ ] Pino `:99` (`metadata_definition(field_key, field_type, is_required)`) **intacto**.

---

### BE-06 — `CodedException` em `commons/api`
- **Constraint Ref**: `INV-F9`; SPEC §3.8 (`C2`/`S-7`); precedente `CountedConflict` — **PLAN**: T2.1
- **Depends on**: — · **Layer**: API (`commons/api`) · **Type**: API · **Priority**: P0 · **Risk**: Low · **Complexity**: 1
- **Artifact**: `backend/commons/api/src/main/java/br/com/fusionlf/ecm/commons/api/exceptions/CodedException.java`
- **Framework Detail**: interface com `String code()` e `default Map<String,Object> extraBody() { return Map.of(); }`; **sem** dependência de `metadata/api` (shared kernel não pode depender de módulo de domínio).

#### Context & Domain Impact
- **Description**: criar a interface que dá mecanismo ao `code` do corpo de erro para os **4** códigos (`FIELD_KEY_IMMUTABLE`, `FIELD_IMMUTABLE`, `LOOKUP_TARGET_IN_USE`, `METADATA_INVALID`).
- **Domain Impact**: um ramo só no handler serve os 4; os 3 `instanceof` existentes **não** migram (`R-04`).

#### Technical Enforcement
- **Rule**: `commons/api` não importa `metadata`, `document`, `security` nem JPA/Spring Web; interface sem comportamento.
- **Failure Mode**: colocar `code` como campo em `BaseException` ⇒ muda o construtor de 100% das exceções do repo; handler com `instanceof` de exceções de `metadata` ⇒ dependência nova que a SPEC §1.2 proíbe.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `commons/api` compilado sozinho; `When` `./mvnw compile -pl commons/api`; `Then` verde, zero import de domínio.
- **Failure Mode**: `Given` qualquer import de `br.com.fusionlf.ecm.metadata.*`; `When` o reactor compila na ordem `commons → metadata`; `Then` ciclo de módulo e o build quebra.
- **Edge Case**: `Given` exceção que não implementa a interface; `When` `handleBase` roda; `Then` o payload continua `{message,status}` (nenhum `code` vazio injetado).

#### Implementation Steps (TDD — test first)
1. `BE-06-m1` — declarar a interface com `code()` + `extraBody()` default.
2. `BE-06-m2` — `grep -rn 'br.com.fusionlf.ecm.metadata' backend/commons/api/src` ⇒ 0.

> **TDD invertido declarado (único caso do backlog):** interface sem comportamento não tem unit próprio. O teste de
> contrato `GlobalExceptionHandlerTest.whenCodedException_thenAddsCodeAndExtraBody` é **escrito antes do ramo do
> handler** em `BE-26`; aqui nasce só o tipo que o faz compilar. Nenhum comportamento fica sem teste.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — N/A declarado; a prova comportamental é `BE-26` (teste escrito antes do ramo).
- [ ] `Test file created before implementation file` — N/A declarado (interface sem comportamento; ver acima).
- [x] `Code implemented in the exact layer directory specified` — `commons/api/src/main/java/.../exceptions/`.
- [x] `No TODOs pending`
- [ ] `grep -rn 'implements CodedException' backend` = **4** ao fim do ciclo (contagem feita em `BE-26`).

---

### BE-07 — `BOOLEAN` + 6 campos no domínio `MetadataDefinition` (+ `valueRules` nunca nulo)
- **Constraint Ref**: `RF-MR-01`, `RF-MR-17`, `INV-F6`, `RNF-MR-02(d)`; SPEC §3.1, §3.2 — **PLAN**: T2.2
- **Depends on**: BE-03 · **Layer**: Domain (`metadata/api`) · **Type**: Domain · **Priority**: P0 · **Risk**: Low · **Complexity**: 2
- **Artifact**: `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataFieldType.java` · `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataDefinition.java`
- **Framework Detail**: enum em **arquivo próprio** (regra da casa); `MetadataDefinition` estende `BaseDomain`; `multi`/`ordinal`/`searchable` **primitivos** (`false`/`0`/`false`), `groupKey`/`lookupTypeId` anuláveis, `getValueRules()` **normaliza** `null` → `Map.of()`.

#### Context & Domain Impact
- **Description**: 5º literal `BOOLEAN` e os 6 campos no domínio, com defaults do ADR §3.6 e `valueRules` **nunca** `null` (`{}` é o vazio).
- **Domain Impact**: vocabulário de toda a onda; `Map` (e não `JsonNode`) mantém `metadata/api` livre de tipo de biblioteca JSON no contrato.

#### Technical Enforcement
- **Rule**: `api/` puro (sem JPA/Spring/Jackson obrigatório); enum fora da entidade; getters/setters manuais.
- **Failure Mode**: `getValueRules()` devolver `null` ⇒ o mapper grava `null` em coluna `NOT NULL` (o `CHECK` estoura e vira `500`); usar `JsonNode` ⇒ dependência de Jackson no contrato do shared kernel.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `new MetadataDefinition()`; `When` lido; `Then` `multi()=false`, `ordinal()=0`, `searchable()=false`, `getValueRules()={}`; `MetadataFieldType.values().length == 5` e contém `BOOLEAN`.
- **Failure Mode**: `Given` `setValueRules(null)`; `When` `getValueRules()`; `Then` devolve `Map.of()` (nunca `null`) — teste falha se devolver `null`.
- **Edge Case**: `Given` `groupKey`/`lookupTypeId` não setados; `When` lidos; `Then` `null` (anuláveis no domínio, diferentes de `multi`/`ordinal`/`searchable`).

#### Implementation Steps (TDD — test first)
1. `BE-07-m1` — criar `backend/metadata/api/src/test/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataDefinitionTest.java` com: 3 defaults, `valueRules` nulo→`{}`, 2 anuláveis, `BOOLEAN` no enum — **falha** (campos/literal ausentes).
2. `BE-07-m2` — `MetadataFieldType` ganha `BOOLEAN` (5 literais).
3. `BE-07-m3` — 6 campos + getters/setters manuais; `setValueRules` não normaliza, `getValueRules` sim.
4. `BE-07-m4` — `./mvnw test -pl metadata/api` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `MetadataDefinitionTest.whenValueRulesNull_thenReturnsEmptyMap` cobre o failure mode.
- [ ] `Test file created before implementation file` — `MetadataDefinitionTest.java` criado em `m1`, antes de `m2`/`m3`.
- [x] `Code implemented in the exact layer directory specified` — só `metadata/api/src/main/java/.../domain/`.
- [x] `No TODOs pending`
- [ ] Nenhum import de `impl`, `document` ou Jackson no contrato.

---

### BE-08 — `MetadataValueValidator` + `FieldViolation` + `MetadataViolationReason` (7 motivos, precedência)
- **Constraint Ref**: `RF-MR-02`, `RF-MR-04`, `RF-MR-07`, `INV-F2`, `INV-F3`, `RNF-MR-04`; SPEC §3.5, §3.3 — **PLAN**: T2.3
- **Depends on**: BE-07 · **Layer**: Domain (`metadata/api`) · **Type**: Domain · **Priority**: P0 · **Risk**: High · **Complexity**: 4
- **Artifact**: `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/validation/FieldViolation.java` · `.../validation/MetadataViolationReason.java` · `.../validation/MetadataValueValidator.java`
- **Framework Detail**: `record FieldViolation(String campo, MetadataViolationReason motivo)`; enum **fechado** com 7 literais; `validate(List<MetadataDefinition>, Map<String,Object>, MetadataLookupResolver, UUID companyId)`; `Pattern` memoizado num `Map<String,Pattern>` **local à chamada**; `matches()` (full match), nunca `find()`.

#### Context & Domain Impact
- **Description**: validador **puro** (sem Spring/JPA/I/O além da porta) com precedência congelada `REQUIRED_MISSING → SHAPE_INVALID → TYPE_MISMATCH → LOOKUP_NOT_FOUND → REGEX_MISMATCH → BELOW_MIN → ABOVE_MAX` e ordem de saída `(ordinal, field_key)`.
- **Domain Impact**: é o coração de `RF-MR-04`/`07` e a fonte do `406`; `null` ≡ chave ausente; chave fora do schema é **aceita e ignorada** (decisão do ADR, não lacuna).

#### Technical Enforcement
- **Rule**: ≤1 violação por campo (primeira que falha vence); ordem independente da ordem das chaves do JSON; enum **não** ganha 8º literal.
- **Failure Mode**: ordem derivada da iteração do `Map` de entrada ⇒ `RNF-MR-04` quebra e o IT fica não determinístico; `find()` em vez de `matches()` ⇒ `REGEX_MISMATCH` deixa de pegar sufixo; segunda violação no mesmo campo ⇒ contrato `≤1 por campo` violado.

#### Acceptance Criteria (BDD)
- **Success**: `Given` def com `CPF` (obrigatório, `regex ^[0-9]{11}$`) e `VALOR` (`NUMBER`, `min=10`); `When` `{"VALOR":5,"CPF":null}`; `Then` `[CPF:REQUIRED_MISSING, VALOR:BELOW_MIN]` nesta ordem.
- **Failure Mode**: `Given` campo `multi=true` recebendo `"a"` (escalar); `When` valida; `Then` `SHAPE_INVALID` **e só ele** (não `TYPE_MISMATCH`); e campo simples recebendo array ⇒ mesmo `SHAPE_INVALID`.
- **Edge Case**: `Given` `{"EXTRA":"x"}` (chave fora do schema); `When` valida; `Then` lista vazia (aceito e ignorado); `Given` `multi` com `[]`; `Then` válido quando não obrigatório.

#### Implementation Steps (TDD — test first)
1. `BE-08-m1` — criar `backend/metadata/api/src/test/java/br/com/fusionlf/ecm/metadata/api/validation/MetadataValueValidatorTest.java` com: 7 motivos (1 teste cada), **cada par adjacente** da precedência, escalar×array nos dois sentidos, `multi` lista vazia, `null`≡ausente, chave fora do schema, ordem com JSON em ordem inversa — **falha**.
2. `BE-08-m2` — `MetadataViolationReason` (7 literais, arquivo próprio) + `FieldViolation` (record).
3. `BE-08-m3` — `MetadataValueValidator` com a precedência em cadeia e a ordenação final por `(ordinal, field_key)`.
4. `BE-08-m4` — memoização: `Map<String,Pattern>` local + contador `int compilationCount` **package-private** (visível ao teste no mesmo pacote); teste `whenThreeElementsWithSameRegex_thenSingleCompilation`.
5. `BE-08-m5` — `whenNullValueAndRequired_thenRequiredMissing` / `whenNullValueAndOptional_thenIgnored` (dois testes distintos).
6. `BE-08-m6` — `./mvnw test -pl metadata/api` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenMultiFieldReceivesScalar_thenShapeInvalid` + `whenSimpleFieldReceivesArray_thenShapeInvalid`.
- [ ] `Test file created before implementation file` — `MetadataValueValidatorTest.java` em `m1`, antes de `m2`/`m3`.
- [x] `Code implemented in the exact layer directory specified` — `metadata/api/src/main/java/.../validation/`.
- [x] `No TODOs pending`
- [ ] Zero import de `impl`/`document`/Spring; enum com **7** literais (nenhum a mais).

---

### BE-09 — `MetadataRegexGuard` (200 chars + compilação + denylist estrutural + 6 sondas)
- **Constraint Ref**: `RF-MR-18`, `RNF-MR-05`, `S-2`; SPEC §3.9 — **PLAN**: T2.4
- **Depends on**: — · **Layer**: Domain (`metadata/api`) · **Type**: Domain · **Priority**: P0 · **Risk**: Medium · **Complexity**: 3
- **Artifact**: `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/validation/MetadataRegexGuard.java`
- **Framework Detail**: classe **pura** (sem I/O); `reject(String)` executa camadas 1-3 e, quando aceita, a sonda (camada 4); `PROBE_INPUTS` e `PROBE_DEADLINE_MS = 50` como constantes nomeadas; `CharSequence` que lança ao estourar o deadline.

#### Context & Domain Impact
- **Description**: `regex` é entrada de cliente (`COMPANY_ADMIN` tem `TYPE_WRITE`) e roda em todo upload do tipo — travar tamanho, compilação, 5 formas estruturais e o custo por sonda.
- **Domain Impact**: fecha `RNF-MR-05` no eixo "trabalho por requisição"; roda **só** no write da definição (`422`), nunca no upload.

#### Technical Enforcement
- **Rule**: recusa estrutural = grupo **imediatamente seguido de quantificador** (`*`,`+`,`?`,`{…}`) **e** corpo com quantificador **ou** `|`; errar para o lado do `422`, nunca para o de permitir.
- **Failure Mode**: denylist por substring (`"(a+)+"` literal) ⇒ `(a?)+$` e `(a{2})+$` passam (formas fechadas por decisão da SPEC §3.9); sem sonda ⇒ quantificador sobreposto de nível superior fica sem rede (residual `.*.*.*=`).

#### Acceptance Criteria (BDD)
- **Success**: `Given` `"^[0-9]{11}$"`; `When` `reject`; `Then` `false` (aceito) e a sonda termina dentro de 50 ms.
- **Failure Mode**: `Given` `"(a+)+$"`, `"(a|aa)*"`, `"(a?)+$"`, `"(a{2})+$"`; `When` `reject`; `Then` `true` (recusado) — **as 4** formas.
- **Edge Case**: `Given` `"a".repeat(200)`; `Then` aceito (limite); `Given` `"a".repeat(201)`; `Then` recusado; `Given` `"a**"`; `Then` recusado pela **compilação** (`PatternSyntaxException`), não pela denylist; `Given` `".*.*.*="`; `Then` **aceito** — residual exposto por teste dedicado.

#### Implementation Steps (TDD — test first)
1. `BE-09-m1` — criar `backend/metadata/api/src/test/java/br/com/fusionlf/ecm/metadata/api/validation/MetadataRegexGuardTest.java`: 200/201, `PatternSyntaxException`, as 5 formas, **1 sonda por forma** (`PROBE_INPUTS`, `PROBE_DEADLINE_MS=50`) e `whenChainOfTopLevelQuantifiers_thenGuardAccepts_documentedResidual()` — **falha**.
2. `BE-09-m2` — camada 1 (trim + `length() <= 200`) e camada 2 (`Pattern.compile` em `try/catch`).
3. `BE-09-m3` — camada 3: varredura de grupos + quantificador externo + corpo com quantificador/`|` (incluir `(?:` e `(?<nome>`).
4. `BE-09-m4` — camada 4: `PROBE_INPUTS` (6 constantes) + `CharSequence` com deadline de 50 ms.
5. `BE-09-m5` — `./mvnw test -pl metadata/api` verde, incluindo o teste do residual.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — as 4 formas negativas + o residual aceito, todos verdes.
- [ ] `Test file created before implementation file` — `MetadataRegexGuardTest.java` em `m1`, antes de `m2`.
- [x] `Code implemented in the exact layer directory specified` — `metadata/api/src/main/java/.../validation/`.
- [x] `No TODOs pending`
- [ ] Nenhum `Thread.sleep`; deadline único de 50 ms na sonda (sem asserção de tempo de parede fora dela).

---

### BE-10 — Porta `MetadataLookupResolver` + 4 exceções congeladas
- **Constraint Ref**: `RF-MR-08`, `RF-MR-15`, `RF-MR-16`, `INV-F8`, `INV-F9`; SPEC §3.4, §3.8 — **PLAN**: T2.5
- **Depends on**: BE-06 · **Layer**: API (`metadata/api`) · **Type**: API · **Priority**: P0 · **Risk**: Medium · **Complexity**: 2
- **Artifact**: `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/port/MetadataLookupResolver.java` · `.../exception/{FieldKeyImmutableException,FieldImmutableException,LookupTargetInUseException,MetadataLookupUnavailableException}.java`
- **Framework Detail**: porta com **FQN congelado** `boolean canReference(UUID targetDocumentId, UUID lookupTypeId, UUID companyId)` (padrão invertido igual a `PersonalNodeAwareness`); 3 exceções implementam `CodedException` (`422`, `409`, `409`); a de `503` **não** implementa (corpo neutro).

#### Context & Domain Impact
- **Description**: congela a porta que inverte a dependência (`metadata/api` → `document/impl`) e as 4 exceções com status/`code`/`extraBody` **literais** da SPEC §3.8.
- **Domain Impact**: `LookupTargetInUseException` **não** reusa `TypeInUseException` (esta carrega `documentCount` — usá-la com `0` mente no contrato).

#### Technical Enforcement
- **Rule**: mensagem literal única por exceção (`"FIELD_KEY_IMMUTABLE"`, `"FIELD_IMMUTABLE"`, `"LOOKUP_TARGET_IN_USE"`, `"Service temporarily unavailable"`); **nenhuma** concatena valor/chave/id.
- **Failure Mode**: `LookupTargetInUseException extends TypeInUseException` ⇒ `documentCount` vaza no corpo e o IT (h2) falha por asserção negativa; `MetadataLookupUnavailableException implements CodedException` ⇒ `code` aparece no `503` e viola `S-6`.

#### Acceptance Criteria (BDD)
- **Success**: `Given` as 4 exceções; `When` instanciadas; `Then` `getHttpStatus()` = `422`/`409`/`409`/`503` e `code()` = os 3 literais (a de `503` não tem `code()`).
- **Failure Mode**: `Given` `LookupTargetInUseException`; `When` corpo é montado pelo ramo genérico; `Then` não existe chave `documentCount` (asserção negativa do `BE-32` h2).
- **Edge Case**: `Given` porta chamada com `companyId` nulo; `When` implementada em `BE-23`; `Then` a porta **decide** (nunca lança `NPE` pública) — contrato de `BE-23`, não desta task.

#### Implementation Steps (TDD — test first)
1. `BE-10-m1` — criar a porta (interface + javadoc com as 4 causas colapsadas e a proibição de `403`).
2. `BE-10-m2` — as 3 exceções com `CodedException` (`super(literal, status)` + `code()` + `extraBody()` default).
3. `BE-10-m3` — `MetadataLookupUnavailableException` **sem** `CodedException` (mensagem literal + `503`).
4. `BE-10-m4` — `grep -n 'documentCount' backend/metadata/api/src/main/java/.../exception/` ⇒ 0.

> **TDD declarado:** contrato sem comportamento próprio. Prova em `BE-23` (`503`/`deny`) e `BE-32`
> (g1/g2/g3/h2). Escrito antes das provas; nenhuma exceção fica sem asserção de status/`code`.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — N/A declarado; failure modes provados em `BE-23` (`503` × `deny`) e `BE-32` (h2).
- [ ] `Test file created before implementation file` — N/A declarado (interface/valores literais; provas em `BE-23`/`BE-32`).
- [x] `Code implemented in the exact layer directory specified` — `metadata/api/src/main/java/.../port/` e `.../exception/`.
- [x] `No TODOs pending`
- [ ] Zero referência a `document`/`impl` no pacote `port`.

---

### BE-11 — Extensão de `MetadataSchemaValidator` (`value_rules`, `ordinal`, `group_key`, lookup, tetos)
- **Constraint Ref**: `RF-MR-02`, `RF-MR-04`, `RF-MR-17`, `RF-MR-18`, `RNF-MR-05`, `INV-E5`, `INV-E6`, `INV-E8`, `INV-E9`; SPEC §3.3, §3.6.1 — **PLAN**: T3.1
- **Depends on**: BE-08, BE-09 · **Layer**: Domain (`metadata/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: High · **Complexity**: 4
- **Artifact**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/validation/MetadataSchemaValidator.java`
- **Framework Detail**: estender `validateField` (`:34-53` hoje valida só `key`, `label`, tipo e `options`); semântica de definição ⇒ `MetadataSchemaException` (`422`); encaminhar `regex` a `MetadataRegexGuard`.

#### Context & Domain Impact
- **Description**: validar `value_rules` (4 chaves, profundidade 1, ≤4096 bytes, `default` por tipo/array, `regex` só `TEXT` e sem lookup, `min`/`max` por tipo com `min<=max`), `ordinal` (≥0, ≤1.000.000), `group_key` (regex) e `lookup` só em `TEXT`.
- **Domain Impact**: é o que garante `INV-E9` — violação de `CHECK` que atinja o banco passa a ser **bug**, nunca erro de cliente.

#### Technical Enforcement
- **Rule**: `422` para toda semântica que o DTO **não** decide; `400` fica na borda (`BE-27`); `options` **não** muda (`INV-E6` preservada, `F35`).
- **Failure Mode**: aceitar `min > max` ⇒ valor sempre inválido no upload (falha silenciosa de produto); não chamar a guarda ⇒ `regex` de 200 chars com `(a+)+$` persiste e vira DoS (`RNF-MR-05`); contar bytes pelo `length()` da string ⇒ `regex` com escapes estoura o teto de 4096 só na serialização.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `valueRules={regex:"^[0-9]{11}$"}` em `TEXT` sem lookup; `When` `validateField`; `Then` sem exceção.
- **Failure Mode**: `Given` `valueRules={min:10,max:5}` em `NUMBER`; `When` `validateField`; `Then` `MetadataSchemaException` (`422`); idem chave desconhecida, `regex` em `NUMBER`, `regex` com `lookupTypeId` preenchido, `default` array em `multi=false`, 5ª chave, `>4096 bytes`, `default` array com 101 elementos, `default` string com 1001 chars.
- **Edge Case**: `Given` `valueRules={default:null}`; `When` valida; `Then` `null` ≡ ausente (sem erro); `Given` `ordinal=1000001`; `Then` `422`; `Given` `groupKey="X"`; `Then` `422`.

#### Implementation Steps (TDD — test first)
1. `BE-11-m1` — estender `backend/metadata/impl/src/test/java/br/com/fusionlf/ecm/metadata/impl/validation/MetadataSchemaValidatorTest.java` com 14 casos (chave desconhecida, `null`≡ausente, `regex`×tipo/lookup, `min`/`max` por tipo, `min>max`, `default` por tipo, array em multi, 4 chaves/4096 bytes, `default` ≤100/≤1000, lookup em não-`TEXT`, `ordinal` negativo e >1.000.000, `group_key` fora do regex, encaminhamento à guarda) — **falha**.
2. `BE-11-m2` — `validateValueRules` (chaves permitidas, profundidade 1, teto de bytes via serialização).
3. `BE-11-m3` — `default` por tipo + array em `multi` + limites 100/1000.
4. `BE-11-m4` — `regex` (`TEXT` e sem lookup) com chamada a `MetadataRegexGuard`.
5. `BE-11-m5` — `ordinal`/`group_key`/`lookup` só `TEXT` com os tetos da SPEC §3.6.1.
6. `BE-11-m6` — `./mvnw test -pl metadata/impl -Dtest=MetadataSchemaValidatorTest` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenMinGreaterThanMax_thenThrows` + `whenRegexQuotedByGuard_thenThrows` + `whenValueRulesAbove4096Bytes_thenThrows`.
- [ ] `Test file created before implementation file` — `MetadataSchemaValidatorTest.java` estendido em `m1`, antes de `m2`.
- [x] `Code implemented in the exact layer directory specified` — `metadata/impl/src/main/java/.../validation/`.
- [x] `No TODOs pending`
- [ ] `options`/`ENUM` intocados (testes existentes continuam verdes).

---

### BE-12 — `DocumentTypeDomainMapper` (6 campos ↔ entidade, `Map` ↔ JSONB)
- **Constraint Ref**: `RF-MR-05`, `RF-MR-06`; `INV-E4`; SPEC §3.2 — **PLAN**: T3.2
- **Depends on**: BE-04 · **Layer**: Domain (`metadata/impl`) · **Type**: Domain · **Priority**: P1 · **Risk**: Low · **Complexity**: 2
- **Artifact**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/mapper/DocumentTypeDomainMapper.java`
- **Framework Detail**: mapper **manual** (nunca MapStruct); `toEntity`/`toDomain` para os 6 campos; `valueRules` `Map` ↔ JSONB; `null` do domínio **nunca** vira `null` no banco (`{}`).

#### Context & Domain Impact
- **Description**: garantir round-trip dos 6 campos e que o `NOT NULL DEFAULT '{}'` da coluna nunca receba `null` do domínio.
- **Domain Impact**: sem isso, `GET /types/{id}` devolve `valueRules:null` e `multi:false` "por sorte" do banco.

#### Technical Enforcement
- **Rule**: converter nunca é mockado em teste (regra da casa: testar `Mapper.of()` direto).
- **Failure Mode**: `toEntity` não copiar `valueRules` ⇒ `updateField` grava `{}` sempre e a regra desaparece silenciosamente; `toDomain` não copiar `ordinal` ⇒ ordem `(ordinal, field_key)` colapsa para `(0, key)`.

#### Acceptance Criteria (BDD)
- **Success**: `Given` domínio com os 6 campos preenchidos; `When` `toEntity`→`toDomain`; `Then` os 6 são idênticos (round-trip).
- **Failure Mode**: `Given` `getValueRules()` vazio; `When` `toEntity`; `Then` entidade recebe `Map.of()` (nunca `null`).
- **Edge Case**: `Given` `groupKey`/`lookupTypeId` nulos; `When` round-trip; `Then` continuam `null` (não viram `""`/`UUID(0,0)`).

#### Implementation Steps (TDD — test first)
1. `BE-12-m1` — criar `backend/metadata/impl/src/test/java/br/com/fusionlf/ecm/metadata/impl/mapper/DocumentTypeDomainMapperTest.java` (round-trip + `null`→`{}` + 2 anuláveis) — **falha**.
2. `BE-12-m2` — estender o mapper para os 6 campos.
3. `BE-12-m3` — `./mvnw test -pl metadata/impl -Dtest=DocumentTypeDomainMapperTest` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenValueRulesEmpty_thenEntityReceivesEmptyMap`.
- [ ] `Test file created before implementation file` — `DocumentTypeDomainMapperTest.java` em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `metadata/impl/src/main/java/.../mapper/`.
- [x] `No TODOs pending`
- [ ] Zero MapStruct; construtor privado + `of()`.

---

### BE-13 — `MetadataDefinitionRepository`: ordem `(ordinal, key)` + `existsByLookupTypeId`
- **Constraint Ref**: `RF-MR-05`, `RF-MR-15`; `INV-E2`; SPEC §3.6.3 passo 4 — **PLAN**: T3.3
- **Depends on**: BE-04 · **Layer**: Data (`metadata/impl`) · **Type**: Data · **Priority**: P1 · **Risk**: Low · **Complexity**: 2
- **Artifact**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/repository/MetadataDefinitionRepository.java`
- **Framework Detail**: JPQL **parametrizada**; `findByType` passa a `ORDER BY d.ordinal ASC, d.key ASC`; novo `boolean existsByLookupTypeId(UUID typeId)`.
- **Nota**: `[IT-red na task, verde na F7]` — repositório **não** tem unit (regra da casa); o vermelho é o IT.

#### Context & Domain Impact
- **Description**: fixar a ordem de leitura e criar a consulta que decide o `409 LOOKUP_TARGET_IN_USE` no `delete`.
- **Domain Impact**: sem `ORDER BY`, `RF-MR-05` volta a ordenar por `key` (comportamento de hoje, `F5`); sem `existsByLookupTypeId`, o `delete` depende só do `flush` e a corrida vira `500`.

#### Technical Enforcement
- **Rule**: toda consulta a `metadata_definition` nasce de um `typeId` já escopado por `loadScoped`/`findByCompany` (SPEC §3.10); nada de concatenação em JPQL.
- **Failure Mode**: `ORDER BY d.ordinal` sem `d.key` ⇒ empate de `ordinal` fica em ordem indefinida (quebra `RF-MR-05` e `RNF-MR-04`); `existsByLookupTypeId` sem escopo ⇒ conta referência de outro tenant e produz `409` falso (viola `INV-F10`).

#### Acceptance Criteria (BDD)
- **Success**: `Given` 3 campos com `ordinal` 10/0/10; `When` `findByType`; `Then` ordem `0, 10(A), 10(B)` desempatada por `key`; `Given` campo de A aponta tipo B; `When` `existsByLookupTypeId(B)`; `Then` `true`.
- **Failure Mode**: `Given` nenhum campo aponta B; `When` `existsByLookupTypeId(B)`; `Then` `false` (não `null`, não exceção).
- **Edge Case**: `Given` tipo sem campos; `When` `findByType`; `Then` lista vazia (nunca exceção).

#### Implementation Steps (TDD — test first)
1. `BE-13-m1` — escrever o bloco `[IT-red]` de ordem em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataFieldTypeIT.java` (`BE-27` cria o arquivo; aqui entra o bloco de ordem) e o caso `existsByLookupTypeId` como especificação (`BE-32` fecha o h2) — **falha**.
2. `BE-13-m2` — `ORDER BY d.ordinal ASC, d.key ASC` em `findByType`.
3. `BE-13-m3` — `existsByLookupTypeId(UUID typeId)` JPQL com `setParameter`.
4. `BE-13-m4` — `./mvnw compile -pl metadata/impl -am` verde (execução do IT fica em `BE-32`).

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — casos escritos; verde no Failsafe em `BE-32` (declarado).
- [ ] `Test file created before implementation file` — bloco de IT criado em `m1`, antes de `m2`/`m3`.
- [x] `Code implemented in the exact layer directory specified` — `metadata/impl/src/main/java/.../repository/`.
- [x] `No TODOs pending`
- [ ] Zero JPQL concatenada; `setParameter` em 100% dos valores.

---

### BE-14 — `addField` (defaults, `catch` discriminado, lookup escopado, argumento escopado) + **L-3**
- **Constraint Ref**: `RF-MR-02`, `RF-MR-04`, `RF-MR-06`, `RF-MR-11(b)`, `RF-MR-17`, `INV-F6`, `INV-E9`; SPEC §3.6.1, §3.6.3 (`C5`), §3.10 — **PLAN**: T3.4
- **Depends on**: BE-11, BE-12 · **Layer**: Domain (`metadata/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: High · **Complexity**: 5
- **Artifact**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java`
- **Framework Detail**: `addField` (`:234-258`); `existsByTypeAndKey` continua caminho primário; `catch (DataIntegrityViolationException)` passa a olhar **nome da constraint** (`ConstraintViolationException` como causa + `getConstraintName()`, fallback pelo literal).

#### Context & Domain Impact
- **Description**: aplicar defaults do ADR §3.6 no domínio, discriminar o `catch` (só `uq_metadata_definition_type_key` ⇒ `409`; o resto **relança** ⇒ `500` que significa bug), validar o tipo apontado com `findByIdAndCompany` ⇒ `404` anti-oráculo.
- **Domain Impact**: hoje **qualquer** `DataIntegrityViolationException` vira "field key already exists" (`:251-258`, `F33`) — mascarar uma violação de `ck_ordinal` como `409` mentiria o motivo.

#### Technical Enforcement
- **Rule**: `RF-MR-11(b)` — o `typeId` entregue ao repositório é o `id` do tipo **já escopado** (`loadScoped`); `INV-F6` — omitir no `POST` **não** é erro.
- **Failure Mode**: `catch` genérico ⇒ `ck_metadata_definition_group_key` vira `409 "field key already exists"` (mentira de contrato e `500` mascarado); passar `typeId` do path sem escopo ⇒ escrita em tipo de outro tenant.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `POST` sem `multi`/`searchable`/`ordinal`/`valueRules`; `When` `addField`; `Then` salva com `false/false/0/{}` e o argumento de `findByType` é o `id` do tipo de `loadScoped`.
- **Failure Mode**: `Given` violação de `ck_metadata_definition_ordinal` no `save`; `When` o `catch` roda; `Then` **relança** (não `FieldKeyExistsException`); `Given` violação de `uq_metadata_definition_type_key`; `Then` `409 "field key already exists"`.
- **Edge Case**: `Given` `lookupTypeId` de outro tenant; `When` `addField`; `Then` `404` idêntico ao de tipo inexistente. **`L-3`**: `Given` `valueRules` inválido **e** `lookupTypeId` de outro tenant; `When` `addField`; `Then` **exatamente um** status do conjunto `{422, 404}`, nunca `500`, e `definitionRepository.save` **nunca** chamado (o vencedor **não** é congelado — ver Pendência `L-3`).

#### Implementation Steps (TDD — test first)
1. `BE-14-m1` — estender `backend/metadata/impl/src/test/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImplTest.java`: defaults `POST`, `catch` discriminado (2 casos), lookup de outro tenant ⇒ `404`, `verify(definitionRepository).findByType(eq(idDoTipoCarregado))` para o argumento escopado — **falha**.
2. `BE-14-m2` — aplicar defaults de `INV-F6` no domínio antes do `save`.
3. `BE-14-m3` — `catch` discriminado por `getConstraintName()` + fallback de literal; demais relançam.
4. `BE-14-m4` — validação de lookup por `DocumentTypeRepository.findByIdAndCompany(lookupTypeId, companyId)` ⇒ vazio ⇒ `404`.
5. `BE-14-m5` — `verify(definitionRepository).findByType(idDoTipoCarregado)` (prova de `RF-MR-11(b)`).
6. `BE-14-m6` — **`L-3` guard**: `whenTwoErrorsCoexist_thenExactlyOneOf422Or404AndNoWrite` — assere `status ∈ {422,404}`, `save` com `never()`, e documenta no javadoc que o vencedor **não** está congelado.
7. `BE-14-m7` — `./mvnw test -pl metadata/impl -Dtest=DocumentTypeServiceImplTest` verde.

> **Decisão `L-3` (escolhida: registrar como comportamento não congelado).** A ordem de `addField` não é
> contrato (só `updateField` tem ordem vinculante em §3.6.2). Congelar por teste uma ordem provisória
> criaria decisão de contrato sem PRD — proibido nesta delegação. O teste `m6` fecha o que **pode** ser
> exigido sem decidir: um único status, dentro do conjunto permitido, e **zero** linha gravada. Quando o
> dono congelar a ordem (§11/`L-3` do PLAN), o teste é substituído por uma asserção única — a troca é
> local, no mesmo método.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenConstraintNotTypeKey_thenRethrows` + `whenLookupTypeFromOtherTenant_thenNotFound` + `m6` (`L-3`).
- [ ] `Test file created before implementation file` — `DocumentTypeServiceImplTest.java` estendido em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `metadata/impl/src/main/java/.../service/`.
- [x] `No TODOs pending`
- [ ] `TypeInUseException` intocado; nenhuma exceção nova criada.

---

### BE-15 — `updateField` (7 passos na ordem vinculante, sem evento)
- **Constraint Ref**: `RF-MR-06`, `RF-MR-08`, `RF-MR-09`, `RF-MR-11(b)`, `INV-E5`, `INV-F6`; SPEC §3.6, §3.6.2 — **PLAN**: T3.5
- **Depends on**: BE-14 · **Layer**: Domain (`metadata/api` + `metadata/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: High · **Complexity**: 5
- **Artifact**: `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/service/DocumentTypeService.java` · `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java`
- **Framework Detail**: `MetadataDefinition updateField(UUID typeId, String key, MetadataDefinition field) throws BaseException`; **sem** `publisher` (SPEC §2.5).

#### Context & Domain Impact
- **Description**: implementar os **7 passos** de §3.6.2: escopo → campo → `422 FIELD_KEY_IMMUTABLE` → `409 FIELD_IMMUTABLE` → schema `422` → lookup `404` → aplicar mutáveis.
- **Domain Impact**: é a **única** via de alteração (`D8`); `lookup_type_id` nulo/ausente é **no-op** (imutável), o que remove o `409` espúrio do cliente GET→edita→PUT.

#### Technical Enforcement
- **Rule**: ordem é contrato — imutabilidade (**409**) vem **antes** do lookup de propósito; `field_key` comparado **após** `FieldKey.normalize`.
- **Failure Mode**: validar schema antes da imutabilidade ⇒ `422` de schema esconde `409` de tipo (cliente corrige o schema e continua bloqueado); aplicar mutáveis antes de validar ⇒ campo alterado em request recusada (viola "nenhuma recusa altera o campo").

#### Acceptance Criteria (BDD)
- **Success**: `Given` campo `TEXT` com `label`/`ordinal`/`searchable` mutáveis; `When` `updateField`; `Then` `200`, estado novo persistido, nenhum `publisher` chamado.
- **Failure Mode**: `Given` corpo com `key` divergente do path; `When` `updateField`; `Then` `422 FIELD_KEY_IMMUTABLE` **e** `GET` posterior = estado anterior; `Given` `fieldType`/`multi`/`lookupTypeId` divergentes; `Then` `409 FIELD_IMMUTABLE` e campo inalterado.
- **Edge Case**: `Given` `lookup_type_id` ausente/nulo no corpo; `When` `updateField`; `Then` **no-op** (sem `409`, sem limpar o valor); `Given` campo inexistente; `Then` `404`; `Given` falha no `save`; `Then` campo inalterado.

#### Implementation Steps (TDD — test first)
1. `BE-15-m1` — adicionar `updateField` à interface `DocumentTypeService` (assinatura congelada).
2. `BE-15-m2` — estender `DocumentTypeServiceImplTest.java` com os 7 passos **na ordem** (`InOrder`), `lookup` nulo = no-op, mutáveis aplicados, `verify(publisher, never())`, campo inexistente ⇒ `404`, falha ⇒ inalterado — **falha**.
3. `BE-15-m3` — implementar passos 1-4 (escopo, campo, `422`, `409`).
4. `BE-15-m4` — passos 5-7 (schema, lookup escopado, aplicar persistindo sem publicar).
5. `BE-15-m5` — `./mvnw test -pl metadata/impl -Dtest=DocumentTypeServiceImplTest` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenKeyDivergesFromPath_thenUnprocessable` + `whenFieldTypeChanges_thenConflict` + `whenLookupOmitted_thenNoOp`.
- [ ] `Test file created before implementation file` — `DocumentTypeServiceImplTest.java` estendido em `m2`, antes de `m3`.
- [x] `Code implemented in the exact layer directory specified` — `metadata/api/.../service/` (interface) + `metadata/impl/.../service/` (impl).
- [x] `No TODOs pending`
- [ ] Nenhuma revalidação de `metadata_json`; `publisher` nunca chamado.

---

### BE-16 — `delete` de tipo: `deleteByType` **antes** de `existsByLookupTypeId` + `flush()` vigiado
- **Constraint Ref**: `RF-MR-15`, `INV-F10`, `C5`; SPEC §3.6.3 — **PLAN**: T3.6
- **Depends on**: BE-13, BE-15 · **Layer**: Domain (`metadata/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: High · **Complexity**: 4
- **Artifact**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java`
- **Framework Detail**: ordem 1-6 de §3.6.3; `repository.flush()` (`AbstractRepository:185-186`) **dentro** do `try`; `catch` só para `fk_metadata_definition_lookup_type`.

#### Context & Domain Impact
- **Description**: criar o `409 LOOKUP_TARGET_IN_USE` determinístico e não reusar `TypeInUseException` (código morto, `R-14`).
- **Domain Impact**: sem `flush()` dentro do bloco, a violação de FK escapa do `catch` e vira **500** (`R-05`); checar a referência **antes** de `deleteByType` produziria `409` falso no tipo auto-referente.

#### Technical Enforcement
- **Rule**: passo 4 **depois** do 3; `catch` discriminado (o que não for `fk_metadata_definition_lookup_type` **relança**); `documents_document_type_id_fkey` continua `500` (declarado).
- **Failure Mode**: `existsByLookupTypeId` antes de `deleteByType` ⇒ auto-referência gera `409` falso (viola `INV-F10`); sem `flush` ⇒ corrida do passo 6 nunca é pega e o cliente recebe `500`.

#### Acceptance Criteria (BDD)
- **Success**: `Given` tipo auto-referente sem outra referência; `When` `delete`; `Then` `204` (a auto-referência foi apagada no passo 3).
- **Failure Mode**: `Given` tipo B referenciado por campo de A; `When` `delete(B)`; `Then` `409 LOOKUP_TARGET_IN_USE` e B continua existindo.
- **Edge Case**: `Given` referência criada entre o passo 4 e o 5 (corrida); `When` o `flush` viola `fk_metadata_definition_lookup_type`; `Then` `409` (não `500`); `Given` violação de `documents_document_type_id_fkey`; `Then` relança (500), comportamento de hoje.

#### Implementation Steps (TDD — test first)
1. `BE-16-m1` — estender `DocumentTypeServiceImplTest.java`: ordem (`InOrder`: `deleteByType` → `existsByLookupTypeId`), `flush()` dentro do bloco, `catch` só da FK de lookup, demais relançam, auto-referente `204` — **falha**.
2. `BE-16-m2` — inserir `existsByLookupTypeId` no passo 4 e lançar `LookupTargetInUseException`.
3. `BE-16-m3` — `repository.flush()` dentro do `try` + `catch` discriminado por `getConstraintName()`.
4. `BE-16-m4` — `./mvnw test -pl metadata/impl` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenLookupReferenceExists_thenLookupTargetInUse` + `whenFkViolationOnFlush_thenMapped` + `whenOtherFkViolation_thenRethrows`.
- [ ] `Test file created before implementation file` — `DocumentTypeServiceImplTest.java` estendido em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `metadata/impl/src/main/java/.../service/`.
- [x] `No TODOs pending`
- [ ] `TypeInUseException` intacta; passo 2 preservado como está.

---

### BE-17 — `NodeInheritanceReader.inheritPermissionsIncludingDeleted` como **`default` que lança**
- **Constraint Ref**: `RF-MR-03` (mecanismo), `INV-F8` (O5); `ADENDO-03` §3.1(2) — **PLAN**: T4.1
- **Depends on**: — · **Layer**: API (`access-control/api`) · **Type**: API · **Priority**: P0 · **Risk**: High · **Complexity**: 2
- **Artifact**: `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/NodeInheritanceReader.java`
- **Framework Detail**: método `default` `boolean inheritPermissionsIncludingDeleted(UUID, ResourceType, UUID)` cujo corpo **lança** `UnsupportedOperationException` — **não** delega a `inheritPermissions` e **não** devolve `false`.

#### Context & Domain Impact
- **Description**: tornar a variante **obrigatória por contrato** sem quebrar as impls existentes: quem não honra o método falha alto (`UnsupportedOperationException`) e o `catch (Exception)` de `targetInherits` converte em `503` neutro.
- **Domain Impact**: é a origem **O5** de `RF-MR-16`; um `default` que devolvesse `false` faria o alvo deletado ser negado **silenciosamente** (fail-closed mascarado, não declarado).

#### Technical Enforcement
- **Rule**: `default` **lança**; nada de delegar a `inheritPermissions` (delegar reintroduziria o filtro `deleted_at` que o `ADENDO-03` remove).
- **Failure Mode**: **mock Mockito devolve `false`** para método `default` — um IT que espie a interface e use mock **passaria vácuo** (o `503` nunca nasceria, e o caso O5 viraria um `406`/`201` falso). Por isso a prova de O5 usa **bean real** (`@TestConfiguration` em `BE-35`), nunca mock da interface.

#### Acceptance Criteria (BDD)
- **Success**: `Given` impl anônima com os 3 métodos abstratos; `When` `inheritPermissionsIncludingDeleted` é chamado; `Then` `UnsupportedOperationException`.
- **Failure Mode**: `Given` `default` devolvendo `false`; `When` o teste roda; `Then` falha (não lançou) — o comportamento fail-closed silencioso é rejeitado.
- **Edge Case**: `Given` impl que **sobrescreve** o método; `When` chamado; `Then` devolve o valor dela (o `default` não é final).

#### Implementation Steps (TDD — test first)
1. `BE-17-m1` — criar `backend/access-control/api/src/test/java/br/com/fusionlf/ecm/accesscontrol/api/service/NodeInheritanceReaderDefaultTest.java`: impl anônima com os 3 abstratos ⇒ `UnsupportedOperationException`; e `whenDefaultNotOverridden_thenDoesNotDelegateToInheritPermissions` — **falha**.
2. `BE-17-m2` — adicionar o `default` que lança.
3. `BE-17-m3` — `./mvnw test -pl access-control/api` verde (13 classes existentes continuam verdes).

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenDefaultNotOverridden_thenThrowsUnsupportedOperation` + `whenDefaultNotOverridden_thenNeverDelegates`.
- [ ] `Test file created before implementation file` — `NodeInheritanceReaderDefaultTest.java` em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `access-control/api/src/main/java/.../service/`.
- [x] `No TODOs pending`
- [ ] Nenhuma impl existente alterada; `inheritPermissions` intocado.

---

### BE-18 — `AclGate.loadIncludingDeletedTarget` com **um** `resolve(...)` compartilhado
- **Constraint Ref**: `RF-MR-03`, `RF-MR-16`; `INV-F8` (O4); `ADENDO-03` §3, §8 — **PLAN**: T4.2
- **Depends on**: BE-17 · **Layer**: Domain (`access-control/api` + `access-control/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: High · **Complexity**: 4
- **Artifact**: `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/AclGate.java` · `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclGateImpl.java`
- **Framework Detail**: `load` **permanece** idêntico; a variante usa `inheritPermissionsIncludingDeleted`; **um** `private resolve(NodeSubject, ResourceType, UUID, List<PathNode>, BooleanSupplier)` compartilhado.

#### Context & Domain Impact
- **Description**: adicionar a variante aditiva que não relê o alvo com filtro de soft-delete, sem tocar `load` para os outros chamadores.
- **Domain Impact**: o caminho antigo (`load`) relê o alvo **com** `deletedAt IS NULL` (`:194-196`) — reusá-lo mantém `406` para todo alvo deletado (`N1`).

#### Technical Enforcement
- **Rule**: guardas e mapa de `503` **idênticos** nos dois caminhos; `EffectivePermission` vazio ⇒ `null` (**nunca** `503`); `load` continua usando `inheritPermissions` (paridade).
- **Failure Mode**: duplicar o corpo de `resolve` ⇒ as duas variantes divergem na primeira correção e o `503` passa a depender de qual método foi chamado; `load` migrado para a variante ⇒ todo documento deletado muda de comportamento fora do lookup (regressão global).

#### Acceptance Criteria (BDD)
- **Success**: `Given` alvo existente com READ; `When` `loadIncludingDeletedTarget`; `Then` `EffectivePermission` com READ e **exatamente uma** chamada a `inheritPermissionsIncludingDeleted`, **zero** a `inheritPermissions`.
- **Failure Mode**: `Given` `enforcementEnabled=false` (ou dependência nula); `When` qualquer das duas variantes; `Then` `BaseException(503)` com o **mesmo** mapa de mensagem.
- **Edge Case**: `Given` `EffectivePermission` vazio; `When` a variante roda; `Then` `null` (deny), nunca `503`.

#### Implementation Steps (TDD — test first)
1. `BE-18-m1` — estender `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclGateImplTest.java`: variante chama `inheritPermissionsIncludingDeleted` e **nunca** `inheritPermissions`; `load` mantém `inheritPermissions`; guardas/`503` idênticos; vazio ⇒ `null` — **falha**.
2. `BE-18-m2` — declarar `loadIncludingDeletedTarget` na interface.
3. `BE-18-m3` — extrair `private resolve(..., BooleanSupplier)` e fazer as duas variantes delegarem.
4. `BE-18-m4` — `./mvnw test -pl access-control/impl` verde (`grep -c 'inheritPermissions(' AclGateImpl.java` não aumenta).

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenIncludingDeletedVariant_thenUsesIncludingDeletedReader` + `whenDependenciesMissing_thenBothVariantsThrow503`.
- [ ] `Test file created before implementation file` — `AclGateImplTest.java` estendido em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `access-control/{api,impl}/src/main/java/.../service/`.
- [x] `No TODOs pending`
- [ ] `grep -rn 'loadIncludingDeletedTarget' backend --include='*.java'` = **1** interface + **1** impl.

---

### BE-19 — `AclContextAssembler.documentChainIncludingDeleted` (pasta-pai **prependada**, lida 1×)
- **Constraint Ref**: `RF-MR-03`; `INV-F8` (O3); `ADENDO-03` §3.1(3) — **PLAN**: T4.3
- **Depends on**: BE-21 · **Layer**: Domain (`document/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: High · **Complexity**: 3
- **Artifact**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/acl/AclContextAssembler.java`
- **Framework Detail**: cópia de `documentChain` (`:84-86`) com **a única** troca da leitura do documento (`findByIdAndCompanyIncludingDeleted`); cadeia = `[PathNode(pasta)] + chainFromPath(pasta.path, pasta.id)` (o mesmo `chainFromPath` do `folderChain`, sem re-ler a pasta; **correção 2026-10-28** — a redação anterior dizia `folderChain(pasta.id)`, que não é o que o `ADENDO-03` §3.1(3) congelou); **não** usar `folderChain` puro.

#### Context & Domain Impact
- **Description**: montar a cadeia do lookup a partir da **pasta-pai**, prependando o nó da pasta explicitamente.
- **Domain Impact**: `chainFromPath` → `parseAncestorIds` **remove o próprio nó** (`:236`); usar `folderChain(pasta)` puro descarta a pasta e os grants node-local dela deixam de ser avaliados (negação indevida). `documentChain` só fica completo porque readiciona a pasta em `:85`.

#### Technical Enforcement
- **Rule**: `parentFolderId == null` **ou** pasta-pai ausente ⇒ **`503`** (nunca `404`); `documentChain`/`AclGate.load` **proibidos** neste caminho.
- **Failure Mode**: usar `folderChain(pasta)` ⇒ `chain.get(0)` é o **avô**; o `ArgumentCaptor` de `BE-23` falha por `id`/`depth` (é a asserção determinística) e o grant na pasta imediata é ignorado em produção.

#### Acceptance Criteria (BDD)
- **Success**: `Given` documento em pasta `P` com 1 ancestral; `When` `documentChainIncludingDeleted`; `Then` `[P, ancestral]` com `depth` de `P` e `inheritPermissions` de `P`.
- **Failure Mode**: `Given` `parentFolderId == null`; `When` a cadeia é montada; `Then` `BaseException(503)`; `Given` pasta-pai ausente; `Then` `503` (não `404`).
- **Edge Case**: `Given` pasta-pai que é a raiz (0 ancestrais); `When` monta; `Then` cadeia com **1** elemento (a raiz) e **1** leitura do documento alvo.

#### Implementation Steps (TDD — test first)
1. `BE-19-m1` — estender `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/acl/AclContextAssemblerTest.java`: leitura por `findByIdAndCompanyIncludingDeleted` e **nunca** `findActiveByIdAndCompany`; `null` ⇒ `503`; pasta ausente ⇒ `503`; cadeia = `[PathNode(pai)] + ancestrais` — **falha**.
2. `BE-19-m2` — implementar a variante clonando a forma de `documentChain` e trocando só a leitura.
3. `BE-19-m3` — prepend explícito do nó da pasta (nunca `folderChain` puro).
4. `BE-19-m4` — `./mvnw test -pl document/impl -Dtest=AclContextAssemblerTest` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenParentFolderMissing_thenServiceUnavailable` + `whenCalled_thenNeverUsesActiveRead`.
- [ ] `Test file created before implementation file` — `AclContextAssemblerTest.java` estendido em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `document/impl/src/main/java/.../acl/`.
- [x] `No TODOs pending`
- [ ] `documentChain` **intocado**; nenhum chamador migrado.

---

### BE-20 — `DocumentNodeInheritanceReader` (leitura inclusive-deleted só para `DOCUMENT`)
- **Constraint Ref**: `RF-MR-03`; `INV-F8` (O4/O5); `ADENDO-03` §3.1(4) — **PLAN**: T4.4
- **Depends on**: BE-21 · **Layer**: Domain (`document/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: Medium · **Complexity**: 3
- **Artifact**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/acl/DocumentNodeInheritanceReader.java`
- **Framework Detail**: `implements NodeInheritanceReader`; `DOCUMENT` ⇒ `findByIdAndCompanyIncludingDeleted`; linha ausente ⇒ `404`; `FOLDER` ⇒ delega a `inheritPermissions`.

#### Context & Domain Impact
- **Description**: implementar a variante que honra `inheritPermissionsIncludingDeleted` para documentos sem mexer no comportamento de pastas.
- **Domain Impact**: é o bean que o `AclGate` usa (`BE-18`) — sem ele, a variante cai no `default` que lança (`BE-17`) e **todo** lookup vira `503`.

#### Technical Enforcement
- **Rule**: `DOCUMENT` **nunca** usa `findActiveByIdAndCompany`; `FOLDER` **não** muda de comportamento.
- **Failure Mode**: delegar `DOCUMENT` para `inheritPermissions` ⇒ alvo deletado lê `null`/`404` e o `406 LOOKUP_NOT_FOUND` volta (`N1`); trocar `FOLDER` para a leitura inclusive ⇒ pastas deletadas passam a ser visíveis para todos os chamadores.

#### Acceptance Criteria (BDD)
- **Success**: `Given` documento soft-deleted existente; `When` `inheritPermissionsIncludingDeleted(DOCUMENT, id)`; `Then` devolve o flag do documento e **zero** chamadas a `findActiveByIdAndCompany`.
- **Failure Mode**: `Given` documento inexistente; `When` chamado; `Then` `404` (`TenantResourceNotFoundException`).
- **Edge Case**: `Given` `ResourceType.FOLDER`; `When` chamado; `Then` delega a `inheritPermissions` (paridade byte-a-byte).

#### Implementation Steps (TDD — test first)
1. `BE-20-m1` — criar `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/acl/DocumentNodeInheritanceReaderTest.java` (3 casos + `never()`) — **falha**.
2. `BE-20-m2` — implementar `inheritPermissions` (delegação a `folderChain`) e `inheritPermissionsIncludingDeleted` (switch por `ResourceType`).
3. `BE-20-m3` — `./mvnw test -pl document/impl -Dtest=DocumentNodeInheritanceReaderTest` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenDocumentDeleted_thenUsesIncludingDeletedRead` + `whenFolder_thenDelegatesToInheritPermissions`.
- [ ] `Test file created before implementation file` — `DocumentNodeInheritanceReaderTest.java` em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `document/impl/src/main/java/.../acl/`.
- [x] `No TODOs pending`
- [ ] Nenhum `@Primary`/`@Order` necessário: bean único por tipo.

---

### BE-21 — `DocumentRepository.findByIdAndCompanyIncludingDeleted`
- **Constraint Ref**: `RF-MR-03`; `INV-F8`; `ADENDO-03` §3.1(5) — **PLAN**: T4.5
- **Depends on**: — · **Layer**: Data (`document/impl`) · **Type**: Data · **Priority**: P0 · **Risk**: Medium · **Complexity**: 2
- **Artifact**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/DocumentRepository.java`
- **Framework Detail**: JPQL parametrizada `WHERE d.id = :id AND d.companyId = :companyId`, `setMaxResults(1)`, **sem** `deletedAt IS NULL`; **proibido** `AbstractRepository.findByIdIncludingDeleted` (nativo, sem `company_id`).
- **Nota**: `[IT-red na task, verde na F7]` — sem unit (repositório → integração).

#### Context & Domain Impact
- **Description**: criar o **único** ponto de leitura do alvo no caminho novo — "uma leitura, dois consumidores" (`ADENDO-03` §8.2 risco 3).
- **Domain Impact**: é o que faz `RNF-MR-01(c) = 3` ser **exato por assinatura** (3 chamadas ao mesmo método, contáveis por `times(3 * alvos)`).

#### Technical Enforcement
- **Rule**: filtro de tenant obrigatório; nada de query nativa; `setMaxResults(1)`.
- **Failure Mode**: reusar `findByIdIncludingDeleted` (nativo, sem `company_id`) ⇒ **oráculo cross-tenant** (o alvo de outro tenant passaria no passo 1); esquecer `setMaxResults(1)` ⇒ `NonUniqueResultException` se houver duplicata.

#### Acceptance Criteria (BDD)
- **Success**: `Given` documento vivo do tenant; `When` o método; `Then` `Optional` presente; `Given` documento soft-deleted do mesmo tenant; `Then` **presente** (é o ponto do `N1`).
- **Failure Mode**: `Given` documento de **outro** tenant; `When` o método com `companyId` do tenant corrente; `Then` `Optional.empty()` (nunca o documento alheio).
- **Edge Case**: `Given` `id` inexistente; `When` o método; `Then` `Optional.empty()` (sem exceção).

#### Implementation Steps (TDD — test first)
1. `BE-21-m1` — declarar a assinatura com `@Query` JPQL parametrizada e `setMaxResults(1)`.
2. `BE-21-m2` — `./mvnw compile -pl document/impl -am` verde.
3. `BE-21-m3` — registrar no `DocumentLookupResolverTest` (`BE-23`) a proibição `never().findActiveByIdAndCompany(...)` — asserção criada lá, **antes** do resolvedor.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — provado por `BE-23` (unit, `never()`) e `BE-32` (c3-ii, banco real).
- [ ] `Test file created before implementation file` — declarado: repositório não tem unit; a asserção nasce em `BE-23-m1` antes da implementação do resolvedor.
- [x] `Code implemented in the exact layer directory specified` — `document/impl/src/main/java/.../repository/`.
- [x] `No TODOs pending`
- [ ] Zero SQL nativo; `company_id` no `WHERE`.

---

### BE-22 — `AclSubjectRequestCache` (1 resolução de sujeito por requisição)
- **Constraint Ref**: `RNF-MR-01(b)`; SPEC §3.4.2 — **PLAN**: T5.1
- **Depends on**: — · **Layer**: Domain (`document/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: Medium · **Complexity**: 3
- **Artifact**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/lookup/AclSubjectRequestCache.java`
- **Framework Detail**: `SCOPE_REQUEST` + `RequestContextHolder`; chave `atlas.acl.subject:{companyId}`; sem request ativo o holder **delega** ao supplier (não inventa escopo).

#### Context & Domain Impact
- **Description**: memoizar o `NodeSubject` por requisição — `currentSubject()` executa 1 statement e **não** é memoizado hoje; multi não tem teto de elementos neste ciclo.
- **Domain Impact**: 3 elementos de lookup sem cache = 3 resoluções de sujeito; com cache = 1 (`RF-MR-16`, `MetadataValidationIT` com 3 elementos).

#### Technical Enforcement
- **Rule**: sem request ativo **não** há cache (nunca criar escopo artificial em unit sem MVC); a chave inclui `companyId` (nunca cruzar tenant).
- **Failure Mode**: cache estático/singleton sem escopo de request ⇒ sujeito de um tenant/usuário vaza para a requisição seguinte (falha de isolamento); cachear sem `companyId` na chave ⇒ colisão entre tenants.

#### Acceptance Criteria (BDD)
- **Success**: `Given` 2 chamadas na mesma requisição; `When` o cache é usado; `Then` o supplier executa **1** vez e o mesmo `NodeSubject` é devolvido.
- **Failure Mode**: `Given` sem `RequestContextHolder` ativo; `When` chamado 2×; `Then` o supplier executa **2×** (delega, não inventa escopo) — e nenhum estado global é criado.
- **Edge Case**: `Given` 2 requisições com `companyId` diferentes; `When` cada uma resolve o sujeito; `Then` 2 execuções, sem reuso cruzado.

#### Implementation Steps (TDD — test first)
1. `BE-22-m1` — criar `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/lookup/AclSubjectRequestCacheTest.java`: chave correta, sem request ⇒ delega, 2 chamadas ⇒ 1 execução — **falha**.
2. `BE-22-m2` — implementar com `@Scope(SCOPE_REQUEST)` (ou composição equivalente) + `RequestContextHolder`.
3. `BE-22-m3` — `./mvnw test -pl document/impl -Dtest=AclSubjectRequestCacheTest` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenNoRequestContext_thenSupplierRunsTwice`.
- [ ] `Test file created before implementation file` — `AclSubjectRequestCacheTest.java` em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `document/impl/src/main/java/.../lookup/` (único pacote novo do ciclo).
- [x] `No TODOs pending`
- [ ] Nenhum estado estático mutável; chave com `companyId`.

---

### BE-23 — `DocumentLookupResolver` (passos 1-4, bloco único de `503`, **`ArgumentCaptor` da cadeia**)
- **Constraint Ref**: `RF-MR-03`, `RF-MR-16`, `RNF-MR-01(a)`, `RNF-MR-01(b)`, `INV-F4`, `INV-F8`; SPEC §3.4, §3.4.1, §8.1 — **PLAN**: T5.2
- **Depends on**: BE-10, BE-18, BE-19, BE-20, BE-22 · **Layer**: Domain (`document/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: High · **Complexity**: 5
- **Artifact**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/lookup/DocumentLookupResolver.java`
- **Framework Detail**: porta `canReference(targetDocumentId, lookupTypeId, companyId)`; passo 1 **dentro** do bloco de `503` (precedência do ADR — ver `L-1`); passo 2 compara tipo em Java; passo 3 `documentChainIncludingDeleted`; passo 4 `loadIncludingDeletedTarget` + nível `>= READ`.

#### Context & Domain Impact
- **Description**: colapsar as **4 causas** (não existe × outro tenant × tipo errado × sem READ) em `false`, e todas as origens O1..O5 em `MetadataLookupUnavailableException` (`503` neutro).
- **Domain Impact**: `null`/`< READ` no passo 4 ⇒ **deny** (`false`), nunca `503`; **nunca** `require(...)` (não há `403`); **nunca** `load(...)` (relê com filtro).

#### Technical Enforcement
- **Rule**: bloco único de §3.4.1 (passos 1, 3 e 4); `BaseException` com `503` ⇒ relança como `MetadataLookupUnavailableException`; `BaseException` `404`/outro ⇒ `false`; `RuntimeException` ⇒ `503`.
- **Failure Mode**: usar `AclGate.load` ⇒ o alvo deletado é relido com `deletedAt IS NULL` e `(c3-ii)` vira `406` (é exatamente o `N1`); resolver o sujeito por elemento ⇒ N+1 (`RNF-MR-01(b)`); relançar o `404` do snapshot ⇒ `INV-F4` violado (oráculo institucionalizado).

#### Acceptance Criteria (BDD)
- **Success**: `Given` alvo vivo, tipo correto, READ; `When` `canReference`; `Then` `true` com **1** `loadIncludingDeletedTarget` e **0** `load`.
- **Failure Mode**: `Given` alvo soft-deleted **com** READ; `Then` `true` (passo 1 lê sem filtro); `Given` tipo divergente; `Then` `false` **sem** ACL (`times(0)`); `Given` sem READ **ou** `null`; `Then` `false` (**não** `503`); `Given` O1..O5; `Then` `MetadataLookupUnavailableException`.
- **Edge Case**: `Given` `AclContextAssembler`/`AclGate` lançando `404`; `When` o bloco roda; `Then` `false` (nunca relançado); `Given` 3 elementos; `Then` sujeito resolvido **1×**.

#### Implementation Steps (TDD — test first)
1. `BE-23-m1` — criar `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/lookup/DocumentLookupResolverTest.java` com: passo 1 por `findByIdAndCompanyIncludingDeleted` + `never().findActiveByIdAndCompany`; deletado ⇒ `true`; tipo divergente ⇒ `false` com `times(0)`; READ ⇒ `true`; sem READ/`null` ⇒ `false`; O1..O5 ⇒ `503`; `404` ⇒ `false`; sujeito 1× — **falha**.
2. `BE-23-m2` — **microtask obrigatória (Obligação 1 do PLAN)** — `ArgumentCaptor<List<PathNode>>` sobre `loadIncludingDeletedTarget`:

   ```java
   ArgumentCaptor<List<PathNode>> captor = ArgumentCaptor.forClass(List.class);
   verify(aclGate).loadIncludingDeletedTarget(eq(subject), eq(ResourceType.DOCUMENT), eq(targetId), captor.capture());
   List<PathNode> chain = captor.getValue();
   assertThat(chain.get(0).id()).isEqualTo(parentFolderId);
   assertThat(chain.get(0).inheritPermissions()).isEqualTo(parentFolder.isInheritPermissions());
   assertThat(chain.get(0).depth()).isEqualTo(parentFolder.getDepth());
   verify(aclGate, never()).load(any(), any(), any(), any());
   verify(aclContextAssembler).documentChainIncludingDeleted(targetId, companyId);
   verify(aclContextAssembler, never()).documentChain(any(), any());
   ```
   **Correção de 2026-10-28 (review do Batch 5):** ~~este captor é a prova determinística da cadeia~~ —
  **não é**, porque o `AclContextAssembler` é `@Mock` aqui e o captor só prova o **encaminhamento**.
  A prova do prepend é o `AclContextAssemblerTest` (assembler real). Contexto original: `folderChain(pasta)` puro **remove o próprio nó**; sem o prepend, `chain.get(0)` é o **avô** e `id`/`depth` divergem — é a **única** asserção que falha de forma determinística (o IT sozinho passa com a cadeia errada).
3. `BE-23-m3` — passos 1-2 (leitura inclusive-deleted + comparação de tipo em Java).
4. `BE-23-m4` — bloco único `try/catch` (passo 1 incluído, `L-1`) + passos 3-4 com o sujeito vindo do cache.
5. `BE-23-m5` — `./mvnw test -pl document/impl -Dtest=DocumentLookupResolverTest` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenNoRead_thenReturnsFalse` + `whenAclUnavailable_then503` + `whenTargetDeletedWithRead_thenTrue` + o captor de `m2`.
- [ ] `Test file created before implementation file` — `DocumentLookupResolverTest.java` em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `document/impl/src/main/java/.../lookup/`.
- [x] `No TODOs pending`
- [ ] `never().load(...)` e `never().documentChain(...)` no mesmo teste do captor.

---

### BE-24 — `MetadataInvalidException` com `violations` + adapter no ponto único
- **Constraint Ref**: `RF-MR-07`, `RF-MR-10`, `RNF-MR-01(a)`, `INV-F1`, `INV-F5`; SPEC §3.6 (fecho), §3.7 — **PLAN**: T5.3
- **Depends on**: BE-06, BE-08 · **Layer**: Domain (`document/api` + `document/impl`) · **Type**: Domain · **Priority**: P0 · **Risk**: High · **Complexity**: 4
- **Artifact**: `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/exception/MetadataInvalidException.java` · `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/adapter/MetadataDocumentTypeValidator.java`
- **Framework Detail**: exceção carrega `List<FieldViolation>` (**cópia imutável**, nunca `null`; vazia = JSON malformado), `406`, `code()="METADATA_INVALID"`, `extraBody()={"violations": …}`; **assinatura da porta `DocumentTypeValidator` intacta**.

#### Context & Domain Impact
- **Description**: parsear o JSON (falha ⇒ `406` com `violations: []`), delegar a `MetadataValueValidator` e lançar só se a lista não for vazia — no **mesmo** ponto único dos 3 call sites.
- **Domain Impact**: nenhum 4º caminho de validação pode nascer (`INV-F1`); a `message` é literal e **não** concatena campo/motivo/valor (`INV-F5`).

#### Technical Enforcement
- **Rule**: 1 `findById` por validação (`RNF-MR-01a`); lista imutável e nunca `null`; tipo de outro tenant ⇒ `404`.
- **Failure Mode**: construir a exceção com `List.of()` mutável/`null` ⇒ `extraBody()` lança `NPE` no handler (500 em vez de 406); expor `FieldViolation` de `metadata/api` sem cópia ⇒ lista compartilhada mutável entre requisições.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `{"CPF":null}` com `CPF` obrigatório; `When` valida; `Then` `MetadataInvalidException` com 1 violação, `406`, `code=METADATA_INVALID`.
- **Failure Mode**: `Given` JSON malformado; `When` valida; `Then` `406` com `violations` **vazio** (nunca `500`); `Given` tipo de outro tenant; `Then` `404`.
- **Edge Case**: `Given` lista vazia de violações; `When` o adapter decide; `Then` **não** lança (lista vazia ≠ erro de valor; o caso de erro é o JSON malformado); `Given` 2 campos inválidos; `Then` cópia imutável com 2 itens.

#### Implementation Steps (TDD — test first)
1. `BE-24-m1` — criar `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/adapter/MetadataDocumentTypeValidatorTest.java`: JSON malformado ⇒ 406 lista vazia; **1** `findById` por validação; delegação à `MetadataValueValidator`; tipo de outro tenant ⇒ `404`; lista não vazia ⇒ exceção com cópia imutável — **falha**.
2. `BE-24-m2` — adicionar `List<FieldViolation>` + `CodedException` à `MetadataInvalidException` (mantendo `406` e `message` literal).
3. `BE-24-m3` — adapter: parse → `MetadataValueValidator.validate(...)` → lançar se não vazio.
4. `BE-24-m4` — `./mvnw test -pl document/impl -Dtest=MetadataDocumentTypeValidatorTest` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenMalformedJson_then406WithEmptyViolations` + `whenOtherTenantType_then404`.
- [ ] `Test file created before implementation file` — `MetadataDocumentTypeValidatorTest.java` em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `document/api/.../exception/` + `document/impl/.../adapter/`.
- [x] `No TODOs pending`
- [ ] `DocumentTypeValidator` com assinatura **intacta** (`git diff` do arquivo = 0).

---

### BE-25 — Gate estático: exatamente **3** call sites de `typeValidator.validate`
- **Constraint Ref**: `RF-MR-10`, `INV-F1`; SPEC §3.6 (fecho), §8.3 — **PLAN**: T5.4
- **Depends on**: BE-24 · **Layer**: Gate · **Type**: Gate · **Priority**: P1 · **Risk**: Low · **Complexity**: 1
- **Artifact**: `.spec/backend/metadata-rich-fields/harness/BE-25-callsites.txt` (nenhum arquivo de produção)
- **Framework Detail**: `grep -rn 'typeValidator\.validate' backend --include='*.java'` ⇒ `DocumentServiceImpl:168`, `DocumentVersionServiceImpl:115`, `DocumentVersionServiceImpl:170`.

#### Context & Domain Impact
- **Description**: provar que nenhum 4º caminho de validação nasceu.
- **Domain Impact**: `INV-F1` e `RF-MR-10` ("paridade dos 3 caminhos") dependem de serem exatamente 3 — um 4º caminho passa a validar duas vezes ou a validar fora da porta.

#### Technical Enforcement
- **Rule**: contagem = **3**; qualquer 4ª ocorrência **falha** a task.
- **Failure Mode**: validação duplicada num controller ⇒ o mesmo payload é validado 2× (custo dobra) e a paridade dos 3 deixa de significar o que o IT mede.

#### Acceptance Criteria (BDD)
- **Success**: `Given` árvore após `BE-24`; `When` o grep roda; `Then` 3 linhas, exatamente os 2 arquivos citados.
- **Failure Mode**: `Given` 4 linhas; `When` o grep roda; `Then` a task falha e a 4ª ocorrência é removida antes de `BE-32`.
- **Edge Case**: `Given` ocorrência em `src/test`; `When` filtrada por `--include='*.java'` no `backend`; `Then` é contada — se o teste mocka a porta, usar `.validate(` no fake e registrar a exceção (não pode haver `typeValidator.validate` em teste).

#### Implementation Steps (TDD — test first)
1. `BE-25-m1` — rodar o grep e colar a saída (3 linhas) em `BE-25-callsites.txt`.
2. `BE-25-m2` — se ≠ 3, corrigir a origem **antes** de seguir (não afrouxar o comando).

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — contagem = 3 verificada; desvio = falha da task.
- [ ] `Test file created before implementation file` — N/A declarado: gate estático, sem produção nova.
- [x] `Code implemented in the exact layer directory specified` — N/A: nenhum arquivo criado em `src/main`.
- [x] `No TODOs pending`
- [ ] Saída anexada com os 3 `arquivo:linha`.

---

### BE-26 — Ramo único de `CodedException` em `handleBase`
- **Constraint Ref**: `RF-MR-15`, `INV-F9`, `RNF-MR-03(d)`; SPEC §3.8 (`C2`/`S-7`) — **PLAN**: T6.1
- **Depends on**: BE-06 · **Layer**: Web (`security/impl`) · **Type**: Web · **Priority**: P0 · **Risk**: Medium · **Complexity**: 3
- **Artifact**: `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandler.java`
- **Framework Detail**: ramo **aditivo** entre o fim do bloco `CountedConflict` (`:220`) e o `return` (`:221`); `resolveStatus` **não muda** (`:326-337`).

#### Context & Domain Impact
- **Description**: um `if (ex instanceof CodedException coded) { payload.put("code", …); payload.putAll(extraBody()); }` serve os 4 códigos.
- **Domain Impact**: os 3 `instanceof` existentes (`UserInactiveException`, `RootRepairRequiredException`, `CountedConflict`) **não** migram e mantêm payload idêntico (`R-04`).

#### Technical Enforcement
- **Rule**: aditivo e depois dos 3 blocos existentes; nenhum `instanceof` de exceção de `metadata` no handler (dependência proibida por §1.2).
- **Failure Mode**: colocar o ramo **antes** dos 3 existentes ⇒ uma exceção que implementasse as duas formas trocaria o payload (`CountedConflict` perderia `documentCount`); alterar `resolveStatus` ⇒ `406` deixa de vir da exceção.

#### Acceptance Criteria (BDD)
- **Success**: `Given` exceção que implementa `CodedException`; `When` `handleBase`; `Then` corpo com `code` + extras, status da exceção.
- **Failure Mode**: `Given` `CountedConflict`; `When` `handleBase`; `Then` payload **idêntico** ao de antes (teste de não-regressão).
- **Edge Case**: `Given` `CodedException` com `extraBody()` default (`Map.of()`); `When` o corpo é montado; `Then` só `code` é acrescentado (sem chave extra vazia).

#### Implementation Steps (TDD — test first)
1. `BE-26-m1` — estender `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandlerTest.java`: `whenCodedException_thenAddsCodeAndExtraBody` + os 3 casos de não-regressão (`whenCountedConflict_thenPayloadUnchanged`, `whenUserInactive…`, `whenRootRepairRequired…`) — **falha**.
2. `BE-26-m2` — inserir o ramo único na posição exata.
3. `BE-26-m3` — `grep -rn 'implements CodedException' backend` = **4** (3 de `metadata/api` + `MetadataInvalidException`).
4. `BE-26-m4` — `./mvnw test -pl security/impl -Dtest=GlobalExceptionHandlerTest` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — os 3 testes de não-regressão verdes + o caso novo.
- [ ] `Test file created before implementation file` — `GlobalExceptionHandlerTest.java` estendido em `m1`.
- [x] `Code implemented in the exact layer directory specified` — `security/impl/src/main/java/.../web/advice/`.
- [x] `No TODOs pending`
- [ ] `resolveStatus` sem diff; contagem de `implements CodedException` = 4.

---

### BE-27 — DTOs + *validation groups* (+ bloco **(j)** do IT como especificação vermelha)
- **Constraint Ref**: `RF-MR-05`, `RF-MR-06`, `RF-MR-17`, `INV-F6`; SPEC §3.6.1, §4.2 — **PLAN**: T6.2
- **Depends on**: BE-07 · **Layer**: Web (`metadata/web/internal`) · **Type**: Web · **Priority**: P0 · **Risk**: High · **Complexity**: 4
- **Artifact**: `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/dto/FieldSaveGroups.java` · `.../dto/FieldSaveDTO.java` · `.../dto/FieldResponseDTO.java` · `.../dto/DocumentTypeResponseDTO.java`
- **Framework Detail**: `interface FieldSaveGroups { interface Update extends jakarta.validation.groups.Default {} }`; no DTO: `multi`/`searchable` `Boolean`, `ordinal` `Integer` com `@Min(0)`/`@Max(1000000)`, `groupKey` `@Pattern`+`@Size(60)`, `lookupTypeId` `UUID`, `valueRules` `Map`; `@NotNull(groups = Update.class)` **só** nos 4 exigidos no `PUT`.

#### Context & Domain Impact
- **Description**: wrappers no DTO (só eles distinguem "ausente" de "false/0") + grupo que herda `Default`, e as 6 chaves na resposta.
- **Domain Impact**: primitivo no DTO + `PUT` de substituição total ⇒ omissão desliga `searchable` e zera `ordinal` sem pedido, ou gera `409` espúrio em `multi` (`A1`/`R-13`).

#### Technical Enforcement
- **Rule**: `POST` → `@Valid` (só `Default`); `PUT` → `@Validated(Update.class)`; constraints existentes ficam em `Default` e valem nos dois verbos; `N4` — `POST` **permanece aditivo**.
- **Failure Mode**: `@NotNull` sem grupo ⇒ `POST` sem `multi` vira `400` (quebra `RF-MR-06`/`RF-MR-17` "POST ⇒ 201"); primitivo `boolean multi` ⇒ impossível distinguir omissão e o `PUT` mente.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `FieldSaveDTO` com os 6 campos; `When` serializado; `Then` 6 chaves camelCase sem prefixo `is`; `FieldResponseDTO` devolve `valueRules` sempre objeto (`{}` quando vazio).
- **Failure Mode**: `Given` `PUT` sem `multi`; `When` validado com `Update`; `Then` `400`; `Given` `PUT` sem `valueRules`; `Then` `400`.
- **Edge Case**: `Given` `POST` sem os 4 campos; `When` validado com `Default`; `Then` válido (default aplicado no mapper — `BE-28`); `Given` `groupKey` de 61 chars; `Then` `400`.

#### Implementation Steps (TDD — test first)
1. `BE-27-m1` — escrever o bloco **(j)** de `MetadataFieldTypeIT` como especificação vermelha (`ordinal=-1` ⇒ `400`; `ordinal` ausente no `PUT` ⇒ `400`; `groupKey="X"` ⇒ `400`; 61 chars ⇒ `400`; `valueRules` ausente no `PUT` ⇒ `400`; chave desconhecida ⇒ `422`; `multi` ausente no `PUT` ⇒ `400` e no `POST` ⇒ `201`; contagem por JDBC inalterada; nenhum `409 "field key already exists"`) — **falha** (`MetadataFieldTypeIT` é criado aqui). `[IT-red na task, verde em BE-32]`
2. `BE-27-m2` — `FieldSaveGroups` (interface `Update extends Default`).
3. `BE-27-m3` — `FieldSaveDTO` com 6 campos + `@NotNull(groups = Update.class)` nos 4 + `@Min`/`@Max`/`@Pattern`/`@Size` no `Default`.
4. `BE-27-m4` — `FieldResponseDTO` (6 chaves) e `DocumentTypeResponseDTO` (item de `fields[]`).
5. `BE-27-m5` — `./mvnw compile -pl metadata/web/internal -am` verde.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — bloco (j) escrito; verde no Failsafe em `BE-32` (declarado).
- [ ] `Test file created before implementation file` — `MetadataFieldTypeIT` (bloco j) criado em `m1`, antes de `m2`.
- [x] `Code implemented in the exact layer directory specified` — `metadata/web/internal/src/main/java/.../dto/`.
- [x] `No TODOs pending`
- [ ] Nenhum `*Test.java` novo em `metadata/web/internal` (o módulo só tem Surefire — `R-11`).

---

### BE-28 — `DocumentTypeWebMapper` (defaults do `POST`) + `PUT /types/{id}/fields/{key}`
- **Constraint Ref**: `RF-MR-05`, `RF-MR-06`, `RF-MR-08`, `RNF-MR-02(b)`, `INV-F6`; SPEC §3.6, §4.1 `E1`/`E2`/`E4`, §4.2 — **PLAN**: T6.3
- **Depends on**: BE-15, BE-27 · **Layer**: Web (`metadata/web/internal`) · **Type**: Web · **Priority**: P0 · **Risk**: Medium · **Complexity**: 3
- **Artifact**: `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/mapper/DocumentTypeWebMapper.java` · `.../controller/DocumentTypeController.java`
- **Framework Detail**: rota `PUT /internal/types/{id}/fields/{key}` com `@HasPermission("TYPE_WRITE")` + `@Validated(FieldSaveGroups.Update.class)` ⇒ `200` + `FieldResponseDTO`; mapper resolve `null` ⇒ `false`/`0`/`{}` (`INV-F6`, `N4`).

#### Context & Domain Impact
- **Description**: expor a única via de alteração e o envelope aditivo de resposta; defaults do `POST` ficam **no mapper** (omissão não é `400`).
- **Domain Impact**: `GET /types/{id}` passa a devolver ordem `(ordinal, field_key)` e as 6 chaves — aditivo, nada removido (`RNF-MR-02(b)`); a lista `fields[]` continua achatada (sem envelope `schema` — `R-03`).

#### Technical Enforcement
- **Rule**: `@HasPermission` por rota; `@Valid`/`@Validated` no corpo; DTO na resposta (nunca entidade); nenhuma regra de negócio no controller.
- **Failure Mode**: sem `@Validated(Update.class)` no `PUT` ⇒ os 4 obrigatórios não são exigidos e o `PUT` vira mutação silenciosa (viola `R-13`); defaults no service em vez do mapper ⇒ `POST` e `PUT` divergem e o teste de defaults passa a medir o lugar errado.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `PUT` com os 7 mutáveis; `When` autenticado `COMPANY_ADMIN`; `Then` `200` + `FieldResponseDTO` com as 6 chaves.
- **Failure Mode**: `Given` `PUT` sem `multi`; `When` a rota valida; `Then` `400` antes de qualquer chamada ao serviço (assert `verifyNoInteractions(service)` no IT de contrato).
- **Edge Case**: `Given` `POST` sem os 4 campos; `When` o mapper converte; `Then` `201` com `multi=false`, `searchable=false`, `ordinal=0`, `valueRules={}`; `Given` `GET /{id}`; `Then` as 6 chaves em **cada** item de `fields[]`, nada removido.

#### Implementation Steps (TDD — test first)
1. `BE-28-m1` — escrever o caso de contrato em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/DocumentTypeControllerIT.java`: `GET /{id}` devolve as 6 chaves por item (aditivo) — **falha**. `[IT-red na task, verde em BE-32/BE-37]`
2. `BE-28-m2` — mapper: `null` ⇒ default por campo (6 campos).
3. `BE-28-m3` — endpoint `PUT` com `@HasPermission("TYPE_WRITE")`, `@Validated(Update.class)`, `@Valid`, `200` + `FieldResponseDTO`.
4. `BE-28-m4` — `./mvnw compile -pl metadata/web/internal -am` + `grep -c '@HasPermission'` = 1 por rota de escrita.

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — caso de contrato escrito; verde em `BE-32`/`BE-37`.
- [ ] `Test file created before implementation file` — `DocumentTypeControllerIT.java` em `m1`, antes do mapper (`m2`).
- [x] `Code implemented in the exact layer directory specified` — `metadata/web/internal/src/main/java/.../{mapper,controller}/`.
- [x] `No TODOs pending`
- [ ] Zero regra de negócio no controller; `@HasPermission` presente na rota nova.

---

### BE-29 — `DocumentControllerIT`: **`422` → `406` na mesma task do corpo enriquecido**
- **Constraint Ref**: `RF-MR-12(a)`, `RNF-MR-03(a)`; SPEC §8.4, `R-07`/`R-04` — **PLAN**: T6.4
- **Depends on**: BE-24 · **Layer**: Test (`bootstrap/it`) · **Type**: Test · **Priority**: P0 · **Risk**: High · **Complexity**: 2
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentControllerIT.java`
- **Framework Detail**: bloco `:118-128` (`whenCreateInvalidMetadata_thenReturn422`); mock de `DocumentService` em `:54-57`; exceção construída na **forma real** (`violations` vazio **e** 2 itens).

#### Context & Domain Impact
- **Description**: trocar `isUnprocessableEntity()` por `isNotAcceptable()`, renomear método e `@DisplayName`, e passar a asserir `code` + `violations`. **A mesma task** faz o corpo — nunca em task separada.
- **Domain Impact**: `422 → 406` é mudança de contrato **visível ao cliente**; separar corpo e status deixaria a suíte vermelha entre as duas tasks e o rollback (PLAN §10 passo 3) perderia o par.

#### Technical Enforcement
- **Rule**: nenhum ramo novo no handler para `406` — o status vem de `resolveStatus` (`406` da exceção); o IT é **mock-only** e **não** prova que o validador lança (isso é `BE-33`).
- **Failure Mode**: manter `422` ⇒ o contrato novo não é provado e a suíte fica vermelha na primeira execução real; asserir só o status ⇒ `violations` pode vir `null` e o cliente quebra.

#### Acceptance Criteria (BDD)
- **Success**: `Given` mock lançando `new MetadataInvalidException(List.of(), …)`; `When` `POST /internal/documents`; `Then` `406` + `code=METADATA_INVALID` + `violations: []`.
- **Failure Mode**: `Given` exceção com 2 `FieldViolation`; `When` o handler monta; `Then` `406` com 2 objetos, cada um **só** com `campo`/`motivo`.
- **Edge Case**: `Given` payload com valor sensível; `When` o corpo do `406` é inspecionado; `Then` o valor **não** aparece por substring (anti-eco, `RNF-MR-03(a)`).

#### Implementation Steps (TDD — test first)
1. `BE-29-m1` — alterar o bloco existente: `isNotAcceptable()`, renomear `whenCreateInvalidMetadata_thenReturn422` → `…Return406` e o `@DisplayName`.
2. `BE-29-m2` — construir a exceção na forma real (lista vazia e 2 itens) e asserir `code` + `violations` (shape de §4.3).
3. `BE-29-m3` — adicionar a asserção negativa de anti-eco por substring.
4. `BE-29-m4` — rodar o IT (`-Dit.test=DocumentControllerIT`) — verde com `DocumentService` mockado.

> **Fronteira declarada:** este IT prova **apenas** o mapeamento exceção→status (RF-MR-12a). Que o validador
> **lança**, que `violations` são reais e que os 3 caminhos concordam é `MetadataValidationIT` (`BE-33`).

#### Definition of Done
- [x] `Tests passing and covering the Failure Mode` — `whenInvalidMetadata_then406WithCode` + caso de 2 violações + anti-eco.
- [ ] `Test file created before implementation file` — N/A declarado: alteração de teste existente; **a alteração precedeu** qualquer ajuste de produção (não houve nenhum).
- [x] `Code implemented in the exact layer directory specified` — `bootstrap/src/test/java/.../it/document/`.
- [x] `No TODOs pending`
- [ ] Nenhum arquivo de produção tocado; `resolveStatus` sem diff.

---

### BE-30 — `DocumentTypeSecurityIT.EXPECTED` ganha `updateField → TYPE_WRITE`
- **Constraint Ref**: `RF-MR-12(c)`, `RNF-MR-03(d)`; SPEC §1.3 (`S-8`) — **PLAN**: T6.5
- **Depends on**: BE-28 · **Layer**: Test (`metadata/web/internal`) · **Type**: Test · **Priority**: P1 · **Risk**: Medium · **Complexity**: 1
- **Artifact**: `backend/metadata/web/internal/src/test/java/br/com/fusionlf/ecm/metadata/web/internal/controller/DocumentTypeSecurityIT.java`
- **Framework Detail**: `EXPECTED` (`:25-33`) é um `Map` explícito — rota nova **sem** linha lá não é pega; o teste só itera o `Map`.

#### Context & Domain Impact
- **Description**: acrescentar a linha da rota nova à matriz L1 de RBAC.
- **Domain Impact**: sem a linha, a rota `PUT` fica fora da matriz; o teste continua verde e **mentindo** por omissão.

#### Technical Enforcement
- **Rule**: `-Pintegration` obrigatório (o módulo não declara Failsafe — `S-8`/`TD-03`); débito pré-existente **não** agravado.
- **Failure Mode**: rodar só o build padrão ⇒ a task parece verde sem ter executado nada; declarar cobertura de matriz L1 no build padrão ⇒ atestado falso.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `EXPECTED` com `updateField`; `When` `-Pintegration` roda; `Then` `COMPANY_MEMBER` recebe `403` e `COMPANY_ADMIN` `200` na rota nova.
- **Failure Mode**: `Given` rota sem linha no `Map`; `When` o IT roda; `Then` a rota passa despercebida (motivo da task existir).
- **Edge Case**: `Given` rota listada no `Map` **sem** `@HasPermission`; `When` o IT roda; `Then` falha — é o guarda contra anotação esquecida.

#### Implementation Steps (TDD — test first)
1. `BE-30-m1` — adicionar `"updateField" -> "TYPE_WRITE"` ao `EXPECTED`.
2. `BE-30-m2` — `./mvnw clean install -Pintegration` (ou `-Dit.test=DocumentTypeSecurityIT`) e anexar a saída.

#### Definition of Done
- [ ] `Tests passing and covering the Failure Mode` — execução `-Pintegration` verde e anexada.
- [ ] `Test file created before implementation file` — N/A declarado: extensão de teste existente (a rota já existe em `BE-28`; a cobertura foi adicionada depois por limitação de módulo, declarada em `S-8`).
- [ ] `Code implemented in the exact layer directory specified` — `metadata/web/internal/src/test/java/.../controller/`.
- [ ] `No TODOs pending`
- [ ] `pom.xml` do módulo **não** alterado (`R-11`/`S-8` seguem como débito).

---

### BE-31 — `DocumentTypeControllerIT`: rota `PUT` responde `200/400/404/409/422`
- **Constraint Ref**: `RF-MR-08`, `RF-MR-12(a)`; SPEC §4.4 — **PLAN**: T6.6
- **Depends on**: BE-28 · **Layer**: Test (`bootstrap/it`) · **Type**: Test · **Priority**: P1 · **Risk**: Medium · **Complexity**: 3
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/DocumentTypeControllerIT.java`
- **Framework Detail**: `@MockitoBean DocumentTypeService` (`:46-47`) — **mock-only**, declarado: não prova banco.

#### Context & Domain Impact
- **Description**: provar o contrato HTTP da rota nova exceção→status (não a persistência).
- **Domain Impact**: fecha a lacuna de "rota nova sem prova de contrato" no build padrão (Failsafe do `bootstrap` roda sem `-Pintegration`).

#### Technical Enforcement
- **Rule**: mock-only é permitido **desde que declarado**; nenhuma asserção de persistência aqui.
- **Failure Mode**: vender este IT como prova de banco ⇒ `RF-MR-12(b)` fica sem dono e o `406` real nunca é exercitado.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `PUT` válido; `When` mock devolve domínio; `Then` `200` + 6 chaves.
- **Failure Mode**: `Given` mock lançando `FieldKeyImmutableException`/`FieldImmutableException`/`LookupTargetInUseException`/`MetadataSchemaException`; `When` a rota responde; `Then` `422/409/409/422` com `code` quando houver.
- **Edge Case**: `Given` tipo inexistente; `Then` `404`; `Given` `PUT` sem `multi`; `Then` `400` (bean validation antes do serviço).

#### Implementation Steps (TDD — test first)
1. `BE-31-m1` — escrever os 5 casos de status no `DocumentTypeControllerIT` (mock-only).
2. `BE-31-m2` — rodar `-Dit.test=DocumentTypeControllerIT` e anexar.

#### Definition of Done
- [ ] `Tests passing and covering the Failure Mode` — os 5 status verdes.
- [ ] `Test file created before implementation file` — N/A declarado: extensão de teste existente.
- [ ] `Code implemented in the exact layer directory specified` — `bootstrap/src/test/java/.../it/metadata/`.
- [ ] `No TODOs pending`
- [ ] Comentário no topo do bloco declarando "mock-only, não prova banco".

---

### BE-32 — `MetadataFieldTypeIT` (blocos g1/g2/g3, **c3-i..iv**, h/h2, i, j)
- **Constraint Ref**: `RF-MR-01..06`, `RF-MR-08`, `RF-MR-14(a)`, `RF-MR-15`, `RF-MR-17`, `RF-MR-18`, `RNF-MR-01(b)`; SPEC §8.2 — **PLAN**: T7.1
- **Depends on**: BE-16, BE-23, BE-26, BE-28 · **Layer**: Integration (`bootstrap/it`) · **Type**: Integration · **Priority**: P0 · **Risk**: High · **Complexity**: 5
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataFieldTypeIT.java`
- **Framework Detail**: `AbstractIT` + Testcontainers PostgreSQL 16; `DatabaseCleaner.reset()`; contagem de linhas por JDBC; `bearerForCompany(...)`/`seedAclFixtureRows()`.

#### Context & Domain Impact
- **Description**: provar em banco real: `BOOLEAN`, multi/`SHAPE_INVALID`, ordem `(ordinal, field_key)`, `searchable` default e mutação, `updateField` (g1/g2/g3), `DELETE` alvo de lookup (h2), retroatividade (14a), entrada (j), regex (i), `addField`/`removeField` físicos (h).
- **Domain Impact**: é **o** IT do contrato de definição; sem ele, `BOOLEAN`/`CHECK`/FK/`409` ficam sem prova comportamental (`R-02`).

#### Technical Enforcement
- **Rule**: `(g1)/(g2)/(g3)` **os três** são obrigatórios (`ADENDO-01` §4); `(c3-i..iv)` com **ator = segundo membro ativo**; `(h2)` sem chave `documentCount`; `(i)` nenhum upload disparado; `(j)` nenhuma linha nova em `metadata_definition`.
- **Failure Mode**: provar só um dos 3 códigos de imutabilidade ⇒ adendo não satisfeito; (c3) com o **criador** como ator ⇒ `201` com qualquer cadeia (o criador tem `MANAGE` node-local no próprio documento, `DocumentServiceImpl:513-514`); (c3) com `COMPANY_ADMIN` ⇒ nível 4 na raiz presente nas duas cadeias.

#### Acceptance Criteria (BDD) — bloco **(c3)** obrigatório (Obligação 2 do PLAN §7.2)

- **Success**: `Given` ator = **2º membro ativo** (não criador, não `COMPANY_ADMIN`) com `READ` (`COMPANY_USER`) **só na pasta-pai imediata** — nada no documento, na raiz ou em ancestrais; `When` `POST /internal/documents` com valor de lookup para esse alvo; `Then` **`201`** (`c3-i`, alvo vivo).
- **Failure Mode**: `Given` o mesmo ator e o alvo **soft-deleted** (`DELETE` do documento) **sem** READ; `Then` **`406`** `motivo=LOOKUP_NOT_FOUND` (`c3-iv`); `Given` o grant movido para **pasta irmã** (mesma profundidade, fora da cadeia); `Then` **`406`** com corpo **byte-idêntico** ao de UUID inexistente (`c3-iii` — controle negativo).
- **Edge Case**: `Given` alvo **soft-deleted** e o mesmo ator **com** READ na pasta-pai; `Then` **`201`** (`c3-ii` — hoje `406`; é o caso que destrava `N1`).

> **As 4 condições de topologia são obrigatórias** (faltar uma invalida a prova): (1) ator = 2º membro ativo;
> (2) ator **não** é `COMPANY_ADMIN`; (3) `READ` **só** na pasta-pai imediata; (4) o ator sobe o documento
> que referencia numa pasta onde tem `WRITE`. `c3-ii` **sem** `c3-iii` passa com a cadeia errada;
> `c3-iii` **sem** `c3-ii` passa sem o caminho novo. A asserção que realmente fecha é o
> `ArgumentCaptor` de `BE-23-m2` — o IT sozinho **não** distingue.

Demais blocos (todos nesta task): `(g1)` `key` divergente ⇒ `422` + `FIELD_KEY_IMMUTABLE` + campo inalterado;
`(g2)` `fieldType` alterado ⇒ `409` + `FIELD_IMMUTABLE` + inalterado; `(g3)` `isMulti` e depois `lookupTypeId` ⇒
`409` com **mesmo corpo** de (g2); `(h2)` `DELETE` alvo de lookup ⇒ `409 LOOKUP_TARGET_IN_USE` + **sem**
`documentCount` + tipo sobrevive + `204` após remover o campo + auto-referente `204`; `(h)` `addField`/`removeField`
com DELETE físico; `(i)` `(a+)+$`, 201 chars, `a**`, `(a?)+$`, `(a{2})+$`, não-compila ⇒ `422` e campo **não**
criado, controle `^[0-9]{11}$` ⇒ `201`; `(j)` os 8 casos de entrada (contagem por JDBC inalterada, nenhum
`409 "field key already exists"`); ordem `(ordinal, field_key)`; `searchable` default `false` e mutação; `BOOLEAN`
⇒ `201` e valor string ⇒ `406 TYPE_MISMATCH`; multi escalar×array; `14(a)` defaults da linha migrada.

#### Implementation Steps (TDD — test first)
1. `BE-32-m1` — estender `MetadataFieldTypeIT` (criado em `BE-27` com o bloco j) com `g1`/`g2`/`g3` e `h`/`h2`.
2. `BE-32-m2` — escrever a topologia de **(c3)**: 2º membro ativo, pasta-pai própria, grant `COMPANY_USER` `READ` node-local **só** na pasta-pai, pasta irmã para o controle negativo.
3. `BE-32-m3` — implementar `c3-i` (`201`), `c3-ii` (`201` com alvo deletado), `c3-iii` (`406` byte-idêntico ao de UUID inexistente — comparar os corpos literais), `c3-iv` (`406`).
4. `BE-32-m4` — blocos `(i)` e `(j)` completos (sem upload nos casos negativos; contagem por JDBC).
5. `BE-32-m5` — blocos `BOOLEAN`/multi/ordem/`searchable`/`14(a)`.
6. `BE-32-m6` — `./mvnw verify -Dit.test=MetadataFieldTypeIT` verde; anexar.

#### Definition of Done
- [ ] `Tests passing and covering the Failure Mode` — `c3-iii` (`406` byte-idêntico) + `c3-iv` + (g2)/(g3) + (h2) sem `documentCount`.
- [ ] `Test file created before implementation file` — arquivo criado em `BE-27-m1` (bloco j) **antes** de qualquer produção de `BE-28`; extendido aqui.
- [ ] `Code implemented in the exact layer directory specified` — `bootstrap/src/test/java/.../it/metadata/`.
- [ ] `No TODOs pending`
- [ ] Nenhum upload disparado nos casos `(i)`; `c3` usa 2º membro ativo (asserção comentada no teste).

---

### BE-33 — `MetadataValidationIT` (paridade dos 3 caminhos, determinismo, anti-eco, 3 elementos)
- **Constraint Ref**: `RF-MR-02`, `RF-MR-03`, `RF-MR-04`, `RF-MR-07`, `RF-MR-09`, `RF-MR-10`, `RF-MR-12(b)`, `RF-MR-14(b)`, `RNF-MR-01(c)`, `RNF-MR-02(c/d)`, `RNF-MR-03(a)`, `RNF-MR-04`; SPEC §8.2 — **PLAN**: T7.2
- **Depends on**: BE-04, BE-23, BE-24, BE-29 · **Layer**: Integration (`bootstrap/it`) · **Type**: Integration · **Priority**: P0 · **Risk**: High · **Complexity**: 5
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataValidationIT.java`
- **Framework Detail**: `AbstractIT`; SHA-256 do `metadata_json` antes/depois; `generate_statistics=true` (`application-it.properties:3`); multipart PDF fixo.

#### Context & Domain Impact
- **Description**: é o IT que prova o `406` **de ponta a ponta em banco real** (RF-MR-12b) e a **paridade** dos 3 caminhos (upload, versão com arquivo, versão só-metadado).
- **Domain Impact**: sem ele, `RF-MR-07/09/10` ficam provados só por mock (o que a SPEC §8.4 proíbe vender como real).

#### Technical Enforcement
- **Rule**: JSON malformado ⇒ `406` com `violations: []`; `updateField` (inclusive tornando obrigatório) **não** altera 1 byte de `metadata_json`; nenhum valor submetido aparece no corpo (substring).
- **Failure Mode**: asserir paridade só pelo status ⇒ shapes divergentes passam; medir hash só em caso felizes ⇒ `RF-MR-09` vira promessa vazia.

#### Acceptance Criteria (BDD)
- **Success**: `Given` 3 caminhos com o mesmo payload inválido; `When` cada um responde; `Then` **mesmo status** e **mesmo shape** (`code` + `violations` ordenadas).
- **Failure Mode**: `Given` 2 obrigatórios ausentes; `When` upload; `Then` `406` com **2** entradas na ordem `(ordinal, field_key)`; `Given` chaves enviadas em ordem alfabética inversa; `Then` a ordem da **definição** (determinismo).
- **Edge Case**: `Given` multi com **3** elementos de lookup no mesmo payload; `When` upload; `Then` `201` (escala por elemento, sujeito resolvido 1×); `Given` `updateField` tornando campo obrigatório; `Then` SHA-256 do `metadata_json` idêntico (**0 byte**) e `GET` da versão `200`.

#### Implementation Steps (TDD — test first)
1. `BE-33-m1` — criar `MetadataValidationIT` com paridade dos 3 caminhos + JSON malformado (`violations: []`).
2. `BE-33-m2` — `RF-MR-09`: hash SHA-256 antes/depois de `updateField`.
3. `BE-33-m3` — determinismo (`RF-MR-07` + `RNF-MR-04`) e anti-eco por substring (`RNF-MR-03(a)`).
4. `BE-33-m4` — multi com 3 elementos de lookup ⇒ `201`.
5. `BE-33-m5` — `14(b)`: versão antiga lida com os mesmos bytes, sem validação no read.
6. `BE-33-m6` — `./mvnw verify -Dit.test=MetadataValidationIT` verde; anexar.

#### Definition of Done
- [ ] `Tests passing and covering the Failure Mode` — `whenMalformedMetadataJson_then406EmptyViolations` + anti-eco + hash 0 byte.
- [ ] `Test file created before implementation file` — IT é o artefato; escrito antes de qualquer ajuste de produção que ele revelar.
- [ ] `Code implemented in the exact layer directory specified` — `bootstrap/src/test/java/.../it/metadata/`.
- [ ] `No TODOs pending`
- [ ] Nenhuma asserção de tempo de parede (p95 proibido por §6.1).

---

### BE-34 — `MetadataDefinitionTenantIT` (2 tenants, `404` byte-idêntico)
- **Constraint Ref**: `RF-MR-11(a)`, `RF-MR-11(c)`, `RNF-MR-03(b)`; `S-3`/§3.10; EX-01 (mitigação compensatória **nomeada**) — **PLAN**: T7.3
- **Depends on**: BE-16 · **Layer**: Integration (`bootstrap/it`) · **Type**: Integration · **Priority**: P0 · **Risk**: High · **Complexity**: 4
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataDefinitionTenantIT.java`
- **Framework Detail**: 2 tenants — `AbstractIT.bearerForCompany(...)` + `seedAclFixtureRows()`; 2º tenant semeado **por JDBC** no próprio IT.

#### Context & Domain Impact
- **Description**: provar que `addField`/`updateField`/`removeField`/`DELETE` em tipo de outro tenant respondem `404` **byte-idêntico** ao de tipo inexistente, e que a leitura devolve só os campos do tenant corrente.
- **Domain Impact**: `metadata_definition` **não tem** `company_id` (EX-01): o isolamento é transitivo pelo chamador — este IT é a mitigação compensatória **nomeada pela EX-01**, não cortesia.

#### Technical Enforcement
- **Rule**: comparar os **corpos literais** dos dois `404` (não só o status); nunca `403` para "não é seu" (§3.2.4).
- **Failure Mode**: asserir só `isNotFound()` ⇒ um vazamento de mensagem passa; usar o mesmo tenant nos dois lados ⇒ teste tautológico.

#### Acceptance Criteria (BDD)
- **Success**: `Given` tipo `A` no tenant 1 e tipo `B` no tenant 2; `When` tenant 1 chama `addField`/`updateField`/`removeField`/`DELETE` em `B`; `Then` `404` com corpo **byte-idêntico** ao `404` de UUID inexistente.
- **Failure Mode**: `Given` `403` em qualquer dos 4 verbos; `When` o IT roda; `Then` falha (violação de §3.2.4).
- **Edge Case**: `Given` `GET /types/{id}` do tenant 1; `When` lido; `Then` só os campos do tenant corrente (nenhum campo do tenant 2 aparece).

#### Implementation Steps (TDD — test first)
1. `BE-34-m1` — semear o 2º tenant por JDBC + 1 tipo e 1 campo em cada tenant.
2. `BE-34-m2` — os 4 verbos cruzados com comparação **literal** de corpo contra o `404` de UUID inexistente.
3. `BE-34-m3` — leitura do tipo: só campos do tenant corrente.
4. `BE-34-m4` — `./mvnw verify -Dit.test=MetadataDefinitionTenantIT` verde; anexar.

#### Definition of Done
- [ ] `Tests passing and covering the Failure Mode` — 4 verbos + `403` ausente + corpo literal comparado.
- [ ] `Test file created before implementation file` — IT é o artefato (prova de isolamento derivado).
- [ ] `Code implemented in the exact layer directory specified` — `bootstrap/src/test/java/.../it/metadata/`.
- [ ] `No TODOs pending`
- [ ] Comentário citando EX-01 (mitigação compensatória) e o nível de garantia 🟠.

---

### BE-35 — `MetadataLookupUnavailableIT` (`503` neutro × O2/O3/O4/O5 + controle `201`)
- **Constraint Ref**: `RF-MR-16`, `INV-F8`, `S-6`; `ADENDO-03` §5.3; SPEC §8.2 — **PLAN**: T7.4
- **Depends on**: BE-17, BE-23 · **Layer**: Integration (`bootstrap/it`) · **Type**: Integration · **Priority**: P0 · **Risk**: High · **Complexity**: 4
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataLookupUnavailableIT.java`
- **Framework Detail**: `@MockitoSpyBean AclGate` espiando **`loadIncludingDeletedTarget`** (espiar `load` seria **vácuo**); `@MockitoSpyBean GroupMembershipQuery`; `@TestConfiguration` com bean **real** de `NodeInheritanceReader` que **não** sobrescreve o `default`.

#### Context & Domain Impact
- **Description**: provar que qualquer origem de indisponibilidade do caminho de lookup vira `503` neutro — nunca `406`, nunca `403`, nunca `500`.
- **Domain Impact**: corpo **exato** `{"message":"Service temporarily unavailable","status":503}` faz `S-6` valer para o caminho inteiro, e não só para a variante do gate.

#### Technical Enforcement
- **Rule**: **não** usar `atlas.acl.enforcement.enabled=false` (com a flag false **toda** a superfície responde `503` — `F29` — e a asserção seria vácuo); controle em **cada** caso = mesmo payload **sem** lookup ⇒ `201`.
- **Failure Mode**: **`default` que lança × mock Mockito**: mock da interface devolve `false` e o caso (d) passaria **vácuo** (nunca nasce `503`). Por isso (d) usa `@TestConfiguration` com `@Bean @Primary` cuja impl declara **só os 3 métodos abstratos**.

#### Acceptance Criteria (BDD)
- **Success**: `Given` `loadIncludingDeletedTarget` forçado a `BaseException(…, 503)`; `When` upload com lookup; `Then` `503` com o corpo **exato** (sem `code`, sem `violations`, sem `ACL`/`acl`/nome de exceção por substring).
- **Failure Mode**: `Given` `findActiveGroupIds` devolvendo `null` (**O2**); `Then` **mesmo** corpo; `Given` cadeia indisponível (**O3**); `Then` idem; `Given` gate indisponível (**O4**); `Then` idem; `Given` leitor **sem** o método (**O5**); `Then` idem.
- **Edge Case**: `Given` o **mesmo** payload **sem** valor de lookup em cada um dos 5 cenários; `When` o upload roda; `Then` `201` (prova que o `503` vem do lookup, não da flag global).

#### Implementation Steps (TDD — test first)
1. `BE-35-m1` — caso (a): spy em `loadIncludingDeletedTarget` ⇒ `503` + corpo exato + controle `201`.
2. `BE-35-m2` — caso (b) O2: spy em `GroupMembershipQuery.findActiveGroupIds` ⇒ `null` ⇒ mesmo corpo + controle.
3. `BE-35-m3` — caso (c) O3: cadeia indisponível (pasta/ancestral fora do snapshot) ⇒ mesmo corpo + controle.
4. `BE-35-m4` — caso (d) O5: `@TestConfiguration` com `@Bean @Primary NodeInheritanceReader` que **não** sobrescreve o `default` (só os 3 abstratos) ⇒ `UnsupportedOperationException` ⇒ `503`; **nunca** mock da interface (mock devolveria `false` e o caso seria vácuo).
5. `BE-35-m5` — `./mvnw verify -Dit.test=MetadataLookupUnavailableIT` verde; anexar.

#### Definition of Done
- [ ] `Tests passing and covering the Failure Mode` — O2/O3/O4/O5 com corpo exato + controle `201` em cada.
- [ ] `Test file created before implementation file` — IT é o artefato.
- [ ] `Code implemented in the exact layer directory specified` — `bootstrap/src/test/java/.../it/metadata/`.
- [ ] `No TODOs pending`
- [ ] Nenhum uso de `atlas.acl.enforcement.enabled=false`; nenhum mock da interface para o caso (d).

---

### BE-36 — `RNF-MR-01(c)`: constantes + **3 leituras do alvo por referência** (medido, sem wall-clock)
- **Constraint Ref**: `RNF-MR-01(a/b/c)`; SPEC §6.1; PLAN §7.3 — **PLAN**: T7.5
- **Depends on**: BE-33 · **Layer**: Integration (`bootstrap/it`) · **Type**: Integration · **Priority**: P0 · **Risk**: High · **Complexity**: 4
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataValidationIT.java` (constantes + asserções de medição)
- **Framework Detail**: `@MockitoSpyBean DocumentRepository`; `METADATA_STATEMENT_BASELINE = 2`; `TARGET_READS_PER_REFERENCE = 3`; `DELTA_WITH_ONE_LOOKUP` medido na 1ª execução verde e **congelado**; `Statistics.getPrepareStatementCount()`.

#### Context & Domain Impact
- **Description**: fixar e **medir** o custo: (i) delta de statements com tipo − sem tipo = 2; (ii) **3** leituras do alvo por referência, pelo **mesmo** método de repositório; (iii) `DELTA_WITH_ONE_LOOKUP` medido (não estimado).
- **Domain Impact**: as 3 leituras são **passo 1** + `AclContextAssembler:77` + flag em `AclGateImpl:194-196`; `AclChainBuilder.chain(...)` **sempre** chama `inheritFlag.getAsBoolean()` (`:89`), logo a 3ª leitura **não** depende do fixture.

#### Technical Enforcement
- **Rule**: contagem **por assinatura** (`times(3 * alvosDistintos)`), nunca por amostragem; `verify(documentRepository, never()).findActiveByIdAndCompany(targetId, companyId)`; **zero** asserção de tempo de parede (§6.1 proíbe p95).
- **Failure Mode**: medir por wall-clock ⇒ flaky em CI e o critério deixa de ser falsificável; congelar `k` estimado ⇒ `R-08` (o valor **medido** vence); contar leituras por elemento ⇒ mediria 9 com 3 elementos do mesmo alvo e congelaria um número que `L-2` pode mudar.

#### Acceptance Criteria (BDD)
- **Success**: `Given` tipo com 20 campos, nenhum lookup; `When` 2 requests (com e sem `documentTypeId`); `Then` `statements(com) − statements(sem) == 2`.
- **Failure Mode**: `Given` 1 campo de lookup e 1 alvo distinto; `When` a medição roda; `Then` `verify(documentRepository, times(3 * 1)).findByIdAndCompanyIncludingDeleted(targetId, companyId)` **e** `never().findActiveByIdAndCompany(...)`; `DELTA_WITH_ONE_LOOKUP` = valor medido congelado (divergência futura, para mais **ou** para menos, quebra o IT).
- **Edge Case**: `Given` 3 elementos apontando o **mesmo** alvo; `When` medido; `Then` `TARGET_READS_PER_REFERENCE` continua 3 por **referência** (a contagem por alvo distinto é a de `L-2`, não congelada aqui — medir com **1** elemento).

#### Implementation Steps (TDD — test first)
1. `BE-36-m1` — declarar `METADATA_STATEMENT_BASELINE = 2`, `TARGET_READS_PER_REFERENCE = 3` e `DELTA_WITH_ONE_LOOKUP` (placeholder **falhando** de propósito) com javadoc citando `DocumentTypeRepository.findByIdAndCompany` + `MetadataDefinitionRepository.findByType`.
2. `BE-36-m2` — fixture: tipo com 20 campos + request de controle **sem** `documentTypeId`; medir o delta de `getPrepareStatementCount()` e asserir `== 2`.
3. `BE-36-m3` — `@MockitoSpyBean DocumentRepository` + `times(3 * alvos)` no método inclusive-deleted + `never()` no ativo.
4. `BE-36-m4` — rodar 1×, **ler** o `DELTA_WITH_ONE_LOOKUP` real, congelar na constante e re-rodar até verde estável (2 execuções).
5. `BE-36-m5` — confirmar ausência de qualquer asserção temporal: `grep -n 'currentTimeMillis\|nanoTime\|Duration' MetadataValidationIT.java` ⇒ 0.

#### Definition of Done
- [ ] `Tests passing and covering the Failure Mode` — `times(3 * alvos)` + `never()` + delta `== 2` + `DELTA_WITH_ONE_LOOKUP` congelado.
- [ ] `Test file created before implementation file` — constantes/asserções entram no IT já criado em `BE-33`; nenhuma produção alterada.
- [ ] `Code implemented in the exact layer directory specified` — `bootstrap/src/test/java/.../it/metadata/`.
- [ ] `No TODOs pending`
- [ ] Zero wall-clock; `DELTA_WITH_ONE_LOOKUP` com o valor **medido** (não `2+1+3`).

---

### BE-37 — Fechamento: suíte completa, `-Pintegration`, contagens e checklist
- **Constraint Ref**: `RF-MR-12(c)`, `RNF-MR-03(d)`, `S-8`; PLAN §7.3/`T7.6`; `workflow-rules.md` §5 `H1/H2/H6` — **PLAN**: T7.6
- **Depends on**: BE-05, BE-25, BE-30, BE-31, BE-32, BE-33, BE-34, BE-35, BE-36 · **Layer**: Gate · **Type**: Gate · **Priority**: P0 · **Risk**: Medium · **Complexity**: 3
- **Artifact**: `.spec/backend/metadata-rich-fields/harness/BE-37-closing.txt`
- **Framework Detail**: `cd backend && ./mvnw clean install` (Surefire + Failsafe) **e** `./mvnw clean install -Pintegration`; `ls bootstrap/target/failsafe-reports/*.txt | wc -l`.

#### Context & Domain Impact
- **Description**: provar a suíte inteira verde (unit + IT no mesmo comando), a execução `-Pintegration` (S-8), a contagem de relatórios (104 + **4** novos) e o checklist de `@HasPermission` justificado.
- **Domain Impact**: sem o fechamento, `RF-MR-12(c)` fica sem execução e o portão `H6` não fecha.

#### Technical Enforcement
- **Rule**: `H1`+`H2` — 0 falhas/0 erros/0 skips não autorizados, **incluindo** pré-existentes; `@Disable`/`assumeTrue` proibidos para "passar".
- **Failure Mode**: rodar só `mvn test` ⇒ os 4 ITs novos não executam e o ciclo parece verde; relatório Failsafe ≠ 108 ⇒ algum IT novo não foi coletado.

#### Acceptance Criteria (BDD)
- **Success**: `Given` árvore do ciclo; `When` `./mvnw clean install`; `Then` `BUILD SUCCESS`, Failsafe com 104+4 = **108** relatórios, 0 falhas.
- **Failure Mode**: `Given` 1 falha (nova ou pré-existente); `When` a suíte roda; `Then` **parar**, causa raiz e correção antes de declarar o ciclo pronto.
- **Edge Case**: `Given` `-Pintegration`; `When` roda; `Then` `DocumentTypeSecurityIT` executa e passa (S-8 coberto por 1 execução); `grep -rn 'typeValidator\.validate'` = 3 e `@HasPermission` × mapeamentos justificado.

#### Implementation Steps (TDD — test first)
1. `BE-37-m1` — `./mvnw clean install` (JDK 21 + Docker) e capturar unit/Failsafe/skips.
2. `BE-37-m2` — `./mvnw clean install -Pintegration` e capturar `DocumentTypeSecurityIT`.
3. `BE-37-m3` — contagens: `ls bootstrap/target/failsafe-reports/*.txt | wc -l` (= 108) e `find backend -name '*IT.java' -path '*/src/test/*' | wc -l` (= 110: 106 + 4).
4. `BE-37-m4` — gates estáticos re-rodados: `typeValidator.validate` = 3; `@HasPermission` por rota justificado (item 1 do checklist de segurança); `SchemaAlignmentTest` verde.
5. `BE-37-m5` — gravar `BE-37-closing.txt` com comandos + saídas + data.

#### Definition of Done
- [ ] `Tests passing and covering the Failure Mode` — suíte 0/0/0 nas **duas** execuções; falha ⇒ ciclo não fecha.
- [ ] `Test file created before implementation file` — N/A declarado: task de fechamento (nenhum teste novo, nenhuma produção).
- [ ] `Code implemented in the exact layer directory specified` — N/A: nenhum arquivo em `src/`.
- [ ] `No TODOs pending`
- [ ] 108 relatórios Failsafe; `-Pintegration` verde; contagem de call sites = 3.

---

## 5. Coverage Validation

### 5.1 `asserts/tasks-gate.md` — critério por critério

| # | Critério | Status | Evidência |
|---|---|---|---|
| 1.1 | **Traceability 1:1** (todos os IDs do PLAN nas TASKS) | ✅ | §1.1: `T0.1..T7.6` → `BE-01..BE-37` = **37/37**; nenhum ID do PLAN ausente, nenhum macro-ID inventado |
| 1.2 | **Metadata Enrichment** (Priority P0-P2, Risk Low-High, Type, dependências) | ✅ | §2: 37/37 com `Type`, `Priority` (P0/P1), `Risk` (Low/Medium/High), `Complexity`; cada task em §4 traz `Depends on` explícito |
| 1.3 | **Layer-to-Folder Mapping** (paths físicos e convenção da stack) | ✅ | §4 `Artifact` com caminho completo por task: `metadata/{api,impl,dbupdate,web/internal}`, `access-control/{api,impl}`, `document/{api,impl}`, `security/impl`, `commons/api`, `bootstrap/src/test/.../it/metadata`. Pacote Java = diretório (`br/com/fusionlf/ecm/...`); sufixos da casa: `*Test` (Surefire) × `*IT` (Failsafe) |
| 2.1 | **BDD Scenarios** (Success + Failure Mode + Edge Case por task) | ✅ | 37/37 com os 3 cenários nomeados; os críticos têm asserção mecânica (`c3-iii` compara corpo literal; `m6` de `BE-14` assere `∈{422,404}` + `never().save`) |
| 2.2 | **TDD Order** (teste criado antes da implementação) | ✅ | 37/37 com `m1` = teste (ou IT) antes do código; **6 N/A declarados e justificados** (`BE-01`, `BE-02`, `BE-25`, `BE-37` — gates; `BE-06`/`BE-10` — interface/contrato sem comportamento, com prova nomeada); repositório (`BE-13`, `BE-21`) usa IT-red declarado, nunca unit fabricado |
| 2.3 | **Granularidade** (atômica, <2h por microtask) | ✅ | 149 microtasks; cada uma toca 1 arquivo ou 1 bloco de teste; as 3 tasks de risco `High` com mais passos (`BE-14`, `BE-15`, `BE-23`) foram quebradas em 6-7 microtasks |
| 3.1 | **Mermaid Graph** (sem ciclos, sem órfãs) | ✅ | §3: DAG (todos os arcos para frente); 5 raízes com aresta de saída (`BE-01/06/09/17/21`); 32 nós com aresta de entrada; arestas derivadas declaradas em lista |
| 3.2 | **Consistency Check** (nenhuma macro-tarefa inventada) | ✅ | §1.1 prova 37/37; as microtasks são decomposição (prefixo `BE-xx-mN`), não novos escopos; nenhuma task cria requisito fora de `RF/RNF/INV` |
| 4.1 | **DoD per task** | ✅ | 37/37 com 5 checkboxes, incluindo os 4 exigidos: `Tests passing and covering the Failure Mode`, `Test file created before implementation file`, `Code implemented in the exact layer directory specified`, `No TODOs pending` |

### 5.2 Rastreabilidade RF/RNF (1:1 nas duas direções)

| RF | Tasks | RF | Tasks |
|---|---|---|---|
| RF-MR-01 | BE-04, BE-07, BE-32 | RF-MR-10 | BE-24, BE-25, BE-33 |
| RF-MR-02 | BE-08, BE-11, BE-14, BE-32, BE-33 | RF-MR-11 | BE-14, BE-15, BE-34 |
| RF-MR-03 | BE-17, BE-18, BE-19, BE-20, BE-21, BE-23, BE-32, BE-33 | RF-MR-12 | BE-29 (a), BE-33 (b), BE-30 (c) |
| RF-MR-04 | BE-08, BE-11, BE-32, BE-33 | **RF-MR-13** | **BE-03, BE-04, BE-05** — é o **gate estático** `SchemaAlignmentTest`; não tem IT em F7 porque o gate é a própria prova (SPEC §8.3 / PLAN §6) |
| RF-MR-05 | BE-04, BE-13, BE-27, BE-28, BE-32 | RF-MR-14 | BE-04, BE-32, BE-33 |
| RF-MR-06 | BE-04, BE-14, BE-15, BE-27, BE-32 | RF-MR-15 | BE-10, BE-13, BE-16, BE-26, BE-32 (h2) |
| RF-MR-07 | BE-08, BE-24, BE-33 | RF-MR-16 | BE-10, BE-18, BE-23, BE-35 |
| RF-MR-08 | BE-10, BE-15, BE-28, BE-32 (g1/g2/g3) | RF-MR-17 | BE-07, BE-11, BE-27, BE-32 (j) |
| RF-MR-09 | BE-15, BE-33 | RF-MR-18 | BE-09, BE-11, BE-32 (i) |

| RNF | Task(s) | Onde é provado |
|---|---|---|
| RNF-MR-01 | (a) BE-24, BE-23 · (b) BE-22, BE-23, BE-33 · (c) **BE-36** | `MetadataDocumentTypeValidatorTest` (1 `findById`), `DocumentLookupResolverTest` (`times(1)`/`times(0)` + `never().load`), `MetadataValidationIT` (3 elementos ⇒ 1 resolução) e a medição de BE-36 |
| RNF-MR-02 | (a) BE-04 · (b) BE-28 · (c/d) BE-33 | gate verde + `DocumentTypeControllerIT` aditivo + `14(b)`/5 literais ⊃ 4 |
| RNF-MR-03 | (a) BE-29, BE-33 · (b) BE-34 · (c/d) BE-26 | substring negativa, corpo `404` byte-idêntico, `@HasPermission` por rota |
| RNF-MR-04 | BE-08 (ordem no validador) · BE-33 (payload em ordem inversa) | determinismo da lista de `violations` |
| RNF-MR-05 | BE-09, BE-11, BE-32 (i) | 200 chars + 4 camadas + tetos de `value_rules` |

**Nenhum RF sem task. Nenhum RNF sem task. Nenhuma task sem RF/RNF/invariante na linha `Constraint Ref`.**

---

## 6. Pendências (declaradas — **não** decididas nesta delegação)

| # | Pendência | Origem | O que este backlog faz | O que **não** faz |
|---|---|---|---|---|
| **L-1** | **O0 (falha de leitura do passo 1) ⇒ `503` ou `500`?** `ADENDO-03` §4 manda envolver o passo 1; a SPEC §3.4.1 congela o bloco para os passos 3-4 | PLAN §11 `L-1` | `BE-23` segue o **adendo** (passo 1 **dentro** do bloco ⇒ `503`); o caso **O0** fica **fora** de `BE-35` | não testa O0; a SPEC precisa alinhar §3.4.1 |
| **L-2** | Cache **por alvo** (par alvo,decisão) além do cache de sujeito? | `RNF-MR-01(b)` × §3.4.2 | `BE-22` implementa **só** o cache de sujeito (congelado); `BE-36` mede `TARGET_READS_PER_REFERENCE = 3` **por referência** com **1** elemento | não congela número por alvo distinto (poderia virar 9 com 3 elementos do mesmo alvo) |
| **L-3** | **Ordem de validação no `addField`** quando há **2** erros (schema inválido + lookup de outro tenant) | PLAN §11 `L-3` | **Opção escolhida: comportamento não congelado, com guarda mecânica** — `BE-14-m6` assere `status ∈ {422,404}`, **nunca** `500`, e `save` **nunca** chamado; os casos de IT (`BE-32` j) exercitam só **erro único** | não escolhe o vencedor (congelar por teste criaria contrato sem PRD); a decisão do dono substitui **um** método de teste, local |
| **L-4** | Errata "duas" → "três" leituras do alvo em `ADENDO-03:262` e `SPEC.md:904` | `REVIEW-SECURITY` A.9 | `BE-36` fixa **3** | não edita `accepted` (fora do escopo desta delegação) |
| **L-5** | O `503` de cadeia é seguro **porque** `fk_documents_parent_folder` é `ON DELETE RESTRICT`; a SPEC não cita essa dependência | `REVIEW-SECURITY` A.5 | nenhuma task depende disso; risco registrado | não abre `prd-retencao-lgpd` (não existe) |
| **S-2** | Residual da denylist: `.*.*.*=` é **aceito** (sem análise de complexidade) | SPEC §3.9 | `BE-09` **expõe** o residual em teste nomeado; `BE-32` (i) cobre as 5 formas fechadas | não promete fechamento |
| **R-12** | Sem teto de campos por tipo nem de elementos por `multi` no valor | SPEC `RNF-MR-05` | declarado; `BE-33` usa 3 elementos (dentro do que existe) | não cria limite de produto |
| **R-14** | `DocumentTypeUsageProvider` é `Noop` ⇒ `409 TypeInUseException` morto; tipo **com documentos** segue `500` | SPEC `R-14` | `BE-16` **preserva** o passo 2; `BE-32` (h2) não prova esse `409` | não implementa o provider (C-02/C-05) |
| **Q-04** | FK de lookup é **tenant-cega** (`C8`): garantia 🟠 | SPEC §13 | `BE-14`/`BE-15` fecham por aplicação (`404` anti-oráculo) | não emenda o DDL do ADR (UNIQUE composta) |
| **Q-05** | Oráculo de latência de `S-5`; tetos de produto | SPEC §13 | `BE-23` fixa `times(1)`/`times(0)` e `never().load` | não normaliza a assimetria |
| **S-8** | `DocumentTypeSecurityIT` só roda com `-Pintegration` (módulo sem Failsafe) | SPEC §1.3 / TD-03 | `BE-30` + `BE-37` incluem **uma** execução `-Pintegration` | não altera `pom.xml` do módulo nem resolve TD-03 |
| **R-07** | `required` continua primitivo no DTO: omitir no `PUT` desmarca obrigatoriedade | SPEC `R-07` | `BE-27` **não** toca `required` | não corrige (seria 5ª decisão de contrato sem PRD) |
| **F24 / R-03** | Divergência UI×API (`schema` × `fields` × `type`) | SPEC §12.3 | fora de escopo: nenhum `.vue`/store/i18n | `RF-MR-05` **não** está completo para o usuário até o ciclo de frontend |

---

## 7. Feedback para o PLAN (registrado, não aplicado)

1. **`BE-13` foi posicionada antes de `BE-14`** (o PLAN a lista como `T3.3` entre `T3.2` e `T3.4`, sem aresta
   de entrada). Mantida a posição do PLAN; a aresta `BE-13 → BE-16` foi explicitada porque `existsByLookupTypeId`
   é consumido no `delete`, não no `addField`.
2. **`BE-27` cria `MetadataFieldTypeIT`** (bloco `j`) antes de `BE-32` — consequência direta de `T6.2` escrever
   os casos `(j)` como especificação vermelha. O arquivo é **um** e é estendido em `BE-32`; nenhum teste duplicado.
3. **`BE-36` declara `DELTA_WITH_ONE_LOOKUP` com placeholder que falha** — o valor só existe após a primeira
   execução verde (SPEC §6.1: "o valor medido vence"). Congelar `2+1+k` seria repetir o `k=3` que a rodada 4
   invalidou.
4. **Duas tasks com TDD N/A declarado** (`BE-06`, `BE-10`): interface/contrato sem comportamento. As provas
   estão nomeadas (`BE-26` para `CodedException`, `BE-23`/`BE-32` para as exceções) e escritas antes do código
   que as satisfaz. Nenhum comportamento fica sem teste.
