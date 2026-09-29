---
tags: [eng/backend, type/lesson, bugfix, flyway, multi-tenancy, acl]
layer: regras
scope: projetos
status: pending-brain-mcp-410
---

# Lição — `acl-seed-tenant-no-root` (P0 de produto) — brain_store PENDENTE (MCP 410)

> Tentativa em 2026-09-27: `brain_brain_store` / `brain_brain_search` → **HTTP 410** (Brain MCP
> indisponível). Mesma limitação já declarada em B8.3 (`harness/brain-pending-b83.md`).
> Reprocessar assim que o MCP voltar.

## Regra 1 — backfill de dado derivado não é convergência

Uma migration de backfill por tenant (`V20260910005`/`V20260910006` criando
`folders.code='ROOT'`) cobre **apenas as empresas que existiam quando ela rodou**. O Flyway aplica
em ordem de versão **entre todas as locations**, então um seed com versão **maior**
(`V20260911001__seed_demo_tenant.sql` → `atlas-demo`) fica **sem** o dado derivado, para sempre.

**Regra:** dado derivado por tenant (raiz física, ACL padrão, pasta de entrada) precisa de **duas**
migrações: a de backfill **e** uma de **convergência** posterior que varre o estado atual
(`NOT EXISTS` + `ON CONFLICT DO NOTHING` + snapshot do que faltava), com escopo por `company_id`
e falha fechada quando a convergência fica parcial. E o caminho de **criação em runtime** precisa
semear o mesmo dado, senão a convergência vira corrida perdida contra o próximo seed.

**Armadilha de grafo:** a migration de convergência sozinha **não fecha** o bug — ela só cobre as
classes de dado já gravado. Se o serviço de criação não semear, todo tenant novo nasce quebrado
**depois** de a migration ter rodado. Diagnóstico: `grep` do provimento e contar os *callers de
produção* (não a existência do método) — `ensureRoot()` existia com **zero** callers.

## Regra 2 — provimento transacional no serviço, não self-heal

Decisão taken: semear a raiz **na mesma transação da criação do tenant** (fail-closed: falha de
provimento ⇒ rollback ⇒ nada gravado), em vez de auto-curar no boot. Preserva a decisão de
**imutabilidade da raiz** (fail-closed `ROOT_REPAIR_REQUIRED` + reparo humano auditado) e elimina a
classe inteira. Onde a raiz é imutável por decisão de segurança, o conserto é
**provimento no caminho de criação + convergência de dado**, nunca *self-heal* em runtime.

## Regra 3 — invariante que exige sujeito não é garantível no instante da criação

Ao semear um dado cujo predicate de prontidão exige um **sujeito** (aqui: grant `MANAGE` para um
`company_user`/`organization_group` **ATIVO do mesmo tenant**), verificar se o sujeito existe no
momento do provimento. Se não existe, a invariante "pronto" é **inalcançável naquele instante** e
o grant pertence ao passo seguinte (onboarding do primeiro admin), não à criação. Declarar isso
explicitamente no bug/spec é melhor que inventar sujeito sintético (quebra invariantes existentes,
ex.: "exatamente 1 grant de pasta por tenant").

**Gate derivado:** toda invariante de dado que é garantida só por converged de migração **e** por
caminho de serviço precisa de um **gate em CI** que a observe no banco migrado (`company` sem
`folders.code='ROOT' ⇒ falha **nomeando a empresa**). Gate estático (comparar `@Column` com SQL) não
serve: invariante de dado exige banco de verdade.

## Procedimento que funcionou (repetir)

1. `grep` do provimento + contagem de *callers de produção* antes de propor qualquer coisa.
2. Extrair o SQL para um **dono único** (aqui `RootFolderWriter`) e fazer o seeder existente e o novo
   provimento usá-lo — nada de SQL duplicado nem de terceiro caminho de escrita.
3. Porta orientada ao consumidor no módulo **consumidor** (`company/api`), implementação no módulo que
   já possui a escrita (evita dependência de módulo nova).
4. TDD com **RED real**: reverter só o *comportamento* (comentar a chamada / tirar a migration do
   classpath), não a assinatura — compila, falha, e a falha é a do bug.
5. Comprovar o contrato de gate existente **verde** (`RootClosedIT`, `AclRolloutReadinessIT`,
   `DocumentRootMigrationIT`, `AclMigrationReversalIT`) — se exigisse afrouxar, **parar e reportar**.
6. Contagem **exata** de migrations em asserção é invariante: ao adicionar migration, atualizar o
   número **e** o comentário que o explica (a contagem foi o que deixou o bug passar despercebido).

---

# Rodada 2 — lições adicionais (brain_store PENDENTE, MCP 410)

> `brain_brain_store` / `brain_brain_search` continuam em **HTTP 410** em 2026-09-27 (rodada 2).
> Não houve retry em loop. Conteúdo abaixo para reprocessamento.

## Regra 4 — "a IT passa" não é "a produção tem o passo"

A IT `TC-05` da rodada 1 passava porque chamava `rootGrantSeeder.seedRoot(...)` **à mão**. O
sintoma (503 `noValidManage`) sobrevivia na produção, com a suíte verde. **Sinalizar de teste
manual em caminho que deveria ser automático é o mesmo bug que se manifesta como "cobertura".**
Teste que precisa de conserto manual para passar está descrevendo o conserto, não o comportamento.

Derivada (checklist de review para qualquer caso " Drive/módulo X responde 503"):
1. O caminho exercitado pela IT é o **caminho de produto** (HTTP real quando existe endpoint)?
2. Algum passo da IT é uma **chamada de baixo nível que a produção não faz**? → o passo vira bug.
3. Existe **grep de callers de produção** para o provimento, não só a existência do método?

## Regra 5 — evento de domínio para fechar dado derivado que pertence a outro módulo

Quando o passo N+1 (aqui: onboarding do primeiro `COMPANY_ADMIN`) precisa escrever dado que pertence
a outro módulo (aqui: ACL da raiz), o contrato é **evento de domínio**, não chamada direta:

- produtor (`identity`) anuncia o fato, **sem** saber nada de ACL;
- consumidor (`access-control`) executa a escrita, com o dono único do SQL (`RootFolderWriter`);
- **síncrono** quando o sintoma é "503 para sempre" (janela de 503 seria criada por publicação
  assíncrona); falha do consumidor **repropaga** (fail-closed) e a transação do produtor reverte;
- idempotência por `processed_event(consumer, idempotency_key)` na **mesma** transação do efeito;
- `idempotencyKey` determinístico por **entidade** (`{companyUserId}:tenant-admin:v1`), não por
  evento — redelegação vira no-op, não grant duplicado.

Sinais de que a escolha foi certa: nenhum módulo novo, nenhum SQL duplicado, nenhuma linha de
`node_grant` escrita pelo produtor, e o sintoma original fechado por uma IT que **não** toca o
provedor de baixo nível.

## Regra 6 — gate que trunca no setup não cobre o estado que ele afirma cobrir

Um gate com `resetDatabase()` no `@BeforeEach` só observa **o estado pós-procedimento** do teste,
nunca o estado **pós-migration** de um banco recém-criado. Se o bug nasceu no seed de migration, o
gate não pode vê-lo, e o javadoc que diz "cobre o seed" é uma **afirmação falsa** — que sobrevive
muito mais tempo que o bug. Correção padrão: (a) o caso que executa o **script real** do seed
(replay) e depois a convergência, afirmando a **query do gate** vazia; (b) javadoc e doc de
arquitetura reescritos com *o que cobre* e *o que não cobre*; (c) a query do gate duplicada de
propósito no outro IT — constante compartilhada esconderia drift entre gate e invariants.

## Regra 7 — assert de "existe **algum**" não prova o contrato que o comentário promete

`NOT EXISTS (… level = 4 …)` para qualquer sujeito provava "a raiz tem um grant", enquanto o
comentário prometia "todo administrador ativo tem MANAGE". Check de falha fechada tem de ser
derivado do **mesmo conjunto** que o dado gravado usa (por admin ativo, `subject_user_id = cu.id`).
O teste que trava isso monta o cenário exato que o check fraco aceitaria (grant para **outro**
sujeito) — e, para poder montar, exige rodar o *prefixo real* da migration e o bloco `DO` na
**mesma transação** (a migration se delimita por `TEMP TABLE … ON COMMIT DROP`).

## Regra 8 — drive-by em batch de bug: decidir com evidência, não com audácia

Achado de review ("isso não pertence ao P0") tem duas saídas: reverter ou **separar com
documentação + teste próprio**. Antes de reverter, checar se o comportamento corrigido é
**necessário** (aqui: `company.status NOT NULL` + PATCH sem `status` na UI ⇒ reverter
reintroduziria violação de constraint). A resposta certa foi manter + dividir o teste que misturava
as duas mudanças (+1 teste) + declarar que não pertence ao bug. Reverter "por escopo" sem verificar
a necessidade teria trocado um P0 de produto por um 500 na tela de Companhias.

---

# Rodada 3 — lições adicionais (brain_store PENDENTE, MCP 410)

> `brain_brain_store` / `brain_brain_search` continuam em **HTTP 410** em 2026-09-27 (rodada 3).
> Não houve retry em loop. Conteúdo abaixo para reprocessamento.

## Regra 9 — invariante de estado ≠ invariante de ponto de entrada

Rodada 2 fechou a invariante "admin ativo ⇒ raiz utilizável" **para os pontos de entrada que
implementou** e registrou o resto como pendência. O nome da regra de negócio é sobre o **estado
resultante**, não sobre o método: ela não tem *procedimento*. Quatro
operações distintas deixavam a mesma membership `COMPANY_ADMIN` + `ACTIVE`, e só duas anunciavam.

Checklist ao anunciar um evento/invariant-fixer:

1. Listar **todos** os caminhos que alcançam o estado (não só os que a implementação anterior
   tocou): grep por cada transição (criação, ativação, promoção, reativação).
2. Para cada caminho, perguntar: *o estado final muda?* → o consumidor tem de ser chamado.
3. Só então escolher o helper. **Um** helper com o predicado **completo** dentro dele
   (`ACTIVE` + papel), não N call-sites com N predicados. O custo de um quinto produtor que esqueça
   o evento é o mesmo P0; o custo de achar o quarto foi o que a rodada 2 pagou.
4. O predicado do consumidor deve ser sobre o estado, e a **união** (antes ∪ depois) quando a
   operação reescreve roles — assim "já era" e "rebaixar" caem em no-op pela idempotência em vez de
   exigirem predicados diferentes.

O predicado completo dentro do helper também é o que torna o **negativo** barato: `TC-13`/`TC-10`
existem para provar que "não-admin" e "não-ATIVO" não vazam grant, e isso é consequência direta de
onde o predicado mora, não de uma condition duplicada no call-site.

## Regra 10 — consumidor síncrono com efeito em dado derivado: `MANDATORY`, nunca `REQUIRED`

`@Transactional(REQUIRED)` num listener que grava `processed_event` **e** o efeito é uma janela
split-brain esperando o próximo commit: se o publicador estiver fora de transação, o REQUIRED
**abre** uma, commita a marca e o efeito, e a membership do produtor não existe — a marca diz
"processado" para uma entidade que nunca foi criada, então uma entrega correta posterior é pulada e
o Drive fica 503 **para sempre**.

- `Propagation.MANDATORY` no consumidor: a precondição é a **transação do produtor**, e o Spring
  falha alto e cedo se ela não existir.
- Registrar a precondição no **javadoc do consumidor**, não em comentário de uso.
- Provar com IT: publicar o evento fora de transação ⇒ exceção na cadeia de causas e **zero**
  `processed_event` gravado.
- O RED desse teste é instrutivo: com `REQUIRED` o listener **chega a tentar o efeito** (o
  `DomainException` vinha do seeder, não da ausência de transação). Se o RED do "deveria falhar"
  vem de um erro de domínio qualquer, o teste não está provando a precondição.

Regra geral: em consumidor síncrono cujo efeito é dado derivado do evento, o `REQUIRED` é
bug latente e o `MANDATORY` é a única escolha defensável — porque o próximo call-site é escrito por
outra pessoa e ninguém vai ler o javadoc.

## Regra 11 — "sintoma estritamente menor" é uma afirmação que precisa de prova

Rodada 2 classificou a promoção por `update` como "estritamente menor que o P0" porque o tenant já
temia um admin ativo. Falso: a promoção **por `update`** alcançável por `PUT
/internal/company-users/{id}` deixava o tenant inteiro em `noValidManage` (503) — mesma gravidade,
um passo a mais, e `update` ainda apaga os roles anteriores, o que faz da promoção uma
revogação+concessão. A classificação de severidade não é óbvia: quando o caminho tem
endpoint HTTP público e o sintoma é o mesmo 503 permanente, o tamanho é o **número de passos**,
não a gravidade.

Derivada: ao registrar pendência como "menor", escrever a **cadeia HTTP** que a reproduz. Se ela exigir
um passo que o produto não oferece, ela não é menor — é igual.

## Regra 12 — evento malformado que sai em silêncio é bug de observabilidade

`return` sem log num listener cujo payload pode ser malformado transforma erro de produtor em
silêncio. Um `log.warn` de uma linha com `action=malformed-event` + `eventId` (id, sem PII) custa
uma linha e é a diferença entre "ninguém chamou" e "chamaram com payload incompleto".

## Regra 13 — predicado duplicado que implica o anterior

Check de falha fechada na migration tinha o predicado de "administrador ativo do tenant" **duas
vezes** (`EXISTS` externo + o mesmo conjunto como `EXISTS` interno com `NOT EXISTS`). O segundo
implica o primeiro → o externo é redundante e é ruído que a próxima pessoa vai tentar "otimizar".
Colapsar e **deixar o porquê no comentário** ("o segundo implica o primeiro") é mais barato que
descobrir de novo.

Lateral (round 2, mas reinforced aqui): os marcadores de recorte (`DO $converge$` … `$converge$;`)
são contrato com os ITs que extraem o SQL real do arquivo. Editar o corpo é livre; **remover ou
renomear os marcadores quebra o IT silenciosamente**.
