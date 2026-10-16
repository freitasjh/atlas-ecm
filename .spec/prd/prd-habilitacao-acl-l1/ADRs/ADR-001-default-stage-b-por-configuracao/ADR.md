# ADR-001 — Stage B do L1 como default de produto (configuração, não código)

> Unidade de decisão: 1 ADR = 1 branch = 1 PR (merge humano).
> **Aviso de realidade deste repositório**: `git remote -v` é **vazio** nesta rodada — não há
> remote, logo branch, PR e URL de compare **não são operáveis**. A coluna `branch` do
> `ADR-INDEX.md` e o campo `merge` registram **intenção declarada**; **nenhuma branch foi criada**
> para este ADR. O rito volta a valer quando houver remote.

- **Decisão**: o **default de produto** de `atlas.acl.l1.stage` passa de `A` para `B` por **uma linha de configuração** (`application.properties:26` → `${ATLAS_ACL_L1_STAGE:B}`), preservando `ATLAS_ACL_L1_STAGE` como **rollback operacional**; nenhum código Java de produção muda de comportamento além do efeito desse default, mais duas adições **neutras em comportamento**: a linha de log de boot do estágio ativo (§2-d) e a remoção da constante morta `STAGE_B_MEMBER_WRITE` (§4).
- **Motivo**: com o default de hoje, um **`COMPANY_MEMBER` ativo não cria pasta nem sobe documento** (403) — o caso de uso mais básico do ECM está indisponível para quem não é admin, e o produto fica **inerte** para o usuário comum. A capacidade **já existe** no catálogo (o estágio B já está implementado e já tem IT provando o caminho de membro escritor sob override): a virada não constrói capacidade nova, apenas faz o default valer o que já existe.
- **Alternativas descartadas**: **B** (manter `A` e conceder os três códigos por configuração de ambiente/tenant) — fonte: [Feature Toggles — Fowler](https://martinfowler.com/articles/feature-toggles.html) e [OpenFeature — Evaluation Context](https://openfeature.dev/specification/sections/evaluation-context); **C** (manter `A` em definitivo e **remover** os códigos de escrita do catálogo) — fonte: [Saltzer & Schroeder — The Protection of Information in Computer Systems (fail-safe defaults)](https://web.mit.edu/Saltzer/www/publications/protection/Basic.html) e [OWASP — Authorization Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html); **D** (mover papel→código para **dado** persistido, tornando o estágio obsoleto) — fonte: [NIST SP 800-162 — ABAC](https://nvlpubs.nist.gov/nistpubs/specialpublications/nist.sp.800-162.pdf) e [OpenFGA — Concepts](https://openfga.dev/docs/concepts). Detalhe de cada descarte em §5.2.
- **depende-de**: — (nenhum ADR anterior; depende do PRD `prd-habilitacao-acl-l1` com §16 aprovado em 2026-10-16 e do `RESEARCH.md` deste PRD, que fixou a recomendação da Alternativa A).
- **Interface congelada**: ver **§2 — Interface congelada** (parâmetro e valores, os três códigos controlados pelo estágio, fail-closed, contrato de observabilidade e rollback).
- **Fora desta decisão**: ver **§5 — Fora desta decisão** (L2/ACL de nó, `MANAGE`, RBAC customizado `C-19`, rollback por tenant, observabilidade por endpoint/actuator, remoção do estágio e qualquer grant/schema/migração).
- **Consequências se estiver errado**: ver **§6** — reversível por env + **restart** sem deploy de código; o que **não** é reversível assim está nomeado lá.
- **Status**: in-progress

---

## 1. Contexto e evidência verificada

Fatos conferidos por leitura direta do repositório (conferência de código do `RESEARCH.md`, 2026-10-16):

| # | Fato | Onde |
|---|---|---|
| F1 | O catálogo é uma matriz hardcoded `Map<String, Set<String>>` construída por `buildCatalog(boolean stageB)` — **27 códigos** | `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:27,84` |
| F2 | O default de hoje é `A` | `backend/bootstrap/src/main/resources/application.properties:26` → `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:A}` |
| F3 | A leitura do estágio é `@Value("${atlas.acl.l1.stage:A}")` com `trim().toUpperCase()`: **só o literal `B`** liga o estágio B; qualquer outro valor — inclusive inválido — cai em `A` (lado **restritivo**) | `PermissionCatalog.java:30-33` |
| F4 | **Exatamente três** entradas dependem do estágio, via `withMember(...)`: `FOLDER_WRITE`, `FOLDER_MOVE`, `DOCUMENT_WRITE` | `PermissionCatalog.java:118,119,122` |
| F5 | Em `A`, `COMPANY_MEMBER` recebe apenas leitura (`COMPANY_READ`, `USER_READ`, `GROUP_READ`, `FOLDER_READ`, `DOCUMENT_READ`, `TYPE_READ`) | `PermissionCatalog.java:21-22,87` |
| F6 | O comportamento transitório documentado vive em `@DisplayName` citado como `L1EnforcementIT:240` ("COMPANY_MEMBER FOLDER_WRITE in stage A -> 403 (transitory, documented)") | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java:240-247` |
| F7 | Apenas **dois** ITs forçam `stage=B`: `RootMemberFolderCreationIT` e `AclMemberRootPersonalSecMatrixIT`; `RootFolderQuotaRateLimitIT` **não** força (usa fixture admin porque o default é `A`) | `RootMemberFolderCreationIT.java:29`, `AclMemberRootPersonalSecMatrixIT.java:44` |
| F8 | O estágio vivo é **observável apenas pelo ambiente do deploy**: `PermissionCatalog.stage()` não é consumido em lugar nenhum, a exposição de actuator é `health`, e `aclReadiness` deriva de **outro** parâmetro (`atlas.acl.enforcement.enabled`) | `PermissionCatalog.java:35` · `application.properties:28` · `AclReadinessHealthIndicator.java:11` |
| F9 | A constante `STAGE_B_MEMBER_WRITE` **não tem nenhuma referência** em `backend/*/*/src` — o catálogo escreve os três ternários explicitamente | `PermissionCatalog.java:24-25` |
| F10 | O L2 (`NodePermissionResolver`) decide **por nó**, e o baseline `ROOT_BASELINE` (`EVERYONE` WRITE) é **node-local**, sem propagação ao conteúdo | ADR-024 · `backend/.../access-control` |

## 2. Interface congelada

Contrato que os demais artefatos desta onda (SPEC/PLAN/TASKS) herdam. Alterar qualquer item abaixo é **nova decisão** (novo ADR), não ajuste de implementação.

### (a) Parâmetro e valores

- **Nome da variável de ambiente**: `ATLAS_ACL_L1_STAGE`. **Nome da propriedade**: `atlas.acl.l1.stage`.
- **Valores aceitos**: `A` e `B` (comparação após `trim().toUpperCase()`; minúsculas são aceitas).
- **Default de produto**: **`B`** — congelado na linha `application.properties:26` como `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}`.
- **Valor inválido / desconhecido**: resolve para **`A`** (lado restritivo). Comportamento **mantido**, não alterado.
- **Fallback inline preservado**: o `@Value("${atlas.acl.l1.stage:A}")` em `PermissionCatalog.java:30-33` **permanece `:A`**. Ele só é alcançado se a propriedade desaparecer do arquivo; mantê-lo em `A` é defesa em profundidade no lado da negação, e mudá-lo seria alterar Java além do efeito do default.
- **Semântica**: o estágio é resolvido **uma vez por contexto**, no construtor do `PermissionCatalog` — logo a virada vale a partir do **próximo start**, nunca a quente (§2-e).

### (b) Códigos controlados pelo estágio

- A virada controla **exatamente três** códigos do catálogo: **`FOLDER_WRITE`**, **`FOLDER_MOVE`**, **`DOCUMENT_WRITE`** (F4).
- **Nenhum outro código** dos 27 do catálogo (F1) depende do estágio. Em especial `MANAGE`, deletes, publish/version-restore, `GROUP_*`, `USER_*`, `COMPANY_WRITE` e `TYPE_*` são **invariantes ao estágio** e seguem admin-only.
- Consequência congelada: em `B`, o efetivo de escrita do membro é exatamente `{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}`; em `A`, é **vazio**.
- Adicionar um quarto código sensível ao estágio é **fora** deste contrato (novo ADR).

### (c) Fail-closed preservado

- Código de permissão **desconhecido** continua ⇒ **403**, tanto em `A` quanto em `B`. `isKnownCode`/`PermissionEvaluator` ficam **intactos**.
- Valor de estágio inválido continua caindo no lado restritivo (`A`) — o caminho de falha permanece no lado da negação.
- Nenhum `@HasPermission` é removido, afrouxado ou contornado; o sweep "todo `/internal/**` carrega `@HasPermission` ou está em allowlist" permanece como gate.

### (d) Contrato de observabilidade (lacuna O-2/F8 fechada no mínimo)

- **Obrigatório**: **uma** linha de log **estruturado**, nível `INFO`, emitida **uma vez no boot** do contexto, declarando o **estágio ativo** (valor resolvido: `A` ou `B`) e o **nome da propriedade** (`atlas.acl.l1.stage`).
- **Origem da linha**: emitida pelo componente que **resolve** o estágio (`PermissionCatalog`), para que o valor logado não possa divergir do valor efetivo.
- **Proibido por esta decisão**: criar endpoint REST, `@Component` de actuator, indicador de saúde novo ou ampliar `management.endpoints.web.exposure.include` (segue `health`). `aclReadiness` **não** é tocado.
- **A variável de ambiente segue sendo a fonte da verdade** do estágio; a linha de log é **derivada** dela, nunca uma segunda fonte.
- **Sem segredo no log**: a linha contém apenas nome de propriedade e valor de enum (`A`/`B`).

### (e) Rollback

- **Forma congelada**: definir `ATLAS_ACL_L1_STAGE=A` no ambiente do deploy e **reiniciar o processo**.
- **Sem deploy de código**: o artefato (jar) é byte-a-byte o mesmo nos dois modos — o que muda é o ambiente.
- **NÃO é hot-swap**: a mudança vale a partir do **próximo start** (F3 + semântica de §2-a). Prometer "sem restart" está **proibido** nesta esteira; a mensagem operacional correta é *"sem deploy de código; vale no próximo start"*.
- **NÃO é por tenant**: o rollback é **tudo-ou-nada por processo**. Um tenant isolado não volta a `A` enquanto os demais ficam em `B`.

## 3. Prova exigida ao SDD

O SDD desta onda **deve** entregar, no mínimo:

1. **`L1EnforcementIT:240` reescrito como positivo sob o default**: o caso deixa de esperar 403 para `FOLDER_WRITE` e passa a exigir **2xx/201** com a configuração padrão (sem override).
2. **Caso negativo complementar no mesmo IT**: com `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`, a mesma requisição de membro continua **403** — a prova do estágio restritivo **não** pode sumir (é a única prova de que o rollback de §2-e funciona).
3. **Sweep preservado**: a verificação de que todo `/internal/**` carrega `@HasPermission` ou está em allowlist permanece no IT, **sem** alteração de expectativa — ela não mede o estágio.
4. **Probe de código desconhecido preservado**: a prova de fail-closed (§2-c) permanece e afirma **403 nos dois estágios**.
5. **`L1StageBRollbackIT` conforme o desenho do RESEARCH** (`RESEARCH.md` §"Desenho do `L1StageBRollbackIT`"):
   - classe em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1StageBRollbackIT.java`, estendendo `AbstractIT`, com o **mesmo fixture de membro** dos ITs de acesso;
   - `@Nested DefaultStage` (sem override) ⇒ `POST /internal/folders` com `parentId=null` responde **201**, e o `MANAGE` do criador no nó criado existe;
   - `@Nested StageAOverride` (`atlas.acl.l1.stage=A`) ⇒ a **mesma** requisição, com o **mesmo** fixture, responde **403**;
   - a **linha de baseline de L2 da raiz** é lida em ambos os contextos e conferida **idêntica** (sem isso, o 403 poderia vir do L2 e o teste não provaria nada sobre o L1);
   - **o que não muda com o rollback**, afirmado nos dois contextos: `MANAGE` ⇒ 403; código desconhecido ⇒ 403; veto de área pessoal (dono-only) ⇒ ativo.
6. **Regra de override de teste**: depois da virada, **nenhum** teste pode forçar `atlas.acl.l1.stage=B` para provar o default — override só é admitido forçando `A`. Em particular, `RootMemberFolderCreationIT` **perde** o `@TestPropertySource(stage=B)` para se tornar prova do **default** (RF-01 do PRD); se algum IT hoje em `B` mantiver o override, a justificativa é declarada no SPEC.
7. **Intocados**: `RootFolderQuotaRateLimitIT` (não força estágio; a virada não o altera) e o parâmetro ortogonal `atlas.acl.enforcement.enabled` / `aclReadiness`.
8. **Observabilidade provada**: captura de saída (`OutputCaptureExtension`) afirmando a linha de boot de §2-d. Se a captura não for viável, o SPEC/VERIFY **declara o limite** e a linha é conferida no boot do harness — nunca silêncio.
9. **Delta do catálogo provado nos três códigos**: o efetivo de escrita do membro é `∅` em `A` e exatamente `{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}` em `B` (por comportamento observável e/ou asserção direta sobre `PermissionCatalog.grantsRole(...)` nos dois contextos).

## 4. Constante morta `STAGE_B_MEMBER_WRITE` — destino

**Decisão: REMOVER nesta onda.** `STAGE_B_MEMBER_WRITE` (`PermissionCatalog.java:24-25`) é código morto (F9: zero referências em `backend/*/*/src`), não é parte do contrato de §2 e ficaria **ao lado de** um comportamento recém-vivo — exatamente a confusão que a virada precisa evitar. O arquivo já é tocado (§2-d), então a remoção não amplia a superfície de risco.

- **Prova da remoção**: `grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src` **vazio** antes e depois; `mvn compile` limpo; e o delta de §3.9 inalterado (a constante não participa da construção do catálogo).
- **Neutralidade de comportamento**: remover uma constante sem referências **é** neutro — nada observável muda, e o rollback de §2-e não é afetado.
- **Cláusula de contenção (não-silenciosa)**: se o SDD encontrar qualquer referência à constante (contrariando F9), a remoção é **abortada** e a decisão reverte para **"registrar como débito"** (`related_note` da onda) — e esse desvio é declarado no SPEC/VERIFY. O que **não** é permitido é deixar a constante sem decisão escrita.

## 5. Fora desta decisão

### 5.1 Não decidido aqui (e nomeado, não implicado)

- **L2 / ACL de nó**: `NodePermissionResolver` e a decisão por nó ficam **intactos**. Em nó sem grant no L2, a resposta continua sendo negação — a virada habilita o membro **no L1**, e "membro cria pasta e sobe documento" vale **onde o L2 permite** (na raiz, por causa do baseline).
- **`MANAGE`**: **não** é concedido a `COMPANY_MEMBER`; segue exclusivo de admin. (O `MANAGE` de **posse** que o criador recebe no nó que ele mesmo criou é comportamento de L2 **pré-existente**, node-local e não propagável — a virada não o concede nem o estende.)
- **RBAC customizado por tenant** e papel→código em dado: **`C-19`, onda 6** — não é desta decisão.
- **Rollback por tenant**: **adiado para `C-19`**. Esta decisão não cria caminho de configuração por tenant.
- **Observabilidade por endpoint / actuator**: **recusada** — a lacuna é fechada apenas pela linha de log de §2-d.
- **Remoção do estágio**: a mecânica de dois estágios (`A`/`B`) **permanece**; esta decisão muda o default, não apaga o mecanismo.
- **Qualquer grant, `node_grant`, schema, migração, enum novo, código de permissão novo ou tela**: nada disso entra. A virada **não** cria nem altera dado.
- **`atlas.acl.enforcement.enabled`**: parâmetro ortogonal, default `true` com `aclReadiness` — **não** é tocado.
- **Escopo/roadmap**: nenhuma janela, esforço, confiança ou ordem de onda é alterada (`Σ` = 222,5u segue intacta).

### 5.2 Por que cada alternativa caiu (com a fonte que o RESEARCH verificou)

- **B — virada como dado de configuração por ambiente/tenant.** **Descartada como mecânica desta onda** porque **não entrega o PRD sozinha**: com o default ainda `A`, a instalação padrão continua 403 até que algum artefato de configuração conceda a escrita — B é **complemento** de A, não substituto do default. Custa um artefato de configuração novo + um caminho de leitura a mais em runtime (a complexidade que o artigo de toggles manda segurar com *"prefer static configuration"*), e o targeting por assunto é um **subsistema** (contexto, precedência, merge), não um `if` ([Feature Toggles](https://martinfowler.com/articles/feature-toggles.html); [OpenFeature — Evaluation Context](https://openfeature.dev/specification/sections/evaluation-context)). **Registrada como o caminho de granularidade por tenant quando `C-19` existir** — hoje não há sequer onde gravar "papel × código por tenant", porque o catálogo é hardcoded (F1).
- **C — manter `A` e remover os códigos de escrita.** **Descartada** por contradizer o resultado de produto aprovado (PRD §1/§2/§6/§10), **não** por insegurança: o princípio invocado (*fail-safe defaults*, [Saltzer & Schroeder](https://web.mit.edu/Saltzer/www/publications/protection/Basic.html)) é correto em geral, mas aqui produziria um ECM **read-only** para o usuário comum — "inerte para o caso de uso mais básico". Custaria ainda código e teste já provados (os dois ITs de F7 perderiam caminho de produção) e resíduo no helper `withMember` ([OWASP — Authorization Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html), *Deny by Default* / *Least Privileges*).
- **D — mover papel→código para dado (catálogo persistido), tornando o estágio obsoleto.** **Descartada como mecânica desta onda** por ser **onda 6 puxada para a onda 0**: exige migrar os 27 códigos para dados, caminho de leitura novo, cache e — ponto sensível — autorizar **quem escreve a política**, que se torna superfície de escalação de privilégio ([NIST SP 800-162](https://nvlpubs.nist.gov/nistpubs/specialpublications/nist.sp.800-162.pdf); [OpenFGA — Concepts](https://openfga.dev/docs/concepts)). **Reconhecida como destino estrutural de `C-19`**, sem base nesta onda para puxá-la.

## 6. Consequências se estiver errado

**Reversível por env + restart, sem deploy de código** — é exatamente o que §2-e entrega:

- `ATLAS_ACL_L1_STAGE=A` + restart restaura o comportamento anterior (403 para o membro) em **todos** os tenants, com o **mesmo artefato**. Nenhum byte do jar muda.
- A remoção da constante morta (§4) e a linha de log (§2-d) **não** afetam essa reversão: a primeira é neutra em comportamento; a segunda é apenas observabilidade.

**O que NÃO seria reversível assim** (declarado para não prometer demais):

1. **Retirar escrita já entregue como padrão é mudança de produto quebradeira**, não rollback: a assimetria é conhecida — conceder é fácil, retirar o que o usuário já tinha **não** é ([OWASP — Authorization Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html)). Se `B` estiver errado **por ser permissivo demais**, voltar para `A` resolve tecnicamente a exposição, mas cobra o custo de produto de tirar a capacidade de membro (e, com ela, o caminho que os dois ITs de F7 exercitam).
2. **Rollback seletivo por tenant**: **não existe**. Enquanto qualquer tenant roda `B`, não há como isolar outro em `A` — só `C-19` (ou a Alternativa B) ofereceria isso.
3. **Reconfiguração a quente**: **não existe**. Se a expectativa era trocar o estágio sem restart, ela está **errada** e nenhum parâmetro a satisfaz (F3: resolução no construtor).
4. **A remoção da constante** só volta por commit — mas é neutra; não há o que reverter funcionalmente.
5. **Falha de observabilidade** (linha de log ausente, errada ou fora do formato de §2-d) **não** é corrigível por env: só por código. É o item de menor reversibilidade desta onda e, por isso, tem prova exigida em §3.8.

## 7. Rito de branch/PR — intenção declarada

O template desta esteira diz "1 ADR = 1 branch = 1 PR (merge humano)". **Este repositório não tem remote** (`git remote -v` vazio), então o rito **não é operável** nesta rodada: não há `git push`, não há PR e não há URL de compare a imprimir. O `ADR-INDEX.md` registra `branch = adr/prd-habilitacao-acl-l1/01-default-stage-b` e `merge = —` como **intenção declarada**, com nota explícita, para que o ledger **não minta** sobre um artefato que não existe. **Nenhuma branch foi criada; o merge é humano** (e permanece humano quando houver remote).
