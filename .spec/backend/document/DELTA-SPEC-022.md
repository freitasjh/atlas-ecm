# DELTA-SPEC-022 — entradas de Delta Specs para o Archive (Fase 5)

> **Artefato de controle do lote L0 da feature 022** (`Ocultar a raiz e introduzir "Meus Documentos"`).
> Criado em 2026-09-28, na implementação do **L0** (coluna de dono no schema + aplicação de **D-B**).
>
> `SPEC-022`, `ADR-022`, `PLAN-022` e `TASKS-022` **não** são editados nesta fase — são imutáveis
> durante a implementação, conforme PLAN §10. Este arquivo é a **entrada de Delta Specs** que o
> `sdd-compiler` mescla na SPEC do contexto `document` na Fase 5 (Archive), e é o único lugar onde
> o texto de implementação da feature 022 muda.
>
> **Base da entrada: D-B** (`PLAN-022` §1, "D-B — C-5: atributo de não-compartilhável = PREDICADO
> DERIVADO, sem coluna nova"), já fechada antes da implementação. Esta entrada **não abre** a decisão:
> ela registra o resultado.

---

## 1. Delta — Seção de migrações (M-12 reescrita por D-B)

**Texto atual na SPEC** (§ mapa de mudança, M-12): declara a coluna de dono `company_user_id`, o índice
único parcial, seed de transição **e** a disjunta C-5 em aberto — "(a) coluna `shareable` com
restrição de banco amarra `owner_company_user_id IS NOT NULL ⇒ shareable = FALSE`; ou (b) predicado
derivado" — com a exigência de que "**uma** seja decidida antes da implementação".

**Texto a mesclar (substitui o item M-12 inteiro).**

> | M-12 | `document/dbupdate` — migration `V20260928001__folder_personal_owner.sql` (nome exato
> confirmado na escrita, primeiro número livre do módulo na data) com **apenas** (i) a coluna de dono
> `folders.owner_company_user_id UUID REFERENCES company_user(id) ON DELETE RESTRICT` e (ii) o índice
> único parcial `uq_folders_personal_owner` sobre
> `UNIQUE (company_id, owner_company_user_id) WHERE owner_company_user_id IS NOT NULL`. Aditiva e
> idempotente (`ADD COLUMN IF NOT EXISTS` + `CREATE UNIQUE INDEX IF NOT EXISTS`), sem tocar linha: o
> backfill dos membros `ACTIVE` é migration própria (M-14) e a criação em runtime é o caminho de
> escrita da pasta pessoal. **Não existe coluna `shareable`** — a disjunção C-5 foi resolvida por D-B
> e desaparece do mapa. `ON DELETE RESTRICT` é normativa e justificada no cabeçalho da própria
> migration: `CASCADE` destruiria a subárvore da área pessoal (RF-10/INV-12) e `SET NULL` a converteria
> em pasta corporativa comum **em silêncio**. | ADR §3.2.2 + Q-2=(i) + D-B; o índice de nome
> (`uq_folders_company_parent_name`) **não** é tocado | INV-01, INV-05 |

**Estado de M-32:** já sem coluna `shareable` para amarrar, a "disjunção de dono"
(`owner IS NOT NULL ⇒ shareable = FALSE`) sugerida pelo `SECURITY-REVIEW-022` **deixa de existir** como
item de implementação. Registrar a supressão e a razão na SPEC do contexto, para que a próxima leitura
não a reintroduza.

---

## 2. Delta — RF-05 (critério de criação da pasta inicial)

**Texto atual** (§RF-05): "A pasta pessoal tem, no momento da criação: `code = CUSTOM`,
`parent_id` = raiz do tenant, `depth = 1`, `path` derivado da raiz, **`shareable = FALSE`**,
`inherit_permissions = FALSE`."

**Critério reescrito (mesclar em RF-05).**

> A pasta pessoal tem, no momento da criação: `code = CUSTOM`, `parent_id` = raiz do tenant,
> `depth = 1`, `path` derivado da raiz, `owner_company_user_id = <company_user.id do dono>`,
> `inherit_permissions = FALSE`. O **atributo de não-compartilhável efetivo é o predicado derivado**
> `owner_company_user_id IS NOT NULL`, sem coluna: não existe — e não pode ser criada nesta entrega —
> coluna `shareable`. O atributo é, portanto, **tautologia** e não convenção.

---

## 3. Delta — INV-04 (redação para o predicado derivado)

**Texto atual** (§invariantes): "`shareable = false` na área pessoal é fixo e recusado **por tipo de
sujeito**; nenhum caminho de escrita de grant a leva a `true`".

**Redação a mesclar.**

> | **INV-04** | Nenhum caminho de escrita de grant torna a área pessoal compartilhável, porque a recusa é
> por **tipo de sujeito** sobre o predicado derivado `owner_company_user_id IS NOT NULL` (D-B), e não
> por valor de coluna: não há coluna cujo `UPDATE` pudesse levar o atributo a `true`. Consequência
> direta: a transição "área pessoal → compartilhável" **não é representável no schema**, e o vetor
> `shareable = true` permanece dívida viva (dívida 10, forma reescrita). | D-B (predicado derivado);
> ADR §5.3; dívida 10 (reescrita) | RF-07, L4 | IT-13, IT-14, IT-15, IT-44, IT-42 |

---

## 4. Delta — dívida 10 (viva, forma nova)

**Texto atual** (§8 item 10): "**Atributo de não-compartilhável como coluna de primeira classe** —
Enquanto a forma não for decidida (coluna com CHECK, ou predicado derivado), Q-4 'permanente' é regra
**aplicacional** sem restrição de banco […] Detectado por G-01/IT-42, não **impedido**."

**Dívida reescrita (mesclar em §8).**

> | 10 | **`shareable = true` (área pessoal editável) é dívida viva** | D-B resolveu a forma do
> atributo (predicado derivado, sem coluna), o que **remove** a dívida original: não existe mais coluna
> a divergir, e a dívida 10 deixa de ser "estado que ninguém consulta diverge". O que sobra é o
> **encerramento**: tornar a área pessoal editável exigiria uma mecânica de não-compartilhável
> (negação explícita de grant) que **não existe** e que o predicado derivado **não fornece** —
> `NodePermissionResolver` só faz `max()` e não há grant negativo. O registro honesto é o
> encerramento, não a coluna. | ADR §8.6, colisão C-6; Q-4 = PERMANENTE | `access-control` |
> Implementar hoje produziria **falsa promessa** de área editável. Dívida assumida conscientemente.

---

## 5. Delta — `shareable` sai do texto de implementação

Registrar explicitamente, para que nenhum lote posterior (L1..L8) ou nenhuma revisão de schema
reintroduza a coluna:

| Artefato | Antes (D-B) | Depois (L0) |
|---|---|---|
| Coluna em `folders` | `shareable BOOLEAN` (proposta) | **inexistente** |
| `FolderEntity` | campo `shareable` | **inexistente**; apenas `ownerCompanyUserId` |
| VO `Folder` | getter `isShareable()` | apenas o derivado `isPersonalFolder()` (`owner != null`) |
| G-01 / IT-42 | "a coluna vale `FALSE`" | "a **única** escrita de grant possível na área pessoal é a do dono" |
| M-12 | coluna + CHECK de amarra | coluna de dono + índice único parcial |
| RF-05 | `shareable = FALSE` | atributo de não-compartilhável efetivo = predicado derivado |

**Estado no código após o L0** (verificável por `grep`):
`grep -rn "shareable" --include=*.sql --include=*.java backend/` não retorna coluna de banco; a única
ocorrência é esta entrada de delta e o comentário de dívida na migration, ambos texto, não schema.

---

## 6. Delta — seção de invariantes (acréscimo de G-05)

Acrescentar em `SchemaAlignmentTest` (`bootstrap/.../bootstrap/schema/`) o pin **G-05**, que fixa três
coisas que a comparação entidade×migration não enxerga:

1. a coluna `folders.owner_company_user_id` existe na migration (pino de coluna crítica);
2. a coluna é declarada com **`ON DELETE RESTRICT`** — e **não** `CASCADE` nem `SET NULL`;
3. **não existe** coluna `shareable` em nenhuma migration (D-B), e o índice único parcial de dono
   existe com o predicado `WHERE owner_company_user_id IS NOT NULL`.

O item 2 existe porque `folders.created_by` **já é** `ON DELETE SET NULL`
(`V20260910005__create_folders.sql:19`): o padrão errado está no schema e é um copy-paste de distância.
`SET NULL` reconverte a área pessoal em pasta corporativa comum **em silêncio**, e nenhuma IT de L0/L1/L2
acusa — por isso o pino é explícito e a IT correspondente (`FolderOwnerUniquenessIT`) prova a
comportamento em banco real.

---

## 7. Rollback desta migration (registro operacional)

`V20260928001__folder_personal_owner.sql` revertida (ou removida) **enquanto nenhuma linha tiver a coluna
preenchida** é reversão **sem perda**: o L0 é schema puro e o backfill é do L2.

Depois que L2/L3 preencherem a coluna, a remoção deixa de ser reversão e passa a ser o **Degrau 4** da
SPEC §10.2 — **com perda de identidade de dono**: as áreas pessoais perdem o vínculo com o
`company_user` e voltam a ser pastas corporativas comuns sob a raiz, sem que nenhuma IT apite. É último
recurso e exige plano de restauração escrito antes de ser tentado.

`ON DELETE RESTRICT` é o que torna esse degrau **visível**: a remoção física de uma membership dona
falha alto (FK violation) em vez de orfanar a área em silêncio.

---
---

# Entrada 2 — ADR-023 (dono cross-tenant), aplicada no lote L0

> Entrada adicional de Delta Specs, criada em 2026-09-28 na **correção do lote L0** já entregue, por
> autorização explícita do responsável técnico (o ADR-023 §9 escreveria "para o orquestrador"; a
> autorização existe porque é a mesma tarefa e o texto de M-12 no artefato anterior estava errado).
>
> `SPEC-022`, `ADR-022`, `ADR-023`, `PLAN-022` e `TASKS-022` **não** são editados. Esta seção é a
> entrada de mesclagem.
>
> **O que mudou no código:** nada de aplicação. Duas migrations e quatro arquivos de teste. A
> decisão é **de schema**, e schema não tem linha de Java.

---

## 8. Delta — M-12 **corrigido** (a FORE do dono passou a ser composta)

O §1 desta entrada escribveu M-12 com a forma simples. **Esse texto está superado.** O item M-12 a
mesclar na SPEC passa a ser:

> | M-12 | `document/dbupdate` — migration `V20260928001__folder_personal_owner.sql` com: (i) a coluna
> `folders.owner_company_user_id UUID` **plain** (sem `REFERENCES` embutida); (ii) a **FORE composta**
> `fk_folders_owner_same_tenant FOREIGN KEY (company_id, owner_company_user_id) REFERENCES
> company_user (company_id, id) ON DELETE RESTRICT NOT DEFERRABLE`, `MATCH SIMPLE` implícito,
> idempotente por bloco `DO` sobre `pg_constraint`; (iii) o `DROP CONSTRAINT IF EXISTS
> folders_owner_company_user_id_fkey` defensivo, que torna a migration robusta às duas situações
> (coluna nova, ou base onde a coluna já existia com a FORE simples embutida); (iv) o índice único
> parcial `uq_folders_personal_owner` sobre
> `UNIQUE (company_id, owner_company_user_id) WHERE owner_company_user_id IS NOT NULL`, **intocado**.
>
> **M-12a (novo item, habilitador)** — `identity/dbupdate`, migration
> `V20260925001__company_user_company_id_id_unique.sql`:
> `ALTER TABLE company_user ADD CONSTRAINT uq_company_user_company_id_id UNIQUE (company_id, id)`,
> idempotente por bloco `DO`. É **tautológica** — `id` é a PRIMARY KEY, logo nenhuma linha legal pode
> violá-la — e existe **só** como alvo referenciável da FORE composta de M-12. Consequências
> declaradas: não rejeita nada que antes fosse aceito; não exige backfill, nem detecção prévia, nem
> fase de fail-closed; custo de escrita desprezível (um índice em tabela de baixo volume).
> **Versão `< V20260928001` é contrato**, não acaso: a ordem de aplicação é o que garante que o alvo
> exista, e a ordenação effective é verificada em `AclSnapshotConsistencyIT` por `installed_rank`.
>
> **Por que composta e não simples** (ADR-023 §1, §2, §4): a FORE simples
> `REFERENCES company_user(id)` prova que a **linha** existe, não que ela pertence à mesma empresa
> da pasta. Medido em PostgreSQL real: `folders(company_id = B, owner = membership da empresa A)`
> era **ACEITO**. O índice único parcial **não** cobre o furo — a chave começa por `company_id`, logo
> ele serializa a unicidade **dentro** do tenant (INV-01) e nada mais; serializar não é impedir.
>
> **Por que `MATCH SIMPLE` é obrigatório, e não conveniência:** a FORE cobre `company_id` (que é
> `NOT NULL`), e `MATCH SIMPLE` a faz ser **ignorada** quando `owner_company_user_id IS NULL` — o
> estado de toda pasta corporativa e da raiz. Sem essa folga, a árvore corporativa e a provisão de
> raiz em toda criação de tenant seriam derrubadas. `MATCH FULL` obrigaria `company_id` a ser NULL
> junto, o que é impossível. **A folga não é garantida pela migration: é garantida por IT-52.**
>
> **`ON DELETE RESTRICT` mantido** — decisão fechada, não reaberta. E a composta **não** acrescenta
> restrição à deleção de `company` (FORE filho→pai só bloqueia o pai), o que elimina o risco de
> ciclo de cascade. | ADR-023 §2, §3.1, §3.2, §5.1; REVIEW-L0-022 §1.3 (🟡-1) | INV-01, INV-04 |
>
> **Estado do índice único parcial:** inalterado. Ele é INV-01, e a decisão não o confunde com
> proteção de tenant — a distinção está escrita no cabeçalho da própria migration.

---

## 9. Delta — §8 (débitos): o item do owner **fecha por decisão**, e a contagem continua 13

O `ADR-023` §6.1 é explícito: a contagem de §8 **não muda**. O achado 🟡-1 do `REVIEW-L0-022` §1.3
(dono cross-tenant representável) **não entra como dívida** — vira **item fechado por decisão**, e
esta seção é o registro do fechamento. A dívida 13 (`parent_id` cross-tenant) **permanece**, agora
explicitamente classificada como a **exceção nomeada** a T-1.

Texto a acrescentar em §8 (fora da numeração de dívidas, como registro de decisão fechada):

> **Fechado por decisão (ADR-023, 2026-09-28) — dono cross-tenant.** Uma pasta de pasta pessoal podia
> apontar `owner_company_user_id` para uma membership de **outra** empresa: a FORE simples só valida
> que a linha existe, e o índice único parcial, por ser liderado por `company_id`, apenas serializa.
> **Não é dívida porque foi IMPEDIDO em banco** por FORE composta
> `(company_id, owner_company_user_id) → company_user(company_id, id)`, habilitada pela constraint
> tautológica `uq_company_user_company_id_id`. Distingue-se da dívida 13 porque a classe de dano é
> outra: no pai alienígena o dano é **ruído estrutural detectável** (a `path`/`depth` herdados se
> denunciam na árvore, e a projeção é escopada por `company_id`); no owner alienígena o dano é
> **silêncio** — a área é `owner IS NOT NULL`, logo não compartilha, não herda e tem um único
> `MANAGE` cujo sujeito pertence a outra empresa, o que a torna um **nó morto, invisível para o
> tenant que a contém**. Gate de CI roda *depois* e não no caminho da escrita; a falha que precisa
> ser erro é a que ninguém vê.
>
> **Regra T-1, adotada para o resto do monólito:** referência que carrega
> **identidade/autorização** ("quem é o sujeito") tem coincidência de `company_id` **imposta** por
> FORE composta; referência que carrega **estrutura** (a forma da árvore) pode ser imposta por gate,
> **desde que** a análise de dano nomeie (i) a classe de dano, (ii) a ausência de caminho de runtime
> que produza o valor, e (iii) o registro como dívida com query de detecção. **Gate sem as três
> condições não é defesa, é constatação.** `parent_id` é a exceção nomeada — e ela é gate
> **por análise de dano, não por custo**: o habilitador para pará-la depois (`UNIQUE (company_id,
> id)` em `folders`) seria igualmente tautológico. Essa distinção é o que torna a reativação futura
> honesta, e é o que o ADR-023 §4.4 manda constar quando a dívida 13 for reativada.

---

## 10. Delta — rastreabilidade (§6.2 / §7): IT-51, IT-52, IT-53

Nenhuma INV nova. **INV-01 já é escrita com o par** ("no mesmo `company_id`"); o que muda é que ela
passa a ser **verificável no instante de cada escrita**, e não só no gate.

Linhas a acrescentar:

| Artefato | Onde | Lote | INV | O que fixa |
|---|---|---|---|---|
| **IT-51** | `FolderOwnerSameTenantIT` (3 testes) | L0 | INV-01 | Banco **rejeita** com **SQLSTATE 23503** e nome da constraint: (a) `INSERT` com `company_id` de B e dono de A; (b) `UPDATE` de `company_id` para tenant errado; (c) `UPDATE` de `owner_company_user_id` para membership de outro tenant. **Os três** — a FORE composta é verificada em update dos dois campos, e o `REVIEW-L0-022` só mediu `INSERT`. Escrita por JDBC cru, sem serviço/controller/repositório, cada linha em transação já commitada. |
| **IT-52** | `FolderOwnerSameTenantPositiveIT` (4 testes) | L0 | INV-01 | Banco **aceita**: (a) pasta corporativa com dono `NULL` na inserção; (b) no `UPDATE` (soltar o dono); (c) a raiz (`code = 'ROOT'`, `parent_id IS NULL`); (d) criação de tenant **pela aplicação**, com raiz provida e árvore corporativa inserível. É a espelho de IT-46 pelo motivo de R-16: **a correção que fecha o furo é a que pode derrubar a provisão de raiz**. |
| **IT-53** | `PersonalFolderGateIT` (3 testes, gate G-01) | G-01 (escrito em L0) | INV-01 | **Detecção nomeada** de dono de outra empresa: nenhum nó de `folders` com `owner_company_user_id` cuja `company_user.company_id` ≠ `folders.company_id`. Contagem **exata**, dump limitado a 50, mensagem nomeando `slug` do tenant + `folder_id` + `company_user_id` + `slug` do tenant do dono. Existe **mesmo** com a constraint: a constraint é a **mitigação**, o gate é a **detecção em base já violada** (`restore` de dump anterior à decisão). Custo: uma query a mais em um gate que já itera as áreas pessoais. |
| **G-05** (pin novo) | `SchemaAlignmentTest` | L0 | INV-01 | Asserção estática de que `fk_folders_owner_same_tenant` existe com o **par** `(company_id, id)`, **sem** `MATCH FULL` / `NOT VALID` / `DEFERRABLE`, que **não** há FORE simples embutida na coluna, que `uq_company_user_company_id_id` existe, e que a versão da habilitadora é `<` a da coluna. **Pin textual, não prova**: o gate TD-01 é coluna×migration e rodaria verde com a FORE simples restaurada. **A prova autoritativa é IT-51/IT-52 em banco real.** |
| **IT-54** | `FolderOwnerForeignKeyCatalogIT` (2 testes) | L0 | INV-01 | **Prova estrutural** da "uma fonte, um nome": existe **exatamente 1** FORE de `folders` → `company_user`, contada por **`confrelid`** (a relação alvo, não o nome), e ela é a composta nomeada, com o par `(company_id, owner_company_user_id) → (company_id, id)`. Segundo teste fixa a **ausência** pelo nome `folders_owner_company_user_id_fkey`, que é o nome que a migration descarta — para que uma divergência entre o nome que o Postgres gera e o nome que o `DROP IF EXISTS` usa seja **falha nomeada**, e não `NOTICE` no log de uma migration que todo mundo lê como se tivesse funcionado. **Estrutural (`pg_constraint`/`pg_attribute`), não textual**: o pin G-05 lê o que foi *escrito*, IT-54 lê o que o PostgreSQL *entendeu*. Ver §14.1. |
| **IT-47** (formato) | — | — | — | **Não exigida.** A migration não tem fase de detecção, não tem dado violador possível (coluna nasce vazia) e não tem fail-closed — a constraint habilitadora é tautológica, então não existe forma de linha a verificar. Registrada para que a omissão não seja lida como esquecimento. |

**Recontagem da SPEC** (§ cabeçalho): as ITs passam de **50** para **54** (IT-51/IT-52/IT-53 em L0,
IT-54 nesta correção), os
gates seguem **6** (G-01 foi *ampliado*, não criado), as UTs seguem **11** (é schema; a lógica de
aplicação não muda), e as **13 dívidas** não mudam.

### 10.1 Lote de IT-53: **L0**, e o `ADR-023 §6` fica **superado** neste ponto

O `ADR-023 §6` coloca IT-53 em **L7**, "ao lado de IT-49/IT-50". A implementação a escreveu em **L0**, e
esta é a decisão final. **O ADR não é editado** (é decisão fechada de arquiteto, e a instrução deste
lote é não tocá-lo); **a fonte da verdade sobre o lote é este DELTA**, e o §6 do ADR está
**superado apenas nesse ponto** — todo o resto do §6 (o que IT-53 fixa, a razão de existir com a
constraint, a simetria com IT-49) continua vigente.

A razão de a decisão ser L0, e não L7:

- IT-53 é a **única** das três que é **co-necessária com a mitigação que L0 entrega** — ela consulta e,
  para fabricar a violação, **depende da existência** de `fk_folders_owner_same_tenant`.
- Deixá-la para L7 entregaria a **mitigação sem a detecção nomeada por 7 lotes**, contra o argumento do
  próprio ADR §6 ("a constraint é a mitigação, o gate é a detecção nomeada em base já violada") e contra
  o §11 deste DELTA (o gate não pode ser dispensado como redundante só porque a constraint existe).
- Custo marginal: **uma classe**. Benefício: **7 lotes** de janela fechada. O ADR §7 já fixa L0 como o
  lote certo para esta decisão e o limite duro como L2.

**Ajuste de teste que a decisão obrigou** (não é dívida nova, é consequência direta): o gate de
contagem de migrations `AclSnapshotConsistencyIT` sobe de 26 para **27**, e a asserção de
`FolderOwnerUniquenessIT.whenPersonalAreaOwnerIsDeleted_...` passa a exigir o nome
`fk_folders_owner_same_tenant` em vez do nome da coluna — porque, com a chave composta, a mensagem
do Postgres nomeia o **par** `(company_id, id)`, e o que nomeia a causa para o operador passou a ser
o nome da constraint. O comportamento testado (`ON DELETE RESTRICT` falha alto, a área sobrevive) é
**idêntico**; mudou o que a mensagem diz.

---

## 11. Rollback nomeado (ADR-023 §6)

Inverso simétrico, **sem perda e sem tocar linha** — a constraint habilitadora é tautológica e a
coluna nasce vazia:

```sql
ALTER TABLE folders DROP CONSTRAINT IF EXISTS fk_folders_owner_same_tenant;
ALTER TABLE company_user DROP CONSTRAINT IF EXISTS uq_company_user_company_id_id;
ALTER TABLE folders ADD CONSTRAINT folders_owner_company_user_id_fkey
    FOREIGN KEY (owner_company_user_id) REFERENCES company_user(id) ON DELETE RESTRICT;
```

O `DROP` **não apaga dado**, então a perda é zero. O que some é a **garantia**, em silêncio: se o
rollback rodar **depois de L2/L3**, o dado sobrevive e o owner volta a poder ser cross-tenant. Quem
avisa é o gate **IT-53** (detecção nomeada em base já violada) — e é por isso que ele não pode ser
dispensado como "redundante" só porque a constraint existe. O procedimento também está no cabeçalho
da própria migration, para que quem rodar o rollback o encontre sem ler o ADR.

---

## 12. Efeito colateral registrado: `[A CONFIRMAR]` sem `EXPLAIN` (e sem índice)

A FORE (simples antes, composta agora) **não tem índice de suporte no lado pai**. A verificação de RI
dispara `SELECT ... FROM folders WHERE ...` e o único índice sobre o par é o
`uq_folders_personal_owner`, **parcial** — cujo predicado (`owner_company_user_id IS NOT NULL`) a
query de RI não implica, o que tende a **varredura sequencial** de `folders` em cada tentativa de
`DELETE FROM company_user`.

Isto é **pré-existente** e **não** nasce desta decisão. Como não existe caminho de runtime que apague
`company_user` (a remoção é `UPDATE` de status para `REMOVED`, e o `RESTRICT` existe justamente para
que a deleção física falhe alto), o custo é teórico e **nenhum índice foi adicionado** — KISS,
conforme ADR-023 §3.3.

**Fica `[A CONFIRMAR]`:** `EXPLAIN` da consulta de RI no PostgreSQL real, antes de decidir
contrariamente. Se a varredura for confirmada **e** `folders` for grande em produção, aí sim entra um
índice **não-parcial** `idx_folders_company_owner` — semanticamente redundante em conteúdo com o
parcial, mas usável por RI. Registrado no cabeçalho das duas migrations.

### 12.1 Precondição do `ADR-023 §5.2` — **executada e registrada** (🟡-6 do review)

O ADR-023 §5.2 condicionou a decisão de **editar `V20260928001` no lugar** (em vez de criar
`V20260928002`) a uma query, e a deixou `[A CONFIRMAR] pelo dev`. Ela foi executada e o resultado fica
aqui, porque sem este registro a afirmação "editar a migration no lugar foi seguro" não é auditável:

| Campo | Valor |
|---|---|
| **Data da verificação** | **2026-09-28** |
| **Alvo** | container `atlas-ecm-postgres` (`postgres:16-alpine`), banco `atlas_ecm` — o mesmo que `application.properties:9` aponta por padrão |
| **Query** | `SELECT installed_rank, version, description, success FROM flyway_schema_history WHERE version = '20260928001';` |
| **Resultado** | **0 linhas.** A tabela `flyway_schema_history` **não existe** naquele banco: **0 migrations aplicadas**, `V20260928001` e `V20260925001` nunca vistas |
| **Coluna `folders.owner_company_user_id`** | **0 colunas** (`information_schema.columns`) |
| **Veredito** | **Precondição PASSOU** — nenhum banco persistente alcançável tem a `V20260928001` aplicada, logo **não há risco de checksum mismatch** por ter editado o arquivo no lugar |

**Divergência a registrar, e ela é do datum, não da conclusão.** O `REVIEW-ADR-023-022` §10 mediu o
**mesmo** banco no **mesmo** dia e encontrou **2 migrations** (`V20260903001` `create company`,
`V20260903002` `create identity`), ambas `success`, e a coluna de dono ausente. Na medição desta
correção (2026-09-28, mais tarde) o banco está **vazio**: a role `dev_user` dos defaults de
`application.properties` **não existe mais** no container e não há `flyway_schema_history`. Ou seja,
**o banco de dev foi resetado entre as duas medições**. A conclusão não muda — `V20260928001` **não foi
aplicada em nenhum dos dois estados** — mas o número "2 migrations" do review **não é reproduzível
hoje**, e é importante que conste para que ninguém o use como linha de base.

**Regra que fica:** a precondição é **válida para aquele instante e para aquele banco**. Ela precisa ser
**reexecutada** — e o resultado, registrado aqui de novo — sempre que: (i) surgir **banco novo**
(homologação, CI persistente, ambiente de outro desenvolvedor) que tenha rodado a aplicação; (ii) a
feature 022 for commitada e outro ambiente passar a aplicar as migrations; (iii) este lote for
revisitado depois de qualquer `flyway repair`. Se a query **retornar linha**, a decisão do ADR §5.2
inverte: passa a ser `V20260928002__folder_owner_same_tenant.sql` com os quatro passos do §5.1, e o
`DROP CONSTRAINT IF EXISTS` da FORE simples necessariamente **na frente**, porque nesse caso a coluna
**com** a FORE inline já existe em disco.


---

## 13. Pré-requisito de L3 — **não implementado aqui** (furo irmão, sinalizado pelo ADR-023 §4.3)

O `ADR-023` §4.3 e §8 (última linha) registram o furo **irmão**, que **não** é desta tarefa e **não**
foi implementado. Ele vai para o `PLAN` do L3 e precisa ser decidido **antes** de M-11/M-15/M-16:

> **O `PLAN-022` não declara se o evento de membership `ACTIVE` carrega `companyId` no payload.**
> Comparem-se com `TenantAdminAssigned(companyId, companyUserId, by)`, que carrega.
>
> **Recomendação do ADR-023, a decidir no L3:** o evento **deve** carregar `companyId`, e o
> `company_id` da pasta pessoal **deve** ser derivado do **mesmo par do evento** — **nunca** do
> `CompanyContext`/ThreadLocal do request. As duas fontes podem divergir, e divergência de tenant é
> uma classe de bug **já vivida neste projeto** (o incidente `acl-seed-tenant-no-root` e a família de
> mismatches que originou a convergência de `V20260927001`). A FORE composta transforma qualquer
> um desses desvios em **falha alta e imediata**, com 23503 — mas *falhar alto* não é o mesmo que
> *não estar errado*: o efeito de um `ThreadLocal` trocado seria uma pasta criada no tenant errado e
> rejeitada, ou seja, **a criação da área pessoal falharia** para o usuário correto. A escolha de
> origem do `company_id` é, portanto, decisão de L3, e não de L0.

Não há ação de código a fazer em L0. Registrado para que o L3 não o herde como omissão.

---

## 14. Correções do `REVIEW-ADR-023-022` (🟡) aplicadas ao L0 — **nenhuma migration tocada**

Veredito do review: **APPROVED com correções 🟡**, 🔴 0. As correções abaixo são **todas de teste ou
documentais**: **nenhuma migration foi criada ou alterada**, e o conteúdo de
`V20260928001__folder_personal_owner.sql` é **byte-idêntico** ao que o review auditou
(`md5 9b9ad0917b1789d6ac7b141a5977c587` antes e depois).

### 14.1 🟡-1 — a FORE simples **ausente**, por prova **estrutural** (não por substring)

O `DROP CONSTRAINT IF EXISTS folders_owner_company_user_id_fkey` é no-op **silencioso** se o nome real
divergir: o Postgres emite `NOTICE` e segue. Antes, **nada na suíte afirmava que a FORE simples sumiu** —
o gate contava `conname = 'fk_folders_owner_same_tenant' = 1` e a IT semântica provava que a composta
rejeita. Duas fontes para a mesma garantia, que é o que o ADR-023 §3.2 rejeita.

**O que foi feito:** nova `FolderOwnerForeignKeyCatalogIT` (IT-54), com duas asserções estruturais em
`pg_constraint`:

1. **contagem por alvo, não por nome** — `contype = 'f' AND confrelid = 'company_user'::regclass`
   tem de retornar **exatamente 1**, e essa tem de ser `fk_folders_owner_same_tenant`, com
   `conkey → (company_id, owner_company_user_id)` e `confkey → (company_id, id)`, resolvidos contra
   `pg_attribute` (as colunas também são asseridas, não só o nome);
2. **ausência pelo nome do `DROP`** — `folders_owner_company_user_id_fkey` não pode existir, para que
   uma divergência entre o nome gerado e o nome descartado seja falha nomeada.

O pin G-05 **não substitui** isto: ele lê o que foi *escrito* no texto; IT-54 lê o que o PostgreSQL
*entendeu*, em banco migrado de verdade.

### 14.2 🟡-2 — `PersonalFolderGateIT` parou de reescrever o DDL da FORE

O `finally` reescrevia à mão `ADD CONSTRAINT fk_folders_owner_same_tenant FOREIGN KEY (...) ON DELETE
RESTRICT NOT DEFERRABLE` — a **3ª cópia** da definição (migration, rollback nomeado do §11, e a
string). Sem comparação, uma mudança de definição na migration deixaria o gate **verde** recriando a
definição **antiga**, ou seja, testando um schema diferente do de produção — o que **inverte** o
significado do gate.

**Abordagem escolhida: ler a definição do próprio catálogo e restaurar exatamente o que foi tirado.**
`withOwnerForeignKeyRemoved` agora lê `pg_get_constraintdef(oid)` (mais `conname`) **antes** do `DROP` e
usa esse texto no `ADD` do `finally`; a pós-condição passou a ser `isEqualTo(original)`, não `isTrue()`.
Há **zero** DDL de FORE escrito à mão na classe.

**Por que esta e não "executar a migration real":** reexecutar a migration dentro do `finally`
exigiria reexecutar *toda* a migration (incluindo o índice e o `DO $$`), num schema que já está no
estado final, e passaria a depender da **ordem de execução** e da idempotência da migration em tempo de teste
— trocando um risco pequeno (cópia desatualizada) por um risco estrutural (o `DO $$` de guarda não
re-executa o `ADD`, e o teste passaria a testar o **guard**, não o DDL). Já `pg_get_constraintdef` é a
**definição canônica que o próprio banco considera válida**, então o restore é por construção o que a
migration produziu.

Nota de comportamento: `pg_get_constraintdef` **omite** `NOT DEFERRABLE` (é o default), e o `ADD`
reconstruído continua não-deferrable — a pós-condição compara a renderização do catálogo, que é a única
comparação que não pode divergir do que o banco realmente guarda.

### 14.3 🟡-3 — pin do G-05 robusto a formatação

`doesNotContainPattern("(?is)(?<!NOT )DEFERRABLE")` é um lookbehind de **largura fixa 4** que pressupõe
`NOT ` na mesma linha: um reformat quebrava o gate com mensagem sem pista (falso-**vermelho**, que
trava CI e ensina a bypassar o gate). Substituído por: normalização de whitespace
(`normalizeWhitespace`) + presença de `NOT DEFERRABLE` + `assertEveryDeferrableIsNegated`, que percorre
**todas** as ocorrências de `DEFERRABLE` e exige o prefixo `NOT` em cada uma — sem lookbehind, sem
assumir layout. O piso `isPositive()` impede que a checagem passe por vacuidade se a migration parar de
declarar a constraint de timing.

### 14.4 🟡-4 / 🟡-5 — précondição do ADR §5.2 e lote de IT-53

Registradas em **§12.1** (precondição, com data, banco, query e resultado) e em **§10.1** (IT-53 em L0,
`ADR-023 §6` superado nesse ponto, ADR não editado).

### 14.5 Provas por mutação (as duas saídas de cada)

| # | Mutação aplicada | Saída A (esperado) | Saída B (controle negativo) |
|---|---|---|---|
| 🟡-1 | migration passa a declarar `owner_company_user_id UUID REFERENCES company_user(id) ON DELETE RESTRICT` **e** o `DROP` passa a usar um nome divergente (`folders_owner_console_id_fkey`), simulando o no-op silencioso | **IT-54.1 falha:** `Expected size: 1 but was: 2` listando as duas; **IT-54.2 falha:** `expected: 0 but was: 1`; o pin G-05 também falha (2 asserções) | com a migration restaurada: 7/7 no pin, 2/2 na IT-54 |
| 🟡-2 | migration com `ON DELETE CASCADE` na composta | `PersonalFolderGateIT` **4/4 verde** com uma **sonda temporária** que exige `ON DELETE CASCADE` no catálogo depois das demais — logo o gate **usa** a definição nova | com o DDL **à mão** (3ª cópia) restaurado, a pós-condição `isEqualTo(original)` **falha**: `expected … ON DELETE CASCADE / but was … ON DELETE RESTRICT`. A sonda e a sonda-controladora foram removidas depois |
| 🟡-3a | `NOT DEFERRABLE` quebrado em duas linhas | `SchemaAlignmentTest` **7/7 verde** | o pin **antigo** no mesmo código e na mesma migration: **1 falha**, `not to contain pattern: "(?is)(?<!NOT )DEFERRABLE"` — o falso-vermelho que motivou a correção |
| 🟡-3b | `NOT DEFERRABLE` → `DEFERRABLE` | — | `SchemaAlignmentTest` **falha**: `[NOT DEFERRABLE: DEFERRABLE adia a verificacao para o commit, abrindo janela]` |

**Fora de escopo desta correção, e por isso não feito** (para o orquestrador decidir): o outro 🟡 do
`REVIEW-ADR-023-022` §4.3 — `stripComments` remove `--` mas **não** `/* */`, e o pin concatena todas as
migrations em um único `String` em vez de assertar sobre o arquivo `V20260928001`. Furo **teórico**
(nenhuma migration do projeto usa comentário de bloco, verificado por varredura) e **não
load-bearing** (IT-54 agora fecha o mesmo gap estruturalmente), mas continua aberto.

---

# Entrada 3 — ADR-022 §3.1/§6, aplicada no lote L1 (filtro de visibilidade da raiz)

> Entrada de Delta Specs criada em 2026-09-28, na implementação do **lote L1**. L1 é o primeiro lote
> **de comportamento** da feature 022 (L0 foi schema puro). Nenhuma migration foi tocada: L1 muda
> **projeção**, não **persistência**.

## 15. Delta — RF-01 ganha a forma "ponto único" que o ADR escolheu

O RF-01 era escrito como um requisito ("a raiz nunca aparece"); a implementação o fixa como
**decisão de ponto de inserção**, que é o que o ADR §3.1 escolheu e o que a revisão precisa
de para auditar:

| Artefato | Onde | Papel |
|---|---|---|
| `HiddenStructuralRow` (novo, `document/impl/.../service/`) | `impl` | **Predicado único** de linha estrutural oculta: `isHiddenStructuralRow(FolderEntity)` (só `code = 'ROOT'`) e a sobrecarga `isHiddenStructuralRow(DocumentEntity, rootId)` (linha ancorada só na raiz, M-02). Private constructor, sem Lombok, sem dependência de `api/` fora do próprio domínio. |
| `FolderServiceImpl.projectFolderWindow` | `impl` | **Passo do `ProjectionStep` já existente** (o mesmo que faz `filterByLevels`/`resolveFolderLevels`). Cobre `filter` (F2), `children` (F8) e `tree` (F3) de uma vez, e por estar **dentro** do passo o `total` sai da lista já filtrada (INV-09). |
| `FolderServiceImpl.breadcrumb` | `impl` | Mesmo predicado, aplicado ao `FolderEntity` carregado de cada segmento do `path`. O primeiro segmento do `path` **é** o id da raiz; a pasta de primeiro nível passa a responder **1** crumb. |
| `DocumentServiceImpl.projectDocumentWindow` | `impl` | Mesmo predicado na sobrecarga de documento, com o `rootId` capturado **uma vez** por `requireReadableRoot(companyId)` em `filter`. Rede de segurança para M-02: hoje nenhum caminho de escrita produz a linha, e a lista nunca deve exibi-la se um dia produzir. |
| `FolderRepository` | `impl` | **Zero** método e **zero** query novas. `findRootByCompany` segue a única leitura de `code = 'ROOT'`, agora por id e só por caminho estrutural. |

**Por que o filtro mora no `ProjectionStep` e não no repositório.** O repositório tem dois tráfegos de
requisitos **opostos**: a listagem é orçada (1.000 candidatos, ordem total `(depth, name, id)`) e
precisa responder com o conjunto visível, enquanto `move` e `delete` são **cascata** e precisam da
ancestria inteira — o `path` de uma pasta de primeiro nível **contém o segmento da raiz**, e é esse
caminho que reescreve a subárvore. Um filtro no repositório não distingue os dois: corta a cascata.
A prova é a **IT-17** (§16.1), e ela é o **único teste de escrita** do lote — nenhuma IT de leitura
veria a cascata truncada.

**Por que esconder a linha não desliga o readiness (INV-08).** Esconder é exibição, não existência
(ADR §6 item 1). `requireReadableRoot` continua chamado em **todas** as 9 entradas de leitura de
`FolderServiceImpl` e nas 2 de `DocumentServiceImpl`; a mutação §16.3 prova que removê-lo é vermelho.
O `GET /{id}` da raiz continua **200** (IT-29) e as três escritas continuam `ROOT_IMMUTABLE` (IT-30) —
`RootRowExistenceIT`.

**O preço de 1/1000 candidato.** A raiz **é** candidata (gasta 1 dos 1.000 slots do orçamento) e
**não** é linha. Não "otimizamos" mudando a ordem da janela: a ordem total `(depth, name, id)` é a
garantia anti-duplicata entre janelas, e mexer nela trocaria uma invariante por economia de um
candidato. O custo está fixado por teste: `AclPerformanceIT.whenFolderListingIsWindowed_thenBudgetIsTheSame`
semeia **1.000 candidatos** e exige **999 linhas** — se o orçamento mudasse, o teste mudaria junto.

## 16. Delta — rastreabilidade do lote L1

| ID | Artefato | Lote | INV | O que fixa |
|---|---|---|---|---|
| **G-04** | `RootVisibilityGateIT` (9 testes) | L1 | INV-06, INV-09, INV-16, INV-08 | **Detector de reintrodução da raiz** em L1, não em L7 (R-6). Cobre F2 (4 variações de query), F3 (árvore completa + sub-raiz), F8 (filhos da raiz e de pasta de 1º nível) e F9 (1º nível e profundo), mais o readiness. Afirma ausência do id da raiz em **nenhum** payload e `total == itens filtrados`. |
| **IT-17** | `FolderSubtreePathRewriteIT` (3 testes) | L1, **escrito antes do código** | INV-07, INV-11 | `move` de pasta de **primeiro nível** reescreve `path`/`depth` da subárvore inteira **incluindo o segmento da raiz**; a linha da raiz não é truncada nem duplicada; a subárvore movida continua alcançável. |
| **UT-01..03** | `HiddenStructuralRowTest` (5) + `FolderServiceImplTest` (+6, −1) | L1 | INV-06, INV-09, INV-11 | Alvo é a **projeção do serviço**, não o mapper web: `total == itens`, `tree` sem nó raiz e sem ancestral sintético, `breadcrumb` de 1º nível com 1 crumb, `breadcrumb` de 2º nível com 2 crumbs, e o preço de 1/1000 fixado por asserção de estouro de orçamento. |
| **IT-01..03** | `RootVisibilityGateIT` (mesma classe; IDs no `@DisplayName`) | L1 | INV-06, INV-09 | Grid com `total` exato; árvore sem ancestral sintético (inclusive com `rootId` abaixo da raiz); breadcrumb de 1º nível com 1 item. |
| **IT-29/30** | `RootRowExistenceIT` (5 testes) | L1 | INV-06, INV-07 | `GET /{id}` da raiz **200** com `code = ROOT`; a linha continua fisicamente presente depois de todas as projeções; `rename`/`move`/`delete` (inclusive forçado) continuam `ROOT_IMMUTABLE`. |

### 16.1 Provas por mutação (as duas saídas de cada)

| # | Mutação aplicada | Saída A (esperado) | Saída B (controle / baseline) |
|---|---|---|---|
| **1** | **Filtro no `FolderRepository`** (`findSubtree` + `updateSubtreePaths` passam a operar sobre o prefixo de `path` **sem o segmento da raiz** — a leitura de "esconder a raiz" aplicada à **ancestria** em vez da linha) | **`IT-17` VERMELHA:** `whenFirstLevelFolderIsMoved_thenWholeSubtreeKeepsTheRootSegment` → `expected "/…0002/…0001/…0003/" but was "/…0001/…0003/"` — o descendente não foi reparentado. **`RootVisibilityGateIT` 9/9 VERDE** | Baseline: `IT-17` 3/3 e `G-04` 9/9 verdes. A leitura não vê a cascata truncada — é exatamente por isso que IT-17 é o único teste de escrita do lote e precede o código. |
| **2** | **Caminho que reintroduz a raiz**: `HiddenStructuralRow.isHiddenStructuralRow(FolderEntity)` passa a devolver `false` sempre | **`RootVisibilityGateIT` 5/9 VERMELHA:** F2 (grid com e sem `q`/paginação), F3 (`$[*].id` com a raiz de volta), F9 (ambos os breadcrumbs), `total` `expected:<4> but was:<5>`. **`AclPageProjectionIT` 6/16 VERMELHA:** `122→121` reverte para `121→122`, `251→252`, `31→32`, `$[0].id` volta a ser a raiz | Baseline: `G-04` 9/9 e `AclPageProjectionIT` 16/16 verdes. O detector fecha a classe de bypass "caminho novo que não passa pelo `ProjectionStep`". |
| **3** | **Readiness desligado pelo filtro**: `requireReadableRoot` removido de `filter`, `children` e `tree` (o `rootId` de `tree` passa a ler `findRootByCompany` direto) | **`RootVisibilityGateIT.whenRootIsNotReady_thenEveryFolderReadStillFailsClosed` VERMELHA:** `Status expected:<503> but was:<200>`. **`RootClosedIT` 3/6 VERMELHA:** `whenRootAbsent_thenReadRoutesFailClosedWithoutCreatingRoot`, `whenRootClosedWithoutManage_thenReadRoutesRequireHumanRepair`, `whenOnlyCrossCompanyManageExists_thenRootStateFailsClosed` — os três com `503 → 200` | Baseline: os dois verdes. Prova INV-08: esconder a linha **não** pode desligar o readiness. |

### 16.2 Recontagem da suíte (L1)

`mvn clean install -Dintegration.test.skip=false -Pintegration` → **BUILD SUCCESS**, **1535** testes,
**0 F / 0 E / 0 S**. Delta contra o baseline de **1508**: **+27**, reconciliado item a item —
`HiddenStructuralRowTest` **+5**, `FolderServiceImplTest` **+6 −1** (o `whenBreadcrumb_thenReturnOrdered`
fixava o comportamento antigo: 2 crumbs com a raiz na cabeça), `RootVisibilityGateIT` **+9**,
`RootRowExistenceIT` **+5**, `FolderSubtreePathRewriteIT` **+3**.

### 16.3 Testes de expectativa atualizados em L1 (regressões silenciosas, §6.2 itens 1 e 2 e afins)

O TASKS nomeia `AclPageProjectionIT` e `FolderControllerIT` BDD-12. A suíte completa achou **quatro
expectativas a mais** que fixavam o mesmo comportamento antigo; todas corrigidas em L1, **só de
expectativa** — nenhuma linha de filtro foi tocada para fazê-las passar:

| Teste | O que a expectativa antiga fixava | O que passou a fixar |
|---|---|---|
| `AclPageProjectionIT` (5 asserts + `withBase`) | `total` 122 / 252 / 32 / 6 e `content` 62, com a raiz contando como linha; `$[0]` da árvore = `FIXTURE_ROOT` com 1 filho | `total` 121 / 251 / 31 / 5 e `content` 61; `withBase` sem `FIXTURE_ROOT`; `$[0]` = o ramo aberto, com os 30 netos direto (sem ancestral sintético), e `doesNotContain(FIXTURE_ROOT)` |
| `FolderControllerIT` BDD-12 | breadcrumb de **dois** itens começando com `"Raiz"` | breadcrumb de **um** item, `$[0].id` = o id pedido e `$[0].name` = `"Pai"` |
| `FolderServiceAclTest.whenTree_thenNodesCarryEffectivePermission` (UT) | a **raiz** como nó raiz com `MANAGE` e 1 filho `READ` | a pasta de 1º nível `Filha` como nó raiz com `READ` e sem filho; `doesNotContain(root, hidden)` |
| `DocumentPermissionIT.whenMemberTrees_thenNodesCarryEffectivePermission` | `$[0].id = ROOT_A`, `$[0].children.length() = 2` | `$.length() = 2`, `$[0] = FOLDER_DEST` ("Destino" ordena antes de "Pasta") com 0 filhos, `$[1] = FOLDER_A`, ambos `READ` |
| `AclNPlusOneIT.whenFolderListingIsWindowed_thenOneBatchPerWindow` | `totalElements = 122` | `totalElements = 121` (o N+1 em si, uma query por janela, não mudou) |
| `AclPerformanceIT.whenFolderListingIsWindowed_thenBudgetIsTheSame` | `totalElements = 1000` (1.000 candidatos = 1.000 linhas) | `totalElements = 999` — **1.000 candidatos, 999 linhas**: o preço do §15 fixado por teste |
| `AclPerformanceIT.whenTreeIsWindowed_thenBudgetIsTheSame` | `$[0]` = raiz com 1 filho que tem 998 netos | `$[0]` = o ramo aberto com os **998** netos direto |

### 16.4 Efeito no cliente (quebra esperada, §6.2)

Já previsto no §6.2 item 7 e agora medido: o `total` de paginação **cai em 1** nos grids que incluíam
a raiz. Cliente que guardou a contagem precisa releitura. O frontend não precisou de mudança de
código: `flattenDriveTree` (`useDriveBrowse.ts`) achata o que vier, e amudança que o L1 entrega é
justamente a que o comentário do arquivo já descrevia — a pasta que a home cria é criada com
`parentId = null` e caía um nível abaixo da raiz, "no payload e fora da tela", obrigando o usuário a
clicar em "Raiz" para achá-la. Com o L1 ela aparece no primeiro nível da home. `npm run test:run`
(**871** testes, 100 arquivos) e `npm run build` verdes **no mesmo lote** (L1-09).

### 16.5 Fora de escopo em L1 (para o orquestrador)

- **`FolderServiceImpl.documentsInFolder` (F10)** não recebeu o predicado de documento: M-02 nomea
  `DocumentServiceImpl`, e nenhum caminho de escrita produz documento ancorado só na raiz
  (`RootCannotContainDocumentsException`). Fica anotado, não aplicado, para não alargar o diff.
- **`displayName` / `parentVisible` (M-07, Q-3)** e a tela de 503 (M-19) são de outros lotes; a
  **janela aceita** de L1 segue valendo (O-5) — entre L1 e L8 a listagem devolve pastas de 1º nível
  cujo `parentId` aponta para um id que ela nunca devolve.
- **Nenhuma migration tocada**, nenhum `FORE`/`CHECK` novo, nenhum seed novo. `SchemaAlignmentTest`
  7/7 verde sem alteração.

---

# Entrada 4 — Correção do `REVIEW-L1-022` (🔴 2 · 🟡 6), aplicada em 2026-09-28

> Entrada de Delta Specs criada na **correção do lote L1 já entregue**, autorizada pelo responsável
> técnico. `SPEC-022`, `ADR-022`, `ADR-023`, `PLAN-022` e `TASKS-022` **não** são editados.
> Nenhuma migration foi tocada; nenhum método ou query novo entrou em `FolderRepository`.
>
> Esta entrada **não** abre decisão de produto: registra o que foi decidido, o que foi medido e o
> que continua devendo.

## 17. Correção do relato de entrega — a assinatura real de `requireReadableRoot` (🟡-01)

O relatório de entrega do L1 afirmava que `requireReadableRoot` *"passou a devolver o `UUID` do id da
raiz"* e que a extração tinha ocorrido nos dois serviços. **A descrição estava errada; o código
está certo.** O que o código faz, verificado por leitura (não por relatório):

| Serviço | Assinatura | Extração | Retorno |
|---|---|---|---|
| `FolderServiceImpl:582` | `private FolderEntity requireReadableRoot(UUID companyId)` | **não há** `requireReadableRootEntity` neste arquivo — o método foi convertido diretamente para devolver a entidade | `FolderEntity` |
| `DocumentServiceImpl:370` | `private UUID requireReadableRoot(UUID companyId)` | **sim**, `requireReadableRootEntity(UUID)` em `:378` | `UUID` (delegador de uma linha sobre a entidade) |

**Por que os dois são diferentes, e por que está certo.** `FolderServiceImpl` precisa da entidade da
raiz (o `path` de prefixo, o `code`, o `id` para o `RootAccessStateReader`), logo devolver `UUID` e
recarregar seria um desperdício. `DocumentServiceImpl` precisa **apenas** o `rootId` para passar ao
predicado de linha de documento, e esse predicado corre **uma vez por `filter`**, não uma vez por
janela (ver §17.1). A assimetria é deliberada e não é um esquecimento: o requisito é "a checagem de
prontidão é a mesma nos dois", e ela **é** — os quatro passos são byte-idênticos
(`findRootByCompany` → `inheritPermissions` fechado → `requireAclAvailable` +
`rootAccessStateReader != null` → `state != null && state.isReady()`), e `RootAccessStateReaderImpl`
e a interface `RootAccessState` têm diff vazio.

**Registro que substitui a frase do relatório:** *"`requireReadableRoot` devolve a entidade da raiz em
`FolderServiceImpl` e o `UUID` em `DocumentServiceImpl`; só `DocumentServiceImpl` tem a extração
`requireReadableRootEntity`."* Os **9** call sites (7 em `FolderServiceImpl` — 244, 261, 285, 310,
312, 353, 387 — e 2 em `DocumentServiceImpl` — 213, 237) seguem preservados, e
`RootVisibilityGateIT.whenRootIsNotReady_thenEveryFolderReadStillFailsClosed` continua sendo a prova
direta de INV-08.

## 17.1 O ganho de N-1 no `filter` de documentos (🟡-02) — motivo real, não o declarado

O relatório de entrega perguntava se capturar `rootId` uma vez tinha alterado o número de chamadas ao
repositório. **Alterou, e para melhor** — mas o motivo é outro, e é este que muda a leitura de quem
for otimizar isso depois:

- `DocumentServiceImpl.filter:237` resolve `rootId` **uma vez**, **antes** de `scanProjected`, e o
  captura na lambda do `ProjectionStep`. Antes da mudança, `projectDocumentWindow` era chamado
  **uma vez por janela** (até 10) e cada chamada re-resolvia a raiz. O ganho é **evitar o N-1 do
  `requireReadableRoot` por janela**, não "o filtro precisa do id".
- A semântica é **fail-closed** e vale registrar: `rootId` é resolvido **antes** de qualquer janela,
  então um tenant não pronto nem abre a primeira janela. Coerente com INV-08.
- `AclNPlusOneIT.whenFolderListingIsWindowed_thenOneBatchPerWindow` é o teste que fixa "uma query de
  ACL por janela"; ele **não** fixa o número de leituras da raiz, e isso é uma lacuna conhecida de
  instrumentação, não um defeito.

## 17.2 Frontend — a raiz deixou de ser um nó, e o "mover para o topo" ficou sem dono (🔴-01)

O L1 mudou o payload de `tree`, e **dois** consumidores de `store.fetchTree()` fora do `BrowseView`
tratavam a raiz como nó. Nenhum lote de `TASKS-022` §2..§9 os menciona (`grep` por
`FolderTreeSelect` e `FolderMoveDrawer` retorna **zero** ocorrências), e a suíte frontend não pegou
nada porque **mockava payloads que o backend de L1 não produz mais**.

| Consumidor | Antes de L1 | Correção aplicada |
|---|---|---|
| `FolderTreeSelect.vue` (seletor de pasta do upload) | renderizava a raiz como `<option disabled>` e imprimia a dica `folders.docForm.rootDisabled` (*"A raiz é só navegação. Documentos exigem uma pasta."*) **incondicionalmente** | a raiz deixou de ser um nó: **saiu** o `isRoot`, o `:disabled`, o `:title` e a dica. A chave `folders.docForm.rootDisabled` foi **removida** de `pt-BR` e `en-US` (não há mais frase para dizer). `aria-describedby` passa a apontar só para o erro, que é o único elemento auxiliar que existe |
| `FolderMoveDrawer.vue` (destinos de mover) | a raiz **era** o destino de topo: sem ela, **mover uma pasta para o primeiro nível ficava impossível pela UI**, embora o backend continue aceitando `destinationParentId` | **entrada sintética "Primeiro nível"** no topo do `radiogroup`, com o valor sendo o **id da raiz**, derivado de `resolveTopLevelId(tree)` |

**Decisão de forma, e por quê — "entrada sintética", não "topo do destino = primeiro nível".**
`FolderMoveDTO.destinationParentId` é `@NotNull` e `FolderServiceImpl.doMove` recusa `null`
("destinationParentId is required"). Não existe, portanto, "primeiro nível" como valor: o destino do
topo **é a linha da raiz**, por id. E o id da raiz **não é publicado por nenhum endpoint** — a SPEC
declara "**não há endpoint novo**" (§API) — mas ele é **derivável**: o pai de qualquer pasta de
primeiro nível **é** a raiz, e `tree` (sem `rootId`) sempre começa no primeiro nível. Daí
`resolveTopLevelId`: o primeiro nó de profundidade 1 nomeia a raiz; se a árvore não expõe nenhuma
pasta de primeiro nível, a função devolve `null` e o drawer **diz que o destino não está disponível**
em vez de oferecer um controle quebrado.

**O que essa entrada sintética NÃO é**, para que ninguém a leia ao contrário:

- não é um **nó** da árvore: não entra em `flatNodes`, não carrega `depth`, não é devolvido por
  `tree`, e a G-04/`RootVisibilityGateIT` continua provando que nenhum payload tem um nó de raiz;
- não é um **ancestral sintético** no sentido de L8-02 — aquele é um nó de *navegação* que finge
  ser pasta; este é uma **entrada de destino** que representa o nível, e some quando o drawer fecha;
- não tem **nome de raiz**: o rótulo é fixo (`folders.move.topLevel`) porque a raiz não tem nome de
  produto neste sistema;
- ela **não** recria a capacidade perdida: mover para o primeiro nível já era válida e continua
  válida. O breaking change #10 da SPEC proíbe arrastar a *área pessoal* (L8-03), **não** mover
  *para* o topo. O que L1 havia tirado do usuário era uma capacidade que a SPEC não autorizou a
  remover.

**Dívida nomeada que essa escolha deixa (não fechada aqui):** se o tenant **não** tiver nenhuma pasta
de primeiro nível visível, o id da raiz não é derivável e o destino "primeiro nível" não é
oferecido. Fechar isso exige a raiz vinda da API — `parentVisible` (L6-02) informa que o pai é
invisível mas **não** o nomeia, e nenhum item de L6/L8 publica o id. **Registrado como dívida, com o
gatilho nomeado:** a primeira linha de §8 cujo gatilho seja "a raiz precisa ser identificável pelo
cliente" deve resolvê-la, e o sintoma observável é o `move-dest-top-level-unavailable` aparecendo em
um tenant com pastas.

**Esta dívida é um estreitamento de cobertura, e não um "não é regressão".** A frase anterior dizia
"não é regressão de L1" e se contradizia na mesma linha: antes de L1 o destino de topo era
**incondicional** (a raiz era um nó da lista, logo `resolveTopLevelId` era uma leitura direta); hoje
ele é **condicional** a haver uma pasta de primeiro nível visível. O destino não *desaparece* no caso
comum, mas a garantia saiu de "sempre" para "sempre que exista", e uma capacidade entregue
incondicionalmente não pode voltar como condicional sem que isso esteja escrito. Por isso é dívida e
não bug: **o caso que motivou a feature não a sofre** (`FolderServiceImpl.create:164` resolve
`parentId == null` para a raiz, então toda pasta criada na home é de primeiro nível — o tenant do
relato *tinha* a pasta que ele não via), e um tenant sem nenhuma pasta não tem linha na listagem, logo
o drawer nem abre. O ramo em que ela morde é estreito e real: um usuário com **pasta de profundidade
≥ 2 visível e nenhum nó de profundidade 1 visível** (ramo fechado com `inherit_permissions = false`
mais grant direto num nó profundo). Aí `tree` devolve o nó profundo como topo, `resolveTopLevelId`
devolve `null`, e o drawer **diz** "destino indisponível" em vez de oferecer controle quebrado. O
comportamento degradado é honesto e o sintoma é nomeado, mas a correção exige **contrato de API** — a
raiz nomeada na API — que a SPEC proíbe nesta entrega (§API: "não há endpoint novo"). Daí ser dívida
com gatilho, e não defeito do lote.

## 17.3 Suíte frontend que fixava o contrato antigo (🔴-01, segunda metade)

O veredito do review sobre `useDriveBrowse.spec.ts` está confirmado e era o achado mais importante do
🔴-01: os testes **afirmavam** o comportamento antigo (`expect(names).toEqual(['Raiz'])` com o
comentário *"the premise of the defect"*, e `toContain('Raiz')` *"flattening adds the child, it does
not replace the parent"*) e ficavam verdes **só porque o mock era irreal**. Corrigidos, junto com
todos os outros specs que afirmavam a raiz listada:

| Spec | Correção |
|---|---|
| `useDriveBrowse.spec.ts` | payload do `tree` passa a começar no primeiro nível (`parentId` = id da raiz, `depth: 1`); breadcrumb e `findById` deixam de devolver `code: 'ROOT'`; as 4 asserções que fixavam a raiz listada foram reescritas; o cabeçalho do teste registra **por que** o payload mudou e o que a mutação prova |
| `FolderTreeSelect.spec.ts` | fixture sem raiz; o teste "desabilita a raiz com dica" foi **substituído** por "oferece só pastas reais" + "não imprime frase sobre a raiz" + "ARIA válido sem a dica" |
| `FolderMoveDrawer.spec.ts` | fixture sem raiz; "noop" e "sem warning de ACL" passam a usar `move-dest-top-level` (ou seja, passam a testar o destino real); **novos**: move para o primeiro nível envia `destinationParentId` = id da raiz; e o estado "sem pasta de primeiro nível" é dito, não oferecido |
| `FolderBreadcrumb.spec.ts` | a trilha começa em `depth: 1` — a breadcrumb de primeiro nível tem **um** item e nenhum crumb de raiz (F9/IT-03) |
| `FolderTreeView.spec.ts`, `useFolderStore.spec.ts`, `BrowseView.spec.ts`, `BrowseViewListingState.spec.ts`, `dataTableCompact.spec.ts` | fixtures de `tree` com nós de primeiro nível |
| `folder.spec.ts` | **mantido** o `isRoot(root)`: `GET /folders/{id}` continua **200** para a raiz (IT-29) e `FolderListView.canRename` depende dele. O fixture é o payload de `findById`, **não** o de uma listagem — e isso está escrito no topo do arquivo. Acrescentados os testes de `resolveTopLevelId` (deduz, e devolve `null` em vez de adivinhar) |

**Duas coisas que este lote deliberadamente NÃO tocou**, para que a ausência não vire esquecimento:

1. **`folders.breadcrumb.root` ("Raiz")** continua no rótulo do primeiro item da barra de breadcrumb.
   Ele **não** é um nó: o botão emite `null` e leva à **home** (o topo da árvore), e a barra não
   carrega o id da raiz. O renomear/remodelar esse rótulo é **L8-02** ("a navegação de topo passa a
   ser a própria tela"), que este lote não implementa.
   **Imprecisão a registrar para L8-02 (🟢, dono nomeado `TASKS-022:252`):** no topo da tela a barra
   diz **"Raiz"** como página atual enquanto a listagem **logo abaixo** mostra **pastas de primeiro
   nível** — o rótulo nomeia um contêiner que não é exibido. Não é nó fantasma, não publica id e não
   quebra navegação (é imprecisão de rótulo, não defeito), mas quem consumir L8-02 deve saber que o
   texto e a lista **não** falam do mesmo lugar. Confirmado que `FolderBreadcrumb.vue` **não** foi
   tocado por este lote.
2. **Nome de pasta "Raiz"** criado por usuário é dado, não nó estrutural: `isRoot` distingue por
   `code`, não por nome, e nada no lote passa a filtrar por nome.

## 17.4 A lacuna de detector do L1, e o que realmente a fecha (🔴-02)

O review mediu cinco mutações e concluiu que **nada** no lote pegava o filtro no repositório, e que
`IT-17` — declarado em `TASKS-022` L1-02 como *"o único teste de escrita do lote […] é ele que
reprova o filtro posto em `FolderRepository`"* — **não** reprova. **A conclusão está certa e a
alegação do relatório de entrega estava errada.** O que segue é a medição re-executada, com
`mvn install -pl document/impl -am` **antes** de cada rodada de IT (a armadilha do jar velho foi
evitada e está registrada em §17.6).

### 17.4.1 Por que a alegação original estava errada, e por que G-04 **não podia** pegar a mutação A

`G-04` é o detector de **reintrodução**: ele afirma que a raiz **não** aparece no payload. Com o
filtro no repositório, ela de fato não aparece — então G-04 verde **não** é um defeito do G-04, é a
propriedade dele. `IT-17` não pegava pelo motivo que o review deduziu: a raiz **nunca entra no
conjunto reescrito** (o `oldPrefix` é o `path` da pasta movida, e `/root/` não casa com
`/root/LEVEL_1/%`), logo `rootCount() == 1` e `pathOf(root) == "/root/"` passavam **trivialmente**.

**A lacuna real não era "G-04 é ruim": era que o lote não tinha detector de _lugar errado_ para
nenhuma das duas.** Fechada nesta correção, com o par abaixo — e a lição é Brain (`§Brain`).

### 17.4.2 Os dois detectadores que faltavam

| Detector | Onde | O que fixa | Mutação que rejeita |
|---|---|---|---|
| **O preço** | `RootVisibilityGateIT.whenTheBudgetFoldersPlusTheRoot_thenTheListingIsRefused` (novo) | 1.000 pastas + a raiz = **1.001 candidatos** ⇒ o grid é recusado com 503 genérico. A raiz é **candidata**, não **linha** (INV-11) | filtro no repositório: a raiz deixa de ser candidata, a contagem cai para 1.000 e o grid responde **200** |
| **A exatidão da cascata** | `FolderSubtreePathRewriteIT.whenSubtreeIsMoved_thenExactlyTheSubtreeRowsAreRewritten` (novo) | o conjunto de linhas reescritas é **exatamente** a subárvore: nenhuma pulada, nenhuma fora (a raiz acima de todas), lido **direto da tabela** e não pelo endpoint exercitado (R-11 §0.2 item 3) | cascata que reescreve um conjunto diferente do que devia |
| **A ordem total** | `RootVisibilityGateIT.whenTheGridIsPaged_thenTheTotalOrderIsPreserved` (novo, 🟡-06) | a **sequência** do grid paginado é `(depth, name, id)`, com fixture adversarial (profundidade 2 chamada `Aaa`, profundidade 1 chamada `Zzz`) | trocar o `ORDER BY` da janela |
| **O breadcrumb da própria raiz** | `RootVisibilityGateIT.whenBreadcrumbOfTheRootItself_thenItIsEmpty` (novo, 🟢-03 do review) | o breadcrumb da raiz é lista **vazia** — a raiz não é o próprio crumb, e é isso que `isAtRoot` do cliente lê | fazer a raiz ser o próprio crumb |

### 17.4.3 Mutação D, na forma do review, é um **mutante equivalente** — e isso é a lição

O review aplicou, em `updateSubtreePaths`, um filtro da forma `code <> 'ROOT'` e concluiu que "nada
pega". **Reproduzido: `IT-17` 4/4 verde, `G-04` 12/12 verde, `AclPageProjectionIT` 16/16 verde** — e
continuará verde para sempre. Não é um buraco do teste: é um **mutante equivalente**, porque o
conjunto reescrito nunca continha a raiz. **Nenhum teste pode rejeitar um mutante equivalente**, e a
pergunta honesta não é "por que o teste não pegou" e sim "esta mutação representa um defeito que o
usuário sentiria?". A resposta é não.

A mutação que **é** um defeito — a **cascata truncada**, o prefixo de `path` sem o segmento da raiz,
que é a leitura "esconder a raiz" aplicada à **ancestria** em vez da linha — é vermelha, e por dois
caminhos independentes dentro de `IT-17`:

- `whenFirstLevelFolderIsMoved_thenWholeSubtreeKeepsTheRootSegment` → `expected "/…0002/…0001/…0003/" but was "/…0001/…0003/"`;
- `whenSubtreeIsMoved_thenExactlyTheSubtreeRowsAreRewritten` (novo) → *"the cascade must touch the moved
  subtree and nothing else"*, `Expecting actual: [ …0001 ] to contain exactly in any order: [ …0001,
  …0003, …0004, …0005 ]` — isto é, **3 das 4 linhas da subárvore foram silenciosamente puladas**,
  o que a leitura passiva da sobrevivência da raiz nunca poderia mostrar.

### 17.4.4 Uma correção ao review: a mutação A **já** era rejeitada, em `AclPerformanceIT`

O review uuidou `AclPerformanceIT` fora da medição. Com o filtro no repositório,
`AclPerformanceIT.when1001FolderCandidates_thenEleventhWindowIsRefused` fica **vermelho**
(`Status expected:<503> but was:<200>`) e `whenFolderListingIsWindowed_thenBudgetIsTheSame` também
(fixaria 1.000 linhas em vez de 999). **Portanto a afirmação "nada no lote pega a mutação A" é
verdadeira para G-04/IT-17/`AclPageProjectionIT` e falsa para o lote como um todo** — a defesa já
existia, em um gate de orçamento que ninguém olhou. O que faltava era o detector **no gate do L1**,
para que a invariante do lote não dependesse de um gate de outro lote; foi isso que o teste novo
acrescentou, e é por isso que agora **G-04** também fica vermelho.

### 17.4.5 Quadro consolidado das mutações (re-executado, `install -pl document/impl -am` antes de cada rodada)

| # | Mutação | Site | G-04 | IT-17 | AclPageProjectionIT | AclPerformanceIT |
|---|---|---|---|---|---|---|
| **A** | filtro de raiz na listagem do tenant | `FolderRepository.findCompanyWindow:102` | 🔴 **11/12** (o teste do preço) | 🟢 4/4 | 🟢 16/16 | 🔴 **1** (o 1.001) |
| **B** | filtro na janela de subárvore | `findSubtreeWindow:150` | 🟢 | 🟢 | 🟢 | 🟢 |
| **C** | filtro na leitura de cascata | `findSubtree:173` | 🟢 | 🟢 | 🟢 | 🟢 |
| **D-literal** | `code <> 'ROOT'` na escrita da cascata | `updateSubtreePaths:192` | 🟢 | 🟢 | 🟢 | 🟢 — **mutante equivalente** (§17.4.3) |
| **D-real** | cascata truncada (prefixo sem o segmento da raiz) | `updateSubtreePaths:192` | 🟢 12/12 | 🔴 **2/4** | 🟢 16/16 | 🟢 |
| **E** (controle) | filtro **desligado** em `HiddenStructuralRow:41` | `impl/service` | 🔴 **5/12** | 🟢 4/4 | 🔴 **10/16** | — |

**Sobre B e C:** seguem verdes, e **são mutantes equivalentes pelo mesmo motivo de D-literal** — a
ancestria do `move` é lida por `findSubtree(companyId, locked.getPath(), …)`, cujo prefixo é o `path`
da própria pasta movida, então a raiz jamais é candidata da leitura de cascata. Um filtro de raiz
nesse ponto **não** trunca nada. Eles foram medidos e registrados como tales, para que a próxima
revisão não os reporte como buraco.

## 17.5 🟡-03, 🟡-04, 🟡-05 — fechadas por Constatação, sem mudança de código

- **🟡-03 (BDD-12 não enfraqueceu)**: conferido item a item. O assert novo é `$.length() == 1` **e**
  `$[0].id == id` **e** `$[0].name == "Pai"` — tamanho e identidade. O breadcrumb da **própria raiz**
  é lista vazia (o `path` da raiz tem um único segmento, que é o próprio id, e o predicado o remove),
  e lista vazia é coerente com `isAtRoot` do frontend (`trail.length === 0` ⇒ a tela **é** o topo).
  **Nada a fazer**; registrado para que a próxima leitura não trate "lista vazia" como bug.
- **🟡-04 (por que o caso F3 de `FolderControllerIT` foi mantido)**: agora escrito **no próprio
  arquivo**, onde o próximo dev vai procurar — o javadoc do teste diz que é um teste de
  mapeamento controller→DTO, que `FilterStep` é um parâmetro lambdado de `scanProjected` e que o
  controller nunca executa (logo é **verde por construção**, que é a propriedade correta), e que
  **a discriminação real com BDD-12 não é mock-vs-não-mock** (os dois são mock) e sim a **forma**:
  BDD-12 mockava um payload cuja forma o L1 mudou e portanto fixava comportamento observável; F3
  mocka um payload cuja forma o backend agora nunca produz. O fixture sintético (`depth: 0`,
  `parentId: null`) está marcado com o aviso explícito de **não** ser lido como "o backend ainda pode
  devolver a raiz no topo" — que é a leitura que desfaria o filtro.
- **🟡-05 (`total` da árvore não existe)**: conferido no contrato — `tree` devolve
  `List<FolderTreeNode>`, **não** `Page`, logo **não há `total`** para conferir. O substituto é o
  **tamanho da lista**, e `AclPageProjectionIT` confere a estrutura exata: `$[0].id == FOLDER` **e**
  `$[0].children.length() == 30`, mais `doesNotContainAnyElementsOf(hidden)` e
  `doesNotContain(FIXTURE_ROOT)`. A troca de `$[0] = FIXTURE_ROOT + 1 filho` por
  `$[0] = FOLDER + 30 netos` **é** a discriminação correta: sob o filtro antigo `$[0]` seria a raiz.
  **Nada a fazer.** A melhoria de estilo sugerida (`doesNotContain` → `containsExactlyInAnyOrderElementsOf`)
  fica como dívida nomeada de estilo, não como sinal.

## 17.6 A armadilha do `-pl` sem `-am` (registro operacional, com a lição)

Toda mutação deste lote toca `document/impl`, e toda prova por mutação exige
`./mvnw -o -q install -pl document/impl -am -DskipTests` **antes** de rodar a IT. Sem o `install`, a
IT roda com o **jar já instalado** em `~/.m2` e produz **falso-verde** — foi o que fez a alegação
original de L1-02 parecer verdadeira numa primeira leitura. A regra generaliza: **em projeto Maven
multi-módulo, mutação só é prova depois de `install -pl <módulo> -am`**, e o `-q` esconde o
`BUILD SUCCESS`, então o `echo` explícito do `install` faz parte do protocolo.

## 17.7 Recontagem da suíte

`mvn clean install -Dintegration.test.skip=false -Pintegration` → **BUILD SUCCESS**, **1539** testes,
**0 F / 0 E / 0 S** (unit **907**, IT **632**). Delta contra os 1535 do L1: **+4**, reconciliado
item a item — `RootVisibilityGateIT` **+3** (o preço, a ordem total, o breadcrumb da própria raiz) e
`FolderSubtreePathRewriteIT` **+1** (a exatidão da cascata). `FolderServiceImplTest` mantém a mesma contagem: UT-01 mudou de
`@DisplayName` e ganhou um comentário, **não** ganhou teste, porque um teste unitário com repositório
stubado **não consegue ver** um `ORDER BY` — a ordem é fixada onde ela é produzida, na IT.

Frontend: `npm run test:run` → **100 arquivos / 878 testes** verdes (baseline 871, **+7**:
`FolderTreeSelect` 4→6, `FolderMoveDrawer` 5→8, `folder.spec` 6→8; os demais specs mudaram de fixture
sem mudar de contagem) e `npm run build` → `✓ built`.

## 17.8 Fechamento dos gaps residuais do `REVIEW-L1-022-CONFIRMATION`

O `REVIEW-L1-022-CONFIRMATION` aprovou o L1 com **1 retratação** e deixou gaps residuais. Esta seção
registra o fechamento deles. Nenhum deles é 🔴; todos são de **cobertura** ou de **honestidade do
artefato**.

### 17.8.1 GAP 1 🔴 latente — o `parentId` de primeiro nível não era fixado por teste algum

`SPEC-022:189` manda: *"Uma pasta de primeiro nível devolve `parentVisible = false` e `parentId` =
id da raiz."* O `parentId` **é publicado** — o `FolderWebMapper.toTreeNodeDTO` copia o pai físico
verbatim, e `SPEC-022:469` explica por quê (`parentVisible` só existe para qualificar um id que a
listagem nunca devolve). O cliente deriva o id da raiz **dele**:
`resolveTopLevelId(tree)` (`folder.ts:76-83`) lê o `parentId` do primeiro nó de `depth === 1` e o
envia como `destinationParentId` ao mover para o topo. Antes deste fechamento, **nenhuma IT afirmava
esse contrato contra payload real** — a única ocorrência de `parentId` + `jsonPath` em `*IT.java` era
`FolderControllerIT:297`, um mapper com serviço mockado no `findById`, nunca no `tree`.

O furo concreto: o implementador de **L6-01** tem a asserção "`parentVisible = false` em primeiro
nível" e pode satisfazê-la emitindo `parentId = null` + `parentVisible = false`. Nada fica vermelho,
`resolveTopLevelId` devolve `null` em **todo** tenant, o drawer perde o destino de topo e a falha é
**silenciosa** (a UI só mostra "destino indisponível"). O backend também não notaria:
`FolderServiceImpl.tree:322-329` monta a hierarquia por "pai ausente do mapa", e um pai `null` também
está ausente — a mesma deformação silenciosa dos dois lados.

**Fechado** por
`RootVisibilityGateIT.whenFirstLevelFolderIsProjected_thenItPublishesTheRootIdAsParent` (novo, +1
teste): para os nós de `depth 1` do `tree`, `parentId` **igual ao id da raiz lido por JDBC**, não
pela constante de fixture (a constante só provaria que o fixture concorda consigo mesmo; a linha do
banco prova que o valor é a raiz **física** — uma constante desatualizada após um reparo de raiz
mandaria o cliente para um id inexistente). A seleção usa `code = 'ROOT'`, o mesmo predicado que a
projeção oculta, e não `parent_id IS NULL`, que passaria mesmo se a linha deixou de ser a raiz
estrutural.

**Prova por mutação** — `FolderWebMapper.toTreeNodeDTO` mascarando `parentId` de `depth == 1`:

```
./mvnw -o -q install -pl document/web/internal -am -DskipTests
./mvnw -o verify -pl bootstrap -Pintegration -Dit.test=RootVisibilityGateIT
→ [ERROR] Tests run: 13, Failures: 1, Errors: 0, Skipped: 0
→ whenFirstLevelFolderIsProjected_thenItPublishesTheRootIdAsParent:139
  JSON path "$[0].parentId" expected:<b0000000-0000-4000-8000-000000000002> but was:<null>
```

13 testes, **1 vermelho — o novo**. O corpo impresso na falha mostra os dois nós de `depth 1` com
`parentId: null` e o de `depth 2` com o pai intacto, ou seja, a mutação é exatamente a do L6 e o
assert a pega. Restore com `diff` vazio e baseline reconferido 13/13.

**`parentVisible` NÃO é afirmado aqui, e essa é a escolha correta:** o campo é **RF-06, lote L6**, e
`FolderTreeNodeDTO` ainda não o tem (`grep -rn parentVisible backend/` → **0**). Inventar o campo
agora violaria a regra de não implementar L2..L8 e criaria contrato antes do lote dono. A asserção de
`parentVisible = false` **pertence a L6-01** e é registrada aqui como gatilho nomeado. O que L1 fixa é
a **pré-condição** de RF-06: o `parentId` de primeiro nível aponta para a raiz. L6 pode então
qualificá-lo; não pode mais apagá-lo em silêncio.

### 17.8.2 GAP 3 🟡 — o assert mascarado por compensação, no `AclPerformanceIT`

`whenFolderListingIsWindowed_thenBudgetIsTheSame` ficava **verde** sob a mutação A, e a
`REVIEW-L1-022-CONFIRMATION` §2 mediu por quê: os dois erros se compensam. Com 1.000 candidatos a raiz
é candidata-e-não-linha, e 1.000 candidatos respondem 999 linhas; com o filtro no repositório são 999
candidatos e 999 linhas. O número "bate" nos dois estados — a asserção só fixava
`candidatos − 1 = linhas`, que é aritmética, não evidência.

**Fechado** reescrevendo o teste como `whenFolderListingIsWindowed_thenTheRootCostsExactlyOneCandidate`:
ele passa pela **fronteira nos dois sentidos**, que é o único lugar onde um único candidato muda a
resposta.

- raiz + branch + **998** descendentes = **1.000 candidatos** → 200, 999 linhas (a raiz é candidata, não linha);
- +1 descendente (999) = **1.001 candidatos** → **503**.

Com o filtro no repositório a raiz deixa de ser candidata, a segunda chamada vê 1.000 e responde
**200**. **Prova por mutação** (filtro `AND f.code <> :hiddenCode` em `FolderRepository.findCompanyWindow`,
parâmetro **ligado**, para não cair no falso-vermelho do JPQL inválido — armadilha registrada em
`REVIEW-L1-022-CONFIRMATION` §2):

```
./mvnw -o -q install -pl document/impl -am -DskipTests
./mvnw -o verify -pl bootstrap -Pintegration -Dit.test=AclPerformanceIT,RootVisibilityGateIT
→ AclPerformanceIT:201  whenFolderListingIsWindowed_thenTheRootCostsExactlyOneCandidate
                         Status expected:<503> but was:<200>
→ AclPerformanceIT:212  when1001FolderCandidates_thenEleventhWindowIsRefused
                         Status expected:<503> but was:<200>
→ RootVisibilityGateIT:271  whenTheBudgetFoldersPlusTheRoot_thenTheListingIsRefused
                         Status expected:<503> but was:<200>
→ Tests run: 29, Failures: 3
```

O teste que era mascarado está na lista de vermelhos. O par se sobrepõe a
`when1001FolderCandidates_thenEleventhWindowIsRefused` **de propósito**: aquele fixa o teto e a
mensagem; este fixa o teto como **fronteira de um par**, que é a única forma que fixa o preço.
Separados, cada um ficaria meio-cego do jeito que este ficou.

**A lição, generalize:** assertar o **resultado** (o total) é o que produziu a máscara; assertar o
**mecanismo** (o preço, o custo) é o que a quebra. Brain: `atlas-complemento-do-detector-cego-por-construcao`.

### 17.8.3 GAP 4 🟡 — o `.txt` do Failsafe reporta 0 testes em toda classe com `@Nested`

**A escolha: invariante de contagem por XML, com script que a aplica.** Não foi escolhida a correção do
plugin, e o motivo é objetivo.

**Causa raiz, identificada:** [SUREFIRE-3356]. Containers `@Nested` compartilham o `sourceName` da
classe externa; o Surefire abria e fechava um *test set* para cada container aninhado, o que zerava as
estatísticas do `.txt` da classe externa. O **XML** continuava correto porque acumula pelo *history
map*. Corrigido pelo **PR apache/maven-surefire#3454**, mesclado em **2026-09-14** — depois do
**3.6.0** (publicado 2026-08-31), que é a última release. **Verificado por bytecode**: o
`surefire-junit-platform-3.6.0.jar` não contém `isSurefireTestSetContainer`, o método que o PR
introduz. **Não há release com a correção**, e atualizar o plugin para uma não-released seria trocar
risco conhecido por risco desconhecido em toda a suíte do reactor, por um defeito que só afeta um
arquivo de saída cosmético.

**Alcance real — maior do que o review reportou.** Não é só `AclPerformanceIT`. São **5 classes** com
`@Nested` e, portanto, **99 testes** subnotificados por quem conta `.txt`:

| Classe | `.txt` | XML |
|---|---|---|
| `AclPerformanceIT` | 0 | 16 |
| `PermissionApplicationServiceImplTest` | 0 | 41 |
| `AclResolutionSnapshotServiceTest` | 0 | 19 |
| `AclManageGuardTest` | 0 | 15 |
| `FolderOwnerMappingTest` | 0 | 8 |

**O que foi feito:** `backend/scripts/count-tests.py` é agora a **contagem oficial** do reactor. Ele
enumera **todos** os `*-reports` de surefire **e** de failsafe (o `bootstrap` roda os dois e os dois
somam), conta por **XML**, e — este é o ponto — **compara com o `.txt` de cada classe e falha** se
alguma divergir sem causa explicada. A lista de `@Nested` é lida do **código**, não mantida à mão: uma
classe nova que declara `@Nested` entra sozinha, e o gate continua valendo sem ninguém lembrar de
atualizar nada. Divergência sem `@Nested` é tratada como **desconhecida** e derruba o exit code.

```bash
cd backend
python3 scripts/count-tests.py          # com breakdown por módulo
python3 scripts/count-tests.py --quiet  # só o total; exit 1 se F/E/S ou divergência desconhecida
```

**Invariante registrada:** *a contagem de testes do Atlas ECM é feita pelo `TEST-*.xml`; o `.txt` do
Surefire/Failsafe não é fonte confiável enquanto o SUREFIRE-3356 não tiver release, e toda classe com
`@Nested` tem o `.txt` zerado.* Isto vale tanto para o gate de CI quanto para a contagem manual — e
explica a armadilha das três contagens erradas nesta sessão: quem leu `.txt` viu 0 e quem globa
`*IT.java` sem `TEST-` também não chega lá.
