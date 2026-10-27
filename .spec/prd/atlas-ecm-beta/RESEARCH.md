# RESEARCH — atlas-ecm-beta

> Insumo do PRD/ADR. ≥2 alternativas com fonte `http(s)`, trade-off e recomendação.
> Fonte = URL verificada por fetch real **e** com o texto que sustenta o claim; HTTP 200
> sem o texto não conta. Onde não há fonte externa, o documento diz isso e aponta o
> arquivo/comando do repositório.
>
> **Estatuto deste documento**: aqui mora **recomendação**, não decisão. Nenhum ADR é
> criado aqui; `ADR-INDEX.md` e `ADRs/**` não são produzidos neste passo. A decisão
> (mecânica congelada, dependências, interface) é do **ADR** de cada PRD de domínio
> (`.spec/prd/{prd-id}/ADRs/ADR-00N-{slug}/ADR.md`).
>
> **Escopo**: responde **três** perguntas do PRD §14 que ainda podem mudar o plano e
> têm custo técnico real — isolamento multi-tenant SaaS (§14/§8 R1, decisão D1=b),
> licenciamento on-premise offline (§14 **P-04**, capacidade **C-22**) e instalação
> offline do pacote (capacidade **C-07**, meta de §5). O resultado de produto já está
> fixado pelo PRD (§5, §6, §9); nenhuma alternativa abaixo reabre esse resultado.
>
> **Escopo de leitura**: `PRD.md` §5, §6.1, §8/§8.1, §9.1/§9.2, §12.2/§12.3, §14. O
> corpo do PRD não foi alterado.
>
> **Divergência de identificador no briefing (declarada)**: a delegação chamou o
> licenciamento de "C-25 do §6.1". No PRD, **C-25 é webhooks** (`PRD.md:376`) e o
> licenciamento on-premise é **C-22** (`PRD.md:373`, `:417`, `:455`, `:481`). Este
> RESEARCH usa **C-22**; a numeração da delegação não foi propagada.

## Fatos verificados no repositório (2026-10-26)

Conferidos por leitura direta do código; nenhum foi inferido do PRD.

| # | Fato | Onde | Confere? |
|---|---|---|---|
| 1 | `spring.flyway.locations` declara **6** diretórios de domínio (`company, identity, organization, metadata, document, access-control`) e `ddl-auto=none` | `backend/bootstrap/src/main/resources/application.properties:2-4` | ✅ |
| 2 | **34** migrations SQL de código-fonte e **22** `CREATE TABLE` | `find backend -path '*/src/main/resources/db/migration/*' -name '*.sql' \| wc -l` ⇒ 34; `grep -rhi 'CREATE TABLE' … \| wc -l` ⇒ 22 | ✅ |
| 3 | O tenant vem do claim `company_id` do token para um `ThreadLocal` (`CompanyContext`), limpo no `finally` do filtro | `backend/commons/impl/src/main/java/br/com/fusionlf/atlas/ecm/impl/filter/CompanyContextFilter.java:42,47,52` | ✅ |
| 4 | Rota `@TenantScoped` sem contexto resolvido responde **404 uniforme antes do handler** | `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/interceptor/TenantContextInterceptor.java:52-54` | ✅ |
| 5 | O consumidor do evento de admin é `@EventListener` + `@Transactional(propagation = MANDATORY)` — a precondição é a transação do produtor | `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/listener/TenantAdminRootGrantListener.java:59-60` | ✅ |
| 6 | **Não existe** `search_path` nem `SET SCHEMA` em lugar nenhum do backend; hoje o isolamento é por `company_id` na query, não por schema | `grep -rn 'search_path\|SET SCHEMA' backend --include='*.java' --include='*.sql' --include='*.properties'` ⇒ 0 ocorrências | ✅ |
| 7 | `app_user` é **global**; `company_user` é a membership com `company_id` + `UNIQUE (company_id, user_id)` | `backend/identity/dbupdate/src/main/resources/db/migration/identity/V20260903002__create_identity.sql:8,53,64` | ✅ |
| 8 | O `bootstrap` só carrega PostgreSQL/Flyway como infra de dados — **nenhum** starter Solr, Redis, RabbitMQ ou Quartz (AMQP aparece apenas no BOM, sem consumidor) | `backend/bootstrap/pom.xml` (deps: web, validation, actuator, security, data-jpa, springdoc, java-jwt, postgresql, flyway) | ✅ |
| 9 | `docker/` contém **apenas** `docker-compose-postgresql.yml`; **não existe** `Dockerfile` nem `docker-compose.onprem.yml` | `ls docker` | ✅ |
| 10 | `harness.config.json` não declara compose nem portas (`infra.composeFile=null`, `infra.ports=null`); `commands.suiteFull` = `mvn clean install` | `harness.config.json` | ✅ |
| 11 | **105** arquivos `*IT.java` em `backend/bootstrap/src/test` (inclui a base abstrata `AbstractIT`); **0** `OnPremSmokeIT`, **0** `SchemaIsolationIT`, **0** `LicenseOfflineIT` | `find backend/bootstrap/src/test -name '*IT.java' \| wc -l`; `find backend -name 'OnPremSmokeIT.java' -o -name 'SchemaIsolationIT.java' -o -name 'LicenseOfflineIT.java' \| wc -l` ⇒ 0 | ✅ |
| 12 | O gate coluna×migration é `SchemaAlignmentTest`, no módulo `bootstrap` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java:64` | ✅ |
| 13 | D1=b está escrito como "schema-per-tenant no **mesmo** PostgreSQL, **nunca** banco físico", justificado pela invariante `MANDATORY` | `.doc/roadmap-produto.md:316`; `PRD.md:318` (§8 R1) e `PRD.md:480` (§12.2) | ✅ |

**Duas observações de estado atual relevantes para as três perguntas:**

- **O-1 — o pacote on-premise de hoje não tem imagem de aplicação.** O único compose
  versionado sobe **só** PostgreSQL (`docker/docker-compose-postgresql.yml`), e o C-07
  exige Dockerfile multi-stage + compose on-prem (`PRD.md:402`). As imagens de Solr,
  Redis e RabbitMQ **não entram** no C-07: elas não são dependências do `bootstrap`
  (fato 8) e só passam a existir nas ondas 2 (outbox, C-08) e 3 (busca, C-13). O bundle
  do C-07 é, hoje, **app + PostgreSQL**.
- **O-2 — não há troca de schema em runtime, e o caminho de leitura é misto.** A seleção
  de schema (C-21) começa do zero (fato 6). Isso importa porque a forma óbvia de trocar
  schema (`SET LOCAL search_path`) **só vale dentro de transação** — e as **cinco**
  entradas de projeção hoje usam `REPEATABLE_READ`
  (`FolderServiceImpl.java:284,310,341,433` + `DocumentServiceImpl.java:237`, desvio
  DEV-06) enquanto o resto da leitura é `SUPPORTS`.

## Q1 — Isolamento multi-tenant SaaS: schema-per-tenant × schema compartilhado + RLS × database-per-tenant

O PRD trava D1=b (`PRD.md:318`, `:480`): schema-per-tenant no **mesmo** PostgreSQL,
nunca banco físico — exatamente para não trocar conexão/transação e preservar a
invariante do `TenantAdminRootGrantListener` (fato 5). As três alternativas abaixo
medem o preço de cada caminho **contra essa invariante**, contra a migração de N
schemas (R5, `PRD.md:322`) e contra o pool de conexões.

### Alternativa A — schema-per-tenant no mesmo PostgreSQL (o caminho de D1=b)

Um `DataSource` só, um pool só, um banco só. A troca de tenant é um `SET LOCAL
search_path = <schema>, pg_catalog` (ou `SET SCHEMA`) executado **na mesma conexão e na
mesma transação** que já carrega o produtor do evento. `company_id` permanece em toda
tabela como segundo corte (PRD §13.3, `PRD.md:547`).

- **Fonte**: https://www.postgresql.org/docs/16/ddl-schemas.html — schemas são namespaces
  no mesmo banco ("Unlike databases, schemas are not rigidly separated: a user can access
  objects in any of the schemas in the database they are connected to, if they have
  privileges to do so"); o `search_path` resolve nomes não qualificados e "adding a schema
  to `search_path` effectively trusts all users having `CREATE` privilege on that schema".
  Sustenta a mecânica **e** o risco: o alvo da query é estado de sessão, não do banco.
- **Fonte**: https://www.postgresql.org/docs/16/sql-set.html — `SET` (sem `LOCAL`)
  "will persist until the end of the session"; `SET LOCAL` "last only till the end of the
  current transaction, whether committed or not"; fora de bloco de transação, `SET LOCAL`
  "emits a warning and otherwise has no effect". Sustenta a regra de implementação:
  **`SET LOCAL`, nunca `SET`**, senão uma conexão devolvida ao pool carrega o schema do
  tenant anterior.
- **Fonte**: https://documentation.red-gate.com/fd/frequently-asked-questions-277579363.html
  — para "multiple identical schemas, say one per tenant", a recomendação é "invoke Flyway
  in a loop and change `flyway.schemas`"; no modo de mesma vida útil, "All schemas will be
  tracked using a single schema history table that will be placed in the first schema of
  the list" (e o usuário do datasource precisa de grants em todos os schemas). Sustenta o
  custo de migração de N schemas e a armadilha do histórico único.
- **Fonte**: https://documentation.red-gate.com/fd/january-2021-handling-multiple-schemas-in-the-same-database-with-flyway-212140936.html
  — "One desired schema structure, many histories" é o cenário suportado (iterar
  `defaultSchema`); "One desired schema structure, one history" é explicitamente
  desaconselhado ("we can't recommend this approach"), porque a migração precisa de SQL
  dinâmico e o catch-up de um schema novo não é representável no histórico.
- **Fonte**: https://docs.spring.io/spring-framework/reference/data-access/jdbc/connections.html
  — `DataSourceTransactionManager` é "for a single JDBC `DataSource`" e "binds a JDBC
  `Connection` from the specified `DataSource` to the currently executing thread,
  potentially allowing for one thread-bound `Connection` per `DataSource`". Sustenta que,
  com **um** `DataSource`, a transação do produtor e a do consumidor usam a **mesma**
  conexão — a invariante `MANDATORY` não precisa ser renegociada.
- **Trade-off**: **ganha** — a invariante do fato 5 é preservada **por construção**: não
  há recurso novo para enlistar, então o listener `MANDATORY` continua entrando na
  transação do produtor; o pool é o mesmo (nenhum custo de conexão nova); `company_id`
  continua como defesa em profundidade; o custo por tenant é DDL, não um banco.
  **perde** — 34 migrations × N schemas (fato 2) e nenhum artefato de "schema novo" de
  graça: o loop de Flyway precisa ser criado e o histórico **por schema** é o que permite
  detectar drift (Flyway desaconselha histórico único); `search_path` é estado de sessão,
  então o seletor tem de ser `SET LOCAL` dentro de transação — o que **força** o caminho
  de leitura a abrir transação (hoje `SUPPORTS`, O-2) e interage com as cinco entradas
  `REPEATABLE_READ`; e `search_path` é superfície de ataque se o tenant tiver `CREATE` no
  schema (doc de schemas).
- **Recomendação**: **aceita** — é a única das três que mantém a invariante sem
  negociação, com um único pool e com o `company_id` como segundo corte; o preço (loop de
  migração + `SET LOCAL`) é **localizado** e testável (`SchemaProvisioningIT`,
  `SchemaAlignmentAllTenantsIT`, `SchemaDriftGateIT` — `PRD.md:416`).

### Alternativa B — schema compartilhado + Row-Level Security (RLS)

Um schema só; isolamento por política de linha em cada tabela, com o tenant corrente lido
de um parâmetro de sessão/transação. `company_id` vira a **única** barreira (ou a barreira
do engine, com a aplicação como segunda).

- **Fonte**: https://www.postgresql.org/docs/16/ddl-rowsecurity.html — sem política, o
  comportamento é "a default-deny policy", "meaning that no rows are visible or can be
  modified"; **porém** "the table's owner is typically not subject to row security
  policies" e "Superusers and roles with the `BYPASSRLS` attribute always bypass the row
  security system"; e "Operations that apply to the whole table, such as `TRUNCATE` and
  `REFERENCES`, are not subject to row security". Sustenta a forma **e** as três falhas
  silenciosas que o desenho precisa fechar (`FORCE ROW LEVEL SECURITY`, role não-owner,
  sem `BYPASSRLS`).
- **Fonte**: https://www.postgresql.org/docs/16/sql-set.html — `SET LOCAL` é o veículo
  transaction-scoped para o GUC que a política lê; a política é expressão booleana avaliada
  "for each row prior to any conditions or functions coming from the user's query" (doc de
  RLS).
- **Fonte**: https://docs.spring.io/spring-framework/reference/data-access/jdbc/connections.html
  — mesmo `DataSource` ⇒ mesma conexão/transação; a troca de tenant é um `SET LOCAL`, sem
  novo pool.
- **Trade-off**: **ganha** — uma migração, um histórico, um schema; onboarding de tenant é
  `INSERT`, não DDL; a barreira existe mesmo para SQL ad-hoc (engine-level); a invariante
  `MANDATORY` também é preservada (mesma conexão); pode ser **complemento** do
  schema-per-tenant se o ADR quiser dupla barreira. **perde** — três modos de falha
  **silenciosa** documentados (owner, `BYPASSRLS`, `TRUNCATE`/FK); exige conectar como
  role não-owner com `FORCE ROW LEVEL SECURITY`, o que muda o usuário do datasource e o
  contrato de migração; políticas em **22** tabelas (fato 2) com teste de vazamento por
  tabela; a política consultando outra tabela pode criar corrida/leak (doc de RLS, exemplo
  `passwd`); e **não é** o modelo travado em D1=b — adotá-la é reabrir a decisão, não
  implementá-la.
- **Recomendação**: **descartada como substituta** de D1=b nesta onda; **registrada como
  camada opcional** de defesa em profundidade para o ADR, se ele quiser barreira de engine
  além do schema (o PRD §13.3 já pede `company_id` depois do schema — RLS é um degrau
  acima disso, não o mesmo degrau).

### Alternativa C — database-per-tenant

Um banco por tenant. O isolamento é o mais forte que o PostgreSQL oferece sem máquina
separada; a aplicação precisa rotear o `DataSource` por tenant.

- **Fonte**: https://www.postgresql.org/docs/16/ddl-schemas.html — "A client connection to
  the server can only access data in a single database, the one specified in the connection
  request"; roles são compartilhados pelo cluster ("Sharing of role names means that there
  cannot be different roles named, say, `joe` in two databases"). Sustenta que trocar de
  banco é trocar de **conexão** — não é um `SET`.
- **Fonte**: https://docs.spring.io/spring-framework/reference/data-access/jdbc/connections.html
  — o transaction manager liga uma conexão **por `DataSource`** ao thread e existe suporte
  a "routing `DataSource`"; sustenta que N bancos ⇒ N `DataSource`/pools e que a transação
  do produtor está presa a **um** deles.
- **Fonte**: https://documentation.red-gate.com/fd/frequently-asked-questions-277579363.html
  — cada alvo é um Flyway próprio; o custo de migração passa a ser por banco **e** por
  versão.
- **Trade-off**: **ganha** — fronteira física; um tenant não vê nem o catálogo do outro;
  ciclo de vida (backup/restore lógico, upgrade) pode ser independente; é o desenho que
  satisfaz cliente que exige "banco meu". **perde** — N pools (custo de conexão, limites de
  `max_connections` e de pool por instância) e N alvos de Flyway; **quebra a invariante**:
  o consumidor `MANDATORY` só entra na transação do produtor se estiver no **mesmo**
  `DataSource`; um evento que cruze tenants exigiria XA/2PC ou nova transação, exatamente a
  janela split-brain que D1=b existe para fechar; e o `app_user` global (fato 7) vira um
  problema distribuído, porque a identidade não é por tenant.
- **Recomendação**: **descartada para a onda 7** — o ganho de isolamento não paga a quebra
  da invariante nem a fragmentação do `app_user`; fica registrada como oferta comercial
  futura (instalação dedicada), não como modelo do SaaS.

### Q1 — recomendação

**Schema-per-tenant no mesmo PostgreSQL, um `DataSource` e um pool, com a troca feita por
`SET LOCAL search_path` dentro da transação que já existe** — ou seja, D1=b implementado com
a disciplina que o `SET LOCAL` exige. `company_id` permanece em todas as tabelas como
segundo corte; RLS fica registrada como camada opcional, não como substituta;
database-per-tenant fica fora da onda 7.

Consequências declaradas para o ADR:

- **`SET LOCAL`, nunca `SET`.** `SET` sobrevive ao commit e viaja na conexão devolvida ao
  pool (doc de `SET`); um vazamento entre tenants seria invisível na revisão de código.
- **A troca de schema força transação.** Fora de bloco, `SET LOCAL` não tem efeito (doc de
  `SET`). As leituras hoje `SUPPORTS` (O-2) passam a precisar de transação — decisão de
  fronteira que o ADR tem de tomar junto com as cinco entradas `REPEATABLE_READ` (DEV-06).
- **Histórico por schema.** O modo "um histórico" é desaconselhado pelo próprio Flyway;
  o gate `SchemaAlignmentAllTenantsIT`/`SchemaDriftGateIT` (`PRD.md:416`) só é honesto se
  cada schema tiver seu histórico.
- **Prova da invariante.** `TenantAdminRootGrantTransactionIT` continua bloqueante
  (`PRD.md:416`); o ADR precisa declarar **onde** o `search_path` é setado (na aquisição da
  conexão? no início da transação?) e provar que o listener `MANDATORY` herda o schema
  correto.
- **O que este RESEARCH não decide**: se o schema é por `company_id` ou por "tenant
  root"; o formato do nome; se o schema de identidade global fica fora do schema do tenant;
  e se haverá RLS. Tudo isso é interface congelada do ADR.

## Q2 — Licenciamento on-premise offline: como controlar pagamento numa VM sem internet

P-04 (`PRD.md:557`) está aberta: "assinatura assimétrica própria, modo air-gapped
obrigatório, e qual a política de graça". O critério de pronto do C-22 exige
`LicenseIssuanceIT`, `LicenseOfflineIT`, `LicensePaymentControlIT` e `LicenseTamperIT`
(`PRD.md:417`), e a história de usuário exige **nunca perder dado** quando a licença expira
(`PRD.md:431`).

### Alternativa A — arquivo de licença assinado, com validade (`exp`)

Um documento assinado (JWS compacto, Ed25519 ou RS256) carregando `iss`, `aud`
(identificador da instalação), plano/franquia, `iat`/`nbf`/`exp` e `jti`. A aplicação
verifica a assinatura com a chave pública embarcada e decide o estado (válida → graça →
somente-leitura), **sem rede**.

- **Fonte**: https://www.rfc-editor.org/rfc/rfc7515 — a assinatura JWS é "Digital signature
  or MAC over the JWS Protected Header and the JWS Payload"; na validação, "at least one JWS
  Signature value MUST successfully validate, or the JWS MUST be considered invalid".
  Sustenta a integridade do arquivo (adulterar um byte invalida) e a forma compacta para
  transporte por pen drive.
- **Fonte**: https://www.rfc-editor.org/rfc/rfc7519 — `exp`: "the expiration time on or
  after which the JWT MUST NOT be accepted for processing"; `nbf`; e "Implementers MAY
  provide for some small leeway, usually no more than a few minutes, to account for clock
  skew". `aud`: "If the principal processing the claim does not identify itself with a value
  in the `aud` claim … then the JWT MUST be rejected". Sustenta validade, binding à
  instalação e o limite do problema de relógio.
- **Fonte**: https://theupdateframework.github.io/specification/latest/ — metadata tem
  `expires` e "Clients MUST NOT trust an expired file"; o threat model nomeia "Indefinite
  freeze attacks" e diz que "the framework must detect when a client is unable to update";
  §7.1 reconhece o caso de relógio errado ("Support for bogus clocks"). Sustenta a única
  alavanca de revogação que sobrevive offline — **expiração** — e a exigência de detectar
  staleness em vez de confiar para sempre.
- **Trade-off**: **ganha** — auditável **offline** (chave pública + arquivo; nenhum
  serviço), determinístico e testável por IT (`LicenseTamperIT` = assinatura inválida;
  `LicenseOfflineIT` = sem rede), e a expiração é a revogação possível quando não há canal:
  o dano de um pagamento suspenso é limitado ao horizonte do `exp`. **perde** — relógio
  adulterado para trás estende a validade (RFC 7519 só cobre "a few minutes" de skew; TUF
  trata relógio errado como problema aberto); revogação **entre** expirações é impossível
  (só renovando um arquivo mais curto); rotação de chave exige `kid` e chave pública nova
  no binário — uma chave comprometida não pode ser "desautorizada" offline, só vencida; e
  renovação periódica é churn de suporte (arquivo novo, mão humana).
- **Recomendação**: **aceita** — é o único mecanismo que funciona **sem canal** e é
  auditável por terceiro com a chave pública. O desenho precisa de um complemento **sem
  fonte externa — desenho proposto**: persistir um *high-water mark* do maior instante já
  visto e falhar fechado (ou entrar em somente-leitura) se o relógio andar para trás; e
  declarar a política de graça como **claim** do próprio arquivo, não como cálculo livre do
  runtime.

### Alternativa B — license server interno

Um serviço de licença consultado pela aplicação; o estado (ativo/revogado/plano) vive nele.

- **Fonte**: https://www.rfc-editor.org/rfc/rfc7009 — a revogação é uma requisição HTTP ao
  endpoint ("The client requests the revocation of a particular token by making an HTTP POST
  request to the token revocation endpoint URL"); a invalidação é imediata, mas "there could
  be a propagation delay"; e §3 fecha a conta: "The cost of revocation in terms of required
  state and communication overhead is ultimately the result of the desired security
  properties". É o padrão **estrutural** de revogação server-mediated (a analogia é
  estrutural, não se alega que RFC 7009 seja norma de licenciamento).
- **Fonte**: https://www.rfc-editor.org/rfc/rfc7519 — o lease local precisa de `exp`; sem
  canal, o cliente fica com o último estado conhecido até o `exp`.
- **Trade-off**: **ganha** — revogação, upgrade de plano e telemetria **em runtime**,
  enquanto houver rede; bom para frota conectada. **perde** — numa VM **sem internet**, o
  "servidor" só pode ser local: vira um banco/arquivo local com porta, autenticação, backup
  e HA, **sem nenhum ganho de revogação** sobre A (não há canal externo para revogar); se for
  remoto, ele falha exatamente no cenário do C-07/P-04. Acrescenta superfície e churn de
  suporte quando o serviço cai — e o critério de pronto do C-22 não pede "serviço", pede
  `LicenseOfflineIT` e `LicenseTamperIT`.
- **Recomendação**: **descartada como mecanismo de enforcement do air-gapped**; aceitável
  apenas como **fachada local** do arquivo de A (o "servidor" lê o mesmo arquivo assinado) —
  e, nesse caso, o ADR deve dizer explicitamente que ele **não** é fonte de verdade.

### Alternativa C — telemetria de uso com grace period

A instalação reporta consumo quando há rede e entra em período de graça quando não há; o
pagamento é conciliado pelo uso reportado.

- **Fonte**: https://theupdateframework.github.io/specification/latest/ — "Indefinite
  freeze attacks" e "the framework must detect when a client is unable to update" (o
  cliente tem de **saber** que está desatualizado, não assumir que está tudo bem); `expires`
  limita o tempo de confiança; §7.1 trata relógio errado como problema aberto.
- **Fonte**: https://www.rfc-editor.org/rfc/rfc7519 — `exp`/`nbf` são o relógio que o
  cliente consegue avaliar sozinho; a telemetria sem `exp` não tem como envelhecer.
- **Trade-off**: **ganha** — dados de consumo para a franquia (P-09) e para cobrança;
  permite detectar abuso quando há rede; não exige arquivo por instalação. **perde** — sem
  canal, a "graça" é permanente (nunca vira bloqueio) ou vira bloqueio por staleness — e
  bloquear por falta de telemetria é justamente o que a história de usuário proíbe ("nunca
  perde dado", `PRD.md:431`); export manual de telemetria não é auditável em tempo real;
  dados de uso podem carregar PII (LGPD) e ampliam o escopo de segurança; e telemetria não
  prova **pagamento** — ela prova uso.
- **Recomendação**: **descartada como mecanismo de controle de pagamento**; registrada
  como **export opcional** de consumo (arquivo assinado de uso, entregue pelo cliente), sem
  poder de bloquear. O enforcement continua sendo A.

### Q2 — recomendação

**Arquivo de licença assinado com validade (`exp`) e verificação offline pela chave
pública embarcada**, com estados explícitos `válida → graça → somente-leitura` derivados de
claims do próprio arquivo, *high-water mark* de relógio (desenho proposto, sem fonte
externa) e renovação por novo arquivo. O "license server" de C-22 fica, no air-gapped,
reduzido a **fachada local** do mesmo arquivo; telemetria é export opcional, nunca o
enforcement.

Consequências declaradas para o ADR:

- **Revogação offline não existe.** O ADR deve dizer isso em uma frase e definir o
  horizonte máximo de `exp` (o "prazo de dano" de um pagamento suspenso).
- **Clock rollback.** O ADR decide o estado ao detectar retrocesso (somente-leitura?
  bloqueio? quarentena?) e onde o *high-water mark* é persistido e assinado/auditado.
- **Chave.** Algoritmo (`Ed25519`/`RS256`), `kid`, onde a chave pública vive (binário?
  configuração?) e como uma rotação é distribuída **offline**.
- **Tensão de nome.** C-22 se chama "License server on-premise" (`PRD.md:373`), mas o
  mecanismo recomendado é **arquivo**, não servidor. O ADR deve reconciliar o nome (renomear
  a capacidade ou declarar a fachada) em vez de deixar a divergência implícita.
- **O que este RESEARCH não decide**: política de graça em dias, se a franquia é por bytes
  ou documentos (P-09), e se a licença é por instalação ou por tenant.

## Q3 — Instalação offline do pacote (C-07): como levar Java + PostgreSQL para uma VM sem internet

Meta do PRD §5: `OnPremSmokeIT` do zero (compose) até login + upload em **≤ 30 min**
(`PRD.md:93`). Estado atual: não há Dockerfile nem compose on-prem (fato 9), e o bundle
mínimo é **app + PostgreSQL** (O-1). As três alternativas medem tamanho, determinismo,
tempo até login e como provar em IT.

### Alternativa A — bundle de artefatos + script de instalação

Um `.tar` com o jar (ou a imagem da app), o tar da imagem do PostgreSQL, o
`docker-compose.onprem.yml` e um `install.sh` que carrega as imagens, sobe o compose e
espera o healthcheck. Nenhum registry.

- **Fonte**: https://docs.docker.com/reference/cli/docker/image/save/ — `docker image save`
  "Produces a tarred repository … Contains all parent layers, and all tags + versions";
  `--platform` permite salvar só a variante desejada. Sustenta o transporte por arquivo.
- **Fonte**: https://github.com/opencontainers/image-spec/blob/main/image-layout.md — o OCI
  Image Layout é endereçável por conteúdo ("Blobs are named by their contents"; "The content
  of `blobs/<alg>/<encoded>` MUST match the digest") e "MAY be used in a variety of
  different transport mechanisms: archive formats (e.g. tar, zip), shared filesystem
  environments (e.g. nfs), or networked file fetching". Sustenta que o mesmo bundle pode
  carregar um layout OCI **verificável por digest** em vez de um tar opaco.
- **Fonte**: https://docs.spring.io/spring-boot/reference/packaging/container-images/dockerfiles.html
  — Dockerfile multi-stage com `java -Djarmode=tools -jar application.jar extract --layers`
  e cópia por camada. Sustenta a imagem da app sem build na VM de destino.
- **Trade-off**: **ganha** — o menor número de peças: um arquivo + um script legível e
  auditável; não exige registry; o tempo até login é dominado por `docker load` + `compose
  up` + Flyway (34 migrations) — ordem de minutos, não de horas (**sem fonte externa — é
  aritmética do repositório**: fato 2 e O-1). **perde** — reprodutibilidade depende do
  export: `docker save` por tag é mutável, então o bundle precisa ser pinado por digest (o
  layout OCI já exige que o blob case com o digest); arquitetura do host precisa ser
  escolhida (`--platform`); upgrade offline é um bundle novo; o script assume Docker +
  Compose instalados e com permissão; e sem assinatura do bundle não há prova de origem.
- **Recomendação**: **aceita**, com duas condições: imagens transportadas em **layout OCI
  por digest** (não `docker save <tag>`) e o bundle **assinado** com o mesmo mecanismo de
  A/Q2 (a licença e a origem do pacote podem compartilhar a chave pública). O `install.sh`
  é a interface humana e o alvo literal do `OnPremSmokeIT`.

### Alternativa B — imagens OCI pré-carregadas (layout em disco ou registry local)

Levar as imagens como layout OCI (diretório/tar) ou subir um `registry:2` local já
populado na VM; a instalação dá `docker load`/`pull` do registry local e sobe o compose.

- **Fonte**: https://github.com/opencontainers/image-spec/blob/main/image-layout.md — blobs
  endereçáveis por conteúdo, `index.json` como entrada, `oci-layout` como marcador; o
  conteúdo de um blob "MUST match the digest". Sustenta determinismo forte e verificação
  barata.
- **Fonte**: https://docs.docker.com/reference/cli/docker/image/save/ — o `load` é o
  consumidor natural do tar; `--platform` evita levar variantes inúteis.
- **Trade-off**: **ganha** — determinismo máximo (digest é a identidade), o mesmo artefato
  do registry de produção, verificação de integridade antes de subir; o layout é
  transportável por tar/NFS (doc OCI). **perde** — tamanho: camadas completas, sem
  deduplicação entre bundles; exige Docker no destino; um registry local adiciona um
  **segundo** serviço (porta, credenciais, healthcheck, backup) ao bundle de um piloto
  single-tenant — e o `OnPremSmokeIT` passaria a testar o registry além do produto; upgrade
  continua sendo um bundle novo.
- **Recomendação**: **parcialmente aceita** — o **layout OCI por digest** entra como
  formato de transporte de A (é o que dá determinismo sem o custo de um serviço a mais);
  o **registry local** é descartado para o C-07 e fica para quando houver frota.

### Alternativa C — instalador com repositório espelho

Um instalador que configura a VM para um repositório espelho interno (Maven/OS/pacotes) e
constrói/instala a partir dele.

- **Fonte**: https://maven.apache.org/plugins/maven-dependency-plugin/go-offline-mojo.html
  — `dependency:go-offline` "resolves all project dependencies, including plugins and
  reports and their dependencies". Sustenta a preparação de um repositório Maven local.
- **Fonte**: https://maven.apache.org/guides/mini/guide-mirror-settings.html — com
  `mirrorOf` = `*`, "The repository must contain all of the desired artifacts, or be able to
  proxy the requests to other repositories"; o caso de uso nomeado é "an internal company
  repository with a Maven Repository Manager to proxy external requests". Sustenta a forma
  do espelho **e** o custo: alguém tem de popular e manter o espelho.
- **Trade-off**: **ganha** — build e upgrade offline de verdade; reproduz o ambiente de
  desenvolvimento; serve frota e múltiplas versões. **perde** — o espelho é **mais um
  servidor** para popular, versionar, autenticar e manter; é o maior footprint das três;
  o tempo até o primeiro login inclui sincronização; e resolve um problema de **frota**,
  não de uma VM single-tenant — para o piloto do C-07 é overkill. Não há CI neste repo
  (`.github/` ausente) que valide o espelho automaticamente.
- **Recomendação**: **descartada para o C-07**; registrada como caminho de atualização
  quando houver frota on-premise (e aí o espelho é de artefatos **próprios**, não de build).

### Q3 — recomendação

**Bundle de artefatos + script (A), com as imagens transportadas em layout OCI por digest
(o que B tem de bom) e o bundle assinado.** O `install.sh` sobe app + PostgreSQL, espera
`/actuator/health` e o `OnPremSmokeIT` prova do zero até login + upload em ≤ 30 min. O
registry local e o espelho ficam fora do C-07.

Consequências declaradas para o ADR:

- **Determinismo.** O ADR precisa fixar: digest das imagens, versão do Compose, arquitetura
  (`linux/amd64`?) e o que o script faz se o digest não casar (falha alta, não "avisa e
  segue").
- **Tempo.** O ADR deve declarar o orçamento dos 30 min por etapa (load, up, Flyway,
  healthcheck, login) — hoje não há medição; o número é do PRD, não do repositório.
- **Prova.** `OnPremSmokeIT` tem de rodar **sem rede**: um teste que baixa imagem de
  registry não prova o C-07. O ADR decide onde o teste roda (Testcontainers? compose
  local?) e como ele isola a ausência de internet.
- **Assinatura.** Se o bundle é assinado, o ADR define o formato (pode ser o mesmo JWS de
  Q2) e o que é verificado antes de qualquer `docker load`.
- **O que este RESEARCH não decide**: se a app roda como imagem ou como jar + JRE no host;
  se o PostgreSQL é container ou pacote; e se o compose é o mesmo do
  `docker/docker-compose-postgresql.yml` estendido ou um arquivo novo.

## Fontes verificadas

Todas as URLs abaixo foram obtidas por requisição HTTP real em **2026-10-26**, com inspeção
do texto citado (não apenas do status).

| Fonte | URL | O que foi verificado | Sustenta o claim? |
|---|---|---|---|
| PostgreSQL 16 — Schemas | https://www.postgresql.org/docs/16/ddl-schemas.html | "schemas are not rigidly separated"; `search_path` e o alerta de `CREATE` privilege; "client connection … can only access data in a single database"; roles compartilhados no cluster | ✅ Q1-A (mecânica e risco) e Q1-C (conexão por banco) |
| PostgreSQL 16 — SET | https://www.postgresql.org/docs/16/sql-set.html | `SET` persiste até o fim da sessão; `SET LOCAL` só até o fim da transação; fora de transação emite warning e não tem efeito | ✅ Q1-A (regra `SET LOCAL`) e Q1-B (GUC por transação) |
| PostgreSQL 16 — Row Security Policies | https://www.postgresql.org/docs/16/ddl-rowsecurity.html | default-deny sem política; owner e `BYPASSRLS` ignoram; `TRUNCATE`/`REFERENCES` não são sujeitos; expressão avaliada por linha | ✅ Q1-B (forma e três falhas silenciosas) |
| Flyway — FAQ | https://documentation.red-gate.com/fd/frequently-asked-questions-277579363.html | loop de Flyway por schema ("one per tenant"); histórico único no primeiro schema; instância por schema quando o ciclo de vida é distinto | ✅ Q1-A e Q1-C (custo de N schemas/bancos) |
| Flyway — múltiplos schemas no mesmo banco (blog) | https://documentation.red-gate.com/fd/january-2021-handling-multiple-schemas-in-the-same-database-with-flyway-212140936.html | "many histories" suportado; "one history" desaconselhado ("we can't recommend this approach") | ✅ Q1-A (histórico por schema) |
| Spring Framework — Controlling Database Connections | https://docs.spring.io/spring-framework/reference/data-access/jdbc/connections.html | `DataSourceTransactionManager` é de um `DataSource`; conexão ligada ao thread por `DataSource`; menção a "routing `DataSource`" | ✅ Q1-A (mesma conexão ⇒ `MANDATORY`) e Q1-C (N pools) |
| RFC 7515 — JWS | https://www.rfc-editor.org/rfc/rfc7515 | assinatura sobre header+payload; "at least one JWS Signature value MUST successfully validate, or the JWS MUST be considered invalid" | ✅ Q2-A (integridade do arquivo) |
| RFC 7519 — JWT | https://www.rfc-editor.org/rfc/rfc7519 | `exp` "MUST NOT be accepted"; `nbf`; leeway "no more than a few minutes" para clock skew; `aud` rejeita principal errado | ✅ Q2-A (validade/binding) e Q2-B/C (`exp` como lease) |
| The Update Framework Specification 1.0.37 | https://theupdateframework.github.io/specification/latest/ | `expires` + "Clients MUST NOT trust an expired file"; "Indefinite freeze attacks"; "must detect when a client is unable to update"; §7.1 "Support for bogus clocks" | ✅ Q2-A (expiração como revogação offline) e Q2-C (staleness detectável) |
| RFC 7009 — OAuth 2.0 Token Revocation | https://www.rfc-editor.org/rfc/rfc7009 | revogação por POST no endpoint; invalidação imediata com possível propagation delay; §3 custo = estado + comunicação | ✅ Q2-B (revogação exige canal; analogia estrutural declarada) |
| OCI Image Layout Specification | https://github.com/opencontainers/image-spec/blob/main/image-layout.md | layout endereçável por conteúdo; blob "MUST match the digest"; transportável por tar/zip/NFS | ✅ Q3-A/B (determinismo e transporte offline) |
| Docker — `docker image save` | https://docs.docker.com/reference/cli/docker/image/save/ | "Contains all parent layers, and all tags + versions"; `--platform` | ✅ Q3-A/B (bundle de imagens) |
| Spring Boot — Dockerfiles | https://docs.spring.io/spring-boot/reference/packaging/container-images/dockerfiles.html | multi-stage com `jarmode=tools … extract --layers` e cópia por camada | ✅ Q3-A (imagem da app sem build no destino) |
| Maven — `dependency:go-offline` | https://maven.apache.org/plugins/maven-dependency-plugin/go-offline-mojo.html | "resolves all project dependencies, including plugins and reports and their dependencies" | ✅ Q3-C (preparar repositório offline) |
| Maven — Using Mirrors | https://maven.apache.org/guides/mini/guide-mirror-settings.html | `mirrorOf=*` exige repositório com todos os artefatos **ou** proxy; caso de uso é repository manager interno | ✅ Q3-C (espelho e seu custo de manutenção) |

### Fontes descartadas

| URL | Motivo |
|---|---|
| https://documentation.red-gate.com/flyway/reference/configuration/flyway-namespace/flyway-schemas-setting | **HTTP 404** no fetch real (a árvore de documentação mudou). Não sustenta nada; substituída pela FAQ oficial do Flyway, que foi lida e contém o texto citado. |

## O que fica aberto para o ADR

Nada abaixo é decisão deste documento; é a lista do que o ADR de cada PRD de domínio
precisa congelar.

**Q1 — `prd-schema-per-tenant` (onda 7, C-21):**

1. Onde o schema é selecionado (aquisição de conexão, interceptor, início de transação) e
   como `SET LOCAL` convive com leituras hoje `SUPPORTS`.
2. Nome/formato do schema e se o schema de identidade global fica fora do schema do tenant.
3. Estratégia de migração: loop por schema, `defaultSchema` por execução, histórico por
   schema e o gate de drift (`SchemaAlignmentAllTenantsIT`/`SchemaDriftGateIT`).
4. Se haverá RLS como segunda camada; se sim, role não-owner + `FORCE ROW LEVEL SECURITY`.
5. Prova da invariante: onde `TenantAdminRootGrantTransactionIT` observa a conexão/schema.

**Q2 — `prd-license-server` (onda 7, C-22):**

1. Formato do arquivo (JWS compacto), algoritmo (`Ed25519`/`RS256`), `kid` e distribuição da
   chave pública.
2. Horizonte de `exp`, política de graça como claim e o estado ao expirar (somente-leitura,
   nunca perda de dado).
3. *High-water mark* de relógio: onde persiste, o que faz no retrocesso.
4. Revogação offline declarada como inexistente + limite de dano por `exp`.
5. Reconciliação do nome "license server" com o mecanismo de arquivo (fachada local ou
   renomeação da capacidade).

**Q3 — `prd-embalagem-on-premise` (onda 1, C-07):**

1. Formato do bundle (layout OCI por digest + jar + compose + script) e assinatura.
2. Orçamento dos 30 min por etapa e o que o script faz em cada falha (digest, healthcheck,
   Flyway, login).
3. Como o `OnPremSmokeIT` prova ausência de internet (e onde roda).
4. Se a app é imagem ou jar + JRE no host; se o PostgreSQL é container ou pacote; e se o
   compose on-prem é o atual estendido ou um arquivo novo.

## Limites deste documento

- **Não** cria ADR, `ADR-INDEX.md` ou `ADRs/**`; **não** altera `PRD.md`,
  `.doc/roadmap-produto.md`, `AGENTS.md` nem `.agents/**`.
- **Não** reabre o resultado de produto do PRD (§5, §6, §9); quando uma alternativa
  contradiz uma decisão travada (RLS × D1=b; banco físico × D1=b), isso está dito **na
  alternativa**, com o preço, em vez de ajustado no silêncio.
- **Não** mede tempo de instalação real: o "≤ 30 min" é meta do PRD, não medição deste
  repositório. Onde não há fonte externa, o texto diz "sem fonte externa — argumento do
  próprio repositório" e aponta o arquivo/comando.
