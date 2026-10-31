# REVIEW — Batch 2 · `metadata-rich-fields` (C-03)

> **Ciclo**: `.spec/backend/metadata-rich-fields/` · **Onda**: C-03 · **Batch**: 2 (`BE-06`..`BE-10`, F2)
> **Autor do código**: `developer-engineer` · **Revisor**: `code-reviewer` (somente leitura — nenhum arquivo de código tocado)
> **Data**: 2026-10-28 · **Base**: `git diff` + untracked da árvore de trabalho sobre `master@0c46c2f`

---

## 1. Veredito

**APROVADO COM RESSALVAS** — **0 🔴**, **5 🟠**, **7 🟢**.

O batch entrega o que `BE-06`..`BE-10` pedem, no lugar certo e com os literais congelados: os **7** motivos e a precedência de `SPEC.md:512-516` estão em cadeia na ordem exata; `matches()` (não `find()`); a ordem de saída é derivada de `(ordinal, field_key)` e **provada contra a iteração do `Map`**; `CodedException` tem 3 implementações (a 4ª é da F3), zero import de domínio; `MetadataLookupUnavailableException` **não** implementa a interface e **não** tem `code`; `LookupTargetInUseException` **não** estende `TypeInUseException` (`documentCount` = 0 ocorrências). As 4 exceções batem linha por linha com `SPEC.md:707-713` e com o par 422/409 do `ADENO-01` §2.

As ressalvas **não são de forma**: três são **comportamento** (`required` + lista vazia aceito; `1e999` derrubando o validador com `NumberFormatException`; camada 4 sem prova de rejeição) e duas são **cobertura/declaração da guarda** (sonda cega a `\d`/`[0-9]`; inversão de sentido na prosa de falsos positivos).

**As duas pendências declaradas pelo autor: ambas aceitáveis** — ver §3 e §4. Nada a devolver por bloqueio.

---

## 2. Método (o que foi reexecutado, não apenas lido)

| Prova | Comando / artefato | Resultado |
|---|---|---|
| Suíte do módulo | `JAVA_HOME=…/21.0.8-zulu ./mvnw test -pl metadata/api -am` | `Tests run: 74, Failures: 0, Errors: 0` → **BUILD SUCCESS** (18 anteriores + **56** novos: 9 + 28 + 19) |
| Contagem do batch | 1215 − 1159 = **56**; `MetadataDefinitionTest` 9 + `MetadataValueValidatorTest` 28 + `MetadataRegexGuardTest` 19 | **56** ✅ (bate com o declarado) |
| Estabilidade da guarda | `-Dtest=MetadataRegexGuardTest` × 5 execuções | 19/19 verde em todas |
| **Custo a frio × aquecido** (pendência a) | 16 JVMs novos por variante, cópia do arquivo real (`/tmp/opencode/gbench`, `ColdGuard` = mesma classe **sem** o `static`) | cold `reject(".*.*.*=")` = **36,5–48,7 ms** (73–97% do orçamento) · warm: init **78,5–107,9 ms**, `reject` = **6,8–9,5 ms** · 0/24 recusas a frio nesta máquina |
| Custo de init isolado | idem | `static` ≈ **80–108 ms** (4 iterações × 6 entradas, incl. `OVERLAP_CHAIN`) |
| Denylist — 30 padrões | `Structural.java` / `Fp.java` sobre a classe real | tabela em §6 |
| Camada 4 pela porta pública | `Probe2.java` | `.*.*.*.*=` ⇒ `true` (**139 ms**), `.*.*.*.*.*=` ⇒ `true` (50 ms), `a*a*a*a*a*b` ⇒ `true` (50 ms) ⇒ **a sonda rejeita de verdade** — e nenhum teste prova isso (F-3) |
| Comportamento do validador (3 casos) | `Req.java` contra `metadata/api/target/classes` | `required+[]` ⇒ **`[]`** · `required+null` ⇒ `REQUIRED_MISSING` · `NUMBER` com `min:"10"` e valor 3 ⇒ **`[]`** · `NUMBER` `Infinity` com `min` ⇒ **`NumberFormatException`** |
| Jackson `1e999` | `jackson-databind` 2.x do `~/.m2` | `readValue("{\"V\":1e999}")` ⇒ `Double` **`Infinity`** ⇒ `BigDecimal("Infinity")` **explode** |
| Escopo | `git status --short` | **2** modificados (`MetadataDefinition`, `MetadataFieldType`) + os **10** novos + **1** arquivo de harness. **Nenhum** arquivo fora de `metadata/api` / `commons/api` / `.spec/**/harness/` ✅ |

**Não reexecutado**: a suíte completa de 2053 (Failsafe/Testcontainers). O batch não toca `impl`/`web`/`bootstrap`; a evidência `BATCH-2-suite-after.txt` registra `1215 + 838` com `0/0/0` e as 20 linhas de `Tests run` batem com a soma por módulo. Contraprova é consistência, não cobertura — declarado.

---

## 3. Pendência (a) — aquecimento estático em `MetadataRegexGuard`

**VEREDITO: ACEITAR COM NOTA.** Não é mascaramento; é calibração de instrumento **medida**, e a nota é obrigatória.

Fatos medidos por mim (não herdados do relatório do autor):

| Medida | Valor |
|---|---|
| `reject(".*.*.*=")` em JVM nova, **sem** aquecimento (`MetadataRegexGuard.java:50-52` removido na cópia) | **36,5–48,7 ms** em 24 execuções ⇒ 73–97% do orçamento de `PROBE_DEADLINE_MS = 50` (`:25`) |
| `static { warmUp(); }` (`:50-52`), isolado | **78,5–107,9 ms**, uma vez por JVM |
| `reject(".*.*.*=")` **depois** do init | **6,8–9,5 ms** ⇒ 14–19% do orçamento |
| Recusas a frio nesta máquina | **0/24** — não reproduzi os "40% (2/5)" do autor; o que reproduzi é a **margem** (48,7/50 = 97%), que é a mesma coisa vista por outro ângulo |

**Por que aceito.** (i) O `50 ms` é sobre a **sonda**, não sobre o `reject`, e a decisão que ele governa aqui — **aceitar** o residual congelado `.*.*.*=` (`SPEC.md:754-759`, teste `MetadataRegexGuardTest.java:104-108`) — é a que fica na fronteira. Sem o aquecimento, o veredito dessa entrada passararia a depender da velocidade da máquina, e um `422` legítimo viraria `500`-de-produto (o admin perde o campo). O aquecimento **protege** um critério que o produto sustenta; não esconde um que ele não sustenta. (ii) O efeito é real e não é "só class loading": aquecer com **1** pattern trivial deixa o residual em **35–42 ms** (`warm0`, medido) — ou seja, o que derruba 40→7 ms é o JIT dos laços internos do motor (`Pattern`), exatamente como o javadoc `:57-61` afirma. (iii) ~80–108 ms, **uma vez por JVM**, pagos no primeiro `reject` (thread de request, no write da definição, admin-only) — não no boot e não por requisição: aceitável.

**A nota (3 exigências, todas de prosa/estrutura — nenhuma muda o veredito):**

1. **Declarar o aquecimento na SPEC.** Ele é *load-bearing* e **não pode ser provado pela suíte**: `SPEC.md:950` proíbe asserção de tempo de parede, e o DoD de `BE-09` (`TASKS.md:530`) repete a proibição. Logo, o único registro possível é prosa — hoje ele existe só no javadoc (`:57-61`). Sem uma linha em `SPEC.md:724-759`/`R-12` (`:1074-1076`), o próximo que ler "static block sem efeito observável" apaga e o residual vira flaky.
2. **Trocar o `static` block por init idempotente** (`AtomicBoolean` + `ensureWarmed()` na entrada de `reject`), ou declarar o risco: um `Throwable` no `static` vira `ExceptionInInitializerError` e **inutiliza a classe para sempre** (`NoClassDefFoundError` em todo uso posterior) — o que transformaria todo write com `regex` em `500` até restart. `Long.MAX_VALUE` (`:66`) já elimina a causa óbvia; a estrutura atual mantém as demais abertas.
3. **Corrigir `:15`** ("deadline de `50` ms **por entrada**") — o implementado é **um** deadline para as 6 entradas (`:89`). Ver F-7.

**Alternativa sem aquecimento — e o custo dela** (registro para o dono do produto, não como pedido): rejeitar **estruturalmente** a cadeia de quantificadores de nível superior (4º gatilho em `structuralReject`) elimina o residual inteiro e torna a sonda dispensável para ele; custo: muda `SPEC.md:732-736` (regra congelada, nível ADR), rejeitaria `a*a*` e similares, e transformaria o teste `whenChainOfTopLevelQuantifiers_thenGuardAccepts_documentedResidual` (`:104-108`) em seu oposto. É decisão de ADR, não de batch.

---

## 4. Pendência (b) — teste de tempo de parede removido

**VEREDITO: OK.** A remoção está **correta** e é, ela própria, exigida pelo contrato:

- `SPEC.md:950` (RNF-MR-01, linha "Wall-clock"): *"**p95 não é critério** (flaky em CI). **Nenhuma asserção de tempo de parede entra na suíte**."*
- `TASKS.md:530` (DoD de `BE-09`): *"Nenhum `Thread.sleep`; deadline único de 50 ms na sonda (**sem asserção de tempo de parede fora dela**)."*
- Backlog: `BE-09-m1` (`TASKS.md:510`) e `SPEC.md:999` listam as provas exigidas — 200/201, `PatternSyntaxException`, as 5 formas, 1 sonda por forma **pinada**, e o residual aceito. Um assert de wall-clock **não** está em nenhuma lista. **Não era teste do backlog.**

**O que fica sem prova (→ F-3):** a camada 4 é a **única** camada dinâmica e **nenhum teste prova que ela rejeita**. `whenProbeDeadlineExpired_thenAbortsProbe` (`MetadataRegexGuardTest.java:129-136`) chama `probe()` com um deadline **já vencido** — prova que o `CharSequence` lança, não que `reject()` decide por ela. Medido: `reject(".*.*.*.*=")` ⇒ `true` em 139 ms, e o teste `whenChainOfTopLevelQuantifiers…` (`:104-108`) pina só o caso de **3** estrelas (aceito). Um único caso de 4 estrelas fecha o furo **sem wall-clock** (assere `reject == true`, não duração) e é estável: `.*.*.*.*=` custa ~n⁴/24 e não termina abaixo de 50 ms em máquina plausível (medido 139 ms com o deadline já quente).

---

## 5. Questão 1 — as 2 pendências

Respondida em §3 (a) e §4 (b). Resumo: **(a) aceitar com nota** (3 exigências de prosa/estrutura) · **(b) ok** (remoção conforme SPEC+DoD), com a lacuna de prova registrada como F-3.

---

## 6. Questão 2 — 7 motivos, precedência, `matches()`

- **São 7 e só 7.** `MetadataViolationReason.java:3-11` — enum próprio, 7 literais, sem 8º. `grep` confirma; `FieldViolation` (`:7`) é record com **exatamente** `campo`/`motivo` (ADR §3.5, `ADR.md:255-260`).
- **Precedência na ordem congelada.** `MetadataValueValidator.java:66-96` executa `REQUIRED_MISSING` (`:66-68`) → `SHAPE_INVALID` (`:70-78`) → `TYPE_MISMATCH` (`:81-83`) → `LOOKUP_NOT_FOUND` (`:84-86`) → `REGEX_MISMATCH` (`:87-89`) → `BELOW_MIN` (`:90-92`) → `ABOVE_MAX` (`:93-95`), idêntica a `SPEC.md:513-514` e `ADR.md:266-268`. `≤1 violação por campo` é estrutural (retorna o primeiro motivo).
- **`matches()` e não `find()`:** `:147` `pattern.matcher(text).matches()`. `grep '\.find('` no validador ⇒ **0**.
- **Ordem da lista** `(ordinal, field_key)`: `:53-58`, com `nullsFirst` no desempate.

---

## 7. Questão 3 — `valueRules` null→`{}` no domínio

- **Getter normaliza, setter não** — exatamente `BE-07-m3` (`TASKS.md:442`): `MetadataDefinition.java:120-124` (`if (valueRules == null) return Map.of();`) × `:127-129` (setter cru). Default do campo é `null` e é o getter que garante `{}`.
- **Nenhum ponto devolve `null` ainda.** Único consumidor hoje é o validador (`MetadataValueValidator.java:141,166,171`) e ele passa pelo getter. O `setValueRules(null)` de um mapper futuro também é absorvido. `MetadataDefinitionTest.java:31-39` cobre o failure mode.
- **Efeito colateral declarado (🟢, não defeito):** `Map.of()` é imutável — quem chamar `getValueRules().put(...)` recebe `UnsupportedOperationException`. Nenhum chamador faz isso hoje; vale a linha no javadoc do getter para o próximo.
- **A entidade não normaliza** (`MetadataDefinitionEntity.java:154-156` devolve o campo) — coerente: a normalização é do domínio, e a coluna é `NOT NULL` com `DEFAULT '{}'`.

---

## 8. Questão 4 — `CodedException` e as 4 exceções

| Item | Exigido | Código | Veredito |
|---|---|---|---|
| Forma | `String code()` + `default Map<String,Object> extraBody() { return Map.of(); }` (`SPEC.md:684-690`) | `CodedException.java:12-19` | ✅ idêntico |
| Import de domínio | **zero** (`BE-06-m2`) | só `java.util.Map` (`:3`) | ✅ |
| Implementações | **3** neste batch (`SPEC.md:700-703`: a 4ª, `MetadataInvalidException`, é `document/api` = F3) | `grep 'implements CodedException'` ⇒ **3** (`FieldKeyImmutable`, `FieldImmutable`, `LookupTargetInUse`) | ✅ |
| `FieldKeyImmutable` | `("FIELD_KEY_IMMUTABLE", 422)` | `:19`, `:24` | ✅ (par do `ADENO-01` §2, linha 1) |
| `FieldImmutable` | `("FIELD_IMMUTABLE", 409)` | `:19`, `:24` | ✅ (`ADENO-01` §2, linhas 2-4) |
| `LookupTargetInUse` | `("LOOKUP_TARGET_IN_USE", 409)`, **sem** `documentCount` | `:21`, `:26`; `documentCount` ⇒ **0** ocorrências; **não** estende `TypeInUseException` (`:15`) | ✅ (`SPEC.md:711`, `:653-657`) |
| `MetadataLookupUnavailable` | `("Service temporarily unavailable", 503)`, **não** implementa `CodedException` | `:15-22` | ✅ (`S-6`, `SPEC.md:713-719`) |
| Anti-eco | nenhuma mensagem concatena valor/chave/id | as 4 mensagens são literais | ✅ |

**Um detalhe que herda risco (não é deste batch):** `CodedException` não define `status`; quem resolve o status é o `HttpStatus` do `BaseException` (`BaseException.java:7-42`) — coerente com `SPEC.md:703` ("`resolveStatus` **não muda**"). O ramo do handler é `BE-26`; aqui só nasce o tipo.

---

## 9. Questão 5 — denylist estrutural (medido, 30 padrões)

**Recusa (esperado ✅):** `(a+)+$` · `(a|aa)*` · `(a?)+$` · `(a{2})+$` · `(\d*)*` · `(a?){25}a{25}` · `(?<nome>a+)+` · `(?:a+)+` · `(?:a+)*` · `(?:(a+))*` — os 4 da pergunta, +1 (`(\d*)*`) e +1 (`(a?){25}a{25}`) da tabela `SPEC.md:739-740`, e os prefixos `(?:` e `(?<nome>` (`TASKS.md:512`, `:738`).

**Pula corretamente (aceita ✅):** `(\+)+` · `[+]` · `[(]+` (escape e char-class, `:107-114`, `:148-151`) · `(?=.*[A-Z])(?=.*[0-9]).{8,}` (lookahead: `skipGroupPrefix` `:164-183` trata `?:` `?=` `?!` `?>`) · `(?<=a{2})b` · `(a.b)+` · `^[\w.+-]+@[\w-]+\.[\w.]+$` · `^\d{4}-\d{2}-\d{2}$` · `^[0-9]{11}$`.

**Formas catastróficas conhecidas que ficam de fora — lista completa e declarada:**

| # | Forma | Estado | Medida |
|---|---|---|---|
| 1 | Cadeia de quantificadores de nível superior sobre alfabeto das sondas (`.*.*.*=`) | **declarada** (`SPEC.md:754-759`, `:108`, teste `:104-108`) | aceita; 3 estrelas; **4 estrelas já é recusada pela sonda** (139 ms) |
| 2 | Mesma cadeia, **alfabeto que as sondas não cobrem**: `\d*\d*\d*=` · `[0-9]*[0-9]*[0-9]*=` · `\d*\d*\d*\d*=` | **NÃO declarada** → **F-4** | aceitas em **0,07–0,16 ms**; custo real no upload (200 chars): **16–24 ms**, cúbico no tamanho do valor |
| 3 | Backreference dentro de grupo quantificado (`(a)\1+`) | **declarada** (`SPEC.md:743`) | aceita (0 ocorrências de falha medida) |
| 4 | Quantificador sobre quantificador (`a**`, `a+?+`) | **declarada** (`SPEC.md:742`) | recusada pela **compilação** (`:79-84`) — `MetadataRegexGuardTest.java:97-102` ✅ |
| 5 | Falsos positivos (padrões **seguros** recusados) | **mal declarada** → **F-5** | `^\d+(\.\d+)?$`, `^(\d{1,3}\.){3}\d{1,3}$`, `^[a-z]+(\.[a-z]+)*$`, `^(?:[0-9]{2}\/){2}[0-9]{4}$` ⇒ `true` (422) |
| 6 | Cadeias de quantificador **limitado** (`a{1,1000}a{1,1000}b`) | não declarada, **e não é problema** | 2,5 ms — o motor do Java não explode nessa forma |

**Método:** a varredura é por estrutura (grupo + quantificador externo + corpo com quantificador/`|`), `structuralReject:102-130`, com `skipCharClass:185-206` e `skipGroupPrefix:164-183` — **não** por substring. Bancada: `/tmp/opencode/gbench/{Structural,Fp,Bounded}.java` sobre a fonte real.

---

## 10. Questão 6 — pureza de `api/`

- `MetadataDefinition`, `MetadataValueValidator`, `MetadataRegexGuard`, `FieldViolation`, `MetadataViolationReason`, `MetadataLookupResolver`: imports apenas `java.*` + `commons.api` + `metadata.api` — **sem JPA, sem Jackson, sem Spring** (`grep '^import'` nos 3 diretórios, filtrado).
- **`org.springframework.http.HttpStatus` em `metadata/api`:** aceitável e **com precedente na casa**, não é desvio deste batch — `BaseException` (`commons/api`, `:3`) já o usa, e as 6 exceções pré-existentes de `metadata/api` também (`TypeInUseException:5`, `MetadataSchemaException:4`, `FieldKeyExistsException:4`, `TypeCodeExistsException:4`, `TypeImmutableFieldException` via `DomainException`). `backend-coding-standards.md` proíbe acoplar `api/` a **Quartz/Redis/Solr/RabbitMQ/S3/JPA**; `HttpStatus` é o vocabulário de `BaseException` e é o que permite o "domínio não escolhe status no controller". **Não é achado.**
- `MetadataLookupResolver` é `@FunctionalInterface` puro com o FQN/assinatura congelados (`SPEC.md:389-391`), padrão `PersonalNodeAwareness` (`:9-15` documenta as 4 causas que colapsam em `false` — coerente com `INV-F4`). ✅

---

## 11. Questão 7 — os 56 testes

**São de comportamento, com 3 exceções (pinos, não espelhos de implementação):**
- `whenValueRulesNull_thenReturnsEmptyMap` / `whenNewDefinition_then*` (5 testes de default) — comportamento contratado por `SPEC.md:322-329`. ✅
- `MetadataRegexGuardTest:104-108` (residual **aceito**) — é o teste que **expõe o furo**: passa só se a guarda aceitar. ✅ (falharia se alguém "consertasse" a guarda sem atualizar a SPEC)
- `:110-127` **pinos de constante** (`PROBE_INPUTS` = 6 formas, `PROBE_DEADLINE_MS = 50`) — espelho do literal, mas é o que `SPEC.md:745-751` congela; utilidade = travar o contrato. ✅ aceitável, declarado como pin.
- `MetadataDefinitionTest:63-82` (`whenSettersUsed_thenSixRichFieldsRoundTrip`) — espelho de getter/setter; exigido por `BE-07-m1`. ✅

**Asserts vácuos:** **nenhum teste passa sem a feature** (todos tocam a API nova). **Um teste é redundante, não vácuo** → **F-11** (`whenRequiredAndShapeBothBroken…` não consegue exercitar o par).

**A ordem determinística está provada contra a iteração do `Map`:** sim, duas vezes e em eixos diferentes —
- `MetadataValueValidatorTest:226-242` — `LinkedHashMap` com `BBB` **antes** de `AAA` e definições em ordem inversa (`[b(1), a(0)]`) ⇒ espera `AAA, BBB`. Uma implementação que ordenasse pela iteração do `Map` produziria `BBB, AAA` ⇒ **falha**.
- `:244-256` — mesmo `ordinal` (3) com `ZZZ` antes de `AAA` na lista de definições ⇒ espera `AAA, ZZZ` (desempate por `field_key`, `SPEC.md:515-516`).

**Cobertura de motivos:** os 7 aparecem (`:71` REQUIRED, `:82`/`:93`/`:301` SHAPE, `:104`/`:115`/`:317` TYPE, `:128`/`:331` LOOKUP, `:140`/`:267`/`:343` REGEX, `:152`/`:176`/`:240` BELOW, `:164` ABOVE). **Precedência**: 6 dos 6 pares adjacentes têm teste — mas 2 deles em estados que o produto **proíbe** (F-10).

---

## 12. Questão 8 — `(?:ab){3,}`

**Intencional, declarado, e a SPEC concorda — mas a premissa da pergunta está invertida.**

- `SPEC.md:741`: *"`(?:ab){3,}` **NÃO fechado** (corpo sem quantificador/alternância; **seguro**, mas a prosa anterior dizia 'fechado')"* — a própria SPEC já corrigiu a expectativa, e o ADR não promete o contrário.
- Código: `bodyHasQuantifierOrAlternation` (`:140-162`) devolve `false` para corpo `ab`; sem `|`, sem quantificador ⇒ não recusa. `MetadataRegexGuardTest.java:67-71` (`whenNonCapturingGroupWithSafeBody_thenAccepted`) pina exatamente isso.
- **Correção de leitura:** não é "falso positivo estrutural". A guarda **não disparar** em `(?:ab){3,}` é o **comportamento correto** — o padrão é linear e seguro; recusá-lo seria o falso positivo. Os falsos positivos estruturais de verdade são o oposto (ver F-5). A nota de `SPEC.md:741` está certa; a **frase de `SPEC.md:759`** é que troca o sentido (F-5).

---

## 13. Achados

### 🟠 F-1 — `required` + lista vazia é aceito; a SPEC só aceita vazio em campo **não** obrigatório

- **Código**: `MetadataValueValidator.java:66-68` (`value == null` → `REQUIRED_MISSING`) e `:70-74` (lista vazia cai em `elements = list` sem checagem de cardinalidade); teste ausente em `MetadataValueValidatorTest.java:216-224` (só o caso **opcional**).
- **Contrato**: `SPEC.md:905` (RF-MR-02: *"lista vazia em campo **não obrigatório** aceita"*) e `ADR.md:184-185` (*"a lista vazia é válida (**satisfaz campo não obrigatório**)"*).
- **Problema**: se a lista vazia só é válida quando o campo **não** é obrigatório, o obrigatório vazio deve ser `REQUIRED_MISSING`. Medido: `new MetadataValueValidator().validate([d(multi,required)], {"TAGS": []})` ⇒ **`[]` (nenhuma violação)** — um campo `required` fica vazio. A cláusula parentética do ADR só tem sentido se a distinção existir; `BE-08` (Edge Case, `TASKS.md:472`) repete a qualificação ("válido **quando não obrigatório**") e o teste só cobre o lado opcional.
- **Impacto**: `required` não é garantido em multi — perda de enforcement de um campo de contrato (sem impacto de segurança; sem regressão, porque hoje `containsKey` também aceitaria).
- **Correção**: decidir e registrar. (a) se `required` exige ≥1 elemento: `SHAPE_INVALID` **ou** `REQUIRED_MISSING`? — a precedência de `SPEC.md:513` já põe `REQUIRED_MISSING` primeiro, então `[]` + required ⇒ `REQUIRED_MISSING` é a leitura consistente; ou (b) se `[]` sempre satisfaz, escrever isso na SPEC e **remover** o parentético do ADR. Em qualquer caso: **teste nomeado** (`whenEmptyMultiRequired_thenRequiredMissing`) e a linha na tabela de precedência.

### 🟠 F-2 — valor `1e999` derruba o validador com `NumberFormatException` (⇒ 500)

- **Código**: `MetadataValueValidator.java:215-217` — `new BigDecimal(number.toString())`, chamado por `:196-201` (`compare`) via `:184` (`allWithinBound`). Sem `try/catch`.
- **Contrato**: `SPEC.md:883` (`500` = "não mapeado") e a tabela `SPEC.md:867-880` (entrada inválida é `400`/`406`/`422`, nunca `500`); `RNF-MR-03` (`SPEC.md:942`).
- **Problema medido**: `jackson-databind` 2.x desserializa `1e999` como `Double.POSITIVE_INFINITY`; `new BigDecimal("Infinity")` lança `NumberFormatException`. Encadeado: `validate(... {"VALOR": 1e999} ...)` com `value_rules.min` ⇒ **exceção** atravessa o validador (verificado com `Req.java` contra `target/classes`). Como `MetadataDocumentTypeValidator` usa `new ObjectMapper()` com defaults, o caminho é alcançável pelo upload.
- **Impacto**: `DOCUMENT_WRITE` com payload craftado (e campo com `min`/`max`) produz `500` no lugar de `406`/`406 TYPE_MISMATCH`. É entrada de cliente gerando erro interno — exatamente a classe que o ciclo diz fechar.
- **Correção**: tratar não-finito como tipo inválido, antes de comparar: `if (number instanceof Double d && !Double.isFinite(d)) return null;` (⇒ `continue`, ou `TYPE_MISMATCH` se o produto preferir) e/ou `decimal()` em `try/catch (NumberFormatException)`; teste `whenNumberIsInfinite_thenNoServerError`.

### 🟠 F-3 — camada 4 (sonda) nunca é provada como **rejeição** pela porta pública

- **Código**: `MetadataRegexGuard.java:88-94` (único ponto que converte timeout em `true`); teste existente `MetadataRegexGuardTest.java:129-136` chama `probe(...)` com deadline **já vencido** — não exercita `reject()`.
- **Contrato**: `SPEC.md:999` e `TASKS.md:510` exigem "1 sonda por forma"; **nenhum** exige um caso de rejeição por sonda. Ou seja: a lacuna é de contrato **e** de teste.
- **Problema**: a única camada **dinâmica** do guard não tem prova de efeito. Medido: `reject(".*.*.*.*=")` ⇒ `true` em 139 ms; `.*.*.*.*.*=` e `a*a*a*a*a*b` ⇒ `true` em ~50 ms. Se alguém trocar o `catch (ProbeTimeoutException)` por `continue`, **toda a suíte continua verde** e o residual deixa de ter rede.
- **Impacto**: a rede do residual declarado (`SPEC.md:754-759`) não é falsificável hoje.
- **Correção**: 1 teste — `whenProbeExceedsDeadline_thenGuardRejects()` com `.*.*.*.*=`, assertando **apenas** `reject == true` (sem wall-clock ⇒ compatível com `SPEC.md:950`). Determinístico: n⁴/24 não fecha em <50 ms.

### 🟠 F-4 — as sondas são cegas a `\d`/`[0-9]`: o residual é mais largo do que o declarado

- **Código**: `MetadataRegexGuard.java:36-42` — as 6 entradas são compostas de `'a'`, `'b'` e `'!'`; nenhuma tem dígito.
- **Contrato**: `SPEC.md:745-751` ("quem tenta pegá-lo é a sonda `OVERLAP_CHAIN`") e `R-12` (`SPEC.md:1074-1076`: residual = "cadeia de quantificadores de nível superior").
- **Problema medido**: `\d*\d*\d*=` · `[0-9]*[0-9]*[0-9]*=` · `\d*\d*\d*\d*=` são **aceitos** (`reject=false`, 0,07–0,16 ms) porque nenhuma sonda casa dígito; no upload, o mesmo padrão custa **16–24 ms por valor de 200 chars** e cresce **cúbico** com o tamanho do valor — que **não tem teto neste ciclo** (`RNF-MR-05`, `SPEC.md:930`, declara fora de escopo apenas "elementos por multi" e "campos por tipo").
- **Impacto**: a frase "a sonda tenta pegá-lo" é verdadeira só para o alfabeto `a`. Um `regex` que o guarda aceita continua caro no caminho quente (upload), dependendo de um teto de valor que não existe. É o residual nomeado (`R-12`), **mas com o detector mais estreito do que a prosa descreve**.
- **Correção** (barata, sem mudar código de decisão): acrescentar uma 7ª sonda de dígitos (`"1".repeat(200) + "!"`) e a linha correspondente em `SPEC.md:36-42`/`:745-751`; ou, se o custo de sondar for indesejado, escrever em `R-12` que **o residual é alfabeto-dependente** e que `\d`/`[0-9]` **não** é sondado. Nenhuma das duas altera o veredito deste batch; a segunda é obrigatória se a primeira não for feita.

### 🟠 F-5 — a prosa de falsos positivos está invertida, e a classe real (padrões **seguros** recusados) não está declarada

- **Código**: `MetadataRegexGuard.java:17-20` (javadoc) e a regra `:102-130`.
- **Contrato**: `SPEC.md:759` — *"Também são **aceitos** falsos positivos estruturais (`(\+)+`, `[+]+`) — a guarda erra para o lado de 422"*.
- **Problema**: `(\+)+` e `[+]+` são **aceitos** (medido) e estão **corretos** — não são falsos positivos. "Falso positivo" no sentido que a própria frase usa (errar para 422) é o **oposto**: padrão seguro **recusado**. Esses existem e são comuns: `^\d+(\.\d+)?$` (decimal) · `^(\d{1,3}\.){3}\d{1,3}$` (IPv4) · `^[a-z]+(\.[a-z]+)*$` · `^(?:[0-9]{2}\/){2}[0-9]{4}$` (data) ⇒ todos `true` (422), medidos. A causa é legítima (corpo com `+`/`{n}` + quantificador externo, `SPEC.md:732-736`), mas **nenhuma linha da SPEC declara essa consequência** — e ela tem custo de produto: `COMPANY_ADMIN` não consegue cadastrar o regex de decimal nem o de IPv4.
- **Impacto**: documentação de contrato. Sem efeito de runtime (direção fail-closed, aprovada).
- **Correção** (dono: orquestrador/SPEC, não o autor): trocar a frase de `SPEC.md:759` e acrescentar a classe real em `R-12` com 2 exemplos (`^\d+(\.\d+)?$`, IPv4) — senão o primeiro usuário a cadastrar um regex de decimal abre um bug contra um comportamento que a SPEC aprovou.

### 🟢 F-6 — `compilationCount` é estado de instância e contradiz a letra de `SPEC.md:371-372`

- **Código**: `MetadataValueValidator.java:31` (`int compilationCount`, package-private), reiniciado em `:37`.
- **Contrato**: `SPEC.md:370-372` — *"memoizado num `Map<String, Pattern>` local à chamada de `validate` (**cache por invocação, sem estado compartilhado**)"*; `TASKS.md:477` (`BE-08-m4`) **exige** o contador.
- **Problema**: o cache é local (✅), mas o contador **é** estado de instância — e a prosa da SPEC afirma o contrário do que a TASKS manda. Se o validador virar bean singleton na F3 (provável: `MetadataDocumentTypeValidator` é `@Component`), `reset`+`++` concorrente é corrida benigna (contador de teste), mas é estado mutável compartilhado num validador declarado "puro".
- **Correção**: `AtomicInteger`, ou uma nota de errata na SPEC ("salvo o contador de compilações, exclusivo de teste"). Não muda comportamento.

### 🟢 F-7 — `deadline` é cumulativo para as 6 entradas; o javadoc diz "por entrada"

- **Código**: `MetadataRegexGuard.java:89` — **um** `System.nanoTime() + 50 ms` para toda a `PROBE_INPUTS` (`:96-100`); javadoc `:15` diz "sonda com deadline de … ms **por entrada**".
- **Contrato**: `SPEC.md:745-751` não diz "por entrada" (é omissa) ⇒ implementação dentro do contrato; o **javadoc** é que está errado.
- **Impacto**: leitor futuro conclui que cada entrada tem 50 ms e não entende por que um padrão de 12 ms/entrada é recusado. Correção de uma linha.

### 🟢 F-8 — o deadline é *soft*: overshoot medido de 2,8×

- **Código**: `:234-235` — checa o relógio no 1º acesso e depois **só a cada 4096** (`DEADLINE_MASK`).
- **Medida**: `reject(".*.*.*.*=")` ⇒ `true` em **139 ms** com `PROBE_DEADLINE_MS = 50`.
- **Impacto**: nenhum bloqueio (admin-only, fail-closed), mas o "50 ms" do contrato é um **orçamento de checagem**, não um teto de wall-clock — o pior caso por `reject` observado é ~140 ms × 6 entradas. Vale 1 linha no javadoc de `PROBE_DEADLINE_MS` para ninguém tratá-lo como SLO.

### 🟢 F-9 — o aquecimento é *load-bearing*, não declarado na SPEC, e o `static` falha de forma permanente

- **Código**: `:46-52`, `:62-69`. **Contrato**: ausente em `SPEC.md:724-759`/`R-12`.
- **Problema**: (i) nada na SPEC diz que ele existe ou por quê ⇒ risco de remoção como código morto (e, como `SPEC.md:950` proíbe teste de wall-clock, **nenhum teste pode protegê-lo** — só prosa); (ii) `ExceptionInInitializerError` em init estaticamente falho inutiliza a classe de forma permanente (`NoClassDefFoundError`), transformando todo write com `regex` em `500` até restart.
- **Correção**: linha em `SPEC.md:754-759` + init idempotente (`AtomicBoolean`) em vez de `static` block. Ver §3.

### 🟢 F-10 — 2 pares de precedência provados em estados que o produto proíbe

- **Código**: `MetadataValueValidatorTest.java:322-344` — `LOOKUP_NOT_FOUND → REGEX_MISMATCH` usa `regex` **em campo de lookup** (`:325`) e `REGEX_MISMATCH → BELOW_MIN` usa `regex` **em `DATE`** (`:338`).
- **Contrato**: `SPEC.md:355` e `ADR.md:177-179`(1)-(2) — `regex` só em `TEXT` **e** `lookup_type_id IS NULL`; uma definição assim é `422` no write.
- **Problema**: os testes provam a **ordem do código** em estados **inalcançáveis** por API. É a única forma de provar esses pares (os motivos são mutuamente exclusivos no caminho real), então o teste tem valor — mas a evidência é sintética e deve ser dita, não vendida como cobertura de produto.
- **Correção**: 1 comentário no teste ("estado sintético: §3.3 proíbe `regex` aqui; o caso existe só para fixar a ordem") ou mover a asserção para um teste de precedência explícito.

### 🟢 F-11 — `whenRequiredAndShapeBothBroken…` não exercita o par que nomeia

- **Código**: `MetadataValueValidatorTest.java:283-291` — `validate([multi+required], Map.of())`: valor **ausente** ⇒ `REQUIRED_MISSING` **antes** de qualquer avaliação de shape. `SHAPE_INVALID` exige valor presente (`:70-78`), logo os dois motivos são **mutuamente exclusivos** e o par "required × shape" não é testável.
- **Impacto**: nenhum (o teste passa e é correto); ele duplica `whenRequiredMissing_thenRequiredMissing` (`:63-72`) e dá a impressão de cobrir um par.
- **Correção**: renomear para o que ele prova, ou trocar por `Map.of("TAGS","a")` com `required=true` ⇒ espera `SHAPE_INVALID` (prova que `required` satisfeito não interfere).

### 🟢 F-12 — `allWithinBound` faz *fail-open* silencioso quando o bound tem tipo inesperado

- **Código**: `MetadataValueValidator.java:184-187` — `comparison == null` ⇒ `continue` (sem violação); `compare` (`:195-213`) devolve `null` para bound não-numérico em `NUMBER` ou não-data em `DATE`.
- **Medida**: `NUMBER` com `value_rules={"min": "10"}` e valor `3` ⇒ **`[]`** (o `min` para de valer, sem sinal).
- **Contrato**: `SPEC.md:356-357` manda `min`/`max` serem número/`YYYY-MM-DD` e o write recusar o resto (422 — `BE`/F4); `R-09` (`SPEC.md:1077`) cobre apenas `jsonb_typeof` (objeto), **não** os tipos das chaves.
- **Impacto**: se uma linha entrar por fora da aplicação (ou se a validação de `value_rules` regredir), o upload **deixa de aplicar** o limite que a definição aparenta ter — e nada registra isso. Fail-open é a única leitura possível no upload (o validador não tem como 422), mas precisa estar **declarada**.
- **Correção**: 1 linha em `R-09` ("tipo de chave de `value_rules` fora do contrato ⇒ o limite é ignorado no upload, não recusado") — e, se o produto preferir, contar o caso em log `WARN` sem valor.

---

## 14. O que está certo (registro explícito)

1. **Contrato transcrito, não interpretado**: os 7 motivos, a ordem de precedência, `matches()`, `(ordinal, field_key)`, os 3 códigos e os 3 status são literalmente `SPEC.md:507-516` / `:705-713`.
2. **A ordem determinística tem prova falsificável**: `LinkedHashMap` em ordem inversa + definições em ordem inversa (`:226-242`) — quebra se alguém ordenar pelo `Map`.
3. **Denylist estrutural de verdade**: `(a?)+$` e `(a{2})+$` (as duas que a prosa antiga dava como "fechadas" sem estar) são recusadas **e testadas**; escapes, char-classes e prefixos `(?:`/`(?<nome>`/`(?=` são pulados corretamente.
4. **O residual está exposto por teste dedicado** (`:104-108`), não escondido — é o oposto do padrão "teste que valida o defeito como se fosse contrato".
5. **`LookupTargetInUseException` não reusa `TypeInUseException`**: `documentCount` tem **0** ocorrências e a classe documenta o porquê (`:12-13`) — a armadilha que `SPEC.md:653-657` nomeia foi evitada.
6. **`MetadataLookupUnavailableException` não implementa `CodedException`** ⇒ o corpo do `503` não ganha `code` por acidente (`S-6`).
7. **Escopo disciplinado**: nenhum arquivo fora de `metadata/api`/`commons/api`/harness, nenhum DTO/serviço alterado de passagem, `commons/api` sem um único import de domínio.
8. **`api/` continua puro** e o `HttpStatus` segue o precedente da casa (`BaseException:3`).

---

## 15. Se houvesse 🔴 (não há)

Nada a devolver por bloqueio. As 🟠 cabem em retrabalho curto e nenhuma exige redesenho:

| Achado | Onde mexer (dono) |
|---|---|
| **F-1** | `MetadataValueValidator.java:66-74` + teste + decisão escrita em `SPEC.md:905`/`ADR.md:184-185` (autor + orquestrador) |
| **F-2** | `MetadataValueValidator.java:196-217` (guard de não-finito) + teste (autor) |
| **F-3** | `MetadataRegexGuardTest.java` (+1 teste `.*.*.*.*=` rejeitado) (autor) |
| **F-4** | `MetadataRegexGuard.java:36-42` (7ª sonda de dígitos) **ou** `R-12` declarando o residual alfabeto-dependente (autor + orquestrador) |
| **F-5** | `SPEC.md:759` + `R-12` (só prosa; orquestrador) |

**Ordem sugerida**: F-2 e F-3 (dinheiro no banco: bug e prova ausente, ~30 min), depois F-1 (decisão de contrato), depois F-4/F-5 (prosa + 1 sonda). Os 7 🟢 são de uma linha cada e podem ir no mesmo commit.

---

## 16. Veredito sobre as pendências (isolado)

```
PENDENCIA (a) — aquecimento estatico em MetadataRegexGuard
  VEREDITO: ACEITAR COM NOTA (nao rejeitar)
  Motivo: medido aqui — o residual congelado custa 36,5-48,7 ms a frio (73-97% do orcamento de 50 ms)
  e 6,8-9,5 ms depois do aquecimento (init 78,5-107,9 ms, 1x por JVM, na thread do write). Sem ele a
  decisao de ACEITAR o residual declarado em SPEC.md:754-759 passa a depender do hardware — o
  aquecimento protege um criterio do produto, nao esconde um que ele nao sustenta.
  Nota obrigatoria: (1) declarar o mecanismo em SPEC.md:724-759/R-12 (e load-bearing e, por
  SPEC.md:950, nao pode ser provado por teste); (2) trocar o static block por init idempotente
  (falha de init estatico inutiliza a classe para sempre); (3) corrigir "por entrada" (F-7).

PENDENCIA (b) — teste de tempo de parede removido
  VEREDITO: OK. Nao era teste do backlog (BE-09-m1/TASKS.md:510 e SPEC.md:999 nao o listam) e a
  remocao e exigida por SPEC.md:950 ("nenhuma assercao de tempo de parede entra na suite") e pelo
  DoD de BE-09 (TASKS.md:530).
  Fica sem prova: que a CAMADA 4 rejeita, pela porta publica reject() (F-3). Medido: .*.*.*.*= => true
  em 139 ms. Recomendacao: 1 teste de rejeicao (sem wall-clock), que fecha o furo e respeita a regra.
```

```json
{
  "approval_status": "APPROVED_WITH_RESERVATIONS",
  "critical_issues_count": 0,
  "attention_issues_count": 5,
  "suggestion_issues_count": 7,
  "pending_a_static_warmup": "ACCEPT_WITH_NOTE",
  "pending_b_removed_wallclock_test": "OK",
  "must_fix_before_next_batch": [
    "F-2: guard non-finite Number in MetadataValueValidator.decimal/compare (client input can throw NumberFormatException -> 500)",
    "F-3: add a probe-rejection test (.*.*.*.*= => reject=true) so layer 4 is falsifiable",
    "F-1: rule and test required + empty list (SPEC RF-MR-02 says empty is valid only when not required)"
  ],
  "can_defer_with_errata": [
    "F-4: digit-based probe input OR declare alphabet-dependent residual in R-12",
    "F-5: fix inverted false-positive prose in SPEC.md:759 and name the real class"
  ]
}
```

---

## 17. Verificação dos fixes — Batch 2 (2026-10-28)

> **Escopo:** só os 10 itens declarados corrigidos (`F-1`, `F-2`, `F-3`, `F-4`, `F-12`, `F-6`, `F-7`, `F-9`, `F-10`, `F-11`). O batch **não** foi reaberto; o que não estava na lista de fixes aparece só como residual (§17.4).
> **Método:** reexecução (`mvnw test`), leitura do código-fonte do diff e medições próprias em `/tmp/opencode`. Nenhum arquivo de código/produção tocado.

### 17.1 Tabela de verificação

| item | fechado? | evidência (`arquivo:linha`) | residual |
|---|---|---|---|
| **F-1** | **sim** (código + 2 testes) | `MetadataValueValidator.java:90-92` — `if (list.isEmpty() && definition.isRequired()) return REQUIRED_MISSING;` imediatamente **antes** de `allTyped`/`allResolvable`/`allMatchRegex`/`allAtLeastMin` (`:100-114`), e **depois** do check de forma (`:87-89`). Testes: `MetadataValueValidatorTest.java:227-237` (`whenEmptyMultiRequired_thenRequiredMissing`, `required` + `[]` ⇒ `REQUIRED_MISSING`) e `:216-225` (`whenEmptyMultiOptional_thenValid`, opcional + `[]` ⇒ `[]`). `SHAPE_INVALID` de escalar em `multi` continua no mesmo ponto: teste `MetadataValueValidatorTest.java:76-84` contra o guard `MetadataValueValidator.java:86-89`; e `MULTI required` + `["abc"]` ⇒ `TYPE_MISMATCH` (medido). | prosa (§17.4 R-3); enforcement de ponta a ponta (§17.4 R-5) |
| **F-2** | **sim** | `MetadataValueValidator.java:127-144` (`typed`: `NUMBER -> element instanceof Number number && isFinite(number)`), `:146-154` (`Double.isFinite`/`Float.isFinite`), `:235-247` (`compare` com `bound instanceof Number` + `isFinite` + `try/catch (NumberFormatException)`). Teste **com desserialização real**: `MetadataValueValidatorTest.java:275-286` — `new ObjectMapper().readValue("{\"VALOR\":1e999}", Map.class)` e o valor desserializado é passado ao `validate`; mais `:239-249` (`POSITIVE_INFINITY`), `:251-261` (`NEGATIVE_INFINITY`), `:263-273` (`Float.NaN`), `:288-298` (`Double.MIN_VALUE`), `:300-310` (`Double.parseDouble("1e-999")`), `:312-322` (`-0.0d`). Medido por mim, com o **mesmo artefato** do `~/.m2` que o teste usa (`com.fasterxml.jackson.core:jackson-databind:2.21.5`): `{"VALOR":1e999}` ⇒ `class=java.lang.Double value=Infinity`; `{"VALOR":1e-999}` ⇒ `Double 0.0`. Nenhuma exceção. | retratação de uma cláusula minha (§17.3); `catch` residual em `:243-247` (correto manter) |
| **F-3** | **sim** | Teste pela porta pública: `MetadataRegexGuardTest.java:120-126` — `assertThat(MetadataRegexGuard.reject(".*.*.*.*=")).isTrue();`, sem asserção de tempo (compatível com `SPEC.md:964`, "nenhuma asserção de tempo de parede entra na suíte"). Caminho exercitado: `MetadataRegexGuard.java:121-125` (`try { probe(…); } catch (ProbeTimeoutException e) { return true; }`) — trocar o `catch` por `continue` derruba o teste. | determinismo tem margem (§17.2) |
| **F-4** | **sim** (opção *b*, como declarada) | `MetadataRegexGuard.java:25-31` (javadoc nomeia o residual alfabeto-dependente, o custo 16–24 ms/200 chars e a ausência de teto), `:46-52` (`PROBE_INPUTS` **inalterado** — 6 entradas, zero dígito), teste `MetadataRegexGuardTest.java:110-118` (`\d*\d*\d*=` e `[0-9]*[0-9]*[0-9]*=` ⇒ `reject=false`), prosa `SPEC.md:758-764`. | nenhuma 7ª sonda (decisão de contrato, não de batch) |
| **F-12** | **sim** | `MetadataValueValidator.java:212-233` (`allWithinBound`: `comparison == null` ⇒ `return false`), `:235-247` (NUMBER: `bound instanceof Number` + finito + `try/catch`), `:249-257` (DATE: `bound instanceof String` + `catch (DateTimeParseException)`). Testes: `:324-334` (`min:"10"` em NUMBER ⇒ `BELOW_MIN`), `:336-346` (`max:"10"` ⇒ `ABOVE_MAX`), `:348-358` (`min:"nao-e-data"` em DATE ⇒ `BELOW_MIN`). **Sem falso positivo em tipos onde o bound não se aplica:** `:219-222` retorna `true` antes de comparar; medido por mim — `TEXT` com `min:"10"`, `ENUM` com `min:"zzz"+max:true`, `BOOLEAN` com `min:10+max:"asd"` ⇒ **`[]` (nenhuma violação)**. | motivo genérico e falta de teste de não-aplicabilidade (§17.4 R-6) |
| **F-6** | **sim** | `MetadataValueValidator.java:34-41` (zero campo de instância; o `AtomicInteger` nasce **na chamada**: `:40`), overload package-private `:47-51` documentado como "contador por invocação", `:186-195` (`compile` incrementa o parâmetro). Javadoc `:23-24` agora é verdadeiro. Teste: `MetadataValueValidatorTest.java:417-431` (`whenTwoValidationsWithSameRegex_thenCounterIsPerCall`, dois contadores independentes, cada um `hasValue(1)`). | overload existe só para teste (aceitável, declarado) |
| **F-7** | **sim** | `MetadataRegexGuard.java:14-17` — "sonda com deadline de {@value #PROBE_DEADLINE_MS} ms **cumulativo para as seis entradas** de {@link #PROBE_INPUTS} — nao por entrada", coerente com `:122` (um único `System.nanoTime() + PROBE_DEADLINE_MS * NANOS_PER_MILLI` para toda a lista). | — |
| **F-9** | **sim** | `MetadataRegexGuard.java:60-62` (`AtomicBoolean WARMED` + `Object WARM_LOCK`), `:76-92` (`ensureWarmed()`: leitura rápida, `synchronized`, **double-check**, `try { warmUp(); } catch (RuntimeException ignored) {} finally { WARMED.set(true); }`), chamada na entrada `:103-104`. Sem `static {}`; nenhum `ExceptionInInitializerError` possível ⇒ a classe não fica inutilizável. Idempotência: `WARMED` só é setado após a primeira passagem; degradação: exceção em `warmUp()` é engolida e `reject()` segue no fluxo normal (`:105-126`). Aquecimento declarado em prosa: `SPEC.md:772-781`. | `catch` cobre só `RuntimeException`; a degradação é estrutural, não exercitada por teste (§17.4 R-7) |
| **F-11** | **sim** | `MetadataValueValidatorTest.java:433-442` — renomeado para `whenMultiRequiredMissing_thenRequiredMissing` / `@DisplayName("whenMultiRequiredMissing_thenRequiredMissing")`, provando **só** o que o nome diz (`multi` + `required` + valor ausente ⇒ `REQUIRED_MISSING`), sem fingir o par "required × shape". | — |
| **F-10** | **sim** (aceito — ver §17.5) | `MetadataValueValidatorTest.java:472-486` (`..._syntheticOutOfContractState`, comentário `:475-477` dizendo que `regex` em campo com `lookup_type_id` é proibido por §3.3) e `:488-501` (idem para `regex` em `DATE`, comentário `:491-493`). | estado sintético: ordem de código, não cobertura de produto (declarado no próprio teste) |

### 17.2 Números — refeitos, não herdados

| Medida | Comando / origem | Resultado |
|---|---|---|
| Suíte do módulo | `JAVA_HOME=…/21.0.8-zulu ./mvnw test -pl metadata/api -am` | **89** testes, **0/0/0** (5 `DocumentTypeConverterTest` + 9 `MetadataDefinitionTest` + 22 `MetadataRegexGuardTest` + 40 `MetadataValueValidatorTest` + 5 `FieldKeyTest` + 8 `TypeCodeTest`) ⇒ **89 = 74 + 15** ✅ |
| Camada unitária inteira | `./mvnw test` no reactor + soma dos `tests=` de **123** `TEST-*.xml` | **1230** testes, `failures=0 errors=0 skipped=0` ✅ (bate com o declarado) |
| Camada de integração | não reexecutada (nenhum arquivo de `impl`/`web`/`bootstrap` mudou neste round) | **838** conforme `harness/BATCH-2-suite-after.txt:24` ⇒ total **2068 = 1230 + 838** ✅ |
| Custo real de `.*.*.*.*=` (F-3, margem) | `Pattern` cru sobre `"a".repeat(200) + "!"`, JVM aquecida | **270,7–282,9 ms** vs orçamento de **50 ms** ⇒ margem **~5,4×**; `.*.*.*.*=` por `reject` a frio **143,3–151,3 ms** / aquecido **50,3–50,4 ms**; `.*.*.*=` aquecido **4,3–10,6 ms** (aceito). O teste é estável nesta máquina |
| Tipos onde `min`/`max` não se aplicam (F-12) | programa próprio contra `metadata/api/target/classes` | `TEXT min:"10"` ⇒ `[]`; `ENUM min:"zzz"/max:true` ⇒ `[]`; `BOOLEAN min:10/max:"asd"` ⇒ `[]`; `DATE min:10` (tipo inesperado) ⇒ `BELOW_MIN`; `MULTI optional min:10` + `[]` ⇒ `[]`; `NUMBER max:10` + `Infinity` ⇒ `TYPE_MISMATCH`; `NUMBER max:10` + `BigDecimal 1E+999` ⇒ `ABOVE_MAX` (sem exceção) |
|Jackson real|`readValue("{\"VALOR\":1e999}", Map.class)` com `jackson-databind 2.21.5`|`java.lang.Double` **`Infinity`** (não `BigDecimal`) ⇒ o teste de F-2 prova o caminho de desserialização, não um `Infinity` fabricado|

### 17.3 Retratação de achado meu (rodada anterior)

**Retiro uma cláusula de F-2, não o achado.** Escrevi que o `500` era "alcançável pelo upload" porque `MetadataDocumentTypeValidator` usa `new ObjectMapper()`. Medido agora: o adapter **desserializa** (`MetadataDocumentTypeValidator.java:52-62`) mas **não chama** `MetadataValueValidator` — o único loop dele é presença de obrigatórios por `containsKey` (`:45-49`), e a delegação ao validador está na TASKS como `BE-24` (`TASKS.md:1035`, `:1048-1050`). Logo o `NumberFormatException` era **latente** (dispararia no primeiro caller, e o defeito existia no contrato do validador), **não** reproduzível ponta a ponta no estado do batch. O fix continua correto e necessário; a frase de impacto estava exagerada.

### 17.4 Residuais (nenhum bloqueia os 10 fixes; R-1 é o único com dono fora do autor)

- **R-1 — `F-5` segue aberto, e a "correção" nova inverte o fato de novo.** `SPEC.md:765-767`: *"o texto anterior citava `(\+)+`/`[+]+` como falsos positivos — **errado**: eles são **recusados** pela regra estrutural atual"*. Medido: `reject("(\\+)+") == false` e `reject("[+]+") == false` (`[` abre char-class, `\+` é escape) — e o próprio teste pina isso: `MetadataRegexGuardTest.java:74-77` (`whenEscapedPlusInBody_thenAccepted`) e `:80-83` (`whenParenInsideCharClass_thenAccepted`). Os falsos positivos **reais** que o mesmo parágrafo lista (`^(\d+)?(\.\d+)?$`, `(\d+\.)+\d+`, IPv4) **estão** certos (medido `true`). Ou seja: a metade útil de F-5 foi entregue; a primeira metade agora afirma o oposto do código. Dono: orquestrador/SPEC (F-5 já era `can_defer_with_errata`).
- **R-2 — citação de RNF errada no texto novo do aquecimento.** `SPEC.md:778` diz "pela regra de `RNF-MR-04`, **não** é asserível por tempo"; `RNF-MR-04` é **Determinismo** (`SPEC.md:952`). A proibição de wall-clock é `RNF-MR-01(c)`, linha "Wall-clock" (`SPEC.md:964`). Uma linha.
- **R-3 — prosa de `F-1` não acompanhou o comportamento.** `SPEC.md:366` continua dizendo, sem qualificação, que em `is_multi` "lista vazia é válida"; o código agora recusa `required` + `[]` (`MetadataValueValidator.java:90-92`). O `ADR.md:184-185` já tem a qualificação ("satisfaz campo não obrigatório") — é só alinhar a SPEC (e a tabela de precedência não muda).
- **R-4 — evidência de harness não foi regerada.** `harness/BATCH-2-suite-after.txt:12` registra `Tests run: 74` para `metadata/api` (valor **pré-fix**) e soma unitária **1215** (2053 total), enquanto o declarado é 89/1230/2068. Eu refiz a contagem (89 e 1230, `0/0/0`) e ela **bate**; o artefato versionado é que está velho — o próximo leitor vai comparar 74 com 89 e desconfiar do número certo.
- **R-5 — `F-1` ainda não tem efeito ponta a ponta.** No upload, `MetadataDocumentTypeValidator.java:45-49` só checa `containsKey`, então `{"TAGS":[]}` em campo `required` **continua aceito** hoje; a correção vale a partir da wiring `BE-24` (`TASKS.md:1035`). Sem isso, `F-1` é correção de contrato do validador, não de produto — o `BE-24` herda a obrigação de provar o caso em `MetadataValidationIT`.
- **R-6 — `F-12` fail-closed escolhe um motivo enganoso e não tem teste de não-aplicabilidade.** Defeito *na definição* (`min:"10"`) sai como `BELOW_MIN`/`ABOVE_MAX` *do valor* (`MetadataValueValidator.java:225-227`), sem código distinto: o admin vê "valor abaixo do mínimo" quando o problema é o `value_rules`. E não há teste pinando que `TEXT`/`ENUM`/`BOOLEAN` **nunca** violam por bound (`:219-222`) — medi que não violam, mas um refactor que remova esse guard transformaria todo `TEXT` com `min` em `422` sem a suíte piscar. Dois testes de 4 linhas fecham.
- **R-7 — degradação de `F-9` é estrutural, não exercitada.** `catch (RuntimeException ignored)` (`MetadataRegexGuard.java:86-87`) cobre exceção de runtime; um `Error` em `warmUp()` propaga na primeira chamada (mas o `finally:88-90` seta `WARMED`, então as seguintes seguem "sem aquecimento"). Nenhum teste força a falha — aceitável, porque forjar `warmUp()` quebrado exigiria seam artificial.

### 17.5 Questão do autor — manter os 2 testes sintéticos (`F-10`)?

**Manter.** Eles não são ruído: provam uma propriedade **falsificável** do validador (mover o bloco de `LOOKUP_NOT_FOUND` para depois de `REGEX_MISMATCH` quebra `MetadataValueValidatorTest.java:472-486`) e são a rede de `R-09` (tipo de `value_rules` fora do contrato). O que os tornava ruins era serem vendidos como cobertura de produto — e isso foi corrigido no nome (`..._syntheticOutOfContractState`) **e** no comentário (`:475-477`, `:491-493`). Removê-los deixaria a ordem do código sem pino nos dois únicos pares que nenhum caminho real exercita.

### 17.6 Veredito

```
FIXES ACEITOS — batch 2 fechado nos 10 itens declarados (F-1, F-2, F-3, F-4, F-12, F-6, F-7, F-9, F-11, F-10);
unico item ainda aberto da rodada anterior e' F-5 (prosa de SPEC, dono orquestrador), e a frase nova de
SPEC.md:765-767 afirma o oposto do medido — corrigir antes de considerar o contrato de §3.9 fechado.
```

```json
{
  "approval_status": "FIXES_ACCEPTED",
  "fixes_verified": 10,
  "fixes_rejected": 0,
  "metadata_api_tests": "89/0/0 (verified)",
  "unit_total": 1230,
  "it_total": 838,
  "suite_total": 2068,
  "f2_jackson_real_1e999": true,
  "f12_false_positive_enum_text_boolean": false,
  "f9_degrades": true,
  "retracted_claims": [
    "F-2 impact clause 'reachable by upload': the adapter does not call MetadataValueValidator yet (BE-24)"
  ],
  "open_residuals": [
    "R-1/F-5: SPEC.md:765-767 says (\\+)+ and [+]+ are rejected; measured false (MetadataRegexGuardTest.java:74-77, :80-83)",
    "R-2: SPEC.md:778 cites RNF-MR-04 (determinism); wall-clock rule is RNF-MR-01(c) at SPEC.md:964",
    "R-3: SPEC.md:366 'lista vazia e valida' unqualified vs MetadataValueValidator.java:90-92",
    "R-4: harness/BATCH-2-suite-after.txt:12 still records 74 for metadata/api (pre-fix)",
    "R-5: required + [] still accepted at upload until BE-24 wires the validator (MetadataDocumentTypeValidator.java:45-49)"
  ]
}
```
