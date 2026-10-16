# RESEARCH — prd-habilitacao-acl-l1

> Insumo do PRD/ADR. ≥2 alternativas com fonte, trade-off e recomendação.
> Fonte = URL `http(s)`; sem fonte, a alternativa não conta.
>
> **Estatuto deste documento**: aqui mora **recomendação**, não decisão. A decisão
> (mecânica congelada, dependências, interface) é do **ADR**, que vem depois. Este
> RESEARCH responde **Q-01, Q-02 e Q-03** do PRD §14 e entrega ao ADR o custo de cada
> caminho.
>
> **Escopo de leitura**: o resultado de produto já está fixado pelo PRD (§2, §6):
> com a configuração **padrão**, sem override, `COMPANY_MEMBER` ativo cria pasta e
> sobe documento (hoje 403). O que é aberto é **a mecânica**. Nenhuma alternativa
> abaixo reabre o resultado.

## Fatos verificados nesta pesquisa (e divergências contra o briefing)

Conferidos por leitura direta do repositório em 2026-10-16:

| # | Fato | Onde | Confere? |
|---|---|---|---|
| 1 | `PermissionCatalog` é matriz hardcoded `Map<String, Set<String>>` construída por `buildCatalog(boolean stageB)` | `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:27,84` | ✅ |
| 2 | Default do parâmetro é `A` | `backend/bootstrap/src/main/resources/application.properties:26` → `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:A}` | ✅ |
| 3 | Leitura injeta `@Value("${atlas.acl.l1.stage:A}")`; só o literal `B` (após `trim().toUpperCase()`) liga o estágio B — **qualquer outro valor, inclusive inválido, cai em A** | `PermissionCatalog.java:30-33` | ✅ |
| 4 | Exatamente **três** entradas dependem do estágio, via `withMember(...)`: `FOLDER_WRITE`, `FOLDER_MOVE`, `DOCUMENT_WRITE` | `PermissionCatalog.java:118,119,122` | ✅ |
| 5 | Códigos de leitura concedidos a `COMPANY_MEMBER`: `COMPANY_READ`, `USER_READ`, `GROUP_READ`, `FOLDER_READ`, `DOCUMENT_READ`, `TYPE_READ` (6) | `PermissionCatalog.java:21-22,87` | ✅ |
| 6 | O teste do fail-closed e o `@DisplayName` citado como `L1EnforcementIT:240` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java:240-247` | ✅ (linha 240 = `@DisplayName`, 241 = método) |

**Divergências contra o briefing (2):**

- **D-1 — o catálogo tem 27 códigos, não 28.** `grep -o 'catalog.put("[A-Z_]*"' … | sort -u | wc -l` = **27**. O briefing — e o PRD §3, linha 25 — dizem 28. Não alterei o PRD (não é meu escopo); o ADR herda o número correto.
- **D-2 — ITs que forçam stage B são 2, não 3.** Só `RootMemberFolderCreationIT.java:29` e `AclMemberRootPersonalSecMatrixIT.java:44` têm `@TestPropertySource(properties = "atlas.acl.l1.stage=B")`. `RootFolderQuotaRateLimitIT` **não tem** esse override: o javadoc dele (linhas 19-24) diz o contrário — ele usa o fixture **admin** justamente **porque** o default é A, e declara que o guard de quota é ortogonal ao estágio. Consequência prática: a virada do default **não muda esse IT**.

**Duas observações de implementação relevantes para o ADR (nenhuma exige mudança):**

- **O-1 — a constante `STAGE_B_MEMBER_WRITE` (`PermissionCatalog.java:24-25`) não é usada por ninguém.** Nenhuma referência em `backend/*/*/src`. O catálogo escreve os três ternários explicitamente. É código morto; a virada não depende dele.
- **O-2 — o estágio vivo não é observável.** `PermissionCatalog.stage()` (`:35`) não é consumido em lugar nenhum, `management.endpoints.web.exposure.include=health` (`application.properties:28`) e o grupo de readiness inclui `readinessState,aclReadiness`, onde `aclReadiness` deriva de **outro** parâmetro (`atlas.acl.enforcement.enabled`, `AclReadinessHealthIndicator.java:11`). Ou seja: depois da virada, um operador **não consegue** perguntar ao processo em execução qual estágio está ligado sem olhar o ambiente do deploy.

## Alternativas avaliadas

### Alternativa A — virar o **default** para `B`, mantendo `ATLAS_ACL_L1_STAGE` como rollback

Trocar o default de `atlas.acl.l1.stage` de `A` para `B` em `application.properties:26`; o override por variável de ambiente permanece. Zero alteração em Java: o catálogo **já** implementa os dois estágios, e o fallback de valor inválido continua caindo em A (fato 3), isto é, no lado restritivo.

- **Fonte**: https://docs.spring.io/spring-boot/reference/features/external-config.html — a ordem de `PropertySource` do Spring Boot coloca **variáveis de ambiente** acima do `application.properties` empacotado no jar, e o mesmo artefato passa a valer por ambiente sem recompilar; o documento ainda aponta os endpoints `env`/`configprops` como a forma de descobrir de **onde** veio um valor (útil dado o achado O-2).
- **Fonte**: https://12factor.net/config — "env vars are easy to change between deploys without changing any code" e são "granular controls, each fully orthogonal to other env vars". Sustenta exatamente a forma adotada aqui: default no artefato + override de deploy.
- **Fonte**: https://owasp.org/www-community/Fail_securely — o mecanismo de segurança deve, em caso de falha, seguir o caminho de **negar** ("security methods like `isAuthorized()` … should all return false if there is an exception"). Sustenta que a virada **não** pode tocar o caminho de código desconhecido (RF-04), que segue 403.
- **Trade-off**: **ganha** — o produto passa a valer o que o catálogo já implementa e que **já tem IT provando** sob override (2 ITs, fato D-2); rollback é operação de ambiente, não release; nenhum código de produção muda, então o diff é de 1 linha de configuração + testes. **perde** — o default do L1 deixa de ser "membro só lê"; a exposição cresce de uma vez, para todos os tenants, sem gradualismo (não há como reverter *um* tenant); e a observabilidade do estágio vivo é fraca (O-2), então "qual estágio está rodando?" só se responde pelo ambiente do deploy. Some-se o custo de reverter **depois**: a OWASP Cheat Sheet registra que "it is easier to grant users additional permissions rather than to take away some they previously enjoyed" — entregar escrita como padrão de produto e retirá-la no futuro é mudança de produto quebradeira, não rollback.
- **Recomendação**: **aceita** — é a única alternativa que entrega o RF-01 na **configuração padrão** (PRD §2) sem introduzir artefato de configuração novo nem caminho de leitura novo em runtime, e o rollback que ela oferece é o já prometido pelo PRD §5/RF-07.

### Alternativa B — manter o default `A` e **conceder** os três códigos por configuração (virada como dado)

Manter `A` e ligar a escrita do membro por configuração de ambiente/tenant, sem tocar o default do código.

- **Fonte**: https://martinfowler.com/articles/feature-toggles.html — a categoria *Permissioning Toggle* é inerentemente dinâmica e por requisição/assunto; o artigo descreve *Parameterized Toggle Configuration* (arg/env), *Overriding configuration* (default + override específico de ambiente) e **per-request overrides**. Ele também nomeia o preço: overrides por requisição "will increase the complexity — and attack surface — of your feature toggling system", e `Prefer static configuration` recomenda manter a configuração no controle de versão quando a natureza do flag permite.
- **Fonte**: https://openfeature.dev/specification/sections/evaluation-context — o padrão da indústria para "ligar para um assunto e não para outro" é o *evaluation context* (campo de targeting key + campos customizados, com precedência e merge definidos). Sustenta que **existe** mecânica estabelecida para alvo por tenant; e sustenta também que ela é um subsistema (contexto, merge, propagação), não um `if`.
- **Trade-off**: **ganha** — granularidade: dá para ligar por tenant/ambiente e ensaiar antes de generalizar; rollback mais fino que o de A. **perde** — não entrega o PRD sozinha: com o default ainda `A`, a instalação padrão continua 403 a menos que **algum** artefato de configuração conceda a escrita — isto é, B é **complemento** de A (a granularidade do rollback), não substituto do default; e custa um artefato de configuração novo + um caminho de leitura a mais em runtime (o exato tipo de complexidade que Fowler manda segurar) para um resultado de produto que o PRD quer no default. Além disso, hoje **não existe** onde gravar "papel × código por tenant": o catálogo é hardcoded (fato 1) — implementar B de verdade já é encostar em C-19.
- **Recomendação**: **descartada** como mecânica **desta** virada; **registrada** como o caminho de granularidade por tenant quando C-19 (onda 6) existir. O ADR deve dizer isso explicitamente em vez de deixar a granularidade implicada.

### Alternativa C — manter `A` em definitivo e **remover** os códigos de escrita do catálogo

Tratar escrita de membro como nunca permitida: apagar `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE` do lado do membro e consolidar o comportamento atual como regra permanente.

- **Fonte**: https://web.mit.edu/Saltzer/www/publications/protection/Basic.html — princípio **Fail-safe defaults**: "Base access decisions on permission rather than exclusion". Sustenta a pureza do argumento *deny by default* que C invoca.
- **Fonte**: https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html — seções **Enforce Least Privileges** ("assigning users only the minimum privileges necessary to complete their job") e **Deny by Default** (verificadas no texto da página). Sustentam o mesmo eixo.
- **Trade-off**: **ganha** — superfície mínima e permanente; nenhum trabalho de virada; o fail-closed fica intacto por construção. **perde** — contradiz o PRD §2/§6/§10 (o objetivo declarado é 2xx onde hoje é 403) e, na prática, transforma o ECM em produto *read-only* para o usuário comum: não é "mais seguro", é "inerte para o caso de uso mais básico" (PRD §1). Custa também código e teste já provados: os 2 ITs que exercitam o membro escritor sob stage B deixariam de ter caminho de produção, e o helper `withMember` viraria resíduo.
- **Recomendação**: **descartada** — não por insegurança, mas por contradizer o resultado de produto aprovado. O PRD merece o preço declarado: adotar C significa **remover** a capacidade de membro escrever e reescrever/adicionar testes que hoje já são verdes.

### Alternativa D — mover a decisão para **dado** (catálogo de papéis/permissões persistido), tornando o estágio obsoleto

Persistir papel→código (e talvez código→sujeito, por tenant) em tabela, deixando `atlas.acl.l1.stage` sem função.

- **Fonte**: https://nvlpubs.nist.gov/nistpubs/specialpublications/nist.sp.800-162.pdf — NIST SP 800-162, *Guide to Attribute Based Access Control (ABAC) Definition and Considerations* (título e autoria conferidos no próprio PDF). Sustenta a forma geral: decisão de acesso derivada de política/atributo, não de uma matriz fixa no binário.
- **Fonte**: https://openfga.dev/docs/concepts — modelo de autorização + *relationship tuples* **armazenados como dado** e consultados a cada check; e o *type bound public access* (`<type>:*` = "everyone") que é o mesmo desenho do `EVERYONE` do `ROOT_BASELINE` do Atlas (ADR-024), só que parametrizado por dado.
- **Trade-off**: **ganha** — mata o estágio como flag de código; habilita política por tenant, auditoria da própria política e evolução sem release; é a direção estrutural de C-19. **perde** — é **escopo de onda 6 puxado para a onda 0**: exige modelar e migrar 27 códigos para dados, um caminho de leitura novo em runtime, cache, e — ponto sensível — **autorizar quem escreve o dado**: uma política gravável vira superfície de escalação de privilégio, e a OWASP exige que a permissão seja validada em **toda** requisição. Nada disso é necessário para o resultado de produto desta onda.
- **Recomendação**: **descartada** como mecânica desta virada; **reconhecida** como o destino estrutural que C-19 deve perseguir. O PRD §7 já exclui RBAC customizado por tenant desta capacidade, e esta pesquisa não tem base para puxar essa onda sem mandato do roadmap.

## Q-01 — Qual é a mecânica da virada?

**Recomendação: Alternativa A — virar o default de `atlas.acl.l1.stage` para `B` em `application.properties:26`, mantendo `ATLAS_ACL_L1_STAGE` como override de rollback.** A mecânica é a mais barata das quatro: **nenhum arquivo Java de produção muda** (o catálogo já contém os dois estágios, fato 4), e o valor inválido continua caindo no lado restritivo `A` (fato 3) — propriedade que a fonte *fail-safe defaults* sustenta por princípio.

Consequências declaradas:

- O comportamento de **todos** os tenants muda no próximo start do processo com a configuração padrão; não há gradualismo nem canário. Quem precisar de override fica com o caminho de ambiente (Alternativa B) — que é exatamente o que esta onda **não** implementa.
- `PermissionCatalog`, `PermissionEvaluator`, `NodePermissionResolver` e o schema ficam **intactos**: sem migração, sem enum novo, sem código novo.
- O estágio vivo continua **não observável** pelo processo (O-2). O ADR deve decidir se isso é aceito ou se a virada paga o custo de tornar o estágio legível — este RESEARCH **não** recomenda mexer nisso nesta onda, porque o PRD §7 exclui escopo novo, mas registra o furo.
- `STAGE_B_MEMBER_WRITE` (O-1) permanece código morto; limpá-lo é higiene opcional do ADR, não requisito.

## Q-02 — O que acontece com `L1EnforcementIT:240`?

**Recomendação: reescrever, não remover.** O caso `whenMemberFolderWriteStageA_then403` (`L1EnforcementIT.java:240-247`) documenta o comportamento **transitório** de stage A; ele é a prova do *antes*. A virada torna a expectativa 403 **falsa sob o default**, e o PRD RF-05 já manda o IT mudar de expectativa.

- **Fonte**: https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html — *Create Unit and Integration Test Cases for Authorization Logic* (verificado no texto). Sustenta manter cobertura explícita de autorização em vez de apagar o caso.
- **Fonte**: https://martinfowler.com/articles/feature-toggles.html — com um toggle em jogo é preciso testar **os dois** caminhos ("we must perform test our artifact in both states"), e o próprio artigo observa que a configuração legada deve valer com o flag *off*. Sustenta a forma: **positivo no default B + negativo em `A`**, em vez de só inverter o sinal.

Consequências declaradas:

- O `@DisplayName` e o corpo passam a exigir o caminho de membro escritor **sob o default** (2xx), e um caso complementar — com `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` — preserva a prova do 403 no estágio restritivo. A cobertura do fail-closed (`L1_UNKNOWN_PROBE_CODE`, o `ProbeController` declarado no mesmo IT) **não** é tocada: código desconhecido segue 403 em ambos os estágios.
- O *sweep* do mesmo IT (todo `/internal/**` com `@HasPermission` ou em allowlist) permanece: ele não mede o estágio.
- Nada é **removido** e nenhum gate fica verde por omissão. Note que a remoção pura (apagar o caso) deixaria o repositório sem nenhum teste afirmando o comportamento do estágio A — o que seria perder a única prova de que o rollback (Q-03) funciona.

## Q-03 — Como fica o rollback por tenant, se ele existir?

**Recomendação: nesta onda o rollback é por ambiente/processo (`ATLAS_ACL_L1_STAGE=A`) e é suficiente como contrato de operação; rollback por tenant fica declaradamente adiado para C-19.** É o que o PRD §5/RF-07 já promete, e é o que a Alternativa A entrega literalmente.

- **Fonte**: https://docs.spring.io/spring-boot/reference/features/external-config.html — variáveis de ambiente são um `PropertySource` de precedência **superior** ao `application.properties` embarcado; logo o mesmo jar, com o mesmo código, roda em `B` ou `A` conforme o ambiente do deploy.
- **Fonte**: https://12factor.net/config — env vars como controles "independently managed for each deploy"; o rollback é por **deploy**, não por inquilino.
- **Fonte**: https://martinfowler.com/articles/feature-toggles.html — o propósito do *Ops Toggle* é reagir rápido sem release; o artigo adverte que esse tipo de configuração exige *re-deploy* **ou, no mínimo, restart do processo** ("re-deploy or at the very least a process restart").

Consequências declaradas — e a precisão que evita prometer demais:

- **"Sem deploy de código" é verdadeiro. "Sem restart" NÃO é.** A frase do PRD ("sem deploy") está correta; quem operar deve saber que a mudança vale a partir do próximo start, porque o `PermissionCatalog` resolve o estágio no construtor (fato 3), uma vez por contexto.
- O rollback é **tudo-ou-nada por processo**: um tenant isolado **não** pode voltar a `A` enquanto os demais ficam em `B`. Granularidade por tenant exigiria a Alternativa B (artefato de configuração + leitura em runtime) ou a D (política em dado) — **ambas adiadas**, com custo declarado acima.
- Se o ADR quiser fechar o furo de O-2 junto com o rollback, o candidato natural seria expor o estágio resolvido (ex.: indicador de saúde/informação) — mas isso é escopo novo, não exigido pelo PRD, e esta pesquisa o registra como **opção do ADR**, não como recomendação.

## O que a virada **não** entrega — declarado, não implicado

1. **L1 e L2 não se substituem.** L1 é papel→código (a matriz `PermissionCatalog`); L2 é a decisão **por nó** (`NodePermissionResolver`). A virada concede ao membro `FOLDER_WRITE`, `FOLDER_MOVE` e `DOCUMENT_WRITE` **no L1** e nada mais: em nó sem grant no L2, a resposta continua sendo negação. "Membro cria pasta e sobe documento" vale **onde o L2 permite** — na raiz, porque lá incide o baseline.
2. **Nenhum `MANAGE`.** A matriz não tem código de `MANAGE` para membro; os três códigos liberados são de escrita, e o restante (`FOLDER_DELETE`, `DOCUMENT_DELETE`, `DOCUMENT_PUBLISH`, `DOCUMENT_VERSION_RESTORE`, `GROUP_*`, `USER_*`, `COMPANY_WRITE`, `TYPE_*`) segue admin-only. Precisão adicional: o **criador de uma pasta recebe `MANAGE` no nó que criou** (`RootMemberFolderCreationIT` afirma `node_grant.level = 4` na pasta criada) — isso é comportamento de **posse no L2**, pré-existente à virada, **node-local** e não propagável; a virada **não** concede esse nível e não o estende a outros nós.
3. **O baseline da raiz é node-local.** `ROOT_BASELINE` = `EVERYONE` **WRITE** (nível 2) **só** na raiz, **nunca** propaga ao conteúdo, e `MANAGE` segue exclusivo de admin (ADR-024). Logo a virada habilita o membro **na raiz**; em nós sem grant, o L2 continua negando. `EVERYONE` de cliente na raiz segue recusado.
4. **Fail-closed preservado.** Código de permissão **desconhecido** continua ⇒ **403** (`isKnownCode`/`PermissionEvaluator` intactos). A virada não afrouxa esse caminho — é a fronteira que a fonte *Fail Securely* exige que fique no lado da negação.
5. **Não cria grant nenhum.** Nenhum `node_grant` novo, nenhuma alteração de L2, nenhuma mudança de isolamento por tenant, nenhum código de permissão novo, nenhum schema, nenhuma migração, nenhuma tela.
6. **Não conflita com o outro flag.** `atlas.acl.enforcement.enabled` (default `true`, com `aclReadiness`) é parâmetro **ortogonal** e não é tocado por esta virada.
7. **Não transforma os ITs existentes em prova do default por si.** `RootMemberFolderCreationIT` hoje força `stage=B` (fato D-2); sob o RF-01 ele só é evidência do **default** se o `@TestPropertySource` sair. `RootFolderQuotaRateLimitIT` **não** muda (usa fixture admin, sem override de estágio).

## Desenho do `L1StageBRollbackIT` (RF-07 / PRD §5)

**Objetivo:** provar que a virada é **reversível pelo único parâmetro que ela mexeu** — sem deploy de código.

**Lugar e forma:** `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1StageBRollbackIT.java`, estendendo `AbstractIT`, com o **mesmo fixture do membro** dos ITs de acesso (`seedSecureAclFixture()` + `grantRootBaseline()` do `RootMemberFolderCreationIT`), e dois contextos aninhados:

- `@Nested DefaultStage` — **sem** override de `atlas.acl.l1.stage`. A mesma requisição de membro (`POST /internal/folders` com `parentId = null`) deve responder **201**, e o grant de `MANAGE` do criador no nó criado deve existir.
- `@Nested StageAOverride` — com `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`. A **mesma** requisição, com o **mesmo** fixture, deve responder **403**, no mesmo formato dos 403 do L1.

**O que ele deve afirmar (e por quê):**

1. **Delta = só a propriedade.** O arranjo L2 é idêntico nos dois contextos: a linha de `node_grant` do baseline da raiz (`resource_type='FOLDER'`, `resource_id = ROOT`, `subject_everyone = TRUE`, `level = 2`, `grant_origin = 'ROOT_BASELINE'`) é lida em ambos e conferida **igual**. Sem isso, o 403 poderia vir do L2 e o teste não provaria nada sobre o L1.
2. **A e B divergem exatamente nos três códigos.** No contexto A, o efetivo de códigos de escrita do membro é vazio; no contexto B, é `{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}`. Prova-se pelo comportamento observável (403 × 201) e, se o ADR quiser, por asserção direta sobre `PermissionCatalog.grantsRole(...)` nos dois contextos.
3. **A volta é operável.** O teste documenta que o valor chega por `${ATLAS_ACL_L1_STAGE:A}` — o mesmo artefato, duas variáveis de ambiente, dois comportamentos. É isto que sustenta a afirmação do PRD ("sem deploy"): nenhum byte do jar muda entre os dois casos.
4. **O que não muda com o rollback.** `MANAGE` segue 403 nos **dois** contextos (operação de gestão); código desconhecido segue 403 nos **dois**; o veto de área pessoal (dono-only) segue ativo nos **dois**. Sem essas três constantes, "voltar para A" poderia estar "voltando" coisa demais.

**Limites honestos do desenho (para o ADR não os deixar implícitos):**

- **Restart, não hot-swap.** Dois valores da propriedade ⇒ dois contextos Spring; o teste prova a **equivalência funcional do parâmetro**, não reconfiguração a quente. A mensagem operacional correta é *"sem deploy de código; vale no próximo start"* — nunca *"sem restart"* (ver Q-03 e a fonte de feature toggles).
- **O teste prova o rollback de um processo, não de um tenant.** A ausência de caminho por tenant é uma **lacuna declarada**, não coberta por este IT.

## Recomendação final

**Seguir a Alternativa A: o `stage B` passa a ser o default de produto**, com `ATLAS_ACL_L1_STAGE` preservado como o mecanismo de rollback operacional; alternativas B e D ficam **adiadas com data marcada** (onda 6 / C-19) e C fica descartada.

Por quê, citando as fontes:

1. É a forma definitiva de configuração recomendada pelas fontes de operação: a decisão vive no artefato, o ambiente a sobrepõe sem recompilar ([Spring Boot — externalized configuration](https://docs.spring.io/spring-boot/reference/features/external-config.html)), e variáveis de ambiente são o veículo previsto para "values that vary between deploys" ([The Twelve-Factor App — Config](https://12factor.net/config)).
2. O rollback que ela entrega é o da categoria certa: um controle do operador para reagir sem release ([Feature Toggles](https://martinfowler.com/articles/feature-toggles.html)), ao preço declarado de exigir restart e de ser tudo-ou-nada por processo.
3. Ela **não** enfraquece a fronteira de segurança: o caminho de falha continua no lado da negação ([OWASP — Fail Securely](https://owasp.org/www-community/Fail_securely)), valor de estágio inválido continua caindo no lado restritivo ([Fail-safe defaults](https://web.mit.edu/Saltzer/www/publications/protection/Basic.html)), e nenhum `MANAGE` é concedido.
4. B e D são **direção estrutural correta** — política por tenant é exatamente o que ABAC ([NIST SP 800-162](https://nvlpubs.nist.gov/nistpubs/specialpublications/nist.sp.800-162.pdf)) e modelos relacionais em dado ([OpenFGA — Concepts](https://openfga.dev/docs/concepts)) descrevem, e o mecanismo de targeting por contexto existe e é padronizado ([OpenFeature — Evaluation Context](https://openfeature.dev/specification/sections/evaluation-context)). Nenhuma das duas é necessária para o resultado desta onda, e ambas cobram um subsistema novo — o que a OWASP manda segurar no mínimo necessário ([Authorization Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html)).
5. C é recusada por contradizer o resultado de produto aprovado, não por insegurança.

**Esta é uma recomendação.** Congelar a mecânica (nome e valores aceitos da propriedade, semântica de valor inválido, texto do rollback, forma final de `L1EnforcementIT`, desenho final do `L1StageBRollbackIT` e o destino das alternativas B/D no índice de follow-ups) é trabalho do **ADR**, que depende deste RESEARCH e do `ADR-INDEX.md` — nenhum dos dois é produzido aqui.
