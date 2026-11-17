# PRD — Metadados ricos: tipos, validação, schema versionado e índice (onda 1)

> **prd-id**: `prd-metadados-ricos` (casa com `.spec/prd/prd-metadados-ricos/`)
> **Dono da aprovação**: owner do produto (humano) — portão humano **deste** PRD; **não** herda o veredito do programa
> **Status**: draft
> **Onda**: 1 do roadmap `.spec/prd/atlas-ecm-beta/PRD.md` (§6.1, §9.1, §12.2) — capacidades **C-03**, **C-04**, **C-05a**, **C-05b**; janelas aprovadas **C-03 2026-10-29 → 2026-11-10** (L, risco MÉDIA) · **C-04 2026-11-11 → 2026-11-16** (M) · **C-05a 2026-11-17 → 2026-11-18** (S) · **C-05b 2026-11-19 → 2026-11-21** (S, risco ALTA); arestas `[D]` **C-04→C-03** e **C-05a→C-03** (§12.3 linhas 492-493).
> **ADRs previstos**: **3** (§14) — (a) modelos de campo e validação; (b) versionamento de schema + herança entre tipos; (c) estratégia de índice GIN.
> **Mapa das 16 seções**: §1, §2, §5, §6, §7, §9 e §16 são **obrigatórias**; §3, §4, §8, §10–§15 recomendadas.
> **Base de verificação**: fatos medidos em **2026-10-26** por leitura/grep no repositório — cada afirmação de código traz comando e `arquivo:linha` (§3). O **resultado** vem do roadmap §9.2 (linhas 398-400); a **estrutura** (campos, validação, versionamento, índice) é **proposta** aqui e o que é decisão de arquitetura fica aberto aos 3 ADRs (§14).
> **Orçamento NFR-5 (declarado)**: este PRD tem **176 linhas**, acima das ≤120 do template — desvio assumido para caber três capacidades e 12 fatos com `arquivo:linha`; nenhuma seção passa de 19 linhas e nenhum fato é decorativo (cada um sustenta um RF, um risco ou uma pergunta de §14).

## 1. Problema [obrigatória]

O catálogo de metadados do Atlas ECM é raso e não é confiável. `MetadataFieldType` tem **quatro** tipos — TEXT, NUMBER, DATE, ENUM (`MetadataFieldType.java:3-8`); a definição do campo não tem default, regex, faixa, ordem, agrupamento nem flag de pesquisa (`V20260910002__create_metadata.sql:28-39`); e o servidor **não valida o valor** do metadado do documento — só confere se a chave obrigatória existe e se o JSON é bem formado (`MetadataDocumentTypeValidator.java:43-49`). Como não existe versão de schema nem herança entre tipos, **alterar os campos de um tipo muda em silêncio o significado de `metadata_json` já gravado**, sem registro de quais regras valiam. Quem preenche não é protegido de erro; quem procura não acha por metadado; quem audita não explica o dado antigo.

> ❓ Validação: a dor existe hoje e dói o bastante para justificar a mudança? (sim — catálogo de 4 tipos, validação só de presença e ausência de versão de schema, todos reprodutíveis por leitura: §3 fatos 1, 2, 3 e 5)

## 2. Objetivo [obrigatória]

Um admin de tenant define um tipo de documento com **formulário rico** — incluindo BOOLEAN, multi-valor, lookup para outro tipo, valor default, regex/faixa e ordem/agrupamento — e o **servidor recusa** o documento cujo metadado viola esse schema, dizendo **quais campos** falharam. Alterar o schema **nunca** reescreve nem invalida `metadata_json` de versões já existentes, e todo documento passa a ser **localizável por campo pesquisável**, com o filtro provado por plano de execução (`EXPLAIN`) usando o índice GIN — enquanto campo **não** pesquisável fica fora do filtro. Observável sem ler código: status e corpo da resposta de recusa, hash do JSONB antigo antes/depois, e o plano do filtro.

> ❓ Validação: o objetivo é mensurável e não é uma solução? (sim — mede recusa com lista de campos, imutabilidade do JSONB existente e uso de índice; não prescreve tabela, coluna nem algoritmo)

## 3. Contexto e evidências

Fatos medidos em **2026-10-26** por leitura e grep; nada foi inferido do roadmap.

| # | Fato | Evidência (`arquivo:linha`) |
|---|---|---|
| 1 | Tipos de campo são **4** (TEXT, NUMBER, DATE, ENUM): sem BOOLEAN, sem multi-valor, sem lookup | `backend/metadata/api/.../domain/MetadataFieldType.java:3-8` |
| 2 | `metadata_definition` tem apenas `field_key`, `label`, `field_type`, `is_required`, `options` — sem default, regex, min/max, ordem, grupo ou pesquisável | `backend/metadata/dbupdate/.../metadata/V20260910002__create_metadata.sql:28-39` |
| 3 | Sem versão de schema e sem herança: `document_type` tem `code,name,description,status,created_by`; `grep -rni 'schema_version\|parent_type_id' backend/metadata` ⇒ **0** | `V20260910002__create_metadata.sql:8-19` |
| 4 | Campo **não pode ser editado**: a API só expõe `addField`/`removeField`, sem `updateField` | `.../api/service/DocumentTypeService.java:27-29`; `.../controller/DocumentTypeController.java:182-211` |
| 5 | Validação do metadado ocorre no **write do documento** (upload e versão só-metadado): presença de chave obrigatória + JSON bem formado, nada além | `.../adapter/MetadataDocumentTypeValidator.java:43-49`; `DocumentServiceImpl.java:168`; `DocumentVersionServiceImpl.java:115` |
| 6 | O erro de metadado é **422**, não 406; validação de bean é **400**; nenhum handler do repo devolve 406 (`grep -rn 'NOT_ACCEPTABLE\|406' backend --include='*.java'` ⇒ 5 hits, todos comentário/teste de ACL) | `MetadataInvalidException.java:13-15`; `GlobalExceptionHandler.java:224-231`; `DocumentControllerIT.java:119-127` |
| 7 | `metadata_json` é JSONB **só** em `document_versions` e **nunca** é filtrado: `DocumentFilter` tem `q`, `status`, `documentTypeId` | `V20260910003__create_document.sql:57`; `document/api/.../DocumentFilter.java:7-9` |
| 8 | Índice GIN sobre JSONB já é padrão da casa (JSONB de `company`) | `backend/company/dbupdate/.../V20260903001__create_company.sql:39-40` |
| 9 | `TypeChanged` é publicado **só** no update do tipo e **não tem consumidor** (`grep -rn 'TypeChanged' backend --include='*.java'` ⇒ só declaração e publicação) | `DocumentTypeServiceImpl.java:135` |
| 10 | O IT de tipos é **mock-only** (`@MockitoBean DocumentTypeService`): não toca banco, migration nem JSONB | `bootstrap/.../it/metadata/DocumentTypeControllerIT.java:45-46` |
| 11 | Contrato UI×API divergente: o front lê `schema.fields` e envia `schema`; o back devolve `fields` e aceita só `code/name/description` (campos entram por endpoint próprio) | `DocumentFormModal.vue:57`; `TypeFormModal.vue:123`; `DocumentTypeResponseDTO.java:23` |
| 12 | `SchemaAlignmentTest` já cobre as entidades de metadata (coluna×migration) | `bootstrap/.../schema/SchemaAlignmentTest.java:98-99` |

## 4. Público e impacto

| Público | O que ganha |
|---|---|
| **Admin do tenant** (`COMPANY_ADMIN`, `TYPE_WRITE`) | define formulário rico, versiona o schema e herda campos sem recriar o tipo |
| **Usuário final** (quem sobe documento) | erro de metadado aponta **o campo**, não um `METADATA_INVALID` genérico |
| **Operação / compliance** | acha documento por metadado pesquisável e explica o dado antigo pela versão de schema em vigor quando foi gravado |
| **TI / integração** | contrato de metadado estável, versionado e com filtro indexado |

Impacto negativo explícito: a mudança **não** conserta documento antigo — o que foi gravado sob schema anterior permanece como está e pode não casar com as regras novas (§6, §11).

## 5. Métricas de sucesso [obrigatória]

| Métrica | Como medir | Meta |
|---|---|---|
| Tipos ricos aceitos e recusados corretamente | novo `it/metadata/MetadataFieldTypeIT` (BOOLEAN, multi-valor, lookup, default, regex/min-max, ordem/agrupamento, flag pesquisável) sob `mvn clean install` | 100% dos casos do IT verdes |
| Metadado inválido recusado com os campos | novo `it/metadata/MetadataValidationIT` — obrigatório ausente ⇒ recusa com **lista de campos** (**406**, decidido no §16) | 1 recusa por campo faltante; nenhum campo silencioso |
| Schema novo não corrompe dado antigo | novo `it/metadata/MetadataSchemaVersionIT` — hash do `metadata_json` da versão N medido antes e depois da mudança de schema | 0 byte alterado |
| Herança e override funcionam | novo `it/metadata/MetadataInheritanceIT` (herdado, sobrescrito, removido) | 100% |
| Filtro por metadado usa o índice | novo `it/metadata/MetadataIndexPlanIT` — `EXPLAIN` do filtro | plano contém o índice GIN; campo não pesquisável fora do filtro |
| Gate coluna×migration | `SchemaAlignmentTest` (Surefire, dentro de `mvn clean install`) | verde para toda coluna nova |
| Saúde da suíte | `mvn clean install` (`harness.config.json` `commands.suiteFull`) | 0 falhas / 0 erros / 0 skips |

> ❓ Validação: ao menos uma métrica tem a coluna "como medir" preenchida? (sim — as sete)

## 6. Escopo [obrigatória]

- **C-03 — núcleo de tipos e validação (2026-10-29 → 2026-11-10).** O catálogo passa a descrever o campo completo: tipo (incluindo **BOOLEAN** e **multi-valor**), **lookup** para outro tipo, **default**, **regex**/**faixa min-max**, **ordem** e **agrupamento** de formulário, e **flag pesquisável**. O servidor valida o **valor** do metadado, não só a presença da chave, e a recusa nomeia os campos. Editar campo passa a existir (hoje não existe — fato 4).
- **C-04 — schema versionado + herança (2026-11-11 → 2026-11-16).** O tipo tem **versão de schema** explícita; alterar o schema cria versão nova e **não** toca `metadata_json` de versão de documento alguma. Um tipo pode **herdar** campos de outro com **override explícito** da mesma `field_key`.
- **C-05 — índice de metadado (2026-11-17 → 2026-11-18).** Migration com índice **GIN** para o filtro por metadado; a **flag pesquisável** decide se o campo pode entrar no filtro; o IT prova o plano e prova que campo não pesquisável fica fora.
- **Decisão de produto 1 — onde a validação acontece.** No **write do documento**: criação e nova versão, inclusive versão só-metadado — os dois caminhos que já chamam o validador (fato 5). **Não** no read e **não** retroativamente. Na definição do campo o que se valida é o **schema** (a regra), não o valor; isso já existe (`MetadataSchemaValidator.java:34-53`) e continua.
- **Decisão de produto 2 — documento existente quando o schema muda.** A versão antiga é **imutável**: não é revalidada, não é reescrita, não é bloqueada na leitura; é lida com os valores que tem. A versão de schema vigente na gravação é **registrada**, para a leitura ser explicável (§14, ADR b).
- **Decisão de produto 3 — obrigatório × default em campo novo.** Campo novo nasce **opcional** (`required=false`); torná-lo obrigatório é ato deliberado do admin e vale para versões gravadas **depois** da mudança — documento anterior não passa a estar inválido. O **default** só preenche o que o usuário não enviou para campo que já pertencia ao schema em vigor (§14 Q-04 decide se o servidor materializa o default no JSONB ou apenas pré-preenche a UI).

> ❓ Validação: o escopo é fechado o bastante para caber em um ADR? (sim — três ADRs em §14: campos/validação, versionamento+herança, índice GIN)

## 7. NÃO entra [obrigatória]

- **Busca full-text** (conteúdo, ranking, facetas) — é **C-13**, onda 3; aqui só existe filtro por metadado pesquisável.
- **Taxonomia** (categorias, hierarquia de assuntos, tags) — **C-12**, onda 3.
- **Versionamento MAJOR/MINOR de documento** — **C-06**; este PRD versiona o **schema do tipo**, não a versão do documento.
- **Reescrever, migrar ou revalidar `metadata_json` de versões existentes** — proibido pela decisão de produto 2.
- **Denormalizar metadado em `documents`** — `DOCUMENT ≠ VERSION ≠ CONTENT` fica intacto; se o ADR (c) quiser coluna derivada, ele diz o preço.
- **Motor de busca externo (Solr/Elastic)** — fora desta onda; o índice é PostgreSQL.
- **Captura/OCR/preview** (onda 4) e **UI nova além do formulário de tipo e do formulário de documento** — sem tela separada de administração de schema.
- **Alterar L1/L2 ou o catálogo de permissões** — `TYPE_READ`, `TYPE_WRITE`, `TYPE_DELETE`, `TYPE_BLOCK` seguem como estão.
- **Tocar datas, esforços, confiança ou ordem de ondas do roadmap** — nenhuma janela é alterada.

> ❓ Validação: o que não entra está declarado, não inferido? (sim — nove exclusões nomeadas)

## 8. Riscos e mitigação

| # | Risco | Mitigação |
|---|---|---|
| R1 | Schema novo "quebrar" documento antigo na leitura | Validação só no write; versão de schema registrada; `MetadataSchemaVersionIT` mede o hash antes/depois |
| R2 | GIN na coluna errada: o metadado vive em `document_versions` (sem `company_id`), o tenant vive em `documents` (fato 7) | ADR (c) fixa coluna alvo, operador e corte por tenant; `MetadataIndexPlanIT` prova no plano |
| R3 | `EXPLAIN` prefere seq scan em tabela pequena e o IT vira loteria | Fixture com volume declarado no IT; o critério só fecha com plano observado, nunca "passou porque a tabela era minúscula" |
| R4 | Contrato UI×API divergente (fato 11) faz o formulário rico parecer pronto sem estar | O IT de tipo passa a exercitar o **contrato real** (verbo + payload do form); Q-02 nomeia o IT mock-only |
| R5 | Status do erro divergente (roadmap 406 × código 422/400 — fato 6) gera retrabalho de IT e de handler | **Decidido: 406** (§16, 2026-10-26). O `422` de `MetadataInvalidException` e a expectativa de `DocumentControllerIT:119-127` mudam no ciclo de C-03 |
| R6 | Herança vira grafo com ciclo e profundidade ilimitada | ADR (b) fixa profundidade e recusa de ciclo; `MetadataInheritanceIT` cobre o negativo |

## 9. Requisitos funcionais [obrigatória]

- **RF-01 (C-03)** — O tipo aceita campo dos tipos declarados, incluindo **BOOLEAN** e **multi-valor**; valor de tipo diferente do declarado é recusado. Prova: `MetadataFieldTypeIT`.
- **RF-02 (C-03)** — Campo **lookup** referencia outro tipo do **mesmo tenant**; referência a tipo inexistente ou de outro tenant é recusada como inexistente (404 anti-oracle). Prova: `MetadataFieldTypeIT` + caso negativo.
- **RF-03 (C-03)** — **Default**, **regex** e **faixa min-max** são validados no servidor: valor fora da regra é recusado apontando o campo. Prova: `MetadataValidationIT`.
- **RF-04 (C-03)** — **Ordem** e **agrupamento** declarados no schema são devolvidos na ordem declarada e alimentam o formulário. Prova: `MetadataFieldTypeIT` + UI.
- **RF-05 (C-03)** — **Flag pesquisável** existe por campo, default **false**. Prova: `MetadataFieldTypeIT`.
- **RF-06 (C-03)** — Obrigatório ausente ⇒ recusa com a **lista dos campos** faltantes (**406**, decidido no §16 em 2026-10-26). Prova: `MetadataValidationIT`.
- **RF-07 (C-04)** — Alterar o schema de um tipo **não** altera `metadata_json` de nenhuma versão existente. Prova: `MetadataSchemaVersionIT`.
- **RF-08 (C-04)** — Herança entre tipos entrega os campos herdados no schema efetivo; **override** da mesma `field_key` no filho vence e é explícito. Prova: `MetadataInheritanceIT`.
- **RF-09 (C-04)** — `SchemaAlignmentTest` verde para toda coluna nova; migrations com `ddl-auto=none` preservado. Prova: o próprio gate.
- **RF-10 (C-05)** — Filtro por campo **pesquisável** usa o índice GIN. Prova: `MetadataIndexPlanIT` (`EXPLAIN`).
- **RF-11 (C-05)** — Campo **não** pesquisável não entra no filtro. Prova: `MetadataIndexPlanIT`, caso negativo.
- **RF-12 (C-03/C-04)** — O IT de tipo existente continua verde **e** passa a exercitar o contrato real (não mock-only), sem regredir `DocumentTypeSecurityIT`. Prova: `DocumentTypeControllerIT` revisado.

> ❓ Validação: cada requisito é verificável por um teste? (sim — RF-01…RF-12 nomeiam o IT ou o gate)

## 10. Histórias de usuário

- Dado um admin de tenant com `TYPE_WRITE`, Quando ele cria um tipo com campo BOOLEAN, multi-valor, default e regex, Então o schema é aceito e devolvido na ordem e no agrupamento declarados.
- Dado um tipo com campo obrigatório, Quando o usuário sobe documento sem preenchê-lo, Então a resposta recusa e lista exatamente os campos faltantes.
- Dado um documento já gravado com três campos, Quando o admin acrescenta um quarto campo obrigatório, Então a versão antiga continua legível e com o mesmo `metadata_json` de antes.
- Dado um tipo filho que herda de outro, Quando o filho redefine a mesma `field_key`, Então o valor do filho prevalece e o herdado não aparece duplicado.
- Dado um campo marcado como pesquisável, Quando o usuário filtra documentos por esse campo, Então o resultado usa o índice e o campo não pesquisável é recusado no filtro.

## 11. UX / experiência

O editor de tipos (`TypeFormModal.vue`) já tem campo com tipo e obrigatoriedade, e o formulário de documento (`DocumentFormModal.vue:57`) já monta campos a partir do schema — os dois **existem** e o contrato com a API **não fecha** (fato 11: o front usa `schema.fields`, o back devolve `fields`). Esta onda reconcilia o contrato e acrescenta ao editor: tipo rico, multi-valor, lookup, default, regex/faixa, ordem (arrastar), agrupamento em abas e toggle "pesquisável"; e ao formulário de documento: abas por grupo, pré-visualização dos valores e erro **por campo** em vez de um alerta único. Estados obrigatórios: loading (`Skeleton`), vazio, erro por campo e erro de submit; i18n total `pt-BR`/`en-US`; nenhum literal em template, placeholder, `aria-label` ou tooltip.

## 12. Dependências

- **C-03 antes de C-04 e de C-05** — arestas `[D]` do roadmap §12.3 (linhas 492-493): sem tipo e validação definidos não há schema a versionar nem campo a indexar. Nenhuma das três depende de C-06, C-12 ou C-13.
- **Gate de execução**: `mvn clean install` (`harness.config.json` `commands.suiteFull`), que **exige Docker** (Testcontainers PostgreSQL 16) e **JDK 21** (enforcer do reactor). Os ITs novos vão em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/` — hoje com **1** arquivo (`DocumentTypeControllerIT`).
- **Rito**: nenhum `ADRs/**` nasce antes do §16 deste PRD estar preenchido (INV-3 do checker). `RESEARCH.md` e `ADR-INDEX.md` vêm **depois** da aprovação.

## 13. Segurança

- **Isolamento por tenant**: `metadata_definition` **não tem** `company_id` (só `document_type_id`, `V20260910002__create_metadata.sql:28-39`) e `document_versions` também não (`V20260910003__create_document.sql:47-60`) — o corte é por join em `document_type.company_id` e `documents.company_id`. Coluna e índice novos **não podem** enfraquecer isso: o filtro resolve o tenant em `documents.company_id` **antes** de qualquer `jsonb` (§14 Q-03).
- **Autorização**: `@HasPermission` já cobre o catálogo (`DocumentTypeController.java:71,88,105,118,155,170,183,202`); a flag pesquisável **não** é permissão e não altera L1 nem L2.
- **Validação server-side é a única que conta**; o formulário é UX. Regex e faixa são **dados do schema** aplicados pelo servidor — nunca `eval` nem expressão executável — e `field_key` segue normalizado por allowlist `^[A-Z0-9_]{2,80}$` (`FieldKey.java:16`), o que impede injeção no caminho do filtro.
- **Anti-oracle**: lookup e tipo de outro tenant respondem como inexistente (404), nunca 403.
- **PII**: metadado pode conter dado pessoal; o índice não amplia o que a ACL de nó já permite ler, e valor de metadado não vai para log.

## 14. Perguntas abertas

**Contradições medidas — declaradas, não resolvidas em silêncio:**

- **Q-01 (contradição de status) — RESOLVIDA no §16 em 2026-10-26: 406.** — o roadmap exige **406** para metadado inválido (`atlas-ecm-beta/PRD.md:398` e `:427`), mas o código devolve **422** (`MetadataInvalidException.java:14`, com IT verde em `DocumentControllerIT.java:119-127`), a validação de bean devolve **400** (`GlobalExceptionHandler.java:224-231`) e **nenhum** handler do repo devolve 406. Opções: (i) mudar código e IT para 406 — toca handler global, IT verde e a prosa de `.agents/rules/**`; (ii) manter 422 e **emendar o critério C-03 do roadmap**, o que exige o dono do roadmap. Custo (i) maior em retrabalho. **Decisão do owner (2026-10-26): opção (i) — 406**, com as consequências registradas no §16.
- **Q-02 (contradição de critério)** — C-04 exige "`MetadataControllerIT` (existente) verde" (`:399`), mas **não existe** classe com esse nome: o equivalente é `DocumentTypeControllerIT`, que é **mock-only** (`@MockitoBean`, `:45-46`) e não toca banco. Opções: renomear/reescrever para bater no banco real, ou emendar o critério.
- **Q-03 (lacuna de consumidor do índice)** — C-05 exige provar "ausência do campo fora do filtro em campo não pesquisável" (`:400`), mas **não existe filtro por metadado**: `DocumentFilter` só tem `q/status/documentTypeId` (`DocumentFilter.java:7-9`) e a busca é C-13, onda 3. Proposta: filtro mínimo em `/internal/documents/filter` com pares `chave=valor` restritos a campos pesquisáveis do tipo; o contrato é do ADR (c). Sem consumidor, o índice não tem como ser provado.

> **Errata 2026-10-27 — as duas perguntas acima foram decididas, e fora deste PRD.**
> **Q-02** resolvida pelo **ADR-003** (o `DocumentTypeControllerIT` mock-only é reescrito para bater em
> banco real; a citação do critério de C-04 é emendada). **Q-03** resolvida pelo **ADR-003 C4** (filtro
> mínimo `chave=valor` com allowlist `searchable`) e pela **escalação `ESC-C05-JANELA`**, decidida pelo
> owner no mesmo dia: **C-05 fatia em C-05a** (índice + prova de plano) e **C-05b** (filtro +
> anti-oracle). As janelas ficam em `FU-ROADMAP-13`. O corpo de `§14` foi preservado como registro do
> estado em 2026-10-26; as siglas `Q-02`/`Q-03` **não** são as mesmas usadas pela SPEC de C-03, que
> renomeou as suas para `Q-06`/`Q-07` justamente por causa desta colisão.

**Aberto para os 3 ADRs:**

- **ADR (a) — modelos de campo e validação.** Lista fechada de tipos (BOOLEAN entra; multi-valor é array no JSONB ou chave repetida?); representação e validação do lookup; onde vivem default/regex/faixa (colunas × documento de schema); forma do erro (`{field, reason}`?); se o default é **materializado** no `metadata_json` pelo servidor ou só pré-preenche a UI (§6, decisão 3); se obrigatório pode ser ligado quando já existem documentos do tipo (bloquear × avisar).
- **ADR (b) — versionamento de schema + herança.** Onde mora a versão (coluna em `document_type` + histórico × *stamp* no `metadata_json` da versão); o que a versão antiga referencia; semântica da herança (parent único? profundidade? ciclo? override por `field_key`?); o que acontece com campo **removido** (some da UI? continua no JSONB? o filtro ignora?).
- **ADR (c) — estratégia de índice GIN.** Coluna alvo (`document_versions.metadata_json` × derivada em `documents`); operador (`jsonb_ops` × `jsonb_path_ops`); corte por tenant sem `company_id` na tabela indexada; semântica "versão corrente" (`documents.current_version_id`); e como a flag pesquisável é imposta **antes** de montar a query.

**Fechado por este PRD (não reabrir sem novo veredito):** validação só no write; versão antiga imutável; campo novo nasce opcional.

## 15. PICCO (prompt da demanda)

<task>Entregar C-03, C-04 e C-05 da onda 1: catálogo de metadados rico (BOOLEAN, multi-valor, lookup, default, regex/min-max, ordem/agrupamento, flag pesquisável) com validação de valor no servidor; schema versionado com herança entre tipos e override explícito; e índice GIN com filtro provado por EXPLAIN — sem nunca reescrever metadata_json de versões existentes.</task>
<context>Atlas ECM, onda 1 do roadmap `.spec/prd/atlas-ecm-beta/PRD.md` (§9.2 linhas 398-400; §12.2 linha 465; arestas `[D]` C-04→C-03 e C-05→C-03). Módulo `backend/metadata/**` (34 arquivos `.java` em `src/main`): `MetadataFieldType` com 4 tipos (`:3-8`), `metadata_definition` só com key/label/type/required/options (`V20260910002:28-39`), sem versão de schema nem herança, sem endpoint de edição de campo (`DocumentTypeService.java:27-29`). Validação de metadado hoje no write do documento e só por presença de chave (`MetadataDocumentTypeValidator.java:43-49`; `DocumentServiceImpl.java:168`; `DocumentVersionServiceImpl.java:115`). `metadata_json` é JSONB em `document_versions` (`V20260910003:57`) e nunca é filtrado (`DocumentFilter.java:7-9`). Precedente de GIN em `V20260903001:39-40`. Gate `SchemaAlignmentTest` já cobre as entidades de metadata (`:98-99`). Front: `TypeFormModal.vue:123` envia `schema`, `DocumentFormModal.vue:57` lê `schema.fields`, o back devolve `fields` (`DocumentTypeResponseDTO.java:23`).</context>

## 16. Aprovação [obrigatória]

- **Veredito**: aprovado
- **Data**: 2026-10-26
- **Portão**: P0→P1 do PRD de domínio (portão próprio, não herdado do roadmap de programa)

**Estado**: **aprovado** pelo owner em **2026-10-26**, no portão próprio deste PRD. A aprovação **não** herda nem estende o veredito do roadmap de programa (`atlas-ecm-beta`), e **não** aprova nenhum outro PRD de domínio.

**Decisão registrada neste portão — Q-01 = 406.** Metadado obrigatório ausente responde **406** com a lista de campos, alinhando o código à `.agents/rules/security-standard.md` §3.1.9 e ao critério de pronto de C-03 do roadmap. Consequências aceitas, registradas aqui para não virarem surpresa na implementação:
1. `MetadataInvalidException` (`backend/document/api/.../exception/MetadataInvalidException.java:14`) sai de `422` para `406`.
2. `DocumentControllerIT:119-127` tem a expectativa **atualizada** de 422 para 406 — é mudança de expectativa declarada, não teste afrouxado.
3. O `422` deixa de ser a resposta de validação de metadado; permanece onde já é semântica de domínio e não colide com a régua.
4. A nota `"never 406"` de `backend/security/impl/.../web/advice/GlobalExceptionHandler.java:100` é **de escopo ACL** e não é afetada — a decisão vale para validação de metadado de documento.

**Q-02 e Q-03 permanecem abertas** e são resolvidas pelos ADRs (b/c) ou por emenda de critério, nunca em silêncio: Q-02 (`MetadataControllerIT` inexistente — o equivalente é mock-only) e Q-03 (critério de C-05 pressupõe um filtro por metadado que ainda não existe).

> ❓ Validação: o owner aprovou (veredito + data) antes de qualquer ADR? (sim — aprovado em 2026-10-26; nenhum `ADRs/**` existe, e nenhum nasce antes deste bloco)
