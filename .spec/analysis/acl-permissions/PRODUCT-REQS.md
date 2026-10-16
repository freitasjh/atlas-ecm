# PRODUCT-REQS — `acl-member-root-personal` (Fase 0 · Discovery)

> **Feature:** `acl-member-root-personal` · **Escopo confirmado:** A1 + B1 (2026-10-14)
> **Fase:** Discovery/Triagem (produto) · **Autor:** product-manager · **Tipo:** Feature
>
> **Natureza deste artefato:** requisitos **de negócio**, não de código. Nenhuma decisão de
> implementação é tomada aqui. Onde a fronteira foi cruzada de propósito (mecanismo já decidido pelo
> usuário/contexto), o item está rotulado como **decisão de produto aceita** e é rastreável.
>
> **Aviso de numeração:** os `RF-01..` deste documento são **requisitos de produto** e **não** os
> `RF-01..RF-13` do artefato técnico `.spec/backend/document/SPEC-022-...md`. O mapa de rastreabilidade
> (§11) liga cada um ao técnico correspondente.
>
> **Proveniência:** `[U]` = afirmado pelo usuário (verbatim) · `[C]` = contexto/decisão já aceita ·
> `[D]` = derivado por necessidade (não pedido literalmente — declarado, não inventado).

---

## 1. Problem statement

**Problema 1 — membro comum não usa o Drive.**
Um usuário recém-criado em uma empresa **não consegue acessar a pasta raiz de documentos**: a
navegação falha com erro de permissão (relato do usuário: *"quando crio um usuário novo, ele não tem
acesso a essa pasta e dá erro de permissão"*). A análise técnica (`REPORT.md` §2) confirma que, hoje, o
único grant da raiz pertence a administradores; um membro comum recebe **404** ao tentar ler a raiz, e
suas listagens voltam vazias. Resultado de produto: **a persona `COMPANY_MEMBER` simplesmente não
consegue usar o Drive** — o produto não tem um "chão" compartilhado para começar.

**Problema 2 — o usuário não tem área pessoal.**
Não existe, em runtime, a pasta **"Meus Documentos"**. Um usuário que quer guardar arquivos próprios
não tem onde fazê-lo sem poluir a área comum, e não há separação entre "documentos da empresa" e
"documentos meus". A coluna `folders.owner_company_user_id` existe no banco, mas **nenhum código a
preenche** (`REPORT.md` §3.1) — a área pessoal foi desenhada (ADR-022/SPEC-022) e **nunca entregue**.

**Por que agora:** as duas peças são complementares. A1 dá ao membro **onde navegar**; B1 dá a ele
**onde guardar o seu**. Sem A1 o membro não enxerga a árvore; sem B1 o membro não tem espaço próprio.
Juntas, destravam a adoção do Drive pela maioria dos usuários de um tenant.

---

## 2. Valor de negócio (por que isso move ponteiros)

| Dimensão | Hoje | Com A1+B1 | Ponteiro |
|---|---|---|---|
| Persona `COMPANY_MEMBER` no Drive | inutilizável (404 / listas vazias) | navega a raiz e tem pasta própria | **ativação/adopção** |
| Espaço privado por usuário | inexistente | "Meus Documentos" por membro ativo | **retenção** (o usuário guarda algo seu) |
| Erro de permissão no 1º acesso | reportado pelo usuário | zero | **confiança/onboarding** |
| Separação empresa × pessoal | inexistente | área pessoal não-compartilhável | **previsibilidade/percepção de privacidade** |

**Hipótese de valor:** se todo membro enxerga a raiz ao primeiro login **e** ganha uma área pessoal
automática, ele passa a usar o Drive desde a primeira sessão — em vez de abandonar por erro de
permissão. Validamos isso pelas métricas de §9.

---

## 3. Escopo

### 3.1 Dentro do escopo

- **A1** — A raiz de documentos da empresa é **legível por todos os membros**, inclusive um usuário
  recém-criado, no primeiro acesso. `[U]`
- **B1** — Ao criar um usuário, é criada a pasta **"Meus Documentos"** pessoal dele, na **mesma
  transação** do onboarding. `[U][C]`
- **B1** — A pasta pessoal é **exclusiva do dono**: nenhum outro usuário a acessa e o dono **não
  consegue dar permissão a ninguém** (nem `EVERYONE`), com **proibição imposta no servidor**. `[U]`
- Existência de **"Meus Documentos" para os usuários já existentes** (backfill). `[D]`

### 3.2 Fora do escopo (explícito)

- Compartilhar a área pessoal com **qualquer** sujeito (usuário, grupo ou "Todos") — **proibido por
  requisito**, não apenas adiado. `[U]`
- Cotas de armazenamento, ciclo de vida/expurgo de lixo, lixeira. `[D — não pedido]`
- Área pessoal **fora** da árvore de pastas (tabela/escopo separado). `[C — alternativa rejeitada]`
- Raiz **virtual/implícita** (eliminação da linha física da raiz). `[C — decisão de schema pendente, fora desta feature]`
- Compartilhamento da raiz com nível acima de leitura. `[D]`

---

## 4. Regras de negócio (globais)

| ID | Regra | Fonte |
|---|---|---|
| **RN-01** | Todo recurso de conteúdo pertence a **uma** empresa; dado de uma empresa nunca é acessível por outra. | `[C]` |
| **RN-02** | Há dois planos de decisão: **papel** (capacidade de operação) e **permissão de recurso** (o que se pode fazer naquele nó). A1/B1 atuam no plano de permissão de recurso. | `[C]` |
| **RN-03** | A **raiz da empresa é imutável**: não é renomeada, movida nem apagada. | `[C]` |
| **RN-04** | A herança de permissões caminha do nó para cima e **fecha** no primeiro nó marcado como "não herda". | `[C]` |
| **RN-05** | A **"Meus Documentos" é a única área do sistema com regra de não-compartilhamento**; nas demais pastas o compartilhamento normal continua valendo. | `[C]` |
| **RN-06** | Ausência de permissão de leitura responde como **"não encontrado"** (anti-oráculo): não se revela a existência de recurso de terceiro. | `[C]` |
| **RN-07** | Níveis de permissão são cumulativos; **"Todos" é um sujeito de escopo da empresa** e nunca vale para outra empresa. | `[C]` |

---

## 5. Requisitos funcionais

Formato de cada RF: **enunciado** → **proveniência/prioridade** → **cenários BDD** (Sucesso / Falha /
Borda) → **critérios de aceite observáveis (UI + API)**.

---

### RF-01 — A raiz da empresa é legível por todo membro

**Enunciado.** Qualquer usuário com vínculo **ativo** com a empresa — **inclusive um usuário criado
agora, sem papel de administração** — consegue **ler e navegar a partir da raiz** de documentos no
primeiro acesso, sem erro de permissão.

**Proveniência:** `[U]` (*"a raiz de documentos da empresa deve ter permissão para todos os usuários"*).
**Prioridade:** **MUST** (é o defeito relatado; sem isso o membro não usa o Drive).

**Decisão de produto aceita (mecanismo):** o acesso de leitura da raiz é dado ao sujeito
**"Todos"** (escopo da empresa) em nível **somente leitura**, mantendo a **gestão** (MANAGE) da raiz
restrita a administradores. O sujeito "Todos" **nunca** pode deter gestão na raiz. `[C — A1; risco declarado em §8]`

**Cenários BDD**

```gherkin
# Sucesso
Dado que a empresa "ACME" tem raiz de documentos provisionada
E existe o usuário "Ana" com vínculo ATIVO e sem papel de administração
Quando Ana entra e abre o Drive
Então ela vê o conteúdo de primeiro nível da empresa
E nenhuma resposta de permissão negada é exibida

# Sucesso — usuário recém-criado (o cenário do relato)
Dado que "ACME" tem raiz legível por todos
Quando o administrador cria o usuário "Beto" e Beto faz o primeiro login
Então Beto acessa a raiz e navega sem erro de permissão

# Falha — usuário de outra empresa
Dado que "Beto" é membro de "ACME"
Quando Beto tenta ler a raiz da empresa "Globex"
Então a resposta é "não encontrado" (RN-06)
E Beto não vê nenhuma pasta de Globex

# Borda — vínculo não ativo
Dado que "Beto" foi bloqueado ou removido de "ACME"
Quando Beto tenta ler a raiz
Então o acesso é negado (RN-06)
E o dado da empresa permanece intacto

# Borda — empresa nova (provisionada agora)
Dado que uma nova empresa é criada
Quando a raiz é provisionada
Então a raiz nasce legível por todos os membros, sem passo manual
```

**Critérios de aceite observáveis (UI + API)**

- **API:** requisição de listagem/árvore/leitura da raiz por um membro comum → **200** (não 404/403),
  com os nós de primeiro nível. `[D]`
- **API:** requisição de listagem por membro comum cujo tenant está saudável → **não** devolve lista
  vazia por falta de permissão.
- **UI:** o membro comum entra no `/drive` e **vê pastas**, sem tela de erro nem tela vazia por
  permissão.
- **API/UI:** o membro comum **não** consegue executar operação de gestão na raiz (renomear/mover/
  apagar/alterar permissões da raiz) — ele só lê.
- **Cross-tenant:** leitura da raiz de outra empresa nunca retorna 200.

---

### RF-02 — "Meus Documentos" é criada automaticamente no onboarding, na mesma transação

**Enunciado.** No momento em que um usuário passa a ter vínculo **ativo** com a empresa, o sistema
cria a pasta **"Meus Documentos"** daquele usuário **dentro da mesma transação do onboarding**. A
pasta **nunca** é criada no primeiro acesso ("criar se não existir" proibido).

**Proveniência:** `[U]` (*"ao criar um usuário deve ser criado uma pasta 'Meus Documentos' para esse
usuário"*) + `[C]` (mesma transação; decisão de 2026-09-27). **Prioridade:** **MUST**.

**Cenários BDD**

```gherkin
# Sucesso
Dado que a empresa "ACME" tem sua raiz provisionada
Quando o administrador cria o usuário "Ana" com vínculo ativo
Então a pasta "Meus Documentos" de Ana existe no mesmo tenant
E ela é filha direta da raiz, de primeiro nível

# Sucesso — usuário que aceita convite
Dado que "Beto" foi convidado e ainda não tem vínculo ativo
Quando Beto aceita o convite e o vínculo vira ativo
Então a pasta "Meus Documentos" de Beto é criada

# Falha — provisionamento não pode deixar estado parcial
Dado que a criação da pasta pessoal falha por indisponibilidade
Quando o cadastro do usuário é processado
Então o vínculo NÃO fica ativo sem a pasta (a operação desfaz por completo)

# Borda — reprocessar não duplica
Dado que Ana já tem "Meus Documentos"
Quando o mesmo usuário é reprocessado/promovido/reativado
Então NÃO se cria segunda pasta, NÃO se duplica permissão, NÃO se lança erro

# Borda — mesmo e-mail em duas empresas
Dado que "Ana" tem vínculo ativo em "ACME" e em "Globex"
Então ela tem UMA "Meus Documentos" em cada empresa
```

**Critérios de aceite observáveis (UI + API)**

- **API:** após criar/ativar um usuário → existe **exatamente uma** pasta pessoal daquele usuário
  naquele tenant. `[D]`
- **API:** nunca existe usuário **ativo** sem sua pasta pessoal (ver RF-06 / gate).
- **API:** falha injetada no provisionamento → vínculo **não** é commitado (sem estado parcial).
- **UI:** o usuário vê "Meus Documentos" no Drive desde a primeira sessão.
- **UI:** o rótulo exibido é sempre **"Meus Documentos"**, mesmo se o nome físico variar entre
  usuários (nomes não colidem).

---

### RF-03 — A "Meus Documentos" é exclusiva do dono

**Enunciado.** A pasta pessoal é acessível **apenas pelo seu dono**. Nenhum outro usuário — incluindo
administradores — consegue **ver, listar, ler ou abrir** a "Meus Documentos" de outra pessoa. A
própria pasta e seu conteúdo **não sobrevivem** como janela para terceiros.

**Proveniência:** `[U]` (*"apenas ele terá acesso"*). **Prioridade:** **MUST**.

**Cenários BDD**

```gherkin
# Sucesso — dono acessa
Dado que Ana é dona da sua "Meus Documentos"
Quando Ana abre o Drive
Então ela vê a sua pasta pessoal e pode guardar arquivos nela

# Falha — outro usuário
Dado que "Beto" é membro da mesma empresa que Ana
Quando Beto tenta abrir, listar ou ler a "Meus Documentos" de Ana
Então o resultado é "não encontrado" (RN-06)
E Beto não vê essa pasta em nenhuma listagem

# Falha — administrador
Dado que "Caio" é administrador da empresa de Ana
Quando Caio tenta abrir a "Meus Documentos" de Ana
Então o resultado é "não encontrado"
E o conteúdo de Ana não é exposto

# Borda — listagem global do dono
Dado que Ana tem a sua pasta pessoal
Quando Ana abre a listagem geral de pastas
Então pode constar a pasta pessoal da PRÓPRIA Ana
E nunca a pasta pessoal de terceiros

# Borda — o dono tenta abrir a sua "Meus Documentos" para fora
Dado que Ana é dona da sua pasta pessoal
Quando ela tenta mudar a herança ou mover a pasta para outro lugar
Então a operação é recusada
E a pasta segue acessível apenas por Ana
```

**Critérios de aceite observáveis (UI + API)**

- **API:** leitura (por id, por listagem, por árvore) da pasta pessoal de terceiro → **404**
  anti-oráculo (não 200, não 403 que diferencie). `[D]`
- **API:** a pasta pessoal de terceiro não aparece em nenhuma projeção de listagem/árvore/breadcrumb.
- **UI:** a pasta de terceiro simplesmente **não existe** para quem não é dono.
- **Borda:** o dono não consegue "abrir" a própria pasta a terceiros por mover/re-herdar (ver RF-04).

---

### RF-04 — É proibido conceder permissão na "Meus Documentos" a qualquer outro sujeito

**Enunciado.** Tentar conceder permissão na "Meus Documentos" a **qualquer** sujeito que não seja o
dono — outro usuário, um grupo **ou "Todos" (`EVERYONE`)** — deve ser **recusado pelo servidor**, sem
gravar nada. A recusa é por **regra de negócio no servidor**, não por ocultação na interface.

**Proveniência:** `[U]` (*"não pode dar permissão para nenhum outro usuário"*). **Prioridade:** **MUST**.

**Cenários BDD**

```gherkin
# Sucesso — o dono mantém o próprio acesso
Dado que Ana é dona da sua "Meus Documentos"
Quando Ana simplesmente usa a pasta
Então ela mantém acesso total à própria pasta

# Falha — conceder a outro usuário
Dado que Ana é dona da sua "Meus Documentos"
Quando Ana tenta conceder leitura a "Beto"
Então a operação é recusada no servidor
E nenhuma permissão é gravada

# Falha — conceder a um grupo
Quando Ana tenta conceder acesso a um grupo da empresa
Então a operação é recusada

# Falha — conceder a "Todos" (EVERYONE)
Dado que Ana é dona da sua pasta pessoal
Quando Ana tenta marcar "Todos podem ler"
Então a operação é recusada
E a pasta continua inacessível a terceiros

# Borda — recusa não deixa estado parcial
Quando uma tentativa de conceder é recusada
Então nenhuma permissão parcial fica registrada
E a recusa é registrada para auditoria (sem virar erro genérico)

# Borda — partilha normal continua valendo fora da área pessoal
Dado que Ana tem uma pasta COMUM
Quando Ana concede leitura a Beto nessa pasta comum
Então a concessão é aceita normalmente
```

**Critérios de aceite observáveis (UI + API)**

- **API:** tentativa de conceder a qualquer sujeito ≠ dono na pasta pessoal → **recusa** (4xx de
  regra), **sem** efeito no estado. `[D]`
- **API:** o caso "Todos" é testado **explicitamente**, não por dedução.
- **API:** a remoção do próprio acesso do dono na sua pasta pessoal é negada (a pasta não fica órfã).
- **UI:** a ação de compartilhar **não está disponível** na área pessoal, refletindo a recusa do
  servidor (a UI não esconde um backend permissivo).
- **UI/API:** compartilhamento em pastas comuns **continua funcionando** (não-regressão).

---

### RF-05 — O administrador não concede nem acessa a área pessoal de terceiro

**Enunciado.** Nem o administrador da empresa consegue conceder permissão na "Meus Documentos" de
outra pessoa nem acessá-la. O poder administrativo **não atravessa** a fronteira da área pessoal.

**Proveniência:** `[C]` (consequência de RN-05 + "só ele terá acesso"); explicitado porque o
administrador tem hoje poder amplo na árvore e precisa de regra própria. **Prioridade:** **MUST**.

**Cenários BDD**

```gherkin
# Sucesso — admin administra a empresa, não a área pessoal alheia
Dado que Caio é administrador
Quando Caio abre o Drive
Então ele NÃO vê a "Meus Documentos" de Ana nem de Beto

# Falha — admin tenta conceder permissão na área pessoal alheia
Quando Caio tenta adicionar uma permissão na "Meus Documentos" de Ana
Então a operação é recusada
E nenhuma permissão é gravada

# Falha — admin tenta ler a área pessoal alheia
Quando Caio tenta abrir a "Meus Documentos" de Ana
Então o resultado é "não encontrado"

# Borda — admin continua administrando a raiz
Dado que Caio é administrador
Quando Caio altera permissões da raiz da empresa (dentro dos níveis permitidos)
Então a operação segue o fluxo normal
```

**Critérios de aceite observáveis (UI + API)**

- **API:** admin lê pasta pessoal de terceiro → **404**; admin concede → **recusa**.
- **UI:** a área pessoal de terceiros não aparece para o admin.
- **Não-regressão:** o admin mantém a gestão normal da raiz e das pastas comuns.

---

### RF-06 — Usuários e empresas já existentes são contemplados (backfill)

**Enunciado.** Usuários que **já existiam** antes desta entrega passam a ter sua "Meus Documentos", e
as empresas já existentes passam a ter a raiz legível por todos. O estado final é o mesmo de uma
empresa recém-criada: **todo membro ativo tem sua pasta pessoal** e **membros leem a raiz**.

**Proveniência:** `[D]` (necessidade: B1 nunca foi entregue, então todo o histórico está sem a pasta;
e A1 vale para tenants existentes). **Prioridade:** **MUST** (sem isso, A1/B1 só valem para usuários
novos — e o relato do usuário fala de "usuário novo" num sistema com dados existentes).

**Cenários BDD**

```gherkin
# Sucesso — empresa existente com membros ativos
Dado que a empresa "ACME" já existia com 5 membros ativos e nenhuma pasta pessoal
Quando a atualização é aplicada
Então cada um dos 5 membros tem a sua "Meus Documentos"
E nenhum membro ativo fica sem pasta

# Sucesso — membro existente lê a raiz
Dado um membro ativo anterior à entrega
Quando ele entra no Drive
Então lê a raiz e navega normalmente

# Borda — convites pendentes não ganham pasta ainda
Dado um convite pendente (vínculo ainda não ativo)
Quando a atualização é aplicada
Então NÃO se cria pasta para o convite
E ela nasce quando o vínculo virar ativo

# Borda — vínculos removidos/bloqueados
Dado um usuário com vínculo removido ou bloqueado
Quando a atualização é aplicada
Então ele NÃO é tratado como "falta pasta"
E o dado existente permanece

# Borda — dado inconsistente não é "consertado em silêncio"
Dado que existe uma pasta comum em estado estruturalmente inválido
Quando a atualização é aplicada
Então a operação FALHA ALTO nomeando a empresa
E nenhuma linha é alterada às cegas
```

**Critérios de aceite observáveis (UI + API)**

- **API:** após a atualização, **0** membros ativos sem pasta pessoal; **0** empresas sem raiz legível.
- **API:** o gate de verificação acusa e **nomeia a empresa** se sobrar membro ativo sem pasta. `[D]`
- **UI:** um membro antigo entra e já vê "Meus Documentos" — sem ação manual.
- **Borda:** "pendente", "bloqueado" e "removido" não contam como falta.

---

## 6. MoSCoW e MVP

| ID | Requisito | MoSCoW | MVP? |
|---|---|---|---|
| RF-01 | Raiz legível por todo membro (incl. recém-criado) | **MUST** | ✅ |
| RF-02 | "Meus Documentos" criada no onboarding, mesma transação | **MUST** | ✅ |
| RF-03 | "Meus Documentos" exclusiva do dono | **MUST** | ✅ |
| RF-04 | Proibição server-side de conceder a outro sujeito (nem "Todos") | **MUST** | ✅ |
| RF-05 | Admin não concede nem acessa área pessoal de terceiro | **MUST** | ✅ |
| RF-06 | Backfill de usuários/empresas existentes | **MUST** | ✅ |
| RF-07 | Verificação contínua: "todo membro ativo tem sua pasta" (gate) | **SHOULD** | pós-MVP (curto) |
| RF-08 | Manter dados da área pessoal em bloqueio/remoção do vínculo | **SHOULD** | pós-MVP (curto) |
| RF-09 | Rótulo fixo "Meus Documentos" (não editável pelo usuário) | **SHOULD** | pós-MVP |
| RF-10 | Tela própria e acionável para o erro de empresa não-saudável (503) | **COULD** | pós-MVP |
| RF-11 | Exibir a permissão "Todos podem ler" na raiz no painel de permissões | **COULD** | pós-MVP |
| RF-12 | "Meus Documentos" como destino padrão do primeiro upload/criação | **COULD** | pós-MVP |

**Fatia mínima entregável (MVP):** RF-01 + RF-02 + RF-03 + RF-04 + RF-05 + RF-06 — exatamente o que
o usuário pediu, aplicável a todos, com a trava de compartilhamento no servidor. Sem RF-04, a
"exclusividade" de RF-03 é apenas uma convenção de interface, não uma garantia — por isso RF-04 é
MUST, não SHOULD.

---

## 7. Critérios de aceite consolidados (observáveis)

### 7.1 O que se vê na UI

1. Membro comum entra pela primeira vez → o Drive **abre** e mostra o conteúdo de primeiro nível da
   empresa (nada de erro de permissão, nada de lista vazia por ACL).
2. Membro comum vê sua pasta **"Meus Documentos"** já no primeiro acesso.
3. Membro comum **não** vê a "Meus Documentos" de outra pessoa, nem depois de buscar/listar.
4. Administrador **não** vê as pastas pessoais alheias.
5. Na "Meus Documentos", **não existe** ação de compartilhar/conceder permissão (e, se tentada por
   qualquer via, o servidor recusa).
6. Usuário existente (criado antes da entrega) também vê sua "Meus Documentos".
7. Fora da área pessoal, compartilhar pastas continua funcionando como antes.

### 7.2 O que se verifica na API

| # | Verificação | Esperado |
|---|---|---|
| A1 | Membro comum lê raiz (listagem/árvore/por id) | 200, com nós de 1º nível |
| A2 | Membro comum lê raiz de OUTRA empresa | 404 (anti-oráculo) |
| A3 | Criar/ativar usuário → pasta pessoal existe | exatamente 1 |
| A4 | Falha no provisionamento → vínculo ativo | não commitado (sem estado parcial) |
| A5 | Reprocessar/reativar usuário | não duplica pasta nem permissão |
| A6 | Terceiro lê pasta pessoal do dono | 404 |
| A7 | Admin lê pasta pessoal de terceiro | 404 |
| A8 | Dono concede permissão a outro usuário | recusa, estado inalterado |
| A9 | Dono concede "Todos" (EVERYONE) na pasta pessoal | recusa, estado inalterado |
| A10 | Admin concede permissão na pasta pessoal alheia | recusa |
| A11 | Concessão em pasta COMUM | aceita (não-regressão) |
| A12 | Pós-backfill: membros ativos sem pasta pessoal | 0 |
| A13 | Pós-backfill: empresas sem raiz legível por membros | 0 |
| A14 | "Todos" na raiz nunca detém gestão | verdadeiro |

---

## 8. Riscos de produto

| ID | Risco | Gravidade | Mitigação de produto |
|---|---|---|---|
| **R1** | **A1 reabre a exposição "Todos" na raiz.** Existe decisão de endurecimento arquivada que proíbe `EVERYONE` automático. A1 pede reabri-lo (somente leitura). | 🔴 Alta (governança) | **Risco aceito e declarado.** Restrição dura: "Todos" na raiz **só leitura**, nunca gestão. Exige ADR de reversão consciente e revisão dos testes que hoje "fossilizam" a ausência de `EVERYONE`. Submetido ao usuário em §10 (Q1/Q6). |
| **R2** | **Elevar "Todos" a gestão na raiz derruba o tenant.** Já ocorreu (bug `acl-root-everyone`): "Todos" como único gestor → bloqueio global do Drive. | 🔴 Alta | Regra de produto: a permissão de "Todos" na raiz é limitada a leitura; o produto não deve oferecer (nem aceitar) "Todos" com gestão na raiz. Confirmar em §10 (Q3). |
| **R3** | **"Criar se não existir" (provisão lazy).** Provisionar a pasta pessoal no primeiro acesso reintroduz a classe de falha que gerou o P0 "tenant sem raiz" (erro permanente de empresa). | 🔴 Alta | Proibido por RF-02: provisão **na mesma transação** do onboarding; nunca sob demanda. |
| **R4** | **Volume.** Uma pasta por usuário por empresa cresce com o nº de membros. | 🟡 Média | Aceito (decisão de 2026-09-27). Monitorar via RF-07 (verificação contínua). |
| **R5** | **Backfill sobre dado sujo.** Aplicar a atualização sobre base com estrutura inválida pode falhar ou, pior, "consertar" dado de usuário sem aviso. | 🟡 Média | Falhar **alto, nomeando a empresa**; nunca convergir/reparentar/deletar em silêncio (RF-06 borda). |
| **R6** | **Revogação da leitura da raiz.** Se um admin remover "Todos" da raiz, o membro volta a ficar sem acesso — anulando A1. | 🟡 Média | Definir política em §10 (Q2): a leitura da raiz é estado esperado; a remoção deve ser possível mas alertada, ou proibida. |
| **R7** | **Escopo A1 vs. empresa não-saudável.** O relato é de "erro de permissão", mas uma empresa sem gestor válido na raiz responde 503 para todos. Se a exceção de prontidão por dono (SPEC-022 RF-08) não estiver no escopo, um membro-dono ainda pode ser bloqueado. | 🟡 Média | Confirmar alcance em §10 (Q4). |
| **R8** | **Ambiguidade "pessoal" × retenção.** "Pessoal" pode ser lido como "apagada ao sair da empresa" (contrário a RF-08). | 🟢 Baixa | Decidir retenção em §10 (Q5). |

---

## 9. Métricas de sucesso (KPIs)

| Métrica | Baseline (hoje) | Meta |
|---|---|---|
| Membros que abrem o Drive com sucesso no 1º acesso | ~0 (404) | **100%** |
| Erros de permissão na raiz para membros | recorrente | **0** |
| Membros ativos sem "Meus Documentos" | 100% | **0** (gate verde) |
| Concessões indevidas na área pessoal (usuário/grupo/Todos) | n/a | **0** (recusadas) |
| Incidentes de "Todos" com gestão na raiz | 1 (histórico) | **0** |
| Adoção: membros com ≥1 item na área pessoal na 1ª semana | 0 | ≥ 60% (a validar) |

---

## 10. Perguntas abertas

> Ordenadas por impacto no retrabalho. Cada uma **não foi assumida** — a resposta muda o desenho.

1. **(Q1 — escopo A1)** A raiz deve ser legível por **todos os membros** mesmo sabendo que isso
   contraria a decisão de endurecimento que hoje proíbe "Todos" automático? Confirmar como **reversão
   consciente** (e permitir ajustar o teste que hoje exige "sem Todos"). *Risco R1.*
2. **(Q2 — revogação)** Um administrador **pode** remover a leitura "Todos" da raiz? Se puder, o membro
   volta a ficar sem acesso; se não puder, a raiz tem uma permissão imutável para todos.
3. **(Q3 — nível de "Todos")** Confirmar que "Todos" na raiz é **somente leitura** e que o produto
   **não** permite elevar "Todos" a gestão (causa do bloqueio global histórico). *Risco R2.*
4. **(Q4 — empresa não-saudável)** Entra no escopo A1 a situação em que a empresa não tem gestor
   válido na raiz (hoje 503 para todos)? Ou A1 cobre apenas o caso "empresa saudável + membro novo"?
   *Risco R7.*
5. **(Q5 — retenção)** Quando um usuário é bloqueado ou removido da empresa, a "Meus Documentos" e o
   conteúdo **permanecem** (dados preservados, acesso negado) ou são apagados? *(RF-08 assume preservar.)*
6. **(Q6 — visibilidade da permissão)** A permissão "Todos podem ler" na raiz deve **aparecer** no
   painel de permissões (editável/visível, como foi antes) ou ser tratada como implícita? *(RF-11.)*
7. **(Q7 — grupos)** "Não pode dar permissão a nenhum outro usuário" inclui **grupos** da empresa?
   *Assumido que sim em RF-04; confirmar.*
8. **(Q8 — renomear)** O dono pode **renomear** a própria "Meus Documentos"? O rótulo exibido continua
   "Meus Documentos" mesmo que o nome mude? *(RF-09.)*

---

## 11. Rastreabilidade (produto → técnico)

| RF (produto) | DERIVADO técnico | Nota |
|---|---|---|
| RF-01 (raiz legível por todos) | `REPORT.md` §2 / Opção A1; `.spec/backend/access-control/SPEC.md:232,663,720,794` | requisito `EVERYONE→READ` ainda ativo na SPEC, divergente do código |
| RF-01 (conflito) | `.spec/archive/20261014-acl-secure-by-default/SPEC.md:325-326` ("Nunca `EVERYONE` automático") + `EveryOneOptInIT` | **conflito a reconciliar** — risco R1 |
| RF-02 (provisão transacional) | `SPEC-022` RF-03 / ADR-022 D3 | mesma transação; "criar se não existir" proibido |
| RF-03 (exclusividade) | `SPEC-022` RF-05, RF-08, INV-02 | inclui leitura, listagem, herança |
| RF-04 (veto de concessão) | `SPEC-022` RF-07, RF-12, INV-04, INV-17 | inclui "Todos" explicitamente |
| RF-05 (admin) | `SPEC-022` INV-03 (negativo admin), RF-07 | admin não passa na fronteira |
| RF-06 (backfill) | `SPEC-022` RF-11, INV-01 + migration de backfill (L2) | gate + convergência |
| RF-07 (verificação contínua) | `SPEC-022` RF-11 (gate de CI) | "todo ativo tem pasta" |
| RF-08 (retenção) | `SPEC-022` RF-10 | sobrevive a `REMOVED`/block |
| RF-09 (rótulo fixo) | `SPEC-022` RF-02, RF-06 (`displayName`/`parentVisible`) | |
| RF-10 (tela 503) | `SPEC-022` RF-09 | |
| RN-06 (anti-oráculo) | `.spec/archive/20261014-acl-secure-by-default` ADR-018 | mensagem uniforme "Resource not found" |

---

## 12. Glossário mínimo

- **Raiz da empresa** — pasta de topo da empresa; contêiner de navegação, imutável, não exibida como
  nó navegável.
- **Membro** — usuário com vínculo **ativo** com a empresa, independentemente de papel.
- **"Meus Documentos"** — pasta pessoal de um membro na empresa; exclusiva, não-compartilhável.
- **"Todos" (`EVERYONE`)** — sujeito de permissão que representa todos os membros **daquela** empresa.
- **Anti-oráculo** — responder "não encontrado" em vez de "negado" para não revelar existência.
- **Backfill** — dar o estado novo a dados que já existiam antes da entrega.

---

> **Estado:** requisitos de produto da Fase 0 **prontos para revisão do usuário**.
> Bloqueiam o avanço as **8 perguntas abertas** (§10) e, em especial, o conflito de requisito R1/Q1 —
> sem resposta explícita, o próximo artefato (SPEC de produto / reconciliação de ADR) não deve ser
> emitido, porque duas fontes ativas dizem o contrário sobre "Todos" na raiz.
