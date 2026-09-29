# ADR-023 — Dono cross-tenant em `folders`: FK composta, e a política de coerência de tenant

| Campo | Valor |
|---|---|
| **Status** | **Aceito** (decisão de arquitetura, fecha o 🟡-1 do `REVIEW-L0-022` §1.3) |
| **Data** | 2026-09-28 |
| **Escopo** | `document/dbupdate` · migration da coluna de dono (M-12) + optionally `identity/dbupdate` (constraint habilitadora em `company_user`) |
| **Decidido por** | arquiteto |
| **Não reabre** | D-B (predicado derivado, sem coluna `shareable`), `ON DELETE RESTRICT`, R-2/dívida 13 (`parent_id` cross-tenant), Q-8=(a)/RF-13 (`chk_root_parent` endurecido) e o restante da feature 022 |
| **Ref.** | `REVIEW-L0-022` §1.3 e 🟡-1 · SPEC-022 §0.4.1 (R-2), §8 item 13 (dívida 13), §6.2 (IT-49/IT-50), M-12, M-30, M-31 · PLAN-022 §2.1, §2.3, §2.4 |

---

## 1. O fato, e por que a FORE não o cobre

A migration `V20260928001__folder_personal_owner.sql` cria

- `folders.owner_company_user_id UUID REFERENCES company_user(id) ON DELETE RESTRICT`, e
- o índice único parcial `UNIQUE (company_id, owner_company_user_id) WHERE owner_company_user_id IS NOT NULL`.

Verificado em PostgreSQL real pelo reviewer: `INSERT INTO folders (company_id = B, owner_company_user_id = <membership da empresa A>)` é **aceito**. As duas peças do schema respondem a perguntas diferentes, e nenhuma delas é a pergunta certa:

- a **FORE simples** valida que a *linha* `company_user` existe — não que ela pertence à mesma `company_id` da pasta;
- o **índice parcial** é liderado por `company_id`, portanto serializa a unicidade *dentro* do tenant (INV-01) e, ao fazer isso, dá aparência de proteção onde não há proteção nenhuma: a linha cross-tenant é uma linha perfeitamente válida para o índice.

Isto é, o índice **não** é o que impede o furo e também não é o que devia impedir: ele é INV-01, e permanece como está.

## 2. Veredito

**Alternativa (a): FK composta.** A coluna de dono passa a ser referenciada pelo par
`(company_id, owner_company_user_id) → company_user(company_id, id)`, com `ON DELETE RESTRICT` e
`MATCH SIMPLE` (implícito). A FORE simples sai.

Não é (b) só gate de estado, não é (c) só backfill, e não é (d) nenhuma variante minha (trigger, coluna
`owner_company_id` redundante, `CHECK` com função). O motivo não é "a FORE composta é mais forte" — é
que a **classe de dano** do owner cross-tenant não é a mesma do `parent_id` cross-tenant, e por isso o
precedente R-2 não transfere. A seção 4 develope isso, porque é a questão de fundo que a pergunta fez.

## 3. Custo medido de cada alternativa

| # | Alternativa | Custo de schema | Custo de aplicação/rotina | Custo de dado | Custo de gate | Veredito |
|---|---|---|---|---|---|---|
| **(a)** | **FK composta** | **Uma constraint nova em `company_user` + troca da FORE em `folders`.** Ver §3.1: a constraint nova é **tautológica** e por isso tem custo effectively nulo de validação e zero risco de migração. | Nenhum. Nenhuma linha de Java, nenhum DTO, nenhum VO. O `FolderEntity` não muda (é a mesma coluna). | **Zero.** Nenhum backfill, nenhuma detecção prévia, nenhuma fase de fail-closed — a coluna nasce vazia e a validação da FORE happens sobre linhas que já não podem violar. | Reduz o gate (o item cross-tenant passa a ser impossível por construção; sobraria só a checagem de banco já violado, §6.3). | **Escolhida** |
| **(b)** | Só gate de estado, como R-2 | Zero | Zero no curto prazo | Zero | **Uma query nova em G-01**, mais a entrada na tabela de dívidas (14), mais IT no formato de gate | Rejeitada — ver §4 |
| **(c)** | Só backfill de runtime (o L3 sempre seta o dono do mesmo tenant) | Zero | Zero | Zero | Zero | **Rejeitada como defesa; irrelevante como decisão.** Ela não é uma proteção, é uma *descrição* do que o código faz hoje. Um invariante que depende de "o único caminho de escrita hoje está certo" não é invariante: o próximo script de convergência, o próximo seed, o próximo `restore` de dump, a próxima migration de backfill — todos escrevem a coluna sem passar pelo L3. O comentário da própria `V20260928001` já enumera essa classe de risco para o outro atributo ("seed novo, restore de dump, script de convergência"). Vale como **redução de probabilidade**, não como garantia. |
| **(d)** | Trigger / coluna redundante / `CHECK` com função | Trigger: invisible na revisão de schema, fora do alcance do G-05, exige DDL em runtime. Coluna `owner_company_id` redundante: **cria uma segunda fonte de verdade** — exatamente o que D-B eliminou ao recusar a coluna `shareable`. `CHECK` com função imutável: sem gain sobre (a). | — | — | — | Rejeitadas |

### 3.1 A constraint habilitadora em `company_user` — a medição que o reviewer não fez

(a) exige que `company_user(company_id, id)` seja referenciável como alvo composto, e hoje isso **não
existe**: a tabela tem PK em `id` e UNIQUE em `(company_id, user_id)`. A pergunta é se essa constraint
nova é cara. Não é, e a razão é estrutural:

> **`UNIQUE (company_id, id)` é tautológica.** `id` é a primary key, logo nenhuma linha legal de
> `company_user` pode violar a unicidade de `(company_id, id)`. A constraint é um **habilitador
> técnico**, não uma regra de negócio.

Consequências concretas, todas favoráveis:

- **Não rejeita nada que antes fosse aceito.** Não cria superfície nova de rejeição em `company_user`.
- **Não exige backfill nem detecção prévia.** Toda linha já existente satisfaz a constraint por
  construção da PK. A migration **não** fica sujeita ao fail-closed sobre dado violador que a SPEC
  exige para M-31/IT-47 — porque lá a verificação era sobre *forma* de linha (`parent_id IS NULL` com
  `code` não-raiz), e aqui não há forma a verificar.
- **Custo de escrita:** um índice a mais numa tabela de baixo volume de escrita (membership é criada no
  invite, atualizada em mudança de `status`). O `company_user` tem hoje `idx_company_user_company_id`
  não-único e três outros índices; mais um é ruído.
- **Custo de lock:** `ADD CONSTRAINT ... UNIQUE` faz build de índice em `company_user` (tabela pequena,
  memberships = um por (tenant, usuário)) e toma `ACCESS EXCLUSIVE` na tabela por tempo curto. Em
  produção, a validação da FORE composta em `folders` exige uma varredura de `folders`; como a coluna
  é nova e integralmente `NULL`, a varredura é barata na prática, mas ela **existe** e segura
  `ACCESS EXCLUSIVE` na tabela durante a validação. `[A CONFIRMAR]` o tamanho real de `folders` no
  primeiro deploy em produção; se for grande o bastante para incomodar, a mitigação é o
  `ADD CONSTRAINT ... NOT VALID` seguido de `VALIDATE CONSTRAINT` (que toma só `SHARE UPDATE
  EXCLUSIVE`) — mas **não** recomendo `NOT VALID` como estado final, porque ele deixa a garantia mais
  fraca justamente para poder ser esquecida.

### 3.2 Efeito colateral de composição que precisa ser dito

`folders` passa a ter uma FORE que **cobre `company_id`**. Efeito colateral checado:

- `folders.company_id` é `NOT NULL` (V20260910005), então a FORE composta nunca fica com NULL no lado
  filho por esse campo;
- `MATCH SIMPLE` (implícito) faz a FORE ser **ignorada** sempre que `owner_company_user_id IS NULL` —
  que é exatamente o estado de toda pasta corporativa e da raiz. **As pastas corporativas e a raiz não
  passam a ser validadas por ela, e o seed de raiz continua funcionando.** Isto é uma condição necessária
  e precisa ser fixada por teste (§6.2), porque a alternativa (`MATCH FULL`) obrigaria `company_id` a ser
  NULL junto, o que é impossível e derrubaria toda a árvore corporativa;
- `ON DELETE RESTRICT` mantém a semântica já decidida: a FORE composta bloqueia a deleção física da
  membership dona exatamente como a simples bloqueava. **Nenhuma decisão reaberta.** E a FORE composta
  **não** acrescenta restrição alguma à deleção de `company` (uma FORE filho→pai só bloqueia a deleção
  do pai), o que elimina o risco de ciclo de cascade entre `folders` e `company_user`;
- **FORE simples sai.** Uma vez existindo a composta, a simples é redundante. Mantê-la criaria duas
  fontes para a mesma garantia e tornaria o `DROP` posterior (rollback) mais difícil de escrever de
  forma idempotente. Uma fonte, um nome.

### 3.3 Um custo que existe hoje e que a decisão **não** introduz (mas que precisa ser nomeado)

A FORE — simples hoje, composta depois — **não tem índice de suporte no lado pai**. A verificação de RI
dispara `SELECT ... FROM folders WHERE owner_company_user_id = $1` (ou pelo par, depois) para decidir
se pode deletar uma `company_user`; o único índice disponível é o **único parcial**, cujo predicado
(`owner_company_user_id IS NOT NULL`) a consulta de RI não implica, e que portanto tende a não ser
aproveitado — resultando em varredura sequencial de `folders` em cada tentativa de `DELETE FROM
company_user`. Isto é **pré-existente** e não nasce desta decisão. Como não existe caminho de runtime
que apague `company_user` (a remoção é `UPDATE` para `REMOVED`, e o `RESTRICT` existe justamente para
que a deleção física falhe alto), o custo é teórico e a recomendação é **não** adicionar índice
agora — KISS. `[A CONFIRMAR]` com um `EXPLAIN` da consulta de RI no Postgres real antes de decidir
contrariamente; se a varredura for confirmada e o `folders` for grande, aí sim um índice **não-parcial**
`idx_folders_company_owner` entra, e ele é semanticamente redundante em conteúdo com o parcial, mas não é
usabilidade por RI.

## 4. A questão de fundo: por que `parent_id` e `owner` **não** seguem o mesmo destino

O precedente R-2 (dívida 13) decidiu: pai cross-tenant é *representável*, *detectado por gate de estado*
(IT-49) e *não impedido em banco*, classificado não bloqueante. O reviewer sugeriu simetria. **Não há
simetria**, e a divergência está em três fundos, do mais forte ao mais fraco.

### 4.1 A classe de dano é diferente, e a diferença é de silêncio

O parecer que classificou R-2 como não bloqueante tem um argumento explícito, e o argumento é **o que
decide a questão**: *a projeção é escopada por `company_id` e a construção da cadeia filtra por empresa
do sujeito, de modo que o vetor quebra a promessa de unicidade estrutural e propaga `path`/`depth`
herdados de um pai alienígena — **não** um vazamento de dados entre empresas.*

Esse argumento **não se transfere** para o owner, porque no owner o par `company_id`/`owner` **não é
metadado de estrutura: é o sujeito de autorização**. E o modo de falha invertido é pior que o do pai:

- uma pasta com `owner_company_user_id IS NULL` ou com `owner` **de dentro** é a pasta corporativa
  comum: aparece na listagem da empresa, herda permissão, é alcançável pelo `MANAGE` do tenant. O
  receptor sempre a encontra.
- uma pasta com `owner` **de fora** é `owner IS NOT NULL`, logo — por D-B, que é decisão fechada — é
  **área pessoal**: não compartilha (INV-04), não herda (INV-17/INV-18), e tem um único `MANAGE` cujo
  sujeito é aquele `company_user` de outra empresa. Nenhum membro de B satisfaz a query de "minha área
  pessoal" (`company_id = B AND owner = <minha membership em B>`), nenhum deles tem o grant, e INV-02
  (inalcançável por não-dono) os impede de chegar lá por qualquer outro caminho. O nó é **invisível
  para o tenant que o contém**: um **nó morto**, criado, contido, não deletável pelo dono (a área
  pessoal não pode ser deletada pelo próprio dono, RF-04), e sem pai sinalizador — o pai alienígena se
  denuncia na árvore; o nó morto não se denuncia em lugar nenhum.

Ou seja: o pai cross-tenant produz **ruído estrutural detectável**; o owner cross-tenant produz
**silêncio**. Um gate de CI é a ferramenta certa para a primeira classe e a ferramenta errada para a
segunda — o gate roda *depois*, e não no caminho da escrita; a falha que precisa ser transformada em erro
é a que ninguém vê.

### 4.2 A garantia é **premissa** de seis invariantes, não mitigação de uma

Isto é o argumento estrutural, e é independente do precedente. Por D-B, `owner_company_user_id IS NOT
NULL` é o **discriminador** que carrega a semântica de quase toda a feature: RF-05 (pasta inicial),
INV-02 (inalcançável por não-dono), INV-04 (não compartilhável), INV-17/INV-18 (não muda de herança,
não é reparentada), o rótulo fixo de RF-05, e o veto de escrita de RF-12. INV-01 é escrita **com** o
par: `status = ACTIVE ⇒ existe exatamente uma pasta com owner = X **no mesmo `company_id`**`.

Ou seja: a coincidência de tenant do owner não é uma mitigação entre outras — é a **premissa** da qual
seis invariantes derivam o seu "só o dono". Uma premissa que sustenta seis invariantes **não pode** ser
sustentada por um detector que roda no CI. A diferença de hierarquia é a razão pela qual a dívida 13
pôde ser registrada como "não bloqueante" e esta não pode.

### 4.3 O alcance de escrita é diferente: há caminho de runtime que escreve o par a partir de duas fontes

R-2 pôde dizer "não há caminho de runtime" porque `folders.parent_id` só é escrito por `move`, e o
alvo é resolvido no escopo da empresa do nó. Para o owner, o caminho de escrita **não é** intra-contexto:

- o backfill de L2 (M-14) é intra-`company_user` e seguro por construção;
- o caminho de runtime de L3 (M-11/M-15/M-16) é um **consumidor síncrono cross-context**, disparado por
  evento de `identity`, que precisa gravar `company_id` **e** `owner_company_user_id` na linha de
  `folders` — e o `company_id` pode vir do payload do evento **ou** do contexto de tenant do request
  (`CompanyContext`, padrão já estabelecido no projeto). Divergência entre as duas fontes é uma classe
  de bug **já vivida neste projeto** (o incidente `acl-seed-tenant-no-root`, e a família de
  mismatches de tenant que originou a convergência de `V20260927001`);
- e o `PLAN.md` **não declara** se o evento de membership `ACTIVE` carrega `companyId` no payload
  (comparem-se com `TenantAdminAssigned(companyId, companyUserId, by)`, que carrega). `[A CONFIRMAR]`
  — **recomendação ao dev, fora do escopo deste ADR**: o evento **deve** carregar `companyId`, e o
  `company_id` da pasta **deve** ser derivado do mesmo par, nunca do ThreadLocal.

Com (a), qualquer um desses desvios passa a falar **alto e imediatamente**, na transação, com 23503.
Com (b), passa a ser um nó morto e um gate vermelho que ninguém está olhando naquele momento.

### 4.4 "Vale a inconsistência?" — a resposta, e o enquadramento que registro

O.schema **não** fica inconsistente por acidente: ele fica com **uma exceção nomeada, e passa a ter
menos exceções do que tinha**. Antes desta decisão havia duas políticas sem regra ("pai: gate; dono:
nada"). Depois há uma regra com uma exceção ("coincidência de tenant: FORE composta; `parent_id`:
exceção nomeada, dívida 13").

E há um argumento decisivo contra "tudo gate", que é interno à própria feature: **RF-13/Q-8=(a) já
decidiu, e está fechado, que `parent_id IS NULL ⇔ code = 'ROOT'` é CHECK em banco**, com o gate G-01
declarado explicitamente como *redundante como mitigação* e útil como *detecção nomeada* (dívida 12).
Ou seja: a feature **já** escolheu "constraint + gate" para a forma do `parent_id`; a coincidência de
tenant do pai é a **única** exceção, por R-2. "Tudo gate" para o owner contradiria uma decisão fechada
dentro da própria feature 022 — e eu não posso reabrir RF-13. A inconsistência que estou aceitando é,
portanto, a **única** que já existia, e ela é justificável; a que eu recusaria é criar uma segunda.

E "tudo constraint" (isto é, corrigir também o `parent_id` agora) fica **fora do escopo desta
entrega**: R-2 tem análise de dano escrita e eu não tenho evidência nova para derrubá-la. Registro,
porém, que o **habilitador parapagá-la depois é igualmente tautológico** — `UNIQUE (company_id, id)` em
`folders` —, ou seja: a dívida 13 é gate **por escolha e por análise de dano**, **não por custo**.
Essa distinção é a coisa mais honesta que este ADR registra, e ela deve constar quando a dívida for
reativada.

**Regra que fica adotada para o resto do monólito (T-1):** quando a referência entre duas linhas carrega
**identidade/autorização** — "quem é o sujeito" —, a coincidência de `company_id` é imposta por **FORE
composta**, e a constraint habilitadora em `company_user`/`folders` é uma constraint tautológica cujo
custo é desprezível. Quando a referência carrega **estrutura** — a forma da árvore —, a coincidência
pode ser imposta por gate **desde que** a análise de dano nomeie (i) a classe de dano, (ii) a ausência
de caminho de runtime que produza o valor, e (iii) o registro como dívida com query de detecção. Gate
sem as três condições não é defesa, é constatação.

## 5. O que a migration faz

**Decisão de destino: `V20260928001` é editada no lugar.** A seção 5.2 justifica; a 5.1 diz o que muda.

### 5.1 Forma pretendida (especificação; **não** é a migration — quem escreve é o dev)

`V20260928001__folder_personal_owner.sql`, mantida aditiva e idempotente, passa a conter quatro passos,
**nesta ordem**, e nada além deles:

1. `ALTER TABLE company_user ADD CONSTRAINT uq_company_user_company_id_id UNIQUE (company_id, id)`,
   **idempotente** — `ADD CONSTRAINT` não aceita `IF NOT EXISTS`, logo a idempotência se faz com bloco
   `DO $$ … IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'company_user'::regclass AND
   conname = 'uq_company_user_company_id_id') THEN … END $$;`, no padrão que o próprio repositório já
   usa. Alternativa aceitável: `CREATE UNIQUE INDEX IF NOT EXISTS uq_company_user_company_id_id ON
   company_user (company_id, id)` — o RI do PostgreSQL aceita índice único não-parcial como alvo de
   FORE; `[A CONFIRMAR]` a preferência entre constraint nomeada (forma documentada) e índice (forma
   idempotente trivial), com a **recomendação** de constraint nomeada, porque é a que a documentação
   descreve e a que o reviewer já mediu. **Esta é a única linha que toca `identity`**, e é o que faz a
   alternativa (a) implicar uma migration no contexto `identity` — que precisa entrar em
   `spring.flyway.locations` (já está) e ser executada **antes** da de `document`; a ordem é garantida
   pelo prefixo de versão `V20260903002` (identity) < `V20260928001` (document), **desde que a
   constraint nova entre como migration própria no módulo `identity`** e não como alteração da base já
   aplicada.
2. A coluna `folders.owner_company_user_id` passa a ser declarada **sem** `REFERENCES` — ou seja, o
   `ADD COLUMN IF NOT EXISTS` deixa de embutir a FORE simples.
3. `ALTER TABLE folders ADD CONSTRAINT fk_folders_owner_same_tenant FOREIGN KEY (company_id,
   owner_company_user_id) REFERENCES company_user (company_id, id) ON DELETE RESTRICT NOT DEFERRABLE`,
   idempotente pelo mesmo bloco `DO` (ou por `DROP CONSTRAINT IF EXISTS` + `ADD`, que também é
   idempotente e mais legível). **Sem `MATCH FULL`, sem `NOT VALID`, sem `DEFERRABLE`.**
4. Se o passo 2 for adotado (coluna sem FORE inline), a FORE simples `folders_owner_company_user_id_fkey`
   **não chega a existir** e não há `DROP` a fazer; se, por preferir diff mínimo, a coluna mantiver a
   FORE inline, então há `ALTER TABLE folders DROP CONSTRAINT IF EXISTS
   folders_owner_company_user_id_fkey` antes do passo 3. As duas são equivalentes no resultado; a
   primeira é preferível, por **uma** fonte de verdade.

O índice único parcial `uq_folders_personal_owner` **não é tocado** — é INV-01 e permanece (§1).

O comentário de topo da migration deve ser **reescrito** para declarar, por extenso: (i) que a FORE é
composta **e por quê** (a simples não liga a pasta ao tenant do dono; índice não impede, só serializa);
(ii) que `uq_company_user_company_id_id` é **tautológica** e existe só como alvo de FORE composta;
(iii) que `MATCH SIMPLE` é o que deixa as pastas corporativas e a raiz fora da validação; (iv) que
`ON DELETE RESTRICT` mantém a decisão fechada. **[A CONFIRMAR]** o `IF NOT EXISTS` sobre coluna
existente: se uma base de dev já tiver a coluna com a FORE simples embutida, o passo 2 não a remove —
nesse caso o passo 4 com `DROP CONSTRAINT IF EXISTS` é **obrigatório**, e é por isso que a forma
"coluna plain + FK nomeada" só é segura se o dev confirmar que a coluna ainda não existe em nenhuma
base persistente. **Recomendação pragmática: adotar o passo 4 sempre** (é idempotente e custa nada),
o que torna a migration robusta às duas situações.

### 5.2 Editar `V20260928001` ou criar `V20260928002` — a decisão

**Editar `V20260928001` no lugar.** E a justificativa não é "a regra permite, porque nunca rodou":

1. **O custo em produção é idêntico nas duas opções.** `V20260928001` nunca foi aplicada em produção.
   Logo, na primeira aplicação em produção, o banco executa exatamente o mesmo DDL, com o mesmo
   `ACCESS EXCLUSIVE` e a mesma varredura de validação, seja na `001` seja na `002`. Não há economia de
   lock, de janela ou de esforço na `002`. O que a `002` compra é **histórico**, não operacional.
2. **A regra de "nunca editar migration aplicada" protege migrations *aplicadas*, e a razão dela não
   transfere.** A razão declarada no `db-migration-flyway.md` e endurecida em M-31 ("a divergência
   entre a migration original e o schema atual é absorvida pela migration nova, **idempotente quando o
   endurecimento já estiver em vigor**") é: a tabela já está populada em produção, então endurecer
   constraint exige detecção prévia, fail-closed e reversão nomeada. **Aqui nada disso se aplica**: a
   coluna nasce vazia, não há dado a detectar, não há convergência, não há fail-closed. A migration
   `002` seria a aplicação mecânica de um raciocínio cujas premissas não são verdadeiras aqui.
3. **A `002` cristalizaria no histórico do Flyway um estado que já sabemos estar errado.** A história
   do banco passaria a dizer "o schema teve FORE simples em algum momento, e depois foi corrigido",
   para um schema que nunca existiu em lugar nenhum além de uma sessão de desenvolvimento. Em um
   repositório com 25 migrations e uma regra forte de coesão de histórico, isso é ruído puro.
4. **Nenhum outro ambiente pode estar consumindo esta migration.** `git status` mostra que a árvore
   `.spec/` inteira — e, por consequência, o histórico de trabalho da feature 022 — está **untracked**:
   nada da feature 022 foi commitado ainda, o branch não foi compartilhado e não há
   `V20260928001` em nenhum artefato de release. A única forma de outro ambiente ter esse checksum é ter feito `pull` do
   branch e aplicado a migration por conta própria — o que é exatamente o caso que a precondição
   abaixo cobre.
5. **A assimetria real é só em dev, e em dev a correção é de dez segundos.** Se algum banco persistente
   tiver a `001` aplicada, editar o arquivo provoca **checksum mismatch** no próximo boot. A correção é
   `flyway repair` ou wipe do volume de dev — operação local, sem risco, sem plano. Isso não é risco de
   entrega; é inconveniência de quem está na máquina.

**Precondição a verificar antes de editar** (esta é a única condição que poderia virar a decisão):

```sql
SELECT installed_rank, version, description, installed_on
  FROM flyway_schema_history
 WHERE version = '20260928001';
```

Se **não** retornar linha em nenhum banco persistente (dev local, homologação, contêiner compartilhado),
editar. **Se retornar linha**, criar `V20260928002__folder_owner_same_tenant.sql` com o conteúdo dos
quatro passos acima — que é a mesma coisa, com um `DROP CONSTRAINT IF EXISTS` da FORE simples
necessariamente na frente, porque nesse caso a coluna **com** a FORE inline já existe em disco. `[A
CONFIRMAR]` pelo dev: o resultado dessa query. O review indica que a sondagem foi feita em schema
separado e que o banco de dev não foi tocado, o que faz a hipótese "nenhum banco tem a `001`" a mais
provável — mas "mais provável" não é "verificada", e a verificação é uma query.

## 6. O que isso obriga nos testes

Números de IT: o maior usado é **IT-50** (§6.2.3 da SPEC), logo os novos são **IT-51, IT-52, IT-53**,
todos no contexto `document`, no formato já estabelecido por **IT-45** (negativo/positivo de banco,
escrita direta via JDBC sobre Testcontainers PostgreSQL, sem serviço, controller ou repositório — porque
INV que é garantida **em banco** não se prova por IT de aplicação, princípio que a SPEC já enunciou para
INV-19).

| Artefato | Onde | Lote | O que fixa |
|---|---|---|---|
| **IT-51** (negativo) | `document/…/integration` ou `bootstrap/src/test`, padrão de IT-45 | L0 (escrita junto com a migration; roda por ser `*IT`, e é o que valida a migration) | Banco **rejeita**, com SQLSTATE **23503**: (a) `INSERT` de pasta com `company_id = B` e `owner` = membership de A; (b) `UPDATE` que mude **qualquer um** dos dois campos para produzir o par cross-tenant — a FORE composta é verificada em update de `company_id` **e** de `owner_company_user_id`, e o reviewer só mediu `INSERT`. Sem o caso (b) a garantia está só pela metade. **Precisa** verificar o SQLSTATE, não só o "deu erro". |
| **IT-52** (positivo / anti-regressão do `MATCH SIMPLE`) | idem, padrão de IT-46 | L0 | Banco **aceita**: (a) pasta corporativa com `owner_company_user_id IS NULL`, na inserção e no `UPDATE`; (b) a raiz (`code = 'ROOT'`, `parent_id IS NULL`) e o caminho de criação de tenant pela aplicação. É a IT espelho de IT-46 pelo motivo exato de IT-46 existir: a correção que fecha o furo é justamente a que pode derrubar a provisão de raiz (R-16). |
| **IT-53** (gate, dentro de **G-01** `PersonalFolderGateIT`) | G-01 | L7 (ao lado de IT-49/IT-50) | **Detecção nomeada** de dono de outra empresa: nenhum nó de `folders` com `owner_company_user_id` cuja `company_user.company_id` ≠ `folders.company_id`. Contagem exata, offenders limitados a 50, mensagem nomeando `slug` do tenant + `company_user_id` — o mesmo formato de IT-49. **Razão de existir mesmo com a constraint nova:** é o que a SPEC já declarou para INV-19 (dívida 12) — a constraint é a mitigação, o gate é a **detecção nomeada em base já violada** (`restore` de dump antigo, base migrada antes desta decisão). A constraint torna o item impossível por construção *a partir de agora*; ela não reescreve o passado de uma base. Custo: uma query a mais em um gate que já itera todas as áreas pessoais. **Simetria com IT-49 é intencional** e deve ser mantida. |
| **G-05** `SchemaAlignmentTest` — pin novo | `bootstrap/src/test/…/schema/SchemaAlignmentTest.java` | L0 | **[A CONFIRMAR] recomendado, não obrigatório.** O gate TD-01 é *coluna × migration* e roda **estaticamente**, sem banco: a FORE composta **não introduz coluna nova**, logo o gate atual **não a vê** e passaria verde com a FORE simples restaurada. Pin mínimo proposto: asserção estática de que o nome `fk_folders_owner_same_tenant` aparece nos arquivos de migration de `document` **e** que o alvo `(company_id, id)` está lá, e de que `uq_company_user_company_id_id` aparece nos de `identity`. É barato, é zero-infra, e pega exatamente a regressão "alguém recriou a FORE simples". Mas é pin **textual**, e por isso **não substitui** IT-51/52 — a prova autoritativa é a IT em banco real, coerente com o que a SPEC já escreveu para a dívida 13 ("a prova de que essa garantia existe em banco seria uma IT no formato de IT-45"). **O pin entra depois de IT-51/52, nunca no lugar delas.** |
| **IT de execução real da migration (formato IT-47)** | — | — | **Não exigida**, e a ausência é justificada, não esquecida: a migration não tem fase de detecção, não tem dado violador possível (coluna nova) e não tem fail-closed. O harness de IT-47 existe para migrações que **convergem dado**; aqui nada converge. Registrado para que a omissão não seja lida como esquecimento. |
| **UT** | — | — | Nenhuma. É schema; a lógica de aplicação não muda. |
| **Rollback** | §10.2 da SPEC | — | Procedimento **nomeado**, porque a SPEC exige rollback nomeado para mudança de schema: o inverso simétrico — `DROP CONSTRAINT fk_folders_owner_same_tenant`, `DROP CONSTRAINT uq_company_user_company_id_id`, e (se a forma escolhida for coluna-com-FORE-inline) restaurar a FORE simples. **Sem perda e sem tocar linha**, porque a constraint é tautológica e a coluna nasce vazia. Se a coluna **já** tiver sido populada por L2/L3 quando o rollback rodar, o `DROP` continua sem perda (ele **não** apaga dado), mas a **garantia** some silenciosamente — e aí o gate IT-53 é o que avisa. |

### 6.1 Efeito nas tabelas de rastreabilidade da SPEC (para o orquestrador, fora do escopo deste ADR)

- **M-12**: o texto diz hoje "FK para `company_user.id`" (`PLAN.md` §2.1 linha 85 e SPEC M-12). A descrição
  precisa passar a dizer "FORE **composta** `(company_id, owner_company_user_id) →
  company_user(company_id, id)`, habilitada por `uq_company_user_company_id_id` (tautológica)", e o mapa
  ganha o item da constraint em `identity`. **Não** é mudança de comportamento, é correção de descrição
  de algo que ainda não foi implementado.
- **§8 (débitos)**: **a contagem continua 13.** O item do owner **não** entra como dívida — ele vira
  item **fechado por decisão**, registrado aqui. A dívida 13 (`parent_id`) permanece como está, agora
  explicitamente classificada como a "exceção nomeada a T-1" e não como "divergência esquecida".
- **Nenhuma INV nova.** INV-01 já é escrita com o par ("no mesmo `company_id`"); o que muda é que ela
  passa a ser **verificável no instante de cada escrita**, e não só no gate. Acrescentar INV seria
  inventar garantia nova onde já existe promessa.
- **Cobertura INV → teste**: INV-01 ganha IT-51/IT-52 (banco) e IT-53 (gate), no mesmo formato em que
  INV-19 tem IT-45/IT-46/IT-47 + IT-50. A tabela de rastreabilidade (§6.2 / §7 da SPEC) precisa
  receber as três linhas na próxima revisão do documento.

## 7. Prazo

O review disse "antes do L3". **Confirmo e aperto o limite.** O que é verdade:

- **L0 é o lote certo**, e é onde esta decisão deve entrar: L0 é schema puro, sem comportamento
  observável, sem dado e sem backfill — é literalmente o lote cuja única função é decidir a forma do
  schema. Deixar a constraint para um lote posterior seria criar, sem motivo, um estado intermediário em
  que o schema está errado.
- **O limite duro, na verdade, é L2, não L3.** L2 é o **primeiro escritor** da coluna (M-14, o
  backfill dos membros `ACTIVE`); L3 é o **primeiro escritor em runtime**. O review disse L3 porque pensou
  no primeiro código; mas o backfill de L2 já popula a coluna, e é o backfill que tornaria uma correção
  futura dependente de detecção + remediação — exatamente o "mesmorazonamento" que o próprio
  `DELTA-SPEC` §7 usa como justificativa de rollback. Depois de L2, um dono cross-tenant exigiria
  *script de detecção*; depois de L3, exigiria o script **e** análise de nós mortos em produção.
- Ordem(graph): L0 → L2 → L3 → L4 → L5 → L8 é a trilha crítica. Esta decisão é **pré-requisito de
  L0**, e portanto fica **antes** de toda a trilha. Não há custo de ordem em inseri-la agora.

## 8. Riscos desta decisão, e o que fica aberto

| Risco | Gravidade | Mitigação / status |
|---|---|---|
| A FORE composta derruba a criação de raiz ou a pasta corporativa | 🔴 se ocorrer | `MATCH SIMPLE` garante que `owner IS NULL` sai da validação; **IT-52** fixa. É o mesmo modo de falha de R-16, que é exatamente por isso que IT-46 existe. |
| A constraint habilitadora em `company_user` falha ao ser adicionada em base populada | 🟢 praticamente nulo | É tautológica (§3.1): nenhuma linha legal pode violá-la. Ainda assim, a criação deve ser idempotente e o dev deve rodar a migration contra a base de dev antes do commit. |
| Checksum mismatch em banco persistente de dev por editar a `V20260928001` | 🟡 inconvenience | Depende da query da §5.2. Se houver, `V20260928002` com o mesmo conteúdo, ou `flyway repair`. |
| `ACCESS EXCLUSIVE` em `folders` durante a validação da FORE em produção | 🟡 operacional, único no deploy | Janela única, na primeira aplicação, com coluna integralmente `NULL`. Se o tamanho de `folders` for preocupante, `ADD ... NOT VALID` + `VALIDATE CONSTRAINT` em janela própria — `[A CONFIRMAR]` o tamanho. |
| Sem índice de suporte para a verificação de RI no lado pai | 🟢 pré-existente, teórico | Não há caminho de runtime que delete `company_user` (§3.3). Documentado no comentário da migration. `[A CONFIRMAR]` com `EXPLAIN` antes de decidir o contrário. |
| A decisão cria precedente e a dívida 13 fica "esquecida" | 🟡 processo | §4.4 declara T-1 e declara explicitamente que a dívida 13 é gate **por análise de dano, não por custo** — que é o que torna a reativação futura honesta. |
| O `PLAN.md` deixar o `company_id` da pasta pessoal vir do `CompanyContext` em vez do par do evento | 🟠 enquanto não decidido | **Fora do escopo deste ADR** (§4.3), mas é o furo **irmão** e o mais provável em produção. Recomendação registrada; decisão é do `developer-engineer` no L3 e deve ser confrontada com o `plan` na revisão. |

## 9. O que este ADR **não** decide

- Não altera D-B, `ON DELETE RESTRICT`, RF-13/Q-8=(a), R-2/dívida 13, nem nenhuma escolha fechada da
  feature 022.
- Não escolhe entre constraint nomeada e índice único como alvo da FORE composta (§5.1, `[A
  CONFIRMAR]`; recomendação: constraint nomeada).
- Não decide o payload do evento de membership `ACTIVE` (§4.3, `[A CONFIRMAR]`, fora de escopo).
- Não escreve a migration nem altera qualquer arquivo de SPEC, PLAN, TASKS, ADR anterior, `.agents/`,
  `workflow-state.json` ou código. As consequências de documentação estão listadas em §6.1 para o
  orquestrador.

---

### Registro de revisão

| Rev | Data | Autor | Nota |
|---|---|---|---|
| 1 | 2026-09-28 | arquiteto | Emissão inicial. Fecha o 🟡-1 do `REVIEW-L0-022` §1.3 com veredito (a) — FK composta — e com o enquadramento de política (T-1) que impede que a exceção do `parent_id` se multiplique por omissão. |
