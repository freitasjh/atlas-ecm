# Code Review — Saneamento `DomainEventPublisher` (porta de `commons/api` → adapter único)

**Data:** 2026-09-28 · **Revisor:** `fullstack-code-reviewer` · **Modo:** somente leitura (nenhum arquivo de código alterado)
**Lote:** 6 arquivos deletados · 3 criados · 0 pom/`.agents/`/`workflow-state.json` tocados

---

## 🛡️ Resumo da Revisão

- **Status:** `APPROVED`
- **Severidade:** 🟢 Nenhuma falha de código. 4 itens 🟡 de higiene de processo/métrica.
- **Contagem:** 🔴 **0** · 🟡 **4** · 🟢 **3**
- **Match com a Spec:** **Sim.** A SPEC implícita (consolidar 3 adapters byte-idênticos em 1) foi cumprida integralmente, sem over-engineering e sem deliverable extra não pedido — a única exceção é o desvio declarado, julgado abaixo como **correto**.

| Critério de arquitetura | Veredito | Evidência |
|---|---|---|
| 1. `commons/impl` não depende de `api/` de bounded context | ✅ CONFIRMADO | `SpringDomainEventPublisher.java:3-9` importa só `commons.api` + slf4j + spring. Teste usa `record AlphaEvent/BetaEvent` **locais** (`SpringDomainEventPublisherTest.java:26-30`) — nenhum payload de BC. `commons/impl/pom.xml` mantém só `atlas-ecm-commons-api`. |
| 2. Component scan cobre `commons.impl.events` | ✅ CONFIRMADO | `AtlasEcmApplication.java:13` → `scanBasePackages = {"br.com.fusionlf.ecm", "br.com.fusionlf.atlas.ecm"}`. `br.com.fusionlf.ecm.commons.impl.events` ⊂ `br.com.fusionlf.ecm`. Nenhum `@ComponentScan` extra. Bean está no classpath de runtime: `bootstrap/pom.xml:82` agrega `atlas-ecm-commons-impl`. |
| 3. Sem Lombok, injeção por construtor, sem `@Autowired` em campo | ✅ CONFIRMADO | `grep lombok\|@Autowired\|@RequiredArgsConstructor` nos 3 arquivos novos → **vazio**. Injeção por construtor em `SpringDomainEventPublisher.java:47`. |
| 4. Nenhum `@Primary`/`@Qualifier` como atalho | ✅ CONFIRMADO | Únicas ocorrências de `@Qualifier` no arquivo novo são **dentro do Javadoc** (linhas 22 e 31), descrevendo por que não é usado. Zero anotações. |
| 5. Adapter único | ✅ CONFIRMADO | `grep -rln "implements DomainEventPublisher" backend/` → **1** arquivo. Varredura de **todas** as interfaces de `commons/api` não achou nenhum outro risco de ambiguidade: `CountedConflict` = 3 implementações, mas são `extends BaseException` (marcador, nunca bean); `TenantResolver` = 1 impl real + 1 stub de teste aninhado. `DomainEventPublisher` era a **única** porta duplicada. |
| 6. Comportamento preservado | ✅ CONFIRMADO (com ressalva forense, ver 🟡-3) | Guard `event == null` → return (`linha 53`); `log.debug("domain_event={} payload={}", ...)` (`linha 56`); `delegate.publishEvent(event)` (`linha 57`). Nenhuma entrega `@EventListener` depende do *nome* do bean — todos recebem **tipos de payload**, logo a entrega é idêntica antes/depois. |
| 7. `commons/impl` não virou lixão de dependência | ✅ CONFIRMADO | Coerente com `backend-coding-standards.md`: "`impl/` detém adapters/clients". `events/` é exatamente um adapter de infra compartilhada, e a porta que ele implementa vive em `commons/api` — par porta/adapter no mesmo contexto. Nenhuma dependência nova. |

---

## 🚨 Falhas Críticas (Must Fix)

**Nenhuma.** Zero 🔴. O lote está correto, mínimo, e green.

---

## 🎯 Veredito sobre o DESVIO DE ESCOPO DECLARADO

**ACEITÁVEL — e tecnicamente-superior à alternativa. Cobertura preservada eexpandida.**

O dev Widou o escopo ("nada mais alterado") para **não perder cobertura**, ao identificar que `whenSameIdsDifferentOrder_thenSameIdempotencyKey` exercitava o **evento** `NodeGrantsReset` (contrato de `idempotencyKey`), não o **publisher** (adapter). A alternativa would've sido deixar a asserção morrer junto com o arquivo deletado — isso sim seria perda de cobertura, e teria sido escondido por um "nada mais foi alterado"-green.

### Contabilidade exata de cobertura (extraída dos XML de relatório arquivados da run de 2026-09-27)

| Caso | Arquivo antigo (módulo) | Destino | Status |
|---|---|---|---|
| `whenPublish_thenEventListenerReceives` | org publisher test | `commons/impl` `whenPublish_thenEventListenerReceives` | ✅ preservado |
| `whenTwoListeners_thenBothReceive` | org publisher test | `commons/impl` `whenTwoListeners_thenBothReceiveAndTypedOneFilters` | ✅ **expandido** (+ filtro tipado + ordem exata) |
| `whenNoListener_thenNoException` | org publisher test | `commons/impl` idem | ✅ preservado |
| `whenNullEvent_thenNoException` | org publisher test | `commons/impl` idem | ✅ preservado |
| `whenPublish_thenEventListenerReceives` | metadata publisher test | idem (mesmo caso, 3ª cópia) | ✅ preservado |
| `whenPublishNodeGrantsReset_thenListenerReceives` | ac publisher test | — | ⚠️ ver ressalva abaixo |
| `whenSameIdsDifferentOrder_thenSameIdempotencyKey` | ac publisher test | **`access-control/api/events/NodeGrantsResetTest`** | ✅ movido |
| — | — | `whenDifferentCompanyOrResourceIds_thenDifferentIdempotencyKey` | 🆕 caso negativo **novo** |
| — | — | `whenNullDelegate_thenThrowNullPointerException` | 🆕 caso **novo** |

- **Antes:** 7 casos reais (4 org + 1 metadata + 2 access-control), sendo 6 duplicados entre si.
- **Depois:** 7 casos reais (5 em `commons/impl` + 2 em `access-control/api`), **sem duplicação**, +2 casos genuinamente novos.
- **Módulo/pacote do arquivo novo:** ✅ correto. `NodeGrantsReset` é `br.com.fusionlf.ecm.accesscontrol.api.events.NodeGrantsReset` — o teste foi para o **mesmo pacote do evento**, no módulo que o declara. `access-control/api/pom.xml:54` já tem `spring-boot-starter-test` em escopo `test`, então **nenhum pom precisou mudar** (confirmado: nenhum pom tocado). Nenhuma dependência nova, nenhum acesso a `impl` a partir de `api`.
- **Perda da suíte do publisher de `access-control`:** ✅ aceitável. O adapter único passa a ser testado uma única vez, no lugar onde vive. Manter 3 suítes de 1 classe igual seria recriar a duplicação que o lote existe para eliminar.

### Ressalva (🟡-1, abaixo) sobre o único caso não movido

`whenPublishNodeGrantsReset_thenListenerReceives` foi o único teste que provava, em nível unitário, que um **tipo de evento real** atravessa o adapter e chega a um `@EventListener`. O novo teste em `commons/impl` publica **records sintéticos** (`AlphaEvent`/`BetaEvent`) — o que é deliberado e correto (protege a fronteira de módulo), mas significa que essa prova unitária saiu. **Ela não tem lacuna:** 10 ITs de bootstrap exercitam a cadeia real completa — `MembershipRevocationIT`, `GroupMemberRemovedIT`, `RevocationRedeliveryIT`, `TenantAdminRootGrantTransactionIT`, `NodePermissionIT`, entre outros — que sobem o contexto Spring real, publicam evento real e verificam o efeito do listener. Nível de cobertura **superior** ao unitário, não inferior.

---

## 📊 Divergência 1451 (dev) vs 2075 (verificação) vs 1481 (real)

Investigado com agregação por diretório, varredura recursiva sobre todos os `TEST-*.xml` da árvore.

### O número correto: **1481**

| Origem | Run | Arquivos | Testes | F | E | S |
|---|---|---|---|---|---|---|
| `backend/**/target/surefire-reports` (17 módulos) | **2026-09-28 14:50** (atual) | 93 | **887** | 0 | 0 | 0 |
| `backend/**/target/failsafe-reports` (bootstrap 592 + metadata/web/internal 2) | **2026-09-28 14:50** (atual) | 67 | **594** | 0 | 0 | 0 |
| **TOTAL DA RUN ATUAL** | | **160** | **1481** | **0** | **0** | **0** |
| `.spec/backend/acl-secure-by-default/harness/reports/surefire` | **2026-09-27 13:29** (ARQUIVO MORTO) | 90 | 850 | 0 | 0 | 0 |
| `.spec/backend/acl-secure-by-default/harness/reports/failsafe` | **2026-09-27 13:29** (ARQUIVO MORTO) | 62 | 565 | 0 | 0 | 0 |
| Soma de tudo que existe em disco | | 312 | 2896 | 0 | 0 | 0 |

Comando reprodutível (exclui `.spec`, que é snapshot histórico):

```bash
cd backend && find . -path '*/target/*-reports/TEST-*.xml' -exec grep -ho 'tests="[0-9]*"' {} \; \
  | cut -d'"' -f2 | paste -sd+ | bc
# ou, por atributo, somando tests/failures/errors/skipped
```

### Por que 2075 está errado

`1481 + 594 = 2075` — exatamente. **O set do Failsafe foi contado duas vezes.** Não há outra combinação de diretórios que feche 2075. O padrão que produz isso é um glob do tipo `**/*reports*/TEST-*.xml` somado a um segundo `**/failsafe*/TEST-*.xml`, ou um `find` que varre `target/failsafe-reports` e `target/failsafe`. O número 2075 é **inflacionado** e não pode ser usado como gate: ele faria o gate passar verde sobre cobertura perdida — exatamente o risco apontado. **Descarte 2075.**

### Por que 1451 também está errado

O dev reportou **1451**, 30 abaixo do real. Não consegui reproduzir essa agregação por nenhum recorte de diretório do inventário acima (os subconjuntos candidatos — `commons/impl` 24 + `registration/web` 6 = 30 — não correspondem a nenhuma methodology defensável). O número é **conservador** (sub-contou, não inflou), então não mascara cobertura perdida, mas é **não-reproduzível** — e um gate de sanamento não pode repousar em aritmética que ninguém sabe repetir. **O número a registrar é 1481.**

### Por que a armadilha existe (e é importante)

`.spec/backend/acl-secure-by-default/harness/reports/` guarda **1415 testes de uma run de 27/09 ainda em disco**, incluindo `TEST-...organization.impl.events.SpringDomainEventPublisherTest.xml` — o relatório do **teste que foi deletado**. Isso é: (a) a prova forense que permitiu a contabilidade de cobertura acima, e (b) uma mina para qualquer agregação por glob. Note também que `Python.glob('**/...')` **não atravessa diretórios ocultos**, então `**/TEST-*.xml` devolve 1481 enquanto `find` devolvido pelo usuário pode ter devolvido 2896 — dois "totais" radicalmente diferentes dependendo da ferramenta. Agregação de suíte não pode ser feita por glob genérico neste repo.

---

## 🟡 Atenção (4) — nenhuma bloqueia deploy; todas devem ser fechadas na fase

### 🟡-1 · A prova de "byte-a-byte idênticos" é agora **inrefutável**
- **Local:** `backend/commons/impl/src/main/java/br/com/fusionlf/ecm/commons/impl/events/SpringDomainEventPublisher.java:17-24` (o Javadoc afirma a identidade)
- **Problema:** os módulos `organization/`, `metadata/` e `access-control/` são **inteiramente untracked** e o `target/` foi limpo pelo `clean install`. Os 3 corpos foram deletados **antes** de qualquer arquivamento. Não existe mais nenhuma cópia dos `.java` originais em disco, nem em `~/.m2` (nenhum jar instalado desses artefatos). A afirmação central do lote é, hoje, **inverificável** — e o Javadoc a grava como fato permanente.
- **Mitigação já existente:** inferi a identidade pelo comportamento observável — os relatórios arquivados mostram que 2 das 3 suítes declaravam **os mesmos nomes de caso** (`whenPublish_thenEventListenerReceives`), e o único caso divergente era de contrato de evento, não de adapter. A conclusão do dev **se sustenta por inferência**, e a suíte nova é estritamente mais ampla que as 3 somadas. Ou seja: **nenhuma decisão de código depende da parte inverificável**.
- **Correção:** só de higiene para o próximo débito — arquivar o conteúdo dos arquivos removidos em `.spec/tech-debts/<contexto>/REMOVED.md` **antes** de deletar, quando o diretório é untracked. (O dev fez bem em usar mtime de diretório-pai como evidência de deleção: os 6 diretórios-pai têm mtime = `2026-09-28 14:40:42`, batendo com os 3 arquivos criados às 14:40–14:41 — deleção é um único lote, consistente.)

### 🟡-2 · Gate de suíte reportado com número irreproduzível
- **Problema:** ver seção acima. `1451` foi reportado como "a suíte passou com N testes" sem método reproduzível. O número real é **1481**.
- **Correção:** registrar 1481 (887 unit + 594 IT), 0 falhas/erros/skips, com o comando do relatório. Regra: agregação de suíte **sempre** por `backend/**/target/*-reports/`, **nunca** por glob que alcance `.spec/`.

### 🟡-3 · Relatórios de suíte arquivados em `.spec/` não são distinguíveis dos atuais
- **Local:** `.spec/backend/acl-secure-by-default/harness/reports/{surefire,failsafe}/` (1415 testes, 27/09)
- **Problema:** relatórios XML históricos com o **mesmo formato e o mesmo nome de arquivo** dos atuais, em árvore paralela. Isso (a) já produziu uma contagem inflada de 2075 e pode produzir de novo, e (b) depois deste lote, o `.spec` é a **única** evidência do comportamento anterior.
- **Correção:** renomear o diretório (ex.: `reports-20260927/`) ou gravar um `README` com data/run de referência, para que nenhuma agregação os colha por acidente.

### 🟡-4 · Lote de sanamento sem trilha de artefato em `.spec/`
- **Problema:** H2.3 exige `.spec/tech-debts/{contexto}/TASKS.md` para saneamento de débito; os diretórios irmãos (`access-control/`, `acl-secure-by-default/`, `document-management/`, `onboarding-harness/`) têm. Este lote (o único saneamento de **bloqueio total de contexto Spring** da série) não deixou `TASKS.md` nem `REPORT.md` (Anexo B do `harness-continuous.md`). O Brain foi alimentado ✅ (`regras/projetos/atlas-ecm/spring/domain-event-publisher-unico`, nota de excellent qualidade e com a lição corretamente generalizeizável) — mas o gate em arquivo não existe.
- **Correção:** este `REVIEW.md` + um `TASKS.md` curto com o antes/depois fecham a lacuna.

---

## 🟢 Sugestão (3)

### 🟢-1 · O caso negativo novo não isola a dimensão que o nome promete
- **Local:** `backend/access-control/api/src/test/java/br/com/fusionlf/ecm/accesscontrol/api/events/NodeGrantsResetTest.java:41-51`
- `whenDifferentCompanyOrResourceIds_thenDifferentIdempotencyKey` varia **companyId *e* resourceId ao mesmo tempo** (dois `UUID.randomUUID()` na chamada `baseline`). O teste passa, mas não demonstra *qual* dimensão quebra a chave. Como `idempotencyKey` é o guard de idempotência do consumer de eventos, a dimensão **companyId** é a que mais importa para isolamento multi-tenant: uma chave igual entre tenants seria reprocessamento cruzado. Passa com `same company + different resource` **e** com `different company + same resource** — a segunda forma é a que provaria que o tenant entra na chave. Não bloqueia; é endurecimento de assert.
- (Nit related: `UUID.randomUUID()` como dado de teste é não-determinístico; o projeto tem `fake/` para isso. Irrelevante para a correção — a colisão é desprezível — mas inconsistente com `backend-unit-tests.md`.)

### 🟢-2 · O novo adapter merecia um guard que ainda não tem
- **Local:** `SpringDomainEventPublisher.java:52-58`
- A guarda cobre `null`, mas o `log.debug` interpola o payload inteiro (`"payload={}"`) em nível debug com o **objeto completo**. Eventos de hoje são records pequenos e imutáveis, mas um evento futuro com payload grande/`<toString>` caro vira custo de log em modo debug. Regra do próprio projeto (`security-standard.md` A09): nunca logar PII. Se algum evento passar a carregar nome/e-mail/documento, esse `log.debug` vaza em log. Considerar logar só `getClass().getSimpleName()` (o 1º placeholder já é redundante com o 2º arg — hoje `"domain_event={} payload={}"` recebe nome **e** objeto). O corpo foi **preservado** do original, então isto **não** é regressão do lote.

### 🟢-3 · Gate automatizado para a classe de bug (não para este bug)
- **Problema:** o padrão que permite a regressão é *porta de `commons/api` implementada por `@Component` dentro de um bounded context*. `WiringRegressionTest` já existe para outra classe de bug de wiring (construtor `@Autowired` em `LocalFileSystemContentStorage`) — é o lugar natural para um teste **estrutural** que asserte: "toda interface de `commons/api` que não seja marcador tem **no máximo uma** implementação `@Component` no classpath". Barato (varre `target/classes` ou o classpath do teste), pega a classe inteira de regressão e não depende de subir contexto. Não é exigido por este lote.

---

## 🔎 Auditoria do que o dev NÃO checou

O dev foi honesto: `git status` é inapto aqui (módulos untracked, ~110 arquivos modificados de sessões anteriores, `DomainEventPublisher.java` aparece como `AM` porque é novo). Verifiquei por **outra via**, mais forte que `git diff`: **mtime de todo arquivo não-`target/` sob `backend/`**.

**Resultado — exatamente 3 arquivos-fonte tocados hoje (14:40–14:41), os 3 criados:**

```
14:40  backend/access-control/api/src/test/java/.../events/NodeGrantsResetTest.java
14:40  backend/commons/impl/src/main/java/.../events/SpringDomainEventPublisher.java
14:41  backend/commons/impl/src/test/java/.../events/SpringDomainEventPublisherTest.java
14:46-14:47  49 × *.flattened-pom.xml   ← artefato do flatten-maven-plugin, regerado pelo build
```

- ✅ **Nenhum** arquivo-fonte em `organization/`, `metadata/`, `access-control/` modificado (só os diretórios-pai tocados pela deleção, mtime `14:40:42` nos 6 — lote único e coerente).
- ✅ **Nenhum** `pom.xml` tocado. Os 49 `.flattened-pom.xml` são **gerados** e já estavam modificados antes (`M` no `git status`); nenhum `pom.xml` real mudou.
- ✅ `.agents/` e `workflow-state.json` **não** tocados hoje (os arquivos de hoje em `.spec/` são de outra feature, `document/SPEC-022`, 10:34–14:16).
- ✅ **Sem imports órfãos:** `grep -rn "DomainEventPublisher" backend --include="*.java"` retorna **apenas** a porta, o adapter, o teste, e os 5 consumidores + seus 5 testes de serviço. Nenhuma referência às classes antigas, em `main` ou `test`.
- ✅ **Sem `spring.factories` / `AutoConfiguration.imports`:** `find backend -path '*/src/main/resources/META-INF/*'` → **nenhum arquivo**. Nenhum `@Configuration` assumindo o arrangement anterior.
- ✅ **`application.properties` limpo:** `grep -i "eventpublisher|domain_event|domain-event" backend/bootstrap/src/main/resources/` → vazio. Nenhuma config referenciando bean por nome.
- ✅ **Nomes de bean antigos:** `grep -rn "accessControlEventPublisher|organizationDomainEventPublisher|metadataDomainEventPublisher"` em `backend/`, `.spec/`, `.doc/` → **vazio**. Como nenhum consumidor usava `@Qualifier` e nenhum `@EventListener` injeta o publisher, nada dependia do nome.
- ✅ **`NoopDomainEventPublisher`** (o adapter antigo que as cópias substituíam, segundo o Brain): não existe mais em lugar nenhum — não sobrou órfão.
- ✅ **Bean de teste `@MockBean`/`@TestConfiguration` de `DomainEventPublisher`:** nenhum — ou seja, a ambiguidade não está apenas resolvida em produção, mas também nos ITs (todos usam o bean real, e é por isso que 594 ITs sobem o contexto).
- ✅ **Varredura de classe de bug:** dei um passo além do lote e varri **todas** as interfaces de `commons/api` contando implementações. `CountedConflict` (3) = marcador de exceção, `TenantResolver` (1 real + stub de teste), `DomainEventPublisher` (1, era 3). **Nenhuma outra porta ambígua no repositório.** O lote fechou a única ocorrência.

### O que ele poderia ter deixado passar (e não deixou)
| Risco | Veredito |
|---|---|
| Import órfão nos 3 BC | ✅ não há |
| `pom.xml` com dep agora órfã (ex.: se a cópia tinha dep exclusiva) | ✅ nenhum pom mudou; as deps dos BC (`spring-context` via `spring-boot-starter`) são de uso geral |
| Bean de teste/IT que definia o publisher | ✅ nenhum |
| `@Primary` esquecido em algum consumidor | ✅ nenhum |
| Config por nome de bean | ✅ nenhuma |
| `AutoConfiguration` | ✅ inexistente |
| Snapshot arquivado em `.spec` ainda citando as classes antigas | ⚠️ **sim, e permanece** — `.spec/.../harness/reports/` contém os XML dos 3 testes deletados (é a evidência forense). Ver 🟡-3. Não é referência de runtime; é artefato histórico. |

---

## 📈 Análise de Performance & Arquitetura

- [x] **Complexidade desnecessária introduzida?** Não. O diff é **redutor**: −3 classes de produção, −3 de teste, +1 de produção, +2 de teste. Zero dependência nova, zero `@ComponentScan`, zero config.
- [x] **Consumo de recursos otimizado?** Sim, marginalmente: menos 2 beans no grafo, menos 2 `log.debug` Ambientes, e — o efeito real — o **contexto Spring sobe**. O custo anterior não era CPU, era indisponibilidade total.
- [x] **N+1 / queries / reatividade?** Não aplicável (batch sem SQL, sem frontend).
- [x] **Consistência arquitetural (Java 21)?** `final` em campo, `Objects.requireNonNull` no construtor, records nos testes, `private static final Logger` — consistente com `backend-coding-standards.md`.
- [x] **Domain purity:** `commons/api` (a porta) continua puro — nenhuma dependência de infra adicionada; o adapter ficou em `commons/impl`, que é onde `backend-coding-standards.md` manda infra morar.
- [x] **Segurança:** sem novo endpoint, sem novo input, sem segredo, sem concatenação. O único vetor é o `log.debug` com payload completo (🟢-2, herdado do original, não introduzido).

---

## 📌 Registro Brain

`brain_store` **já executado pelo dev** ✅ — `regras/projetos/atlas-ecm/spring/domain-event-publisher-unico` (scope `projetos`). A nota é a melhor deste lote: traz a tabela dos 3 beans, o mecanismo que engana (`@Component` nomeado por BC *parece* isolamento), a lição generalizável ("cópia por BC só se justifica se o comportamento diferir") e um checklist de prevenção com o comando de grep. Correto também notar que a ambiguidade aparecia em `refresh()` do contexto, não em teste — foi por isso que derrubou a suíte inteira em vez de um teste.

**Falta registrar (recomendação, não feita por mim por ser revisão):** a armadilha de agregação de suíte described em 🟡-2/🟡-3, em `regras` scope `global` — é reutilizável em qualquer projeto que arquive relatórios XML em `.spec/`.

---

## ✅ Conclusão

Lote **aprovado**. A consolidação está correta, mínima, na fronteira arquitetural certa, sem atalho de `@Primary`, com comportamento preservado e com **cobertura líquida maior** (7 casos duplicados → 7 casos únicos + 2 novos, e a prova end-to-end migra para ITs que sobem o contexto real). O desvio de escopo declarado foi **a decisão certa** e deve ser normalizado: mover um teste de contrato de evento para o módulo do evento é correção de acoplamento de teste, não escopo livre.

Nada aqui bloqueia. As 4 pendências 🟡 são de **higiene de processo e de métrica** — e a mais importante delas (o número da suíte) **já está resolvida neste relatório: 1481, não 1451, e descartem 2075 por dupla contagem do Failsafe.**

```json
{
  "approval_status": "APPROVED",
  "critical_issues_count": 0,
  "attention_issues_count": 4,
  "suggestion_count": 3,
  "scope_deviation": "justified — coverage preserved and expanded; event contract test relocated to the event's own module/package",
  "suite_total_verified": 1481,
  "suite_unit": 887,
  "suite_it": 594,
  "rejected_aggregates": { "dev_reported_1451": "irreproducible, 30 short", "reviewer_2075": "failsafe double-counted (1481 + 594)" },
  "must_fix_before_done": []
}
```
