# TASKS-022 — Ocultar a raiz física e introduzir "Meus Documentos"

**Data**: 2026-09-28 · **Status**: backlog de execução derivado do PLAN aprovado · **Batch**: planejamento (nenhum código, migration ou teste escrito aqui)
**Fonte da verdade**: `PLAN-022-ocultar-raiz-e-meus-documentos.md` (revisão 1, 1010 linhas) · `SPEC-022-ocultar-raiz-e-meus-documentos.md` (revisão 4, 856 linhas) · `ADR-022-ocultar-raiz-e-meus-documentos.md` (revisão 2, 1203 linhas) · `SECURITY-REVIEW-022.md` · `SECURITY-REVIEW-022-ADDENDUM-rev3.md` · `SECURITY-REVIEW-022-CONFIRMATION-rev4.md` (🟢 final).
**Escopo**: `document` + `access-control` + `identity` (backend) e `frontend` (M-25).

**Natureza deste documento.** Backlog de microtasks atômicas, no formato exigido pelo `jira-microtask-breaker`: uma microtask = um arquivo, um comportamento ou um artefato de harness; **critério de aceite verificável**; referência explícita a RF / INV / IT / UT / gate. **Zero código, zero SQL, zero teste escrito aqui.**

**Arquivos que este TASKS não toca, por instrução:** `SPEC-022`, `ADR-022`, `PLAN-022`, os três pareceres, `.agents/rules/` e `workflow-state.json`. Este TASKS é o único arquivo gravado.

---

## 0. Como usar este backlog

### 0.1 Identificadores, tipos e esforço

| Elemento | Convenção |
|---|---|
| **ID de microtask** | `L{n}-{seq}`, com `n` = lote (0..8) e `seq` sequencial **dentro do lote**. Numeração global solta é proibida: o rastreio é por lote. |
| **Tipo** | `backend` · `migration` · `test` · `frontend` · `gate` · `harness` · `doc` |
| **Esforço** | `P` = mudança localizada, um lote, sem harness novo · `M` = mudança com harness novo, migration ou área de gate · `G` = mudança transacional, de segurança ou de contrato, com IT que reprova classe de defeito e code review com verificação nominal. Afinado por microtask a partir da estimativa por lote do PLAN §9. |
| **Microtask de teste** | Sempre nomeia o ID de teste coberto (`IT-nn`, `UT-nn`, `G-nn`) na coluna "Teste(s)". Uma microtask sem teste associado é defeito do backlog, não microunidade. |
| **Microtask de harness** | Sempre nomeia o item de `harness-continuous.md` (H1..H6) que executa. |

### 0.2 Regra de TDD que este backlog carrega (R-11, do `security-engineer`)

O parecer **provou** que **IT-05 e IT-06 passariam verde sobre INV-02 quebrado**: elas medem *leitura por terceiro no estado provisionado*, e o bypass de VETO-1/VETO-2 produz o estado degradado **antes** de elas medirem qualquer coisa. Daí três regras, aplicadas em **L2, L3, L4 e L5 sobretudo**:

1. **Teste de escrita de estado vem ANTES do código de escrita**, e sempre **sem `MockMvc` onde isso importa** — porque `MockMvc` devolve a recusa de um advice que não barrou nada, e o teste fica verde.
2. **Teste de leitura não é crédito de prova de isolamento.** As duas famílias medem classes de defeito diferentes, e o gate de release precisa das duas.
3. **Asserção de estado é lida fora do caminho exercitado.** `inherit_permissions`, `parent_id`, `path`, `depth` e a existência do `MANAGE` do dono são lidos por leitura direta no banco (ou por repositório, fora do serviço sob teste), nunca pelo corpo de uma resposta.

Em cada lote, a subseção **"Ordem de escrita (TDD)"** diz explicitamente o que é escrito **antes** do código e o que vai **depois**.

### 0.3 Decisões fechadas que este backlog não reabre

Q-1 = **(a)** exceção de readiness por owner (com risco de produto aceito, ADR §9.1 — **a recomendação do arquiteto de não criar exceção não é re-sugerida** aqui) · Q-2 = (i) `name` derivado · Q-3 = `displayName` + `parentVisible` · Q-4 = `shareable` **permanente** · Q-5 = área pessoal **sobrevive** a `REMOVED` · Q-6 = tela de 503 distinguida **entra** · Q-7 = (B) **veto no serviço** · Q-8 = (a) **endurecer o CHECK por migration** · D6 (visível só ao dono) · C-4 = (a) migration · **C-5 = predicado derivado** (D-B) · **D-A = forma 1, guard no reader** (M-32 inaplicável) · D-D = IT-48 em `bootstrap`, **sem `MockMvc`** · D-E = envelope pelo `GlobalExceptionHandler` existente · B-1/B-2 fechados (B-2 sem ressalva).

### 0.4 Portão de entrada — **antes de L1, sem exceção** (H2.2)

```bash
docker compose -f docker/docker-compose-postgresql.yml up -d
mvn clean install -Dintegration.test.skip=false -Pintegration
```

- **0 falhas** → começar.
- **N falhas** → **bloquear o dev**, abrir `.spec/tech-debts/document/TASKS.md` com cada falha, classificar 🔴/🟡/🟢 e sanear **antes** da feature (H2.3). `@Disabled`, `@Ignore` e `assumeTrue` para "passar a suíte" são dívida disfarçada e não são aceitos.
- A suíte precisa estar **zerada antes de L1** porque L1 já altera a expectativa de dois testes existentes (`AclPageProjectionIT`, `FolderControllerIT` BDD-12) e uma suíte já vermelha esconde a attributable.
- H5.1 se o harness subir `:8080`/`:5173`: matar **por porta** (`lsof -ti :PORT` → conferir owner com `ps -o pid,command` → `kill` pelo PID), **nunca `pkill -f`** (que casa por command line e já derrubou stack de outro projeto — B8.3). Saída do `lsof` antes e depois anexada.

---

## 1. L0 — Coluna de dono no schema + D-B aplicado ao texto (sem comportamento observável)

**Objetivo do lote.** Materializar a decisão D-B no schema e no texto, para que nenhum lote posterior implemente RF-05/INV-04 como se houvesse coluna `shareable`. **Esforço do lote: P.** Não pode rodar depois de L3. Pode rodar em qualquer posição em relação a L1 (ortogonal).

**Ordem de escrita (TDD).** *Antes do código:* `L0-03` (gate G-05), `L0-04` (UT de mapeamento), `L0-05` (UT de unicidade). *Depois do código:* nenhuma escrita de teste nova; o que resta é rodar a suíte. O gate G-05 é o artefato de teste do lote (não há lógica de aplicação a testar).

| ID | Tipo | RF/INV | Teste(s) | Descrição | Critério de aceite verificável | Depende de | Esforço | Armadilha |
|---|---|---|---|---|---|---|---|---|
| **L0-01** | `migration` | RF-05 / INV-01, INV-05 | G-05 | Migration **nova** no `dbupdate` do contexto `document` com a coluna de dono em `folders` (FK para `company_user.id`) e o índice único parcial `UNIQUE (company_id, owner_company_user_id) WHERE owner_company_user_id IS NOT NULL`. Nome/versão `[A CONFIRMAR]` (D-C: data da escrita, número = primeiro livre do módulo na data; esta é a `V{A}` da ordem de D-C). | `mvn clean install` aplica as migrations do zero em banco limpo sem erro; o índice existe e rejeita dono duplicado no mesmo tenant. | — | P | 🔴 **`ON DELETE` NÃO pode ser `CASCADE` nem `SET NULL`.** `folders.created_by` já é `ON DELETE SET NULL`, então o padrão errado já existe no schema e é fácil copiar por conveniência. `SET NULL` faz a área pessoal voltar a ser pasta corporativa comum em silêncio (RF-10/INV-12) e **nenhuma** IT deste lote acusa. |
| **L0-02** | `backend` | RF-05 / INV-01 | G-05 | Campo de dono em `FolderEntity` e no VO `Folder`, com conversores/mapeadores. Nome real da coluna e da entidade `[A CONFIRMAR]` contra o código — não inventar. | `SchemaAlignmentTest` verde; conversor faz round-trip com dono presente e com dono nulo. | L0-01 | P | Nenhuma entidade JPA pode carregar `shareable` (D-B); se aparecer, é sinal de que a coluna reintroduziu a dívida 10. |
| **L0-03** | `gate` | INV-05 | **G-05** | Estender `SchemaAlignmentTest` (`bootstrap/.../bootstrap/schema/`) com o pin da coluna nova. | `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` verde; **prova por mutação**: removida a coluna da cópia local da migration, o gate **falha**. | — | P | Prova por mutação é obrigatória para este pin (regra TD-01), senão o gate pode estar verde por não estar comparando a coluna certa. |
| **L0-04** | `test` | RF-05 | `UT-L0-01` (fora da matriz de 11 UTs) | UT do VO `Folder`/conversor com coluna de dono presente e nula, e a invariante de que `null` = pasta corporativa, **não** = área pessoal inválida. | Teste verde e falhando se a semântica de `null` for invertida. | L0-02 | P | Este UT **não** está entre os 11 da SPEC; é exigência do PLAN §2.1 e entra como `UT-L0-01` na matriz (§7). |
| **L0-05** | `test` | INV-01, INV-05 | `UT-L0-02` (fora da matriz de 11 UTs) | UT da unicidade: dois `owner` distintos no mesmo tenant **passam**; o mesmo dono duas vezes **falha**. É o que prova que INV-01 é garantida por banco e não só por transação. | Teste verde; asserção de que a falha vem do índice (violação de unicidade), não de uma checagem em Java. | L0-01 | P | Se a falha vier de `SELECT`-then-`INSERT` dentro da transação, o teste está medindo a errado (rejeição de ADR §3.2.2). |
| **L0-06** | `doc` | RF-05 / INV-04, INV-01 | — | Reescrever M-12 (só coluna de dono + índice), o critério de RF-05 e a redação de INV-04 para o **predicado derivado**, reescrever a dívida 10 como dívida viva e **remover** `shareable` do texto de implementação (D-B). Registrar como Delta Specs para o Archive (entrada criada aqui, conforme PLAN §10 — os arquivos SPEC/ADR **não** são editados). | `shareable` não aparece mais como coluna em nenhum artefato de implementação; a entrada de Delta Specs existe e cita D-B. | L0-01, L0-02 | P | M-32 e a disjunção de dono sugerida pelo parecer **desaparecem** do texto: não há coluna para amarrar. Não reescrever `SPEC-022`/`ADR-022` aqui. |
| **L0-07** | `harness` | — | G-05 | H1 suíte completa (`mvn clean install -Dintegration.test.skip=false -Pintegration`) → 0 falhas; H2 sem tolerância; H6 code review `fullstack-code-reviewer` com **zero 🔴**; H5.2 `brain_store` da decisão D-B; H4 avaliação contínua. | Relatório de harness com contagens e evidência; Brain com a nota da decisão. | L0-01..L0-06 | P | Rollback limpo só vale **enquanto nenhuma linha** tiver a coluna preenchida; depois que L2/L3 preencherem, a remoção passa a ser o Degrau 4 (com perda de identidade de dono). Registrar isso no ticket. |

**Critérios de pronto do lote L0.** Coluna de dono + índice único parcial no schema, `shareable` fora do texto, G-05 verde com prova por mutação, suíte zerada, review sem 🔴, Brain gravado.

---

## 2. L1 — Filtro de visibilidade da raiz (ponto único: `ProjectionStep`)

**Objetivo do lote.** RF-01, INV-06, INV-07, INV-09, INV-16, INV-11: a raiz física nunca aparece em projeção dirigida a cliente, e o total reportado é o do conjunto **já filtrado**. **Esforço do lote: P.** Independe de L0/L2/L3 — pode ser o primeiro lote de comportamento, mas **não** o primeiro lote do projeto (H2.2).

**Ordem de escrita (TDD).** *Antes do código:* `L1-02` (**IT-17** — teste de escrita de estado, é o que pega o filtro posto no lugar errado) e `L1-01` (**G-04**). *Depois do código:* `L1-05` (UT-01..03), `L1-06` (IT-01..03), `L1-07` (IT-29/30), `L1-08` (atualização de expectativa).

> **Divergência registrada.** O PLAN §2.2 lista G-04 na ordem 1 e IT-17 na ordem 3; o PLAN §4 (seção normativa de TDD) põe IT-17 **primeiro**, porque é o único teste de escrita do lote. Este backlog segue o §4, e o porquê fica explícito: a cascata truncada é a regressão que o filtro de leitura introduz, e nenhuma IT de leitura a veria.

| ID | Tipo | RF/INV | Teste(s) | Descrição | Critério de aceite verificável | Depende de | Esforço | Armadilha |
|---|---|---|---|---|---|---|---|---|
| **L1-01** | `gate` | RF-01 / INV-06, INV-16 | **G-04** | Detector de raiz: consulta F2 e F3 e afirma que o id da raiz não aparece em nenhum payload, que a árvore começa no primeiro nível e que o breadcrumb de pasta de primeiro nível tem **um** item. | Detector verde no banco saudável; **falha** contra base com caminho que reintroduz a raiz. | — | P | G-04 entra **em L1**, não em L7. Detector que chega três lotes depois da invariante que detecta não fecha nada (R-6). |
| **L1-02** | `test` | RF-01 / INV-07, RF-11 | **IT-17** | `move` de pasta de primeiro nível reescreve o `path` da subárvore inteira, **incluindo** o segmento da raiz. | `path`/`depth` de toda a subárvore reescritos; a linha da raiz não é truncada nem duplicada. | L1-01 | P | 🔴 **Único teste de escrita do lote e tem de vir antes do código.** É ele que reprova o filtro posto em `FolderRepository`, que quebraria `move`/`delete` (M-03). |
| **L1-03** | `backend` | RF-01 / INV-06, INV-09, INV-11, INV-16 | G-04, IT-01..03, IT-17 | Predicado de linha estrutural oculta (`isHiddenStructuralRow`) como **passo do `ProjectionStep` já existente** (o mesmo que faz `filterByLevels`/`resolveFolderLevels`), aplicado em `filter` (F2), `children` (F8), `tree` (F3) e `breadcrumb` (F9) de `FolderServiceImpl`. Aplicado **antes** do cálculo do total. | F2/F3/F8/F9 sem id da raiz; `total == items` filtrados; `requireReadableRoot` continua chamado em todas as leituras. | L1-01, L1-02 | P | 🔴 **Nunca no `FolderRepository`.** O repositório tem dois-Tráfego de requisitos opostos (projeção orçada vs. cascata): filtrar lá quebra `move`/`delete`. E **esconder a linha não pode desligar o readiness** (INV-08) — `requireReadableRoot` continua em todas as leituras. |
| **L1-04** | `backend` | RF-01 / INV-06 | G-04, IT-01..03 | Mesmo predicado em `DocumentServiceImpl` onde a raiz poderia aparecer como linha (hoje não ocorre, M-02). `FolderRepository` **não** ganha método de listagem nem query de raiz; `findRootByCompany` segue a única leitura de `code = 'ROOT'` por id, só por caminho estrutural. | Nenhum documento ancorado só na raiz aparece em listagem; diff de `FolderRepository` mostra **zero** método/query nova. | L1-03 | P | Gastar 1 dos 1.000 candidatos do orçamento com a raiz é o **preço correto** (1/1000) e é preferível a mexer na ordem total `(depth, name, id)`, que é a garantia anti-duplicata. Não "otimizar" mudando a ordem da janela. |
| **L1-05** | `test` | RF-01 / INV-06, INV-09 | **UT-01, UT-02, UT-03** | UT de projeção (`total == items`), de `tree` (raiz não é nó raiz) e de `breadcrumb` (sem crumb de raiz). | 3 UTs verdes, cobrindo o critério antes do total e a forma dos três payloads. | L1-03 | P | UT que só verifica o mapper web passa verde com o filtro no repositório — o alvo é a projeção do serviço. |
| **L1-06** | `test` | RF-01 / INV-06, INV-09 | **IT-01, IT-02, IT-03** | ITs de projeção: grid sem raiz com `total` exato, árvore sem ancestral sintético, breadcrumb de pasta de primeiro nível com 1 item. | 3 ITs verdes contra banco real. | L1-03 | P | `IT-01` é a que carrega INV-09; `IT-02` é a que pega ancestral sintético. |
| **L1-07** | `test` | RF-01, RF-04 | **IT-29, IT-30** | Não-regressão: `GET /{id}` da raiz continua **200** (R-5 aceito) e renomear/mover/deletar continuam erro de imutabilidade. | 2 ITs verdes, sem alteração de expectativa. | L1-03 | P | Esconder é exibição, não existência: `findById` na raiz continua `200` (ADR §6 item 1). "Corrigir" isso quebra `RootClosedIT`. |
| **L1-08** | `test` | RF-01 | `AclPageProjectionIT`, `FolderControllerIT` BDD-12 | Atualização de expectativa dos **dois** testes que fixam o comportamento antigo (itens 1 e 2 do breaking change). | Ambos verdes; diff **só** de expectativa, revisado explicitamente para que ninguém "conserte" o filtro em vez do teste. | L1-03 | P | 🔴 OPLAN §6.2 O-8 chama isso de regressão silenciosa. A atualização de expectativa é **escopo** de L1, não dívida posterior. |
| **L1-09** | `harness` | — | G-04, IT-01..03, IT-17, IT-29..30 | H1 suíte completa; frontend `npm run test:run` + `npm run build` verdes **no mesmo lote** (L1 muda payload consumido pelo frontend); H6 review sem 🔴; H5.2 `brain_store`; H4. | Relatório de harness com as duas suítes; Brain gravado. | L1-01..L1-08 | P | Janela aceita (O-5): entre L1 e L8 a listagem devolve pastas de primeiro nível cujo `parentId` aponta para id que ela nunca devolve. **L8 não pode atrasar mais de um ciclo depois de L6.** |

**Critérios de pronto do lote L1.** Raiz ausente de F2/F3/F8/F9, total exato, cascata íntegra, `GET /{id}` da raiz ainda `200`, G-04 verde, dois testes de expectativa atualizados e revisados, suíte backend + frontend zeradas.

---

## 3. L2 — Migration de RF-13 (endurecimento do CHECK) + backfill/convergência da área pessoal

**Objetivo do lote.** INV-19 em banco (RF-13/M-31) e dado derivado por tenant semeado (M-14/INV-01). **Esforço do lote: M.** Exige **L0 antes de L2** (o backfill escreve a coluna de dono). Não pode rodar depois de L4. **Não depende de L7**: a ausência de segunda raiz é garantida pelo próprio lote, pela etapa de detecção que falha alto nomeando a empresa.

**Ordem de escrita (TDD).** *Antes do código:* `L2-01` (**IT-45**), `L2-02` (**IT-46**), `L2-03` (**IT-47**). Todas as três escrevem **direto no banco**, sem serviço, controller ou repositório — INV-19 é invariante de **banco**, e IT de aplicação não a provaria. *Depois do código:* `L2-06` (**IT-40**), que é a única de aplicação.

| ID | Tipo | RF/INV | Teste(s) | Descrição | Critério de aceite verificável | Depende de | Esforço | Armadilha |
|---|---|---|---|---|---|---|---|---|
| **L2-01** | `test` | RF-13 / **INV-19** | **IT-45** | Banco **rejeita** inserir e, separadamente, **atualizar** `code = 'CUSTOM'` com `parent_id IS NULL`. Escrita direta, sem nenhum caminho de aplicação. | Violação de constraint observada nos **dois** casos; nenhum `catch` de aplicação participa do veredito. | — | M | 🔴 Se a IT passar pelo serviço, ela não prova INV-19: prova que a aplicação recusa, que já era verdade. O teste tem de escrever direto no banco. |
| **L2-02** | `test` | RF-13 / INV-19, INV-15 | **IT-46** | Banco **aceita** a raiz (`code = 'ROOT'`, `parent_id IS NULL`) na inserção e na atualização, e a criação de tenant **pela aplicação** segue funcionando. | 3 verificações verdes. | — | M | 🔴 **R-16, o pior resultado possível desta entrega:** um CHECK endurecido que rejeita a própria raiz derruba o tenant inteiro. Esta IT existe para impedir que a correção de C-4 cause o incidente que INV-15 existe para evitar. |
| **L2-03** | `test` | RF-13 / INV-19 | **IT-47** | Comportamento **não convergente** nos dois lados: (a) base sem violadoras → a migration conclui; (b) base com ao menos uma violadora → **aborta**, o erro nomeia empresa e pasta com dump limitado, e **nenhuma linha foi alterada** antes da falha. | (a) conclui; (b) aborta nomeando, e a contagem de linhas antes/depois é idêntica. | L2-01, L2-02 | M | 🔴 Exige **execução pontual da migration real** sobre schema preparado, no formato do precedente `TenantRootConvergenceMigrationIT` — **sem `@BeforeEach` que trunque**, pelo mesmo motivo pelo qual o gate de L7 é classe separada. Sem isso, o teste roda sobre base vazia e é verde por vacuidade. |
| **L2-04** | `migration` | RF-05, RF-13 / INV-01, INV-19 | IT-47, G-01, IT-50 | `V{B}` — script de backfill/convergência da área pessoal para membros `ACTIVE` já existentes, **concedendo também o grant `MANAGE` do dono**, e `V{C}` — detecção + endurecimento de `chk_root_parent`. Ordem interna normativa: coluna, depois backfill, depois endurecimento. Nomes/versões `[A CONFIRMAR]`. | Base limpa conclui; base violadora aborta nomeando; índice único parcial impede dono duplicado. | L2-01, L2-02, L2-03, L0-01 | M | 🔴 **O backfill tem de conceder o grant do dono, não só criar a linha.** Um backfill que só criasse a linha deixaria todo membro pré-existente **sem acesso à própria área**, e o gate de L7 falharia. E o grant vai pelo **mesmo caminho de escrita de grant** que o runtime usa — nunca SQL de ACL novo (ADR §3.3.1). |
| **L2-05** | `backend` | RF-13 / INV-19 | IT-45, IT-46, IT-47, IT-50 | Confirmar que a detecção nomeia **empresa e pasta** no mesmo formato de dump limitado dos gates de CI, e que a forma literal do CHECK endurecido é a que produz a equivalência `parent_id IS NULL ⇔ code = 'ROOT'`. | Mensagem de erro de IT-47 nomeia os dois identificadores; IT-50 (em L7) sai vazia em base sadia. | L2-04 | P | Forma literal do CHECK `[A CONFIRMAR]` contra a forma vigente no schema. A disjunção de dono **opcional** fica **fora** — `CHECK` não expressa referência a outra linha, e o vínculo pai-da-mesma-empresa é dívida 13. |
| **L2-06** | `test` | RF-04, RF-13 / INV-19, INV-15 | **IT-40** | Integridade estrutural: criar pasta pessoal fora da raiz do mesmo tenant, e `CUSTOM` com pai nulo — **ambas** negadas **em serviço** e **barradas em banco**. Nenhum nó estrutural extra na projeção. | 4 verificações verdes (2 caminhos × 2 camadas). | L2-04 | P | A camada de banco deixou de ser condicional (Q-8 fechado). Mas a **prova** de que a camada de banco está presente é IT-45/IT-47, **não** IT-40. |
| **L2-07** | `harness` | — | IT-40, IT-45..IT-47 | H1 suíte completa; `mvn clean install` aplica as migrations **do zero** em banco limpo (Testcontainers), o que já é metade da prova de IT-46; H6 review sem 🔴; H5.2 `brain_store`; H4. | Migrations sobem do zero sem erro manual; contagens de suíte no relatório. | L2-01..L2-06 | P | H5.1: se o lote subir banco/seed local, encerrar por **porta** com evidência do `lsof`. |
| **L2-08** | `doc` | — | — | Registrar o procedimento de **reversão do endurecimento** (sem perda) e reavaliar a dívida 12: com o CHECK de volta à forma frouxa, a checagem de `parent_id IS NULL` em G-01 deixa de ser dupla defesa e volta a ser a **única** defesa de INV-19. | Procedimento no runbook do lote; dívida 12 reavaliada por escrito. | L2-04 | P | Reversão do CHECK **não toca linha** e **não** substitui os Degraus 1..4. Se a detecção acusar algo, tratar como **incidente de dado**, não como rollback de schema. |

**Critérios de pronto do lote L2.** IT-45/46/47 verdes, IT-40 verde, migrations aplicam do zero, reversão nomeada e sem perda, review sem 🔴.

---

## 4. L3 — Nome derivado, provisão transacional no onboarding e grant nominal

**Objetivo do lote.** RF-02, RF-03, RF-05, RF-10 e parte de RF-04 (criar/listar/renomear/deletar e a proteção contra deleção da área pessoal pelo dono). **Esforço do lote: G.** Exige **L0 e L2 antes de L3**. **L3 não pode ser dividido** entre publicação e consumo em lotes diferentes.

**Ordem de escrita (TDD).** *Antes do código:* `L3-01` (**IT-25/26/27** — escrita de estado do onboarding, fail-closed) e `L3-02` (**IT-28** — idempotência), depois os UTs de porta e de derivação (`L3-03`, `L3-04`) e o UT de `create` (`L3-07`). *Depois do código:* os testes de leitura, isolamento e contrato (`L3-05`, `L3-06`, `L3-08`, `L3-09`, `L3-10`, `L3-11`, `L3-16`).

> **Advertência herdada de R-11, válida para este lote.** `L3-05` (IT-05/IT-06) é escrita aqui, mas **não pode ser creditada como prova de isolamento**: ela mede leitura por terceiro no estado provisionado, e passaria verde sobre INV-02 quebrado. Ela prova o lado leitura; a prova de escrita só vem de L4 (IT-33/IT-34) e L7 (IT-42).

| ID | Tipo | RF/INV | Teste(s) | Descrição | Critério de aceite verificável | Depende de | Esforço | Armadilha |
|---|---|---|---|---|---|---|---|---|
| **L3-01** | `test` | RF-03, RF-08 / **INV-01, INV-15** | **IT-25, IT-26, IT-27** | Onboarding em tenant **sem raiz** falha e não cria raiz (INV-15); falha de provisioning injetada **rola a membership** (fail-closed); publicação do evento **fora** de transação **falha alto**. | 3 ITs verdes; em IT-26 a membership não está commitada; em IT-27 nada é gravado. | L2-04 | G | 🔴 O `Propagation.MANDATORY` é o que impede a janela split-brain; `REQUIRED` abriria transação quando não há nenhuma. Publicar fora de tx tem de **falhar alto**, não abrir janela. |
| **L3-02** | `test` | RF-03 / INV-01 | **IT-28** | Reprocessamento do evento: no-op, **sem** pasta duplicada, **sem** regrant. | Segunda chamada não altera contagem de pasta nem de grant. | L3-01 | G | Chave de idempotência por **`companyUserId`**, não por tenant — é isso que faz promover/rebaixar/reativar não recriar nem regrantar. |
| **L3-03** | `test` | RF-03, RF-10 / INV-01, INV-15 | **UT-07** | UT da porta `PersonalFolderProvisioner`: idempotência, fail-closed propaga, e **pré-condição de raiz ausente falha e não cria raiz**. | 3 casos verdes; o caso de raiz ausente falha **sem** criar linha. | L2-04 | P | A porta **não cria raiz**. `RootFolderWriter` é o dono único da escrita de raiz; abrir um segundo caminho de criação é a regressão exata que o P0 consolidou. |
| **L3-04** | `test` | RF-02 / **INV-05** | **UT-06** | UT da regra de derivação: determinismo (mesmo usuário ⇒ mesmo nome), normalização, truncamento, limite 2..120, ausência de `/`, sufixo desambiguador. | 6 asserções verdes, incluindo colapso < 2 caracteres. | — | P | Sem a regra explícita, o **2º usuário** volta a falhar com `FOLDER_NAME_CONFLICT` (C-2/R-7). Local físico da regra `[A CONFIRMAR]`. |
| **L3-05** | `test` | RF-02, RF-03 / INV-02, INV-05 | **IT-04, IT-16** | Segundo usuário `ACTIVE` recebe a sua pasta sem `FOLDER_NAME_CONFLICT`; identificador patológico (fora do alfabeto, 120+, colapso < 2) não quebra a provisão. | 2 ITs verdes; `name` derivado válido e distinto. | L3-04 | P | `uq_folders_company_parent_name` **não** é tocada. |
| **L3-06** | `test` | RF-01, RF-03 / **INV-02** (lado leitura) | **IT-05, IT-06** | Admin **não** vê a área pessoal alheia na listagem; `GET /{id}` responde **404 anti-oracle** (não 403, não 200). | 2 ITs verdes no estado provisionado. | L3-05 | P | 🔴 **Não creditar como prova de isolamento (R-11).** Passariam verde sobre INV-02 quebrado. São o lado leitura; o lado escrita vem de L4 e L7. |
| **L3-07** | `test` | RF-04 / **INV-14** | **UT-04** | UT de `create` com `parentId` nulo (resolve para a raiz no backend) e com `parentId` explícito (usa o destino). | 2 casos verdes. | — | P | A rejeição de `parentId` nulo é **na web**; a resolução `null → loadRoot` **permanece no serviço** (M-08/M-09). |
| **L3-08** | `test` | RF-05 / INV-10 | **IT-08** | Dono cria subpasta, documento e `DRAFT` dentro da área pessoal: o `DRAFT` **aparece** para o dono. | IT verde; `DRAFT` visível. | L3-05 | P | R-8: `autoGrantCreator` dá grant **direto**, então `inherited = false` e o `DRAFT` aparece. **Registrar no critério para o revisor não ler como bug.** |
| **L3-09** | `test` | RF-04, RF-10 / **INV-12, INV-14** | **IT-21, IT-23, IT-24** (IT-30 é primária de L1 e é **re-exercitada** aqui) | `ACTIVE → BLOCKED → ACTIVE → REMOVED` com pasta e documentos intactos (INV-12); `parentId` nulo rejeitado na web e ainda resolvido no serviço (INV-14); raiz imutável (IT-30). | 3 ITs verdes + IT-30 verde na re-execução. | L3-05, L3-07 | G | Sobrevivência de **dado** não vira sobrevivência de **acesso** (INV-03) — L5 fecha a segunda metade. |
| **L3-10** | `test` | RF-08 / INV-03 | **IT-09, IT-12** | Owner em tenant sem `MANAGE` na raiz lê normalmente; `COMPANY_MEMBER` **sem papéis** **com** área pessoal lê normalmente. São os **positivos** de RF-08. | 2 ITs verdes com `200`. | L3-05 | G | Escrever o positivo **junto com a provisão** impede que a exceção de readiness seja implementada como "não existe área pessoal ⇒ não pronto" — a formulação que C-1 substituiu e que a SPEC **proíbe textualmente**. |
| **L3-11** | `backend` | RF-02, RF-03, RF-05 / INV-01, INV-05, INV-15 | UT-06, UT-07, IT-04, IT-16 | Regra de derivação, normalização e truncamento do `name` físico; porta `PersonalFolderProvisioner` em `document/api` no formato de `TenantRootProvisioner` (idempotente, fail-closed, `REQUIRED` explícito, pré-condição **raiz existe**, **não cria raiz**); implementação em `document/impl` criando a linha (`CUSTOM`, `parent_id` = raiz, `depth = 1`, `path` derivado, `inherit_permissions = FALSE`) e pedindo o grant via a porta de grant **já existente** — **zero SQL de ACL novo**. | Provisionamento verde nos UT/IT de L3; diff sem SQL de ACL. | L3-01, L3-02, L3-03, L3-04 | G | Não há coluna `shareable` (D-B): a linha nasce com `inherit_permissions = FALSE` e o resto é predicado derivado. |
| **L3-12** | `backend` | RF-03 / **INV-01** | IT-25..IT-28, UT-07 | Helper **único** em `identity/impl` passa a emitir, além do evento existente, o evento de membership `ACTIVE` para **qualquer** `ACTIVE` sem exigir `COMPANY_ADMIN`; consumidor novo síncrono, `Propagation.MANDATORY`, idempotente por `processed_event` com chave **por `companyUserId`**. | Os **4** produtores (`createDirect`, `createDirectMember`, `accept`, `update`) resultam em pasta criada, dentro do mesmo `try`, depois da gravação de membership e papéis. | L3-11 | G | 🔴 **Os quatro produtores e o helper único precisam ser tocados juntos.** Se o helper for estendido e um produtor não for coberto, o usuário fica sem pasta — mesma classe do P0, mesma distância de detecção. O helper único é o que torna isso impossível por construção. **Não criar um quinto helper nem um quinto produtor.** |
| **L3-13** | `backend` | RF-04, RF-12 / INV-14 | UT-04, IT-23, IT-24 | `parentId` **não-nulo** validado na camada web (`FolderController` internal), com a resolução `null → raiz` mantida apenas no serviço. | `parentId` nulo/ausente ⇒ erro de validação na web; chamada interna com `null` ainda resolve. | L3-07 | P | Rejeitar no serviço quebraria a compatibilidade interna (INV-14); rejeitar só na web deixa o contrato ambíguo, que é a dívida 7. |
| **L3-14** | `backend` | RF-12 / INV-01 | IT-25, IT-26 | Exclusão **explícita, escrita no código** do caminho de provisionamento em relação ao veto de escrita, para que o onboarding não seja bloqueado. | Onboarding verde mesmo com os vetos de L4 presentes; exclusão visível no código, não em comentário. | L3-11, L3-12 | P | 🔴 **R-14.** Sem essa exclusão escrita, um implementador bem-intencionado bloqueia o onboarding em produção — e o sintoma é INV-01 violada, que o gate só detecta depois. Registrar a exclusão **no RF-12**, não deixada à interpretação. |
| **L3-16** | `test` | RF-03, RF-04 / INV-02 | **IT-22** | Cross-tenant: a área pessoal de outro tenant **não aparece** em projeção e a **escrita é negada** (isolamento). | IT verde: nenhum item de outro tenant no payload; escrita recusada. | L3-05, L3-11 | G | 🔴 Teste de **isolamento**, não de proveniência: o par de claims (`company_id` do tenant corrente + `company_user_id` de outro) é a mesma classe de spoofing que IT-38 fecha em L5. Sem esta IT, o gate de release não tem o lado leitura do cross-tenant. |
| **L3-15** | `harness` | — | IT-04..IT-06, IT-08, IT-16, IT-21..IT-28, IT-30 | H1 suíte completa; as quatro ITs de transação (`TenantAdminRootGrantTransactionIT` e o caso irmão) verdes; H6 review sem 🔴; H5.2 `brain_store` do padrão de helper único; H4. | Relatório com as ITs de transação nomeadas; Brain gravado. | L3-01..L3-14 | G | H5.1 se subir banco. Rollback do lote = **desligar o consumidor novo** (Degrau 2), **sem purge**, e o gate G-01 **tem de continuar rodando** durante e depois do rollback. |

**Critérios de pronto do lote L3.** Área pessoal criada na mesma transação da membership nos 4 caminhos, fail-closed, idempotente por membership, `name` derivado válido para qualquer entrada, grant do dono pelo caminho existente, zero SQL de ACL novo, suíte zerada, review sem 🔴.

---

## 5. L4 — Camada de escrita: as negações de domínio (RF-07 e RF-12)

**Objetivo do lote.** Fechar B-1 e B-2, e a recusa de compartilhamento, como **negação explícita de domínio**, aplicada antes de qualquer escrita de grant, reset de herança ou reparent, fail-closed, decidida por **tipo de nó** — nunca por papel, permissão, `@HasPermission`, estágio ou flag de UI. **Esforço do lote: G.** Exige **L3 antes de L4** (os vetos só têm alvo depois que existe área pessoal), além de L0 e L2.

**Ordem de escrita (TDD).** *Antes do código:* `L4-01` (**IT-48** — sem `MockMvc`, D-D), `L4-02` (**IT-33** com `ATLAS_ACL_L1_STAGE=B`), `L4-03` (**IT-34** com stage B), `L4-04` (**IT-35**). *Depois do código:* `L4-06` (UT-10/UT-11), `L4-07` (IT-13/14/15/07), `L4-08` (**IT-44**), `L4-09` (**G-06**).

> **Por que estes testes vêm primeiro, e não depois — R-11.** Este é o lote em que um veto colocado na camada errada produz **verde**. Se L4 for implementado sem a IT-48 já escrita, o defeito R-17 é **indetectável pelo conjunto da suíte**. A IT-48 é o **primeiro** artefato do lote, não o último, e pode ser escrita contra as assinaturas **já existentes** (`NodeGrantService.setInheritance`, `FolderService.move`, `NodeInheritanceReader.setInheritPermissions`) — deve **falhar** antes da correção.

| ID | Tipo | RF/INV | Teste(s) | Descrição | Critério de aceite verificável | Depende de | Esforço | Armadilha |
|---|---|---|---|---|---|---|---|---|
| **L4-01** | `test` | RF-12 / **INV-17, INV-18** | **IT-48** (bloqueante de release) | Em `bootstrap/src/test/.../it/document/`: três chamadas **diretas**, **sem `MockMvc`** — (a) `NodeGrantService.setInheritance(..., FOLDER, areaId, true, actor)`, (b) `FolderService.move(areaId, destinoGravavel)`, (c) `NodeInheritanceReader.setInheritPermissions(..., FOLDER, areaId, true)`. Todas as asserções de estado lidas **fora** do caminho exercitado. | (a) recusado e `inherit_permissions` continua `FALSE`; (b) recusado, com `parent_id`/`path`/`depth` inalterados e o `MANAGE` do dono **ainda presente**; (c) recusado, mesmo estado — **incondicional**, por D-A e N-1. | L3-11, L3-12 | G | 🔴 **ÚNICA IT que reprova veto em camada errada** (advice/controller passaria todas as outras). Não pode ser `standaloneSetup` de `MockMvc`: monta o MVC sem o advice, ou com ele — e nos dois casos a IT perde o poder de reprovar. `MockMvc` pode existir no contexto, mas **não** pode ser o caminho das três chamadas. |
| **L4-02** | `test` | RF-12 / **INV-17** | **IT-33** | Dono faz `PUT /inheritance` com `inherit = true` na **própria** área pessoal, **rodada explicitamente com `ATLAS_ACL_L1_STAGE=B`**; recusado; `inherit_permissions` continua `FALSE`; admin continua em **404** na área; nada gravado fora da combinação de auditoria aceita. | Recusa + `FALSE` + 404 do admin + `node_grant` inalterado, **com stage B explícito na configuração da IT**. | L4-01 | G | 🔴 O "admin continua 404" é a asserção que prova que o veto **falhou fechado**. O stage explícito não é para provar *reachability* — é para provar que o veto **não depende** do estágio. |
| **L4-03** | `test` | RF-12 / **INV-18** | **IT-34** | Dono faz `POST /move` da própria área para pasta corporativa onde tem `WRITE`, **com `ATLAS_ACL_L1_STAGE=B`**; recusado; `parent_id`/`path`/`depth` inalterados; `inherit_permissions = FALSE`; e o **`MANAGE` do dono continua existindo**. | 5 asserções verdes, incluindo a presença do `MANAGE`. | L4-02 | G | 🔴 A asserção do **`MANAGE` presente** é a prova literal de que `resetSubtreeGrants` não rodou. Sem ela, um veto que recusa **depois** da limpeza passa. |
| **L4-04** | `test` | RF-12 / INV-02, INV-18 | **IT-35** | Dono move **subpasta interna** da área pessoal, destino gravável: **permitido**; dono mantém `MANAGE` efetivo pela cadeia fechada; admin continua em **404**. | IT verde com 200 na operação. | L4-03 | G | 🔴 **VETO-3 é requisito POSITIVO, não veto.** Banir movimento de subpasta interna seria o "veto excessivo" de R-14 e perderia o fluxo normal de organização sem ganho de segurança. Esta IT é a que prova que `resetInheritInFolders` é inofensivo dentro de cadeia fechada. |
| **L4-05** | `backend` | RF-12 / **INV-17, INV-18** | IT-48, IT-33, IT-34, IT-35, G-06 | VETO-1 no reader (`DocumentNodeInheritanceReader.setInheritPermissions`, `document/impl`) por **D-A forma 1**; VETO-2 em `FolderServiceImpl`, **antes** de `resetSubtreeGrants` e do reparent; VETO-3 como **ausência** de veto; exclusão do caminho de provisionamento já escrita em `L3-14`. | L4-01..L4-04 verdes; `inherit = false` inalterado. | L4-01, L4-02, L4-03, L4-04 | G | 🔴🔴 **VETO-1 NÃO vai em `FolderServiceImpl`** — proibido nominalmente (M-26/M-27, D-A): ele não participa do caminho de escrita da herança, e um veto ali satisfaz a leitura da SPEC e **deixa B-1 aberto**. **E veto em advice, controller, filtro de servlet ou interceptor é PROIBIDO** (RF-12): passaria IT-33/34/35/44, porque o endpoint devolveria a recusa; a única prova é a IT-48. O veto é **por nó e por transição proibida**, não por operação — `inherit = false` continua disponível. Fail-closed: erro ao avaliar o alvo ⇒ recusa com erro de contrato, nunca "deixa passar". Não removível por `ATLAS_ACL_L1_STAGE` nem por `@HasPermission`. **M-32 (porta invertida) não existe** por D-A. |
| **L4-06** | `test` | RF-12 / INV-17, INV-18 | **UT-10, UT-11** | UT-10 com alvo = **o reader**: `inherit = true` sobre a área pessoal ⇒ veto antes de qualquer escrita; `inherit = false` ⇒ sem veto; alvo comum ⇒ sem veto; **avaliação do alvo com erro ⇒ veto** (fail-closed). UT-11 com alvo = `FolderServiceImpl`: veto no `move` da área **antes** da limpeza de grants; subpasta interna **sem** veto; resultado **não** muda com `ATLAS_ACL_L1_STAGE` nem com `@HasPermission`. | 2 UTs verdes com as quatro asserções de UT-10 e as três de UT-11. | L4-05 | G | 🔴 **Declaração explícita de cobertura:** um teste que exercite **apenas** `FolderServiceImpl` **não cobre VETO-1** e não pode ser contabilizado. UT prova a decisão da classe; a prova de que o caminho de produção a invoca é a **IT-48**, não a UT. |
| **L4-07** | `test` | RF-07 / **INV-04** | **IT-13, IT-14, IT-15, IT-07** | `EVERYONE` ⇒ 403 sem escrita parcial; `company_user` externo ⇒ 403; remoção do `MANAGE` do dono em nó fechado ⇒ negada; usuário comum contra área alheia ⇒ 403. | 4 ITs verdes; `node_grant` inalterado em todas. | L4-05 | G | A recusa é **por tipo de sujeito** (sujeito ≠ dono ⇒ recusa), não por lista de sujeitos permitidos — assim `EVERYONE`, grupo e `company_user` externo ficam fora **por construção**. Convivência com `requireLastManage`/`requireAnotherManageOnClosedNode`. |
| **L4-08** | `test` | RF-07, RF-12 / INV-04, INV-17, INV-18 | **IT-44** | `EVERYONE`, `organization_group` e `company_user` externo, **cada um por caso explícito**; `node_grant` inalterado; `MANAGE` do dono não removível; auditoria aceita pelo CHECK (**sem 500**). | 3 casos explícitos verdes; **nenhum** `500`; auditoria gravada. | L4-07 | G | 🔴 **R-4:** recusa com combinação `event_action`/`subject_type` recusada pelo CHECK `chk_acl_audit_event_subject_action` vira `500` e mascara o `403` esperado. Nomes de ação `[A CONFIRMAR]` contra o catálogo **aceito**. Para `EVERYONE` revogado, `GRANT_REMOVED` é exclusivo de `COMPANY_USER`/`ORGANIZATION_GROUP`. |
| **L4-09** | `gate` | RF-12, RF-16 → **INV-17, INV-18** | **G-06** | Detector de bypass: nenhum caminho novo de escrita de pasta **ou de herança** que não consulte o guard, ancorado nos **dois** pontos nomeados em M-26. | Detector verde no código atual; falha ao introduzir um caminho de escrita que não consulta o guard. | L4-05, L4-06 | G | 🔴 Detector ancorado em **um só** ponto deixa o outro descoberto. Com D-A o VETO-1 tem **um** escritor, o que elimina a classe para herança; **para RF-07 a classe permanece** (o `replaceAll` tem de consultar o predicado derivado) — R-12. |
| **L4-10** | `backend` | RF-07 / INV-04 | IT-13, IT-14, IT-15, IT-07, IT-44 | Recusa de sujeito ≠ dono em `PermissionApplicationServiceImpl.replaceAll` e no caminho de `DELETE` de grant (`AclManageGuard`), com o **predicado derivado** de D-B, convivendo com `requireLastManage`/`requireAnotherManageOnClosedNode`. | L4-07 e L4-08 verdes. | L4-07 | G | Não há coluna `shareable`: a recusa consulta `owner_company_user_id IS NOT NULL` sobre o nó. `AclManageGuard` fora da recusa nova permanece **sem mudança**. |
| **L4-11** | `backend` | RF-12, RF-07 / INV-17, INV-18 | IT-33, IT-34, IT-44 | Auditoria das recusas de VETO-1/VETO-2 e de RF-07, gravada com combinação `event_action`/`subject_type` **aceita** pelo CHECK, para que a recusa não vire `500` nem fique sem rastro. | 3 ITs verdes sem `500`; registro de auditoria presente. | L4-08 | P | CWE-755/CWE-223: negação de mutação de ACL que não é gravada é falha silenciosa de requisito. Nomes de ação `[A CONFIRMAR]`. |
| **L4-12** | `harness` | — | IT-33, IT-34, IT-48, G-06 | H1 suíte completa; **IT-33/IT-34 com `ATLAS_ACL_L1_STAGE=B` explícito** (`ATLAS_ACL_L1_STAGE=A` é o default em `bootstrap/src/main/resources/application.properties:26`); IT-48 verde; H6 review **sem 🔴 e com verificação nominal das quatro proibições**; H5.2 `brain_store` do padrão "veto de nó estrutural"; H4. | Relatório de harness nomeando a IT-48, o stage B e as quatro proibições verificadas; Brain gravado. | L4-01..L4-11 | G | 🔴 **Proibições a verificar nominalmente no review:** (1) VETO-1 fora de `FolderServiceImpl`; (2) nenhum veto em advice/controller/filtro/interceptor; (3) fail-closed; (4) independência de `ATLAS_ACL_L1_STAGE` e de `@HasPermission`. Rollback reverte o código e **reabre B-1 e B-2 em produção** — consequence de segurança a comunicar; não é reversão por decisão de negócio. |

**Critérios de pronto do lote L4.** IT-48 verde **sem `MockMvc`**, IT-33/IT-34/IT-35 verdes com stage B, IT-07/13/14/15/44 verdes sem `500`, G-06 verde nos dois pontos, review sem 🔴 com as quatro proibições verificadas nominalmente.

---

## 6. L5 — Exceção de readiness por owner + 503 distinguido com envelope anti-oracle

**Objetivo do lote.** RF-08 (INV-03, INV-03b, INV-10) e RF-09 (envelope estruturado, anti-oracle). **Esforço do lote: G.** Exige **L3 antes de L5** (o ramo do dono só existe se o dono tem `MANAGE` efetivo na sua área pessoal), além de L0 e L2. **L4 não é pré-requisito técnico de L5, mas L4 → L5 é a ordem escolhida**: com o ramo de readiness ativo e os vetos ausentes, um `PUT` de herança do dono degrada a área e IT-10/IT-11 continuam verdes, porque medem prontidão, não escrita (O-2).

**Por que RF-08 e RF-09 são um lote.** Vivem nos **mesmos métodos** — `requireReadableRoot` e `rootRepairRequired`, em `FolderServiceImpl` e `DocumentServiceImpl` — e o segundo muda a assinatura do primeiro. Separá-los faria a suíte de readiness chocar duas vezes de expectativa.

**Ordem de escrita (TDD).** *Antes do código:* `L5-01` (**IT-37** com os três casos), `L5-02` (**IT-10**), `L5-03` (**IT-11**), `L5-04` (**IT-39**), `L5-05` (**IT-19**), `L5-06` (**IT-43**), `L5-07` (**IT-36**), `L5-08` (**IT-38**). *Depois do código:* `L5-10` (**IT-18**, **IT-20**, **IT-41**), `L5-11` (**UT-05**, **UT-09**), `L5-12` (atualização de expectativa de `RootClosedIT`).

| ID | Tipo | RF/INV | Teste(s) | Descrição | Critério de aceite verificável | Depende de | Esforço | Armadilha |
|---|---|---|---|---|---|---|---|---|
| **L5-01** | `test` | RF-08 / **INV-03** | **IT-37** | Três casos, todos com o solicitante sendo o **dono**: (a) área que **nunca teve** grant `MANAGE`; (b) grant **removido**; (c) grant **rebaixado de `MANAGE` para `READ`**. Os três ⇒ **503 `ROOT_REPAIR_REQUIRED`**. | 3 casos verdes. | L3-10 | G | 🔴 **Só o caso (c) pega a comparação de existência em vez de nível.** (a) e (b) passam com uma implementação `!= null`. Sem (c), a cláusula pode ser mais fraca do que a que substitui, no mesmo ponto que decide se o tenant é saudável. |
| **L5-02** | `test` | RF-08 / **INV-03** | **IT-10** (bloqueante de release) | `COMPANY_ADMIN` **não-dono** em tenant sem `MANAGE` válido na raiz ⇒ **503 `ROOT_REPAIR_REQUIRED`**. | 503 com o código, sem página. | L5-01 | G | 🔴 É a IT que prova que a exceção é **por dono** e não por `COMPANY_ADMIN`. A implementação "existe alguma pasta pessoal no tenant ⇒ pronto" passa em IT-09/IT-12 e **falha** aqui. |
| **L5-03** | `test` | RF-08 / **INV-03** | **IT-11** | `COMPANY_MEMBER` **sem** área pessoal ⇒ **503**. | 503 com o código. | L5-02 | G | Não-dono não se beneficia. |
| **L5-04** | `test` | RF-08 / **INV-03b** | **IT-39** | (a) tenant **sem raiz**; (b) raiz com `inherit_permissions = TRUE` ⇒ **503 nos dois, mesmo para o dono**. | 2 casos verdes. | L5-03 | G | 🔴 Sem IT-39, INV-03b é decorativo: é ela que impede que raiz-existe e raiz-fechada sejam relaxadas junto com `MANAGE`. |
| **L5-05** | `test` | RF-08 / **INV-10** | **IT-19** | Interrogação do reader com apenas a área pessoal e sem `MANAGE` na raiz: `noValidManage` para não-dono; a pasta pessoal **não** satisfaz o reader. | IT verde. | L5-04 | G | 🔴 **R-2, o erro mais caro disponível nesta entrega:** o reader passar a aceitar `code = 'CUSTOM'` abre o tenant inteiro para qualquer membro. |
| **L5-06** | `test` | RF-08 / INV-10, INV-03 | **IT-43** | Tenant cujo **único** `MANAGE` está numa área pessoal: `noValidManage` para não-dono **e** para o dono de área de outro membro; o reader **não** aceita `code = 'CUSTOM'`; `MANAGE` na raiz continua a única condição do caminho legado. | 3 asserções verdes. | L5-05 | G | Prova a C-2/C-3: a porta pública de prontidão do tenant permanece **sujeito-independente**. |
| **L5-07** | `test` | RF-08, RF-10 / INV-03 | **IT-36** | Dono `BLOCKED`, `REMOVED` e usuário bloqueado globalmente em tenant sem `MANAGE` na raiz ⇒ **negação**, nunca `200`, nunca "pronto"; pasta e documentos **intactos**. | 3 casos de negação verdes + dados intactos. | L5-06 | G | Sobrevivência de **dado** (RF-10) **não** vira sobrevivência de **acesso**. Um `BLOCKED`/`REMOVED` "pronto" trocaria o `503` correto por `404` num gate que é o alarme. |
| **L5-08** | `test` | RF-08 / INV-03 | **IT-38** | (a) dono em A pede leitura em B quebrado ⇒ 503; (b) token com `company_id` = B + `company_user_id` de A ⇒ **404 sem nenhum dado de B**. | 2 casos verdes; nenhuma linha de A em resposta. | L5-07 | G | O `companyUserId` vem do **portador do token** (`CompanyContext`), nunca de corpo, header ou query; a consulta carrega empresa no filtro **e** na junção. |
| **L5-09** | `backend` | RF-08 / **INV-03, INV-03b, INV-10** | IT-37, IT-10, IT-11, IT-19, IT-36, IT-39, IT-43 | A **única** ocorrência da regra de prontidão por sujeito (C-2), com reader **separado** para a consulta da exceção: `RootAccessStateReader.read(companyId, rootFolderId)` **não muda** (assinatura e semântica preservadas, continua exigindo `code = 'ROOT'` e tenant-scoping duplo). As três checagens declaradas uma a uma (C-3): **raiz-existe DURA**, **raiz-fechada DURA**, **`MANAGE` na raiz RELAXADA — só para o dono, com `MANAGE` efetivo na própria área pessoal, `ACTIVE`, mesma empresa**. | L5-01..L5-08 verdes; diff de `RootAccessStateReaderImpl` vazio. | L5-01, L5-04, L5-05, L5-06 | G | 🔴 A regra **não** pode ser duplicada em `document` e `access-control`. O reader novo declara a semântica **por sujeito** (a área pessoal **não** satisfaz o reader — INV-10). Nome, tipo de retorno e pacote do reader novo `[A CONFIRMAR]`. |
| **L5-10** | `backend` | RF-09, RF-08 / INV-11 | IT-18, IT-20, IT-41 | Envelope de D-E: exceção de domínio **dedicada** para a falha de prontidão, com código estável `ROOT_REPAIR_REQUIRED`, mensagem **neutra e fixa** que não distingue "raiz ausente" / "raiz aberta" / "raiz sem `MANAGE` válido", e motivo interno retido **apenas para o log**; **uma linha** de ramo em `handleBase` do `GlobalExceptionHandler` existente, da mesma forma que o ramo de `UserInactiveException`; os **dois** lançadores migrados (`FolderServiceImpl:594` e `DocumentServiceImpl:385`); motivo no log com request id e `company_id`. | IT-41 verde: corpo com `code` por campo, sem motivo interno, sem nome de tabela, sem id de tenant, sem stack trace; 503 genérico **sem** o código; motivo presente no **log**. | L5-04 | G | 🔴 Migrar **só** `FolderServiceImpl` deixa o 503 assimétrico e a distinção por campo verdadeira em um caminho e falsa no outro. **Sem advice novo, sem handler novo, sem segundo `@RestControllerAdvice`** (criaria ambiguidade de ordenação). Nome/pacote da exceção `[A CONFIRMAR]`; casa natural é ao lado de `RootImmutableException`, em `document/api/exception`. |
| **L5-11** | `test` | RF-08, RF-09 | **UT-05, UT-09** | UT-05: ramo de owner **com** grant nominal aceita; **sem** grant nominal, **sem** dono, ou membership inativa rejeita; `RootAccessState` interroga a **raiz**; raiz-fechada continua **dura** no ramo de owner. UT-09: código presente, sem stack trace, sem nome de tabela, sem id de tenant, **sem motivo interno**. | 2 UTs verdes, incluindo o caso de rebaixamento a `READ`. | L5-09, L5-10 | P | UT-09 é a que fixa que a mensagem é **neutra**: um teste que só verifica o código passa com a concatenação do motivo ainda no corpo. |
| **L5-12** | `test` | RF-09 | `RootClosedIT` | Atualização de expectativa: passa a asserir `$.code` em vez de `$.message containsString("ROOT_REPAIR_REQUIRED")`. | `RootClosedIT` verde. | L5-10 | P | 🔴 É o breaking change 11 da SPEC §7.2 (clientes que parseavam a mensagem passam a usar o campo de código). **Não é bug** — o campo de código é o contrato e o texto nunca foi contrato. O churn de mesmo tipo no frontend é feito em `L5-13`, não em L8. |
| **L5-13** | `harness` | RF-09 | IT-41, `driveErrors.spec.ts`, `BrowseViewListingState.spec.ts` | Migrar as **fixtures de 503 do frontend** (`frontend/src/modules/drive/model/driveErrors.ts:30` e as dezenas de fixtures de `BrowseViewListingState.spec.ts` com `'ROOT_REPAIR_REQUIRED: root is missing'` na mensagem) de mensagem para **campo**, no mesmo lote. `npm run test:run` e `npm run build` verdes. | Suíte frontend verde; `isRootRepairRequired` lendo `code`; zero fixture com o token na mensagem. | L5-10, L5-12 | M | 🔴 **O-7:** deixar isso para L8 deixa a suíte frontend vermelha entre L5 e L8. A detecção por mensagem vira caminho morto que ainda "funciona" por acidente enquanto a mensagem contiver o token. |
| **L5-14** | `harness` | — | IT-09..IT-12, IT-18..IT-20, IT-36..IT-41, IT-43, UT-05, UT-09 | H1 suíte completa; **IT-10 e IT-11 bloqueantes de release**; `TenantRootProvisioningGateIT`, `CompanyRootProvisioningIT` e `RootClosedIT` verdes (a exceção vive no gate de **leitura**, não na provisão); H6 review sem 🔴; H5.2 `brain_store` da propriedade normativa enfraquecida de SPEC §0.2; H4. | Relatório nomeando IT-10/IT-11 como bloqueantes; Brain gravado. | L5-01..L5-13 | G | Rollback: ramo de readiness = **Degrau 3**, e é a **primeira** resposta a qualquer suspeita de vazamento de readiness (reverter custa 503 a um grupo pequeno; deixar vaza custa um tenant aberto). Envelope: **corrige-se, não se reverte** — reverter é reexpor o motivo interno e quebrar o cliente por campo. |

**Critérios de pronto do lote L5.** Três negativos de readiness verdes e bloqueantes, IT-39 verde (raiz-existe e raiz-fechada duras), reader de tenant intocado, envelope com código por campo e sem motivo interno nos **dois** lançadores, fixtures de frontend migradas, suíte backend + frontend zeradas.

---

## 7. L6 — Contrato de DTO: `displayName` e `parentVisible`

**Objetivo do lote.** RF-06 (Q-3), e a rejeição de `parentId = null` na camada web já prepares em L3. **Esforço do lote: P.** Exige **L0 e L3 antes**; L1 pode vir antes ou depois, mas **antes de L8**.

**Ordem de escrita (TDD).** Não há teste de escrita de estado neste lote. *Antes do código:* `L6-01` (UT-08, parte `displayName`/`parentVisible`, mapper web **sem `MockMvc`** e **sem Spring**). *Depois do código:* `L6-03` (IT-31, IT-32).

| ID | Tipo | RF/INV | Teste(s) | Descrição | Critério de aceite verificável | Depende de | Esforço | Armadilha |
|---|---|---|---|---|---|---|---|---|
| **L6-01** | `test` | RF-06, RF-04 / INV-06, INV-14 | **UT-08** (segunda parte) | Mapper web sem `MockMvc` e sem Spring: `displayName` = rótulo fixo na área pessoal; `parentVisible = false` em pasta de primeiro nível e na área pessoal; `parentId` continua sendo o pai físico, **mesmo quando invisível**. | UT verde com as três asserções. | L3-11 | P | 🔴 Teste de mapper feito com `MockMvc` ou com contexto Spring prova o DTO pela camada web e **não** a regra de derivação. |
| **L6-02** | `backend` | RF-06 / INV-06 | UT-08, IT-31, IT-32 | `FolderResponseDTO` ganha `displayName` e `parentVisible`; `FolderTreeNodeDTO` e a resposta de breadcrumb seguem a **mesma** regra de ocultação. `displayName` **não** é persistido: no backend, o DTO carrega o rótulo como **derivado do predicado**, e a tradução por locale é do cliente. | IT-31 verde: `parentVisible = false` em primeiro nível e na área pessoal, `displayName` = rótulo fixo, pasta de segundo nível com `parentVisible = true` e pai que a listagem devolve. | L6-01, L1-03 | P | Rótulo fixo ≠ string no backend. A chave de i18n e a forma de entrega são decisão de **frontend** (L8) — no backend, o campo é o contrato. |
| **L6-03** | `test` | RF-06, RF-02 | **IT-31, IT-32** | IT-31 de pasta de primeiro nível e de área pessoal; IT-32 de renomear a área pessoal: `displayName` **inalterado** e detecção por dono **inalterada**. | 2 ITs verdes. | L6-02 | P | IT-32 é o que prova RF-02: renomear **não desfaz** a detecção. |
| **L6-04** | `harness` | — | IT-31, IT-32, UT-08 | H1 suíte completa; frontend `npm run test:run` + `npm run build` verdes no mesmo lote (contrato aditivo consumido pela tela); H6 review sem 🔴; H5.2 `brain_store`; H4. | Relatório com as duas suítes. | L6-01..L6-03 | P | 🔴 **Rollback: não remover `displayName`/`parentVisible`.** São additive e retrocompatíveis; removê-los é breaking change desnecessário (SPEC §10.2, pós-rollback obrigatório). |

**Critérios de pronto do lote L6.** Dois campos no DTO e nas três formas de payload, rótulo fixo derivado do predicado, `parentVisible` correto em primeiro e segundo nível, renomeação não altera rótulo nem detecção, suíte zerada.

---

## 8. L7 — Gates de CI: G-01 (reescrito por D-B), G-02, G-03

**Objetivo do lote.** RF-11. O gate de estado é o **detector de deriva** de VETO-1/VETO-2 e de toda a forma escolhida por D-B. **Esforço do lote: M.** **L0..L6 antes de L7** — G-01 afirma estado que os lotes anteriores produzem; rodando antes, dá vermelho falso e o time aprende a ignorar o gate (O-3, a forma mais cara de um gate inútil).

**Ordem de escrita (TDD).** As classes de gate **são** o artefato de teste. A ordem é: (1) as **queries** de detecção e as asserções de contagem exata e nomeação, contra base com violação fabricada; (2) os **negativos** de G-02; (3) a classe de convergência, com o caso `atlas-demo`.

| ID | Tipo | RF/INV | Teste(s) | Descrição | Critério de aceite verificável | Depende de | Esforço | Armadilha |
|---|---|---|---|---|---|---|---|---|
| **L7-01** | `gate` | RF-11 / **INV-01, INV-02, INV-17, INV-18, INV-19** | **G-01**, **IT-42** | `PersonalFolderGateIT` reescrito por D-B. Existência **e estado**: (a) `ACTIVE` sem pasta pessoal; (b) para toda área pessoal — `inherit_permissions = FALSE`, **atributo de não-compartilhável efetivo = predicado derivado de D-B** (nenhum `node_grant` cujo sujeito não seja o dono, nenhum segundo `MANAGE`), `parent_id` = raiz da **mesma** empresa; (c) exclusividade de `parent_id IS NULL` em escala **global** (**IT-50**); (d) nenhum nó com `parent_id` apontando para nó de **outra** `company_id` (**IT-49**). Contagem exata, offenders limitados a 50, mensagem **nomeando** `slug` do tenant + `company_user_id`. | Gate passa em base sadia; falha nomeando contra violação fabricada; contagem exata com dump de 50. | L6-04 | M | 🔴 Com a forma (a) de C-5 o gate consultaria coluna que não existe; com a forma (b), coluna que ninguém consulta. A query reescrita afirma a **derivação**, verificável por `node_grant`. **IT-50 não é prova de INV-19 em banco** — a prova é IT-45. **IT-49 detecta e nomeia, não impede** (dívida 13): nenhuma constraint amarra o par. |
| **L7-02** | `gate` | RF-11, RF-10 | **G-02** | Negativos do gate, no mesmo formato: `PENDING_INVITE`, `BLOCKED` e `REMOVED` **não** são offense. | Gate verde com os três estados presentes e sem pasta. | L7-01 | P | 🔴 São os negativos que impedem o gate de virar falso-positivo sobre convidado nunca ativado. Sem eles, o gate ensina a ser ignorado. `REMOVED` não é offense porque a área **sobrevive** (RF-10). |
| **L7-03** | `gate` | RF-11, RF-03 / **INV-01** | **G-03** | `PersonalFolderConvergenceMigrationIT` — classe **separada**, **sem `@BeforeEach` que trunque**: executa o **script real** de backfill e depois exige a query do gate vazia, **incluindo** o tenant `atlas-demo` (vítima original do bug `acl-seed-tenant-no-root`). | Query do gate volta vazia após o script, `atlas-demo` incluído. | L7-01, L2-04 | M | 🔴 **R-5, probabilidade Alta se omitido.** `@BeforeEach` com `DatabaseCleaner.reset()` trunca tudo, e um gate que nunca observa o estado pós-seed de um banco recém-migrado dá **verde falso** sobre migration sem backfill. Mesmo precedente de `TenantRootConvergenceMigrationIT`. |
| **L7-04** | `gate` | RF-11, RF-03 / INV-01, INV-15 | **IT-25, IT-26, IT-27** (par transacional) | Caso irmão de `TenantAdminRootGrantTransactionIT` para o listener da área pessoal: falha de provisioning **rola a membership**; publicação fora de transação **falha alto**. | 2 ITs verdes, no formato do caso existente. | L7-01, L3-12 | M | O gate não substitui este teste: prova `MANDATORY`, não estado. |
| **L7-05** | `doc` | RF-11, RF-12 | G-01, G-06, IT-42 | Carregar a **advertência de gate** nos artefatos de CI: IT-50 **não** é prova de INV-19 em banco (a prova é IT-45); **IT-05/IT-06 não são evidência de INV-02** (medem leitura por terceiro no estado provisionado). O par obrigatório de prova de isolamento é IT-05/06 (estado provisionado) + IT-33/34 (após tentativa de mutação pelo dono) + IT-42 (drift em CI) + **IT-48** (residência no domínio). | Advertência escrita no gate de release e no relatório; nenhum artefato de CI credita IT-05/06 como prova de isolamento. | L7-01 | P | 🔴 **R-11.** Um gate que conte IT-05/06 como prova de isolamento e dispense IT-33/34 está medindo o estado errado. E um gate que dispense a IT-48 pode ser verde com o veto na camada errada. |
| **L7-06** | `harness` | — | G-01, G-02, G-03, IT-42, IT-49, IT-50 | H1 suíte completa com os três gates verdes; H6 review sem 🔴; H5.2 `brain_store`; H4. | Relatório de harness com os três gates nomeados. | L7-01..L7-05 | M | 🔴 **Gate não tem rollback: remover um gate é remover a detecção.** Se o gate dá falso positivo, corrige-se o gate, nunca desligá-lo. Em incidente, ele **continua rodando** — é o Degrau 2 que depende dele. |

**Critérios de pronto do lote L7.** Três classes de gate verdes (uma sem `@BeforeEach` troncante), advertência de gate escrita, caso transacional irmão verde, review sem 🔴.

---

## 9. L8 — Frontend (M-25) + harness E2E greenfield

**Objetivo do lote.** Consumir o contrato: raiz oculta, "Meus Documentos" como entrada de primeiro nível, rótulo fixo, `displayName`/`parentVisible`, seletor de destino, tela de 503 distinguida, e os controles de herança e de mover **ausentes** sobre a área pessoal (VETO-1/VETO-2/VETO-3 refletidos, não escondidos). **Esforço do lote: G.** Exige **L1, L3, L4, L5 e L6 todas antes**. **Único lote com H3 obrigatório.**

**Achado de materialização que muda o tamanho deste lote.** O frontend **existe** e já entrega parte do que RF-09 exige: `frontend/src/i18n/messages/pt-BR.ts:754` já tem `browse.errors.rootRepair` e `browse.recovery.escalate`/`escalateHint` — a tela de 503 distinguida **já existe**; o que falta é **realinhar com o campo de código** (feito em L5, `L5-13`). E `pt-BR.ts:754` nomeia a causa interna ("a pasta raiz desta empresa não foi criada") — pendência de produto/UX em §9, **não** reabrição de Q-6.

**Ordem de escrita (TDD).** Não há teste de escrita de estado. *Antes do código:* atualização de expectativa dos specs que fixam o comportamento antigo. *Depois do código:* `npm run test:run` + `npm run build` verdes; **H3 ao final**.

| ID | Tipo | RF/INV | Teste(s) | Descrição | Critério de aceite verificável | Depende de | Esforço | Armadilha |
|---|---|---|---|---|---|---|---|---|
| **L8-01** | `test` | RF-01, RF-09 / INV-06, INV-07 | specs de `useDriveBrowse`, `FolderTreeView`, `FolderBreadcrumb`, `useFolderStore` | Atualização de expectativa dos testes frontend que fixam a raiz como nó e como primeiro item (`pt-BR.ts:509`, "Raiz"). | Specs verdes; diff **só** de expectativa, revisado explicitamente. | L1-08, L6-04 | P | Mesma disciplina do backend: revisar para que ninguém "conserte" o filtro em vez do teste. |
| **L8-02** | `frontend` | RF-01 / **INV-06, INV-07** | L8-01 | Renderização **sem ancestral sintético**; grade e árvore começando no primeiro nível; breadcrumb sem crumb de raiz. | Na UI, nenhum nó "Raiz"; breadcrumb de pasta de primeiro nível com 1 item. | L8-01 | G | A navegação de topo passa a ser a **própria tela** (o grid); não existe mais "voltar ao topo" por clique. É regressão de navegação assumida (ADR §5.2 item 2). |
| **L8-03** | `frontend` | RF-02, RF-05, RF-06 | IT-31, IT-32 (consumidos) | Entrada "Meus Documentos" de primeiro nível com rótulo fixo e ícone de privado; `displayName`/`parentVisible` consumidos; item de primeiro nível **não arrastável**. | Entrada visível para o dono, ausente para terceiros; rótulo fixo que não muda ao renomear. | L6-02, L3-11 | G | A área pessoal **é** a mesma entidade `folders` com atalho de UI — não é recurso próprio e não há "criar pasta pessoal" no produto (ADR §6 item 5). |
| **L8-04** | `frontend` | RF-04 / **INV-14** | IT-23 (consumido) | Destino escolhido no "Nova pasta" (variante **A** do ADR §3.5.2): seletor de pastas graváveis visíveis, **nunca** `parentId = null`. | "Nova pasta" abre seletor; nenhuma requisição com `parentId` nulo. | L3-13 | G | 🔴 Variante **B** (botão por linha) é **inviável** no topo sem um cartão que finja ser nó — recria o ancestral sintético removido. Variante **C** só como ação dentro de "Meus Documentos". |
| **L8-05** | `frontend` | RF-07, RF-12 / **INV-02, INV-17, INV-18** | IT-33, IT-34, IT-44 (consumidos) | Ação de **compartilhar** ausente ou desabilitada com texto explicativo; controles de **herança** e de **mover** **ausentes** sobre a área pessoal. | Nenhum controle que o backend recusa está disponível na área pessoal. | L4-05, L4-07 | G | 🔴 A UI **reflete** o backend, não o esconde. E os controles **somem** (VETO-1/VETO-2), enquanto o movimento de **subpasta interna** (VETO-3) **continua disponível** — cortar os dois quebra o fluxo de organização. |
| **L8-06** | `frontend` | RF-05, RF-09 | IT-41 (consumido) | Tela de 503 **distinguida** realinhada ao campo de código (`driveErrors.ts:30` passa a ler `code`); 503 genérico **não** apresentado como `ROOT_REPAIR_REQUIRED`; mensagem sem retry cego, sem reticências, sem ação indisponível. | Na UI, estado de tenant quebrado distinto de erro genérico; detecção por **campo**. | L5-13 | G | 🔴 **R-9 residual:** o risco não é a tela não entrar — ela já existe. É a **incoerência de detecção** (mensagem vs campo), tratada em L5+L8 como par. É por isso que L5 e L8 não podem atrasar um em relação ao outro. |
| **L8-07** | `frontend` | RF-05 | IT-04, IT-08 (consumidos) | Área pessoal como **pasta inicial** quando não há nenhuma pasta visível; empty state com CTA "Criar minha primeira pasta" cujo destino padrão é "Meus Documentos". | Com zero pastas visíveis, a tela mostra a entrada "Meus Documentos" e o CTA cria dentro dela. | L8-03 | P | A tela **não pode** mostrar "pasta raiz não encontrada" nem spinner. A raiz é invisível por desenho, não por falha. |
| **L8-08** | `frontend` | — | — | i18n completo, **zero literal** em template, script, placeholder, `aria-label` e tooltip. | `vue-tsc` e lint verdes; nenhuma string fora de `pt-BR.ts`/`en-US.ts`. | L8-02..L8-07 | P | Rótulo e chave de i18n são decisão de UX + frontend (§9 item 7); no backend, o campo é o contrato. |
| **L8-09** | `harness` | RF-01..RF-13 | H3 — 12 passos | **H3 E2E Greenfield obrigatório**: DB wipe, backend `:8080` + frontend `:5173`, fluxo de **re-cadastro completo pela UI (não por API)**. Em cada passo: Network sem `/api/api/` e sem 4xx/5xx inesperado; Console com **zero `[ERROR]`** e **zero `[WARN]`**; snapshot com elementos e dados populados; screenshot contra `frontend-coding-standards.md`; responsivo 1280×800 e 375×800; acessibilidade básica. Screenshots em `.spec/backend/document/harness/`. | Relatório com os 12 passos, contagens de Network/Console e os screenshots anexados. | L8-01..L8-08 | G | 🔴 **H3 é o único harness que pega tela quebrada, rota duplicada, header faltando, i18n não aplicado e dado não populado.** Nenhum teste unitário ou IT pega. É aqui que a ausência da tela de 503 vira falha de aceite, como RF-09 exige. |
| **L8-10** | `harness` | — | H5.1 | Encerramento limpo: `lsof -ti :8080` → conferir owner com `ps -o pid,command` → `kill` pelo PID; idem `:5173`. **Nunca `pkill -f`**. Saída do `lsof` **antes e depois** anexada. | `:8080` e `:5173` livres na saída; evidência anexada. Se a porta pertence a **outro** projeto, declarar a ocupação e usar porta alternativa — derrubar stack alheio é **incidente a reportar**, não nota de rodapé. | L8-09 | P | 🔴 `pkill -f` casa por **command line**, não por porta, e já derrubou o stack de `~/wsProjeto/hive` (B8.3). O único caminho aceito é `lsof` → `ps` → `kill` pelo PID. |
| **L8-11** | `harness` | — | — | H1 suíte completa (backend + frontend); H6 code review sem 🔴; H5.2 `brain_store` da lição do lote; H4 avaliação contínua com H4.2 classificando melhorias em P1/P2/P3. | Relatório final com as duas suítes, review e Brain; pendências classificadas. | L8-09, L8-10 | G | Rollback do lote = **Degrau 1**: remover a entrada "Meus Documentos" e o roteamento. Pastas, documentos e grants intocados. Cobre R-6, R-7 e R-9. |

**Critérios de pronto do lote L8.** Raiz ausente em toda a tela, entrada "Meus Documentos" com rótulo fixo e não arrastável, `displayName`/`parentVisible` consumidos, controles recusados pelo backend ausentes na UI, 503 lido por campo, i18n zero literal, H3 de 12 passos verde, processos encerrados por porta, review sem 🔴.

---

## 10. Tabela de rastreabilidade — RF → microtask(s) → IT(s) → gate

| RF | Microtask(s) do backlog | IT(s) | Gate | Lote primário |
|---|---|---|---|---|
| **RF-01** ocultar raiz | L1-01, L1-02, L1-03, L1-04, L1-05, L1-06, L1-07, L1-08 | IT-01, IT-02, IT-03, IT-17, IT-29, IT-30 | **G-04** | **L1** |
| **RF-02** nome derivado | L0-06, L3-04, L3-05, L3-11, L6-02, L6-03 | IT-04, IT-16, IT-31, IT-32 | G-01 | **L3** |
| **RF-03** provisão transacional | L3-01, L3-02, L3-03, L3-11, L3-12, L7-03, L7-04 | IT-25, IT-26, IT-27, IT-28 | G-01, G-03 | **L3** |
| **RF-04** ciclo de vida | L1-07, L3-07, L3-09, L3-13, L3-16, L4-04 | IT-17, IT-23, IT-24, IT-30, IT-35 | — | **L3** |
| **RF-05** pasta inicial | L0-01, L0-02, L0-04, L0-05, L3-03, L3-05, L3-11, L3-12, L8-07 | IT-04, IT-08, IT-12 | G-01, G-02 | **L3** |
| **RF-06** contrato de DTO | L6-01, L6-02, L6-03 | IT-31, IT-32 | — | **L6** |
| **RF-07** não compartilhável (predicado derivado) | L0-06, L4-07, L4-08, L4-10, L4-11 | IT-07, IT-13, IT-14, IT-15, IT-44 | G-01 (via IT-42) | **L4** |
| **RF-08** exceção por owner | L3-10, L5-01..L5-09, L5-14 | IT-09, IT-10, IT-11, IT-12, IT-18, IT-19, IT-36, IT-37, IT-38, IT-39, IT-43 | — | **L5** |
| **RF-09** 503 distinguido | L5-10, L5-11, L5-12, L5-13, L8-06 | IT-18, IT-20, IT-41 | — | **L5** |
| **RF-10** sobrevivência | L3-08, L3-09, L7-02 | IT-21, IT-36 | G-02 | **L3** |
| **RF-11** gate de CI | L7-01, L7-02, L7-03, L7-04, L7-05, L7-06 | IT-42, IT-49, IT-50 | G-01, G-02, G-03, G-04, G-05, G-06 | **L7** |
| **RF-12** veto de escrita | L3-14, L4-01..L4-06, L4-09, L7-05 | IT-33, IT-34, IT-35, IT-44, **IT-48** | G-06, G-01 (estado) | **L4** |
| **RF-13** CHECK endurecido | L2-01..L2-06, L7-01 | IT-40, IT-45, IT-46, IT-47 | G-01 (IT-50), G-03-análogo | **L2** |

**Cobertura: 13/13 RF com lote primário e com pelo menos um artefato de teste. Nenhum RF órfão.**

### 10.1 As 20 invariantes

| INV | Microtask(s) | IT(s)/UT(s)/gate que a fixam | Lote que a torna verdadeira |
|---|---|---|---|
| **INV-01** | L0-01, L0-05, L3-01, L3-02, L3-03, L3-11, L3-12, L7-01, L7-03, L7-04 | IT-04, IT-25, IT-26, IT-28, G-01, G-03, UT-L0-02 | L3 (+ L0 unicidade) |
| **INV-02** | L3-06, L3-16, L4-01, L4-02, L4-03, L4-04, L7-01, L7-05 | IT-05, IT-06, IT-22, IT-33, IT-34, IT-42, **IT-48** | L4 (escrita) + L3 (provisionado) |
| **INV-03** | L5-01, L5-02, L5-03, L5-07, L5-09 | IT-09, IT-10, IT-11, IT-36, IT-37, IT-43, UT-05 | L5 |
| **INV-03b** | L5-04, L5-09, L5-11 | IT-39, UT-05 | L5 |
| **INV-04** | L0-06, L4-07, L4-08, L4-10, L4-11 | IT-13, IT-14, IT-15, IT-44, IT-42 | L4 (recusa) + L0 (predicado derivado) |
| **INV-05** | L0-01, L0-03, L0-04, L0-05, L3-04, L3-05, L3-11 | IT-04, IT-16, UT-06, UT-L0-01/02 | L3 (+ L0) |
| **INV-06** | L1-01, L1-03, L1-04, L1-05, L1-06, L8-02 | IT-01, IT-02, IT-03, G-04 | L1 |
| **INV-07** | L1-02, L1-03, L8-02 | IT-17 | L1 |
| **INV-08** | L1-03, L5-09, L5-14 | IT-18 | L1 + L5 |
| **INV-09** | L1-03, L1-05, L1-06 | IT-01 | L1 |
| **INV-10** | L5-05, L5-06, L5-09 | IT-19, IT-43 | L5 |
| **INV-11** | L1-03, L5-10 | IT-20, regressão da suíte de projeção | L1 + L5 |
| **INV-12** | L3-08, L3-09 | IT-21, IT-36 | L3 |
| **INV-13** | L3-08 | IT-08 | L3 |
| **INV-14** | L3-07, L3-09, L3-13 | IT-23, IT-24, UT-04 | L3 |
| **INV-15** | L2-06, L3-01, L3-03, L3-11 | IT-25, UT-07 | L3 |
| **INV-16** | L1-01, L1-03, L1-04, L7-05 | G-04, code review | L1 (regra) + code review |
| **INV-17** | L4-01, L4-02, L4-05, L4-06, L4-09, L4-11, L7-01 | IT-33, IT-44, IT-42, **IT-48**, G-06, UT-10 | L4 |
| **INV-18** | L4-01, L4-03, L4-04, L4-05, L4-06, L4-09, L4-11, L7-01 | IT-34, IT-35, IT-42, **IT-48**, G-06, UT-11 | L4 |
| **INV-19** | L2-01, L2-02, L2-03, L2-04, L2-05, L2-06, L7-01 | IT-45, IT-46, IT-47, IT-40, IT-50 | L2 |

**Cobertura: 20/20 invariantes com lote e com artefato de teste. Nenhuma invariante órfã.**

### 10.2 As 50 ITs

| Lote | ITs | Qtd |
|---|---|---|
| L1 | IT-01, IT-02, IT-03, IT-17, IT-29, IT-30 | 6 |
| L2 | IT-40, IT-45, IT-46, IT-47 | 4 |
| L3 | IT-04, IT-05, IT-06, IT-08, IT-16, IT-21, IT-22, IT-23, IT-24, IT-25, IT-26, IT-27, IT-28 | 13 |
| L4 | IT-07, IT-13, IT-14, IT-15, IT-33, IT-34, IT-35, IT-44, **IT-48** | 9 |
| L5 | IT-09, IT-10, IT-11, IT-12, IT-18, IT-19, IT-20, IT-36, IT-37, IT-38, IT-39, IT-41, IT-43 | 13 |
| L6 | IT-31, IT-32 | 2 |
| L7 | IT-42, IT-49, IT-50 | 3 |
| **Total** | | **50** |

IT-09 e IT-12 são **escritas em L3** (`L3-10`, o positivo de RF-08) e **executadas de novo em L5** (`L5-14`, com os negativos IT-10/IT-11/IT-37): o positivo sem os negativos é o que produz a implementação "existe pasta pessoal ⇒ tenant pronto", que C-1 substitui e que a SPEC **proíbe textualmente**.

### 10.3 Os testes unitários

| ID | Microtask | Lote |
|---|---|---|
| UT-01, UT-02, UT-03 | L1-05 | L1 |
| UT-04 | L3-07 | L3 |
| UT-05 | L5-11 | L5 |
| UT-06 | L3-04 | L3 |
| UT-07 | L3-03 | L3 |
| UT-08 (parte `parentId` nulo) | L6-01 | L6 |
| UT-08 (parte `displayName`/`parentVisible`) | L6-01 | L6 |
| UT-09 | L5-11 | L5 |
| UT-10 | L4-06 | L4 |
| UT-11 | L4-06 | L4 |
| **Total (matriz da SPEC)** | | **11/11** |

**Dois UTs fora da matriz de 11**, exigidos pelo PLAN §2.1 e registrados aqui para que não sejam lidos como órfãos nem como aumento escopado: `UT-L0-01` (mapeamento do VO/conversor com dono presente e nulo — `L0-04`) e `UT-L0-02` (unicidade por índice — `L0-05`). Ambos são **gate de schema/constraint** traduzido para UT, e nenhum dos dois é lógica de aplicação.

### 10.4 Os 6 gates

| Gate | Microtask | Lote de primeira aparição | Por que não espera L7 |
|---|---|---|---|
| G-04 detector de raiz | L1-01 | **L1** | É o critério de aceite de RF-01; depois de L7 ele não detecta nada (R-6) |
| G-05 schema × entidade | L0-03 | **L0** | TD-01: sem coluna na migration, o build quebra no lote que a criou |
| G-06 detector de bypass do veto | L4-09 | **L4** | Ancorado nos dois pontos de escrita de M-26; detector que chega depois do veto não impede o bypass, apenas o documenta (R-12) |
| G-01 estado de área pessoal | L7-01 | **L7** | Afirma estado produzido por L0–L4; antes disso dá vermelho falso (O-3) |
| G-02 negativos do gate | L7-02 | **L7** | Idem |
| G-03 convergência | L7-03 | **L7** | Só vale depois de L3, porque compara o script com o caminho de produção (O-4) |

**Cobertura: 6/6 gates com microtask própria. Nenhum gate órfão.**

### 10.5 Resultado da checagem de órfãos

| Elemento | Total | Coberto | Órfão |
|---|---|---|---|
| RF | 13 | 13 | **0** |
| INV (INV-01..19 + INV-03b) | 20 | 20 | **0** |
| IT | 50 | 50 | **0** |
| UT (matriz da SPEC) | 11 | 11 | **0** |
| Gates | 6 | 6 | **0** |
| Microtasks do backlog | **87** (L0: 7 · L1: 9 · L2: 8 · L3: 16 · L4: 12 · L5: 14 · L6: 4 · L7: 6 · L8: 11) | — | — |

**Nenhum órfão declarado.** Três itens ficam **fora** do backlog por serem responsabilidade de outro papel, e estão listados em §12 e não como microtasks: a correção do `ADR-022` (§9 item 11 da SPEC, arquiteto, pré-requisito de RF-13), o nome/versão das três migrations e o nome da coluna de dono (§12.2, implementação, no momento da escrita).


---

## 11. Como os 9 lotes viram entrega

### 11.1 Sequência e trilha crítica

```
L0 (coluna de dono + D-B no mapa) ──┬──> L1 (filtro da raiz) ──┐
                                    │                          │
                                    ├──> L2 (RF-13 + backfill) ├──> L3 (nome + provisão + grant)
                                    │         ^                │            │
                                    │         │                │            ├──> L4 (negações de escrita)
                                    │         └────────────────┘            │            │
                                    └──> (L5 e L6 também dependem)          │            v
                                                                            v
                                                                      L5 (readiness + 503)
                                                                            │
                                                              ┌─────────────┴─────────────┐
                                                              v                           v
                                                           L6 (DTO)                  L8 (frontend)
                                                              └─────────────┬─────────────┘
                                                                            v
                                                                     L7 (gates G-01/02/03)
```

**Trilha crítica, se algo atrasar:** `L3 → L4 → L5 → L8`. É a trilha que carrega as três invariantes de segurança (INV-02, INV-17, INV-18) e a disponibilidade. O adiamento **preferível** é de **L1 e L6**, que são de exibição e de contrato aditivo.

### 11.2 Critérios de pronto por lote

| Lote | Portão de saída obrigatório | Bloqueante de release? |
|---|---|---|
| **L0** | `SchemaAlignmentTest` verde **com prova por mutação**; suíte completa zerada; review sem 🔴 | Não |
| **L1** | G-04 verde; IT-17 provando cascata íntegra; `GET /{id}` da raiz ainda `200`; dois testes de expectativa atualizados e revisados; suíte backend **e** frontend zeradas | Não |
| **L2** | IT-45/46/47 verdes; IT-40 verde; migrations aplicam **do zero**; reversão nomeada e sem perda | Não |
| **L3** | Os **4** caminhos de onboarding criam a área; IT-25..28 verdes; `name` derivado válido para entrada patológica; zero SQL de ACL novo; suíte zerada | Não |
| **L4** | **IT-48 verde sem `MockMvc`**; IT-33/34/35 verdes com `ATLAS_ACL_L1_STAGE=B`; IT-07/13/14/15/44 verdes **sem `500`**; G-06 verde nos dois pontos; review sem 🔴 **com as quatro proibições verificadas nominalmente** | **SIM — IT-48** |
| **L5** | IT-37 com os **três** casos; **IT-10 e IT-11** verdes; IT-39 verde; reader de tenant intocado; envelope com código por campo e sem motivo interno nos **dois** lançadores; fixtures de frontend migradas; suíte backend **e** frontend zeradas | **SIM — IT-10, IT-11** |
| **L6** | `parentVisible` correto em primeiro e segundo nível; `displayName` fixo na área pessoal e inalterado por renomeação; suíte zerada | Não |
| **L7** | Três classes de gate verdes, uma **sem `@BeforeEach` troncante** e com o caso `atlas-demo`; advertência de gate escrita; caso transacional irmão verde | Não |
| **L8** | H3 de 12 passos verde; Network 0 erros; Console 0 `[ERROR]`/0 `[WARN]`; snapshots e screenshots anexados; processos encerrados **por porta** com evidência; review sem 🔴 | Não |

**Gate de release consolidado (H6).** `mvn clean install -Dintegration.test.skip=false -Pintegration` com **0 falhas, 0 erros, 0 skips não-autorizados**, incluindo obrigatoriamente: IT-10 e IT-11 (negativas de readiness), IT-33, IT-34 e IT-37 (negativas de veto), IT-05, IT-06 e IT-22 (negativas de visibilidade), IT-45, IT-46 e IT-47 (banco de RF-13), **IT-48** (residência do veto) e as checagens IT-49/IT-50 dentro de G-01. Cobertura mínima: 80% de service, 90% de domain.

### 11.3 O que acontece se um lote falhar no meio

**Regra: rollback do lote, sem seguir.** Um lote que falha no meio não é "corrigido e一目ido"; é revertido, e a correção só é reentrada depois, com a causa raiz registrada.

| Situação | Ação |
|---|---|
| Suíte falha **dentro** do lote (H1.2) | **PARAR.** Reportar `classe:linha` + mensagem + stack + suíte. Diagnosticar causa raiz. Corrigir teste **ou** código. Re-rodar a suíte completa. `brain_store` da lição. **Não avançar com falha.** |
| Code review aponta 🔴 | Corrigir e re-invocar o reviewer. Máximo de **3 iterações**; depois escalar para revisão manual. |
| Code review aponta 🟡 | Avaliar caso a caso; corrigir o aplicável ou justificar por escrito. |
| Lote passa mas o **lote seguinte** falha por dependência | Reverter o lote que introduziu a mudança, **não** o seguinte. A ordem do grafo é o que atribui a causa. |
| Migração de L2 aborta em ambiente já violado | **Incidente de dado**, não rollback de schema: o erro nomeia empresa e pasta. As três alternativas de reparo de RF-13 **não são mecânicas** e exigem decisão de produto. |
| Gate de L7 dá falso positivo | **Corrigir o gate**, nunca desligá-lo. Remover um gate é remover a detecção. |
| H3 de L8 falha | Reverter para o lote que introduziu a mudança de tela; o rollback padrão de exibição é o **Degrau 1** (remover a entrada e o roteamento). |

### 11.4 Ponto de rollback por lote

| Lote | Reversão | Dimensão de dados |
|---|---|---|
| **L0** | Remover a migration da coluna de dono | **Zero enquanto nenhuma linha tiver a coluna preenchida.** Depois de L2/L3 é o **Degrau 4**, com perda de identidade de dono — último recurso, exige plano de restauração escrito antes |
| **L1** | Remover o predicado da projeção (**Degrau 1**) | Zero |
| **L2** | Endurecimento do CHECK: migration nova que restaura a forma anterior, **sem tocar linha**, com a detecção rodada antes e IT-46 confirmada depois. Backfill: **desligar o script** — **nunca** apagar as pastas que ele criou | Zero no endurecimento. **Apagar pastas do backfill é perda de dado de usuário e é proibido** |
| **L3** | Desligar o consumidor novo (**Degrau 2**), **sem purge** | Zero. INV-01 fica violada por construção e **o gate G-01 tem de continuar rodando** durante e depois do rollback |
| **L4** | Reverter o código do lote | Zero — os vetos são fail-closed e recusam **antes** de escrever. ⚠️ Reverter **reabre B-1 e B-2 em produção**; não é reversão por decisão de negócio, e a consequência de segurança precisa ser comunicada |
| **L5** | Ramo de readiness: **Degrau 3**, primeira resposta a qualquer suspeita de vazamento. Envelope: **corrige-se, não se reverte** | Zero |
| **L6** | Reverter o lote inteiro | Zero. 🔴 **Não remover** `displayName`/`parentVisible` em rollback de nada — são additive |
| **L7** | — | Remover um gate é remover a detecção; em incidente ele **continua rodando** |
| **L8** | Remover a entrada "Meus Documentos" e o roteamento (**Degrau 1**) | Zero |

**Ordem de decisão em incidente, consolidada:** L8 (degrau de exibição) → L3 (degrau de provisão) → L5 (degrau de readiness) →, só com plano escrito, L2 (degrau de CHECK, sem perda) e L0 (degrau de coluna, com perda). L4 e L7 não têm rollback próprio.

### 11.5 Harness por lote — resumo operacional

| Lote | H1 suíte completa | H4 avaliação contínua | H5.1 encerramento de processo | H3 E2E greenfield | H5.2 Brain |
|---|---|---|---|---|---|
| L0 | obrigatório | obrigatório | se subir banco | — | D-B |
| L1 | obrigatório + `npm run test:run` + `npm run build` | obrigatório | se subir banco | — | filtro no `ProjectionStep` |
| L2 | obrigatório + migrations do zero | obrigatório | **se subir banco** | — | detecção que falha alto |
| L3 | obrigatório | obrigatório | se subir banco | — | padrão de helper único |
| L4 | obrigatório, com stage B explícito | obrigatório | se subir banco | — | padrão "veto de nó estrutural" |
| L5 | obrigatório + `npm run test:run` + `npm run build` | obrigatório | se subir banco | — | propriedade normativa enfraquecida |
| L6 | obrigatório + frontend | obrigatório | se subir banco | — | contrato aditivo |
| L7 | obrigatório, três gates | obrigatório | se subir banco | — | armadilha do `@BeforeEach` |
| L8 | obrigatório | obrigatório | **obrigatório** (H5.1, por porta) | **OBRIGATÓRIO — 12 passos** | lição do lote |

Para **L0..L7** o H3 é parcialmente aplicável: não há tela nova para percorrer, mas o backend muda o contrato que a tela existente consome. O mínimo sem H3 completo está na coluna H1. O H3 completo é de **L8**, e é lá que a ausência da tela de 503 vira falha de aceite, como RF-09 exige.

---

## 12. Pendências que **não** são tarefas deste backlog

**Nenhuma delas entra no backlog de engenharia.** As duas primeiras bloqueiam **produção**; nenhuma bloqueia **merge**.

### 12.1 Bloqueante de produção, e não é tarefa de engenharia

| # | Pendência | Quem resolve | Bloqueia | Por que não é microtask |
|---|---|---|---|---|
| **1** | 🔴 **DONO DE PRODUTO nomeado** para a retenção / purga da área pessoal de membership `REMOVED` (Q-5 = SOBREVIVE) | **Produto** | **Produção.** Não bloqueia merge | A decisão técnica está **tomada e testada** (IT-21 em `L3-09`, IT-36 em `L5-07`): a área sobrevive, a pasta e os documentos permanecem, e o gate G-02 já garante que `REMOVED` não é offense. O que falta é o **nome de quem decide a retenção** — um compromisso de produto, não uma linha de código. Escrever uma microtask aqui seria fabricar trabalho de engenharia para uma decisão de política de dado. |

### 12.2 Runbook — `[A CONFIRMAR]` e decisões de materialização

| # | Pendência | Quem resolve | Bloqueia | Referência |
|---|---|---|---|---|
| **2** | **Nomes e versões das 3 migrations** (coluna de dono, backfill, RF-13) | Implementação, no momento da escrita | **Runbook de produção** | Padrão, ordem interna e justificativa do número estão em D-C (PLAN §1). A data é a da escrita e o número é o primeiro livre do módulo `document` na data. Nenhum nome é inventado aqui. |
| **3** | **Nome da coluna de dono** em `folders` | Implementação, contra `FolderEntity`/VO reais | Nada | Nome de trabalho do ADR é `owner_company_user_id`; precisa ser confirmado contra a nomenclatura já adotada em `document/impl` (`L0-02`) |
| **4** | **Forma literal do CHECK endurecido** | Implementação | Nada | A SPEC fixa o **efeito** (INV-19); a redação é confirmada contra a forma vigente no schema no momento de escrever a migration (`L2-05`) |
| **5** | **Chave de i18n do rótulo exibido** ("Meus Documentos") e forma de entrega | UX + frontend | Nada no backend | `displayName` é o campo de contrato; no backend o rótulo é derivado do predicado e a tradução é do cliente (`L6-02`, `L8-08`) |
| **6** | **Local físico da regra de derivação do `name`** | Implementação | Nada | VO `Folder`, `api` do domínio ou componente dedicado em `impl`. O comportamento é coberto por UT-06 e IT-16 independentemente do lugar (`L3-04`) |
| **7** | **Texto da tela de 503** (`frontend/src/i18n/messages/pt-BR.ts:754`: *"A pasta raiz desta empresa não foi criada"*) | **Produto + UX**, em L8 | Nada | C-6 proíbe a distinção de causa no **corpo** da API, e o corpo vai ficar neutro. O texto de tela nomeia a causa interna ao **usuário** — o mesmo antidirigido, no lado da UI. `[A CONFIRMAR]`: reescrever para não nomear a causa interna e continuar acionável, **ou** registrar aceitação explícita. **Não** é reabrição de Q-6 (`L8-06`) |
| **8** | **Correção do `ADR-022` em dois pontos** | Arquiteto | **Pré-requisito de RF-13** por decisão da SPEC §9 item 11 | (i) a garantia citada como dada é tecnicamente falsa; (ii) com Q-8 ela volta a ser verdadeira **por migration**, não por restrição já existente. Fora do backlog de engenharia; o ADR **não** foi editado aqui |
| **9** | **Status do `shareable` alvo** (403 vs 400 de contrato) | Implementação | Nada | Caminho **teoricamente inalcançável** nesta entrega: Q-4 é permanente e não existe endpoint que produza a transição. Definir o registro de status **sem** criar endpoint para produzi-lo |
| **10** | **Estágio de permissão do ambiente alvo** | Operação | Nada na arquitetura | **O que já está fixado e independe da resposta:** IT-33 e IT-34 rodam explicitamente com `ATLAS_ACL_L1_STAGE=B` (`L4-02`, `L4-03`). O motivo não é provar *reachability* — é provar que o veto **não depende** do estágio |
| **11** | **Dívidas 10, 11, 12 e 13** | Arquitetura | Nada nesta entrega | Registradas como dívida viva. A 10 muda de forma com D-B (`shareable = true` exigiria mecânica de não-compartilhável que não existe); a 11 é a exposição do veto como negação em código; a 12 é a redundância do gate para a exclusividade de pai nulo; a 13 é o pai cross-tenant **detectado** por IT-49 e **não impedido** em banco |

---

## 13. Nota de encerramento

Este backlog é derivado do PLAN aprovado e **não abre nenhuma decisão**. Em particular, **não re-sugere** a recomendação do arquiteto em Q-1 (rejeitada por decisão de produto, ADR §9.1), e mantém closed: Q-2, Q-3, Q-4, Q-5, Q-6, Q-7, Q-8, D6, C-4 do parecer =(a) migration, **C-5 do parecer** =(b) predicado derivado (D-B), D-A forma 1 (guard no reader), B-1/B-2, e as decisões do `security-engineer` (veto no serviço, IT-48 obrigatória e **sem `MockMvc`**, B-1/B-2 fechados).

**Handoff para o próximo agente (`developer-engineer`):** começar pelo portão de entrada de §0.4 (H2.2, suíte zerada), depois L0. Em L3 e L4, respeitar a ordem de TDD das seções correspondentes — é carga, não ritual, e o `security-engineer` provou que a inversão produz verde sobre INV-02 quebrado.
