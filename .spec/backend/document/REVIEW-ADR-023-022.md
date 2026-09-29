# REVIEW-ADR-023-022 — Revisão da aplicação do ADR-023 ao lote L0 (feature 022)

| Campo | Valor |
|---|---|
| **Veredito** | **APPROVED com correções 🟡** |
| **Severidade** | 🟡 Atenção (nenhum bloqueia o lote; 3 itens devem ser fechados antes do L2) |
| **Contagem** | 🔴 **0** · 🟡 **6** · 🟢 **5** |
| **Match com a Spec** | **Sim.** M-12/M-12a, IT-51/52/53, pin G-05, rollback nomeado, contagem de dívidas 13 e as 2 asserções ajustadas correspondem ao ADR-023 §5/§6 e ao DELTA-SPEC §8..§13. Nenhum over-engineering, nenhum requisito ausente. |
| **Data** | 2026-09-28 |
| **Base de análise** | `git status` (feature 022 inteira untracked, `git diff` disponível só para `SchemaAlignmentTest`), leitura direta das 2 migrations, dos 3 ITs novos, dos 2 ITs ajustados, do `SchemaAlignmentTest`, dos artefatos Surefire/Failsafe e medição direta em PostgreSQL 16 real. |

---

## 0. Resumo executivo

A decisão do ADR-023 está **corretamente implementada**. O furo cross-tenant está fechado em banco, e — o
que importa mais — a garantia **não** depende do pin textual: existe prova estrutural em `pg_constraint`
contra banco migrado de verdade (`AclSnapshotConsistencyIT`) e prova semântica em IT de banco real
(IT-51/52/53). O pin G-05 é **textual e frágil**, como o próprio ADR advertise, mas a fragilidade é
atenuada por dois guardas independentes.

Medi o essencial em PostgreSQL 16 real (container `atlas-ecm-postgres`, banco descartável criado e
removido) e **confirmei empiricamente** as 3 afirmações que a revisão tinha como suspeita: o nome gerado
pelo Postgres para a FORE simples, a gramática de `MATCH`, e a forma da mensagem de violação que motivou
a alteração da asserção pré-existente.

**Nenhum 🔴. Aplique os 3 itens 🟡 marcados "antes do L2" e o lote fecha.**

---

## 1. Ordem das migrations (foco 1) — ✅ VERIFICADO, SEM RISCO REAL

### O que verifiquei

| Verificação | Resultado |
|---|---|
| `identity/dbupdate` está em `spring.flyway.locations`? | **Sim** — `application.properties:3` lista `company,identity,organization,metadata,document,access-control`. A afirmação do ADR §5.1 ("já está") confere. |
| O Flyway ordena por versão ou pela ordem das locations? | Por **versão**, globalmente entre todas as locations. A ordem da lista é irrelevante. `20260925001 < 20260928001` → habilitadora primeiro. |
| Colisão de versão entre contexts? | **Nenhuma.** 27 versões únicas em 6 diretórios (ver §5, item 8). `V20260925001` só existe em `identity`. |
| `outOfOrder` configurado? | **Não** — default `false`. Consequência: se alguém renumerar a habilitadora para cima de `20260928001`, o Flyway **recusa** (não aplica fora de ordem) e/ou o DDL falha com `42883`. Falha alto, em boot. |
| O gate de ordem cobre? | **Cobre, duas vezes, em níveis diferentes:** `SchemaAlignmentTest` compara `flywayVersion(enabler) < flywayVersion(ownerColumn)` sobre os **caminhos reais dos arquivos**; `AclSnapshotConsistencyIT` compara `installed_rank` no **banco migrado** — que é a ordem *efetiva*, não a nominal. |

### Veredito

**Não há risco.** A dependência da FORE composta em relação ao habilitador é protegida por três
barreiras independentes, e a falha em qualquer uma delas é **ruidosa**, nunca silenciosa:

1. Renumeração que quebre a ordem → recusa do Flyway ou `42883` no boot;
2. `SchemaAlignmentTest` falha na comparação de versão;
3. `AclSnapshotConsistencyIT` falha no `installed_rank` e no `pg_constraint` do habilitador.

A interleave de diretórios que você levantou **não temLASTRO** — o Flyway não itera locations em ordem,
_itera o conjunto resolvido por versão_. Não há cenário em que a interleaving quebre a ordem.

**Nenhum achado.** Registro como 🟢 (§4.5) apenas a nota de que `installed_rank` só tem sentido em
greenfield — que é exatamente onde a IT roda (Testcontainers), então a aserção é válida.

---

## 2. O `DROP CONSTRAINT IF EXISTS folders_owner_company_user_id_fkey` (foco 2) — 🟡

### 2.1 O nome está certo — medido

Criei uma tabela `folders` real e adicionei `owner_company_user_id uuid REFERENCES company_user(id)`:

```
B AUTO-NAME: folders_owner_company_user_id_fkey
```

O Postgres gera `<tabela>_<coluna>_fkey`, que é **exatamente** o nome que a migration derruba. O `DROP`
não é no-op no caminho que importa. ✅

### 2.2 Atomicidade entre os passos 1 e 3 — confirmada por construção

Você perguntou se a coluna plain permite um dono cross-tenant entre o passo 1 e o passo 3. **Não**, e por
três razões, nenhuma delas dependendo de configuração:

- O Flyway executa **cada migration em uma única transação** (default `executeInTransaction=true`, não
  sobrescrito em `application.properties`). Os quatro passos são atômicos.
- `ACCESS EXCLUSIVE` no `folders` está retido do passo 1 ao fim — nenhuma escrita concorrente entra.
- mesmo que um `INSERT` indevido occurresse, o passo 3 (ou a própria transação) abortaria.

**Confirmado. Nenhum achado.** Vale registrar, porém, que essa atomicidade depende do default do Flyway:
se alguém um dia puser `executeInTransaction=false` (justificativa: evitar transações longas em DDL
grande), a migration **passa a ter uma janela**. Isso não é um problema atual, é uma armadilha futura
— 🟢 (§4.5).

### 2.3 🟡-1 — Se a FORE simples existir com **outro** nome, o `DROP` é no-op silencioso e **ninguém percebe**

Medi o mecanismo:

```
NOTA:  restrição "folders_owner_console_id_fkey" da relação "f2" não existe, ignorando
C after-wrong-DROP still-exists: 1
```

O `DROP` errado emite `NOTICE` e **segue**. E o pior: **nenhum teste da suíte afirma que a FORE simples
sumiu.** `AclSnapshotConsistencyIT` conta `conname = 'fk_folders_owner_same_tenant' = 1`; `IT-51` conta
que a composta rejeita. Nenhum dos dois afirma `folders_owner_company_user_id_fkey` **ausente**.

**Gravidade real: 🟡, não 🔴** — e é importante ser exato sobre por quê. Se a FORE simples sobrevive com
outro nome, a composta **ainda é adicionada** no passo 3, e portanto **a garantia de mesmo-tenant continua
intacta**. O dano é:
- duas fontes para a mesma garantia, exatamente o que o ADR §3.2 says que se quer evitar ("Uma fonte, um
  nome");
- a FORE simples órfã é redundante mas **não contradiz** nada (mesma ação `RESTRICT`), então não há
  comportamento errado — só entulho de schema que ninguém vê.

**Correção sugerida** (uma linha, em `AclSnapshotConsistencyIT`):
```java
Integer simpleOwnerFk = jdbcTemplate.queryForObject(
    "SELECT COUNT(*) FROM pg_constraint WHERE conrelid = 'folders'::regclass "
        + "AND conname = 'folders_owner_company_user_id_fkey'", Integer.class);
assertThat(simpleOwnerFk)
    .as("ADR-023 §3.2: uma fonte, um nome. A FORE simples nao pode sobreviver a migration")
    .isZero();
```

**Nota sobre o desenho**: o dev adotou o "passo 4 sempre", que é a **recomendação pragmática que o próprio
ADR §5.1 oferece** ("adotar o passo 4 sempre… torna a migration robusta às duas situações"). Então o
desvio do ADR não é desvio. O que falta é a **observabilidade** da rareza.

---

## 3. As 3 provas por mutação (foco 3) — ✅ AUDITADAS, TODAS REAIS

### (b) A discriminação IT-51 vs IT-52/IT-53 — **correção por desenho, não defeito**

Confiro pela estrutura dos arquivos, não pelo relato:

| Artefato | Depende de compositeness? | Por quê |
|---|---|---|
| IT-51 (3 testes) | **Sim** | Asserção explícita de `SQLState == "23503"` **e** de `psql.getMessage().contains("fk_folders_owner_same_tenant")`. Com a FORE simples restaurada, o `INSERT` cross-tenant é aceito → `assertThatThrownBy` não casa → **os 3 falham**. O nome da constraint na mensagem é o que amarra o teste à constraint **nomeada**, não só "deu erro". |
| IT-52 (4 testes) | **Não** | Só verifica que escritas **válidas** são aceitas. Passa com FORE simples, composta, ou nenhuma. **É o espelho positivo, e é exatamente por isso que ele não deve depender da correção** — o objetivo dele é provar que a mitigação *não quebrou* a árvore corporativa. Se IT-52 dependesse de compositeness, seria uma redundância de IT-51, não uma prova. |
| IT-53 (3 testes) | **Não** (por desenho) | Ver foco 5. |

**Veredito: correto.** Um gate que só falha quando a mitigação está presente não distingue "a mitigação
funciona" de "o fixture existe". A separaçãoIT-51 (semântica da constraint) / IT-53 (semântica da query
de detecção) é a separação certa, e o ADR §6 a pede explicitamente.

### (c) `MATCH SIMPLE` → `MATCH FULL` — confirmei que a mutação foi executada **com a gramática correta**

Este era o ponto que mais duvidava, e a resposta é **não há como a mutação ter dado 10/10 com 23503 se
tivesse sido aplicada na posição errada**. Medi as duas posições em PostgreSQL 16:

```sql
-- posição ERRADA (MATCH antes de FOREIGN KEY):
CREATE TABLE f4 (..., CONSTRAINT fk4 MATCH FULL FOREIGN KEY (...) REFERENCES cu (...));
ERROR:  syntax error at or near "MATCH"      --> SQLSTATE 42601
```

```sql
-- posição CORRETA (MATCH depois de REFERENCES), owner IS NULL, company_id NOT NULL:
ALTER TABLE f6 ADD CONSTRAINT fk6 FOREIGN KEY (company_id, owner_company_user_id)
    REFERENCES cu2 (company_id, id) MATCH FULL ON DELETE RESTRICT;
INSERT INTO f6 VALUES (..., company_id NOT NULL, NULL);
ERROR:  insert or update on table "f6" violates foreign key constraint "fk6"
DETAIL:  MATCH FULL does not support mixing of null and non-null key values.   --> 23503
```

Ou seja: `MATCH FULL` na posição correta produz `23503` justamente porque `MATCH FULL` exige que **todos**
os campos referenciados sejam NULL quando **qualquer** um é — e `company_id` é `NOT NULL`. Logo **toda**
escrita de pasta corporativa e de raiz quebra. **10/10 quebrando com 23503 é aritmeticamente a única
saída possível** daquela mutação, e é consistente com os 3+4+3 = 10 testes. O relato do dev é
confiável, e a descoberta do `42601` também (confirmei o código de erro exato).

### (a) composta → simples: o pin G-05 falha

Estruturalmente verificável sem rodar: `OWNER_FOREIGN_KEY_STATEMENT` captura
`ADD CONSTRAINT fk_folders_owner_same_tenant ... ;` e exige
`FOREIGN KEY (company_id, owner_company_user_id)`. Trocar o par por `FOREIGN KEY (owner_company_user_id)`
faz `containsPattern` falhar. Confirmado por leitura. ✅

**Achado: 🔴 0 · 🟡 0 · 🟢 0** nesta seção. As três provas são reais e bem discriminadas.

---

## 4. O pin do G-05 é textual — FRAGILIDADE (foco 4, PRIORIDADE MÁXIMA) — 🟡

Esta é a seção que mais importa, então vou ao ponto antes do detalhe.

### 4.1 Veredito direto

> **Um comentário `--` NÃO satisfaz o pin. Um comentário `/* */` SIM.**

O pin **não** lê `pg_constraint` nem `information_schema` — é substring/regex sobre o texto do SQL
concatenado, como o ADR advertiu. **Mas** as migrations passam por `stripComments(sql)` antes do regex,
e `stripComments` corta do `--` até o fim da linha:

```java
private static String stripComments(String sql) {
    for (String line : sql.split("\n")) {
        int comment = line.indexOf("--");
        out.append(comment < 0 ? line : line.substring(0, comment)).append('\n');
    }
}
```

Isso responde à preocupação que você levantou — e a preocupação era bem posta, porque **o dev escreveu
64 linhas de comentário** (linhas 1–94 de `V20260928001`) que citam `fk_folders_owner_same_tenant`,
`uq_company_user_company_id_id`, `MATCH FULL`, `ON DELETE RESTRICT`, `NOT VALID`, `DEFERRABLE` e
`company_user (company_id, id)` — **todos** os tokens que o pin casa. Sem o `stripComments`, o pin seria
**inteiramente insatisfazível por comentário** e seria inútil. Com ele, os comentários ficam fora do
casamento.

**Ressalva honesta e residual:** `stripComments` **não** remove comentários de bloco `/* */`. Verifiquei
por varredura que **nenhuma** migration do projeto usa sintaxe de bloco, hoje. Então o furo é
**teórico e fechado por convenção, não por mecanismo**.

### 4.2 Por que a fragilidade não é 🔴: existem dois guardas estruturais

O pin é o backstop do TD-01, mas **não é o único lugar que prova a compositeness**:

1. **Estrutural, em banco migrado de verdade** — `AclSnapshotConsistencyIT` consulta
   `pg_constraint WHERE conrelid='folders'::regclass AND conname='fk_folders_owner_same_tenant'`
   (= 1) e o equivalente em `company_user` (= 1). Isto é o catálogo do Postgres, não texto.
2. **Semântico, em IT de banco real** — IT-51 (rejeita com 23503 + nome da constraint), IT-52 (não
   derruba raiz nem corporativa), IT-53 (detecção nomeada).

Ou seja: **mesmo que o pin fosse satisfeito por um comentário de bloco, a FORE simples restaurada
falharia IT-51 (3/3) e falharia `AclSnapshotConsistencyIT`.** O pin é redundante-e-defensivo, não
load-bearing. Isso rebaixa a fragilidade de 🔴 a 🟡.

### 4.3 🟡-2 — Endurecimento barato do pin (3 itens, ~10 linhas)

| # | Fragilidade | Impacto | Correção |
|---|---|---|---|
| a | `stripComments` não remove `/* */` | Um comentário de bloco poderia satisfazer o pin sozinho | Estender `stripComments` com um `Pattern.compile("(?s)/\\*.*?\\*/")` antes do corte por linha. Beneficia **todos** os pins do arquivo, não só este. |
| b | O pin concatena **todas** as migrations num único `String` e usa `.findFirst()` | Uma `fk_folders_owner_same_tenant` declarada em **outro** arquivo passaria o pin, mesmo que `V20260928001` não a declarasse | O pin já localiza `V20260928001` por `findMigration` — passar a assertar o `readFile(ownerColumn)` **daquele arquivo**, em vez da concatenação |
| c | O pin **não** proíbe uma FORE simples **separada** (nomeada, não inline) convivendo com a composta | Redundância de schema invisível (ver §2.3) | `doesNotContainPattern` para `FOREIGN\s+KEY\s*\(\s*owner_company_user_id\s*\)` sobre a concatenação |

O item (c) é o mesmo buraco de §2.3 visto pelo outro lado. **As duas correções fecham o mesmo gap** — se
você implementar a asserção de ausência em `AclSnapshotConsistencyIT` (§2.3), o (c) fica parcialmente
redundante, mas continua útil no pin estático (que roda sem Docker).

### 4.4 O que o pin faz **melhor** que o mínimo do ADR

O ADR §6 propôs "asserção estática de que o nome aparece e que o alvo `(company_id, id)` está lá". O dev
entregou **mais** que o mínimo:

- verifica **ausência** de `MATCH FULL`, `NOT VALID` e `DEFERRABLE` (o ADR não pediu);
- verifica que a coluna nasce **plain** (portanto não há FORE embutida nem `ROLLBACK` ambíguo);
- verifica a **propriedade do diretório** (habilitadora em `identity`, coluna+FORE em `document`) — que
  é o que garante a coerência de bounded context;
- verifica a **ordem de versão** sobre caminhos reais, não sobre nomes de arquivo em string.

### 4.5 🟡-3 — Falso-positivo de formatação no `DEFERRABLE` (o único defeito real do pin)

```java
.doesNotContainPattern("(?is)(?<!NOT )DEFERRABLE")
```

O lookbehind `(?<!NOT )` tem largura fixa de 4 caracteres e pressupõe `NOT` **imediatamente** seguido de
**um espaço**. A migration atual escreve `NOT DEFERRABLE` em uma linha, então passa. Mas um simples
reformat — Prettier, `sqlfluff`, ou um editor com wrap em 80 colunas — produz:

```sql
NOT
    DEFERRABLE;
```

e aí os 4 caracteres antes de `DEFERRABLE` são `\n` + espaços, o lookbehind **casa**, e o gate falha com
`Expecting actual: "… NOT\n    DEFERRABLE …" not to contain pattern '(?<!NOT )DEFERRABLE'` — uma mensagem
que não dá nenhuma pista de que o problema é formatação.

Isto é o oposto de um falso-verde: é um **falso-vermelho**, e é irritante, não perigoso. Mas em um gate
que roda em todo build, atrito gera bypass. Correção: trocar o lookbehind por uma checagem estrutural
— `doesNotContainPattern("DEFERRABLE")` combinado com
`containsPattern("(?i)NOT\\s+DEFERRABLE")` **já** cobre o caso (o `contains` garante que todo
`DEFERRABLE` está precedido de `NOT` apenas se não houver outro). Se quiser manter a distinção, use
`(?<!(?i)NOT\\s)DEFERRABLE` com lookbehind de largura variável — que o Java **não** suporta — ou
remova a asserção redundante e deixe `containsPattern("(?i)NOT\\s+DEFERRABLE")` falar.

**Veredito final do foco 4: 🟡. O pin é mais robusto que o ADR propunha, não é satisfazível por
comentário `--`, e a sua fragilidade não é load-bearing porque dois guardas estruturais independentes
existem em banco real. Hardenize (a)/(b)/(c) e (3), e ele fecha.**

---

## 5. IT-53 fabrica a violação desligando a mitigação (foco 5) — ✅ MECANISMO CORRETO

### 5.1 O gate testa o gate, não o fixture — e está escrito por quê

O mecanismo (`withOwnerForeignKeyRemoved`) faz exatamente a separação correta:

- **mitigação = a constraint** (impede a violação a partir de agora);
- **o que se prova = o SQL de detecção** (acha o nó morto em base já violada).

Isso é o ADR §6, item IT-53, literalmente: *"a constraint é a mitigação, o gate é a detecção nomeada em
base já violada"*. Sem o `DROP`, IT-53 seria um tautologia — testaria que um banco limpo está limpo. O
`DROP` é o que **transforma o gate em teste**.

### 5.2 O `DROP` falhar silenciosamente dá verde falso? — **NÃO. Falha alto. Verifiquei.**

Essa era a preocupação central do foco e o dev a addresses explicitamente:

```java
private void withOwnerForeignKeyRemoved(Runnable body) {
    assertThat(ownerForeignKeyExists())
        .as("a mitigacao precisa estar no lugar para o gate poder desliga-la")
        .isTrue();                                                   // <-- portão de ENTRADA
    inOwnTransaction.executeWithoutResult(... "ALTER TABLE folders DROP CONSTRAINT fk_folders_owner_same_tenant");
    // ...
}
```

Três camadas:

1. **Pré-condição verificada na entrada** — `ownerForeignKeyExists()` consulta `pg_constraint`. Se a
   mitigação não está lá, o teste **falha na asserção**, não passa.
2. **`DROP` sem `IF EXISTS`** — se a constraint sumisse entre a asserção e o `DROP`, o `ALTER` lança e o
   teste falha. Não há caminho para "constraint ausente + gate verde".
3. **Pós-condição verificada na saída** — o `finally` re-adiciona e **reafirma** `ownerForeignKeyExists()`,
   com a mensagem *"este gate nao pode enfraquecer o schema"*.

### 5.3 O pior caso de uma interrupção entre `DROP` e re-`ADD` é **vermelho, não verde**

Se a JVM morrer entre o `DROP` e o `finally` (o DDL é **commitado**, não revertido — o
`TransactionTemplate` faz commit), aconstraint fica ausente para o resto da vida do container. Consequência
para as outras ITs: **IT-51 falharia** (o `INSERT` cross-tenant passaria a ser aceito → `assertThatThrownBy`
não casa). Ou seja, o dano é um **build vermelho falso**, não um verde falso. Isso é a direção correta de
falhar. E `FolderOwnerSameTenantIT` não tem asserção de pré-condição da FK — mas também não precisa: a
ausência da constraint se manifesta como **falha** dela, não como sucesso.

### 5.4 🟡-4 — A terceira cópia da definição da FK pode divergir em silêncio

`PersonalFolderGateIT` **reescreve à mão** o DDL da constraint no `finally` (linhas 202–205):

```java
"ALTER TABLE folders ADD CONSTRAINT fk_folders_owner_same_tenant "
+ "FOREIGN KEY (company_id, owner_company_user_id) "
+ "REFERENCES company_user (company_id, id) ON DELETE RESTRICT NOT DEFERRABLE"
```

Essa é a **terceira** cópia da definição (a primeira é a migration, a segunda é o rollback nomeado no
DELTA-SPEC §11 e no cabeçalho da migration). E `ownerForeignKeyExists()` só conta `conname` — **não**
compara `pg_get_constraintdef`. Portanto: **se a migration mudar a definition (diz o `ON DELETE`, larga o
par, remove o `NOT DEFERRABLE`) e alguém não atualizar esta string, `PersonalFolderGateIT` continua
verde** recriando a definition **antiga** — e testando o gate contra um schema diferente do de produção.
Como o `AclSnapshotConsistencyIT` só conta `conname = 1`, também não veria.

Isto é a **única** fragilidade estrutural real que encontrei no lote. Correção barata:

```java
// antes do DROP
String originalDef = constraintDef();   // SELECT pg_get_constraintdef(oid) ...
// ... no finally, depois do ADD
assertThat(constraintDef())
    .as("o DDL restaurado tem de ser o da migration, nao uma copia desatualizada")
    .isEqualTo(originalDef);
```

**Nota positiva** que merece registro: a purga dos nós mortos antes do re-`ADD` está **correta e
necessária** — `ADD CONSTRAINT` revalida todas as linhas, e deixar os ofensores causaria falha no
restore. E o comentário justifica a purga como semanticamente correta (nó morto não tem o que
salvar), não como conveniência. Isso é raciocínio de.fixture, não de muleta.

### 5.5 O escopo do arquivo

`PersonalFolderGateIT` contém **só** IT-53, com javadoc explícito declarando que IT-42/IT-49/IT-50 são L7
e não estão aqui. Veredito no foco 7.

---

## 6. As 2 asserções que a decisão invalidou (foco 6) — ✅ AS DUAS SÃO LEGÍTIMAS

### 6.1 `FolderOwnerUniquenessIT` — **consequência inevitável, não teste dobrado**

Isto é a que exigia prova, e a prova é direta. Medi a mensagem real do Postgres com FORE **composta**:

```
ERRO:  update or delete on table "cu" violates foreign key constraint "fk" on table "fo"
DETAIL:  Key (company_id, id)=(aaaa...0001, 1111...1111) is still referenced from table "fo".
```

Observe: a mensagem nomeia **o par** `(company_id, id)`. **A coluna `owner_company_user_id` não aparece
como coluna isolada em lugar nenhum da mensagem.** Com a FORE simples, o `DETAIL` era
`Key (owner_company_user_id)=(...) is still referenced from table "folders"` — ou seja, a coluna era o
que nomeava a causa.

Portanto a asserção anterior (`contains("owner_company_user_id")`) **não podia** sobreviver: ela affirmava
uma propriedade da **mensagem do banco**, e a decisão mudou a chave. O dev trocou por
`contains("fk_folders_owner_same_tenant").contains("folders")` e **declarou a razão no `.as()`**, que é
exatamente o comportamento correto: a mudança é documentada no ponto onde ela acontece.

**Veredito: legítima. Não é "mudar teste pré-existente para passar"** — é *o teste estava afirmação sobre
uma mensagem que a decisão mudou, e o teste foi atualizado para afirmar sobre a mensagem nova*. O
comportamento testado (`ON DELETE RESTRICT` falha alto, a área pessoal sobrevive) está inalterado e
continua asseverado nas linhas 220–224.

**🟢 (nítido, não mereceticket):** `assertThat(...).contains("fk_folders_owner_same_tenant").contains("folders")`
— o segundo `contains` é **redundante**, porque `"fk_folders_owner_same_tenant"` **contém** a substring
`"folders"`. A segunda asserção não restringe nada. Inofensivo; só registre que ali não há prova de
mais nada. (Cuidado ao remover: se um dia o nome da constraint mudar, `contains("folders")` sozinho
ainda seguraria a tabela — mas hoje ele não está segurando nada.)

### 6.2 `AclSnapshotConsistencyIT` 26→27 — **ancorar é melhor que contar. Confirmo, e por um motivo que o dev não deu**

A contagem exata é boa e eu a verifiquei por fora: **27 versões únicas** nos 6 diretórios de migration
(company 2, identity 7, organization 2, metadata 1, document 8, access-control 7), o que bate exatamente
com `assertThat(applied).isEqualTo(27)`. E a justificativa do comentário do dev é a melhor possível: *"o
tenant root convergence migration … é 25, a personal area owner column … é 26, e o ADR-023 enabler … é 27
— the only versions added since"*. Cada número tem nome. Isso é exatamente o que o bug `acl-seed-tenant-no-root`
ensinou.

Mas a pergunta que você fez ("ancorar é melhor que contar?") tem resposta mais forte do que a que o dev
deu, e vale registrá-la:

**Ancorar não substitui contar — ancorar é o que torna a contagem *informativa*.** Uma asserção
`isEqualTo(27)` que falha com "expected 27, got 28" obriga o operador a abrir o `flyway_schema_history` e
contar no olho **qual** migration é a nova. Uma asserção ancorada que falha com *"uq_company_user_company_id_id
must be applied, and before V20260928001"* diz **qual** e **por quê**. O `installed_rank` é o segundo
benefício, e é o mais defensivo: ele afirma a **ordem efetiva**, não a nominal. Um `flywayVersion(enabler) < flywayVersion(owner)`
nomes de arquivo prova a *intenção*; `installed_rank` prova o *fato*. Os dois estão lá.

**Veredito: ancorar é melhor. Mantenha as duas coisas.** A âncora de versão **deve** ser a que falha
primeiro, e a contagem exata deve ficar como rede secundária. É a hierarquia correta.

**🟢 (higiene):** esse único método agora carrega **quatro** responsabilidades não relacionadas —
contagem total, existência da migration de snapshot, ordem/presença do ADR-023, e existência das duas
constraints no catálogo. É a **terceira** cópia do bloco "provar que a migration do ADR está aplicada" (a
segunda é o pin estático). Um dia um dos dois some e o outro vira a única fonte sem ninguém perceber. Não
é 🔴 nem 🟡 agora; é dívida de coesão de teste.

---

## 7. IT-53 em L0 é escopo errado? (foco 7) — ✅ **ACEITAR**, com uma correção documental

### 7.1 O ADR diz L7; o dev fez L0. Quem está certo?

**O dev.** E por um motivo que o ADR nãoSubscriptionscribiu e que é decisive:

O ADR colocou IT-53 em L7 **junto de IT-49/IT-50**, e a razão declarada do agrupamento é organizacional
("junto do resto de G-01"). Mas **IT-53 é a única das três que é co-necessária com a mitigação que L0
entrega** — ela consulta e (para fabricar a violação) **depende da existência de
`fk_folders_owner_same_tenant`**. It-51 e it-52 já foram escritas em L0, sobre a mesma fixture
(`AbstractIT` + `seedAclFixtureRows()`) e pelo mesmo padrão. Deixar IT-53 para L7 significaria entregar a
**mitigação sem a detecção nomeada por 7 lotes**, contra o argumento do próprio ADR §6 ("o gate é a
detecção em base já violada") e contra o DELTA-SPEC §11 ("é por isso que ele não pode ser dispensado
como redundante só porque a constraint existe"). O custo marginal é **uma classe**; o benefício é **7 lotes
de janela fechada**.

O ADR é de 2026-09-28 e o próprio §6 marca a destination como recomendação, não obrigação
(`[A CONFIRMAR] recomendado, não obrigatório` — no G-05; a tabela de IT-53 é mais categórica, mas o
princípio de decisão do ADR §7 é "L0 é o lote certo, e é o limite duro é L2").

### 7.2 Risco de cada opção

| Opção | Risco |
|---|---|
| **Aceitar em L0** (recomendado) | **Documental**: o ADR §6 continua dizendo "L7, ao lado de IT-49/IT-50", e o DELTA-SPEC §10 diz "G-01 (escrito em L0)". **As duas fontes discordam**, e ambas estão no `.spec/`. Um agente futuro que leia só o ADR vai procurar IT-53 no L7 e concluir que falta. Mitigação: uma linha no ADR §6 (ou uma nota no DELTA-SPEC) dizendo "implementada em L0 por dependência da mitigação; reagrupar em L7 apenas como convenção de leitura". |
| **Reverter para L7** | ** substantivo**: reabre a janela cross-tenant silenciosa por 7 lotes; e reintroduz a dependência que o ADR tentou remover. Não compensa. |

**Veredito: aceitar. Corrigir a inconsistência ADR §6 × DELTA-SPEC §10 — 🟡-5.**

### 7.3 O javadoc de aviso está no lugar certo

`PersonalFolderGateIT`Lines 34–39 declaram exatamente o escopo parcial e por quê, sem se desculpar. Isso é
correto e é o que torna a decisão de lote auditável. Nenhum achado.

---

## 8. Contagem de testes (foco 8) — ✅ **1506 CONFIRMADO POR ARTEFATOS**

### 8.1 A reconciliação

Auditei os 19 diretórios de relatórios Surefire/Failsafe diretamente:

| Diretório | Classe | Testes | F/E/S |
|---|---|---|---|
| access-control/api | surefire | 79 | 0/0/0 |
| access-control/impl | surefire | 237 | 0/0/0 |
| access-control/web/internal | surefire | 28 | 0/0/0 |
| bootstrap | surefire | 10 | 0/0/0 |
| bootstrap | failsafe | 607 | 0/0/0 |
| commons/api | surefire | 4 | 0/0/0 |
| commons/impl | surefire | 24 | 0/0/0 |
| company/impl | surefire | 80 | 0/0/0 |
| document/api | surefire | 9 | 0/0/0 |
| document/impl | surefire | 125 | 0/0/0 |
| identity/impl | surefire | 133 | 0/0/0 |
| metadata/api | surefire | 18 | 0/0/0 |
| metadata/impl | surefire | 26 | 0/0/0 |
| metadata/web/internal | failsafe | 2 | 0/0/0 |
| organization/api | surefire | 12 | 0/0/0 |
| organization/impl | surefire | 33 | 0/0/0 |
| registration/impl | surefire | 23 | 0/0/0 |
| registration/web | surefire | 6 | 0/0/0 |
| security/impl | surefire | 50 | 0/0/0 |
| **TOTAL surefire (unit)** | | **897** | **0/0/0** |
| **TOTAL failsafe (it)** | | **609** | **0/0/0** |
| **TOTAL** | | **1506** | **0/0/0** |

**897 + 609 = 1506. Confere exatamente com o número do dev.** E os três diretórios que somem da primeira
tabela (`access-control/web/internal`, `metadata/web/internal`, e o segundo `failsafe-reports`) existem —
minha contagem inicial os perdeu por `maxdepth` insuficiente, não por ausência. Todos os 19 diretórios
estão presentes.

### 8.2 Nenhum diretório `*-reports` desapareceu

Verifiquei os 23 módulos com `src/test/java` (em `maxdepth 5`, para cobrir `*/web/internal`):

- 5 sem relatórios: `company/api` (0 arquivos de teste), `document/web/internal` (0), `identity/api` (0),
  `organization/web/internal` (0), `security/api` (0). **Todos com zero fontes de teste** — não há
  cobertura perdida, não há suíte parcial.
- Os 18 restantes têm relatórios, com contagem de arquivos de teste **coerente** com as classes reportadas
  (ex.: `document/impl` = 11 arquivos = 11 classes; `identity/impl` = 12 = 12; `bootstrap` = 73 arquivos,
  70 classes failsafe + 2 surefire + 1 gate).

**Sintoma de suíte parcial: ausente.** Os `mtime` dos 19 diretórios caem em **19:24–19:28** de
2026-09-28, com todo surefire **antes** de todo failsafe — a assinatura de **uma única execução completa e
coerente** (reactor `clean install -Pintegration`), não de execuções parciais empilhadas.

### 8.3 A reconciliação dos +11 está **correta**, e a premissa errada era a minha

O desvio de 1499 → 1506 se resolve assim, e **cada parcela é verificável por artefato**:

| Parcela | Valor | Verificação |
|---|---|---|
| Os 3 ITs novos são **10 testes**, não 3 | +10 | `FolderOwnerSameTenantIT`=3, `FolderOwnerSameTenantPositiveIT`=4, `PersonalFolderGateIT`=3 — lido direto dos `TEST-*.xml` |
| O pin novo é **+1** teste unitário | +1 | `SchemaAlignmentTest` tem **7** `@Test` no fonte e **7** `<testcase>` no XML (contagem direta) — logo rodou completo, e o pin está entre eles |
| **Total do delta** | **+11** | 10 + 1 |
| Logo o baseline real era | **1495** | 1506 − 11 |
| Seu número esperado | 1499 | **Errado em +4** |

**Veredito: a reconciliação do dev está certa; o erro de 1499 era meu.** A premissa "1 IT = 1 teste" que
você acrescenta ao meu número está errada, e a decomposição em 10 + 1 está **exata**. E o dev foi
**transparente** ao declarar a reconciliação em vez de absorver o delta.

**🟢 (nítido, mas registro):** o dev re-baselined de 1499 para 1495 **implicitamente**, sem dizer "seu 1499
estava errado em 4". Isso é um ponto de honestidade epistêmica que valemarcar num relatório, porque
"1506 vs 1499" sem a reconciliação explícita seria lido como "contei errado de novo". O dev contou certo
e apontou o erro de quem perguntou. Omissão de prosa, não de método.

---

## 9. Inventário de achados

### 🔴 Críticos — **0**

Nenhum. O lote pode seguir.

### 🟡 Atenção — 6

| # | Local | Problema | Impacto | Correção |
|---|---|---|---|---|
| 🟡-1 | `AclSnapshotConsistencyIT:295-351` | Nenhum teste afirma que a FORE **simples** está **ausente**. Se ela sobreviver com outro nome, o `DROP IF EXISTS` é no-op **silencioso** e nada vê | Duas fontes para a mesma garantia (contra ADR §3.2). **A garantia em si permanece íntegra** — a composta é adicionada de qualquer forma | `assertThat(simpleFkCount).isZero()` — 1 linha |
| 🟡-2 | `SchemaAlignmentTest.stripComments` + `whenOwnerFkDefined_...` | `stripComments` não remove `/* */`; o pin concatena todas as migrations e não amarra a FORE ao arquivo `V20260928001` | Pin satisfazível por comentário de bloco; FORE em outro arquivo passa | (a) estender `stripComments`; (b) assertar sobre `readFile(ownerColumn)` |
| 🟡-3 | `SchemaAlignmentTest`, `doesNotContainPattern("(?is)(?<!NOT )DEFERRABLE")` | Lookbehind de largura fixa 4 pressupõe `NOT ` em uma linha. Reformat quebra o gate com mensagem sem pista | **Falso-vermelho** em reformatação futura; atrito no gate | Remover a asserção redundante; `containsPattern("(?i)NOT\\s+DEFERRABLE")` já cobre |
| 🟡-4 | `PersonalFolderGateIT:202-205` + `ownerForeignKeyExists():212-217` | O `finally` **reescreve à mão** o DDL da constraint; a verificação só conta `conname`, não compara `pg_get_constraintdef` | **3ª cópia** da definição da FK pode divergir da migration em silêncio, e o gate passa a testar um schema diferente do de produção | Comparar `pg_get_constraintdef` antes do `DROP` e depois do `ADD` |
| 🟡-5 | `ADR-023 §6` × `DELTA-SPEC §10` | ADR diz que IT-53 é **L7, ao lado de IT-49/IT-50**; DELTA diz "escrito em L0". Fontes do `.spec/` discordam | Agente futuro lê o ADR, procura IT-53 no L7, conclui que falta | Uma linha no ADR §6: implementada em L0 por dependência da mitigação |
| 🟡-6 | ADR §5.2, precondição `[A CONFIRMAR]` | O dev **não** executou a query de precondição. **Eu executei** (ver §10) e ela passa no único banco persistente alcançável — mas a verificação não está no registro do dev | Risco baixo (corrigível com `flyway repair`), mas o ADR pediu a query explicitamente e ela não foi registrada | Registrar o resultado da query no relatório do dev |

### 🟢 Sugestões — 5

| # | Local | Observação |
|---|---|---|
| 🟢-1 | `FolderOwnerUniquenessIT:216-217` | `contains("folders")` é **redundante** — `"fk_folders_owner_same_tenant"` já contém `"folders"`. A segunda asserção não restringe nada |
| 🟢-2 | `AclSnapshotConsistencyIT:295-351` | O método carrega 4 responsabilidades não relacionadas (contagem, snapshot, ordem do ADR, constraints). Duas cópias do bloco "provar que a migration do ADR está aplicada" (esta + o pin). Débito de coesão |
| 🟢-3 | `V20260928001` (bloco `DO`) | `conrelid = 'folders'::regclass` resolve por `search_path`. Padrão já estabelecido em `V20260910006`, então é consistente — mas passa a ser uma dependência de "o schema é o default" em duas migrations. Se `spring.flyway.schemas` um dia for setado, ambas falham |
| 🟢-4 | `V20260928001` | Atomicidade entre os passos 1–3 depende do default `executeInTransaction=true` do Flyway. Se alguém desligar isso (justificativa: transação curta em DDL grande), a migration ganha uma janela. Vale um comentário de uma linha |
| 🟢-5 | Relatório do dev | A reconciliação 1499→1506 está certa, mas o baseline foi re-definido implicitamente. Dizer "seu 1499 estava errado em 4" é o que torna o número auditável |

---

## 10. O que eu verifiquei que o dev não checou

Além dos itens 🟡-1 a 🟡-6:

1. **A precondição do ADR §5.2 — EU EXECUTEI.** O ADR exigiu a query
   `SELECT ... FROM flyway_schema_history WHERE version = '20260928001'`. Não está no relatório do dev.
   Executei no único banco persistente alcançável (`atlas-ecm-postgres`, o mesmo que `application.properties:9`
   aponta):

   ```
   installed_rank | version     | description | success
   2              | 20260903002 | create identity | true
   1              | 20260903001 | create company   | true
   total: 2 migrations.  V20260928001: 0 linhas.  V20260925001: 0 linhas.
   folders.owner_company_user_id: 0 colunas.
   ```

   **A precondição passa.** O banco de dev persistente tem 2 migrations e nunca viu a coluna. Somado ao
   fato de que `backend/document/dbupdate/` está **inteiramente untracked** (nada da feature 022 foi
   commitado; `git log -- backend/document/dbupdate` é vazio), nenhum outro ambiente pode ter o checksum.
   **Risco de checksum mismatch: nulo nesta máquina.** 🟡-6 rebaixa a "ação a tomar" a "ação a registrar".

2. **O nome real que o Postgres gera** para `folders.owner_company_user_id` — medido:
   `folders_owner_company_user_id_fkey`. Confere com o `DROP`.

3. **O mecanismo do no-op silencioso** — medido: `NOTICE: restrição ... não existe, ignorando`, e a
   constraint sobrevivente. É a base factual do 🟡-1.

4. **A gramática de `MATCH`** — medida nas duas posições: `MATCH` antes de `FOREIGN KEY` → `42601`;
   depois de `REFERENCES` → `23503` em toda escrita com `owner IS NULL`. Confirma a mutação (c).

5. **A forma real da mensagem de violação** — medida nas duas direções. A composta nomeia **o par**
   `(company_id, id)`, nunca a coluna isolada. É a prova de que a mudança da asserção 6.1 é consequência
   legítima, e não teste dobrado.

6. **`ON DELETE RESTRICT` na composta** — medido: `DELETE` no pai é bloqueado com `23503` e nomeia a
   constraint. O comportamento testado por `FolderOwnerUniquenessIT` está preservado.

7. **A contagem 27** — reconstruída por fora (2+7+2+1+8+7 = 27 versões únicas, zero colisão de versão
   entre contexts). `assertThat(applied).isEqualTo(27)` não é um número mágico; é o número real.

8. **`spring.flyway.outOfOrder`** — não configurado, logo `false`. Confirma que renumeração quebra **alto**.

9. **Se a cópia em `target/classes` está defasada** — `diff` entre o fonte e
   `target/classes/db/migration/document/V20260928001...`: **idênticos**. Sem risco de Flyway ler um
   recurso stale do classpath.

10. **`FolderEntity`** — confirmei que `ownerCompanyUserId` é um `UUID` cru com `@Column`, **sem**
    `@ManyToOne`/`@JoinColumn`. Com `ddl-auto=none`, não há conflito entre a FORE composta do banco e o
    mapeamento JPA. Consistente com o ADR ("o `FolderEntity` não muda").

11. **Comentários de bloco `/* */`** — varredura em todas as migrations: **nenhum**. O furo do `stripComments`
    é teórico e hoje está fechado por convenção, não por mecanismo.

12. **Os `[A CONFIRMAR]` que continuam abertos** — e que são, honestamente, os dois únicos itens de
    produção que sobraram:
    - **`EXPLAIN` da consulta de RI** (ADR §3.3 / DELTA §12): a FORE não tem índice de suporte no lado
      pai; o único índice sobre o par é o `uq_folders_personal_owner`, **parcial**, cujo predicado a query
      de RI não implica. Registrado nas duas migrations, executado por **ninguém**. **Não é exigido para
      L0** e o custo é teórico (não há caminho de runtime que faça `DELETE FROM company_user` — a remoção
      é `UPDATE` para `REMOVED`), mas é o único item que o ADR ele mesmo levantou e ficou pendente.
    - **Tamanho de `folders` no primeiro deploy em produção** (ADR §3.1/§8): o `ADD CONSTRAINT` varre
      `folders` e segura `ACCESS EXCLUSIVE`. Com a coluna integralmente `NULL` a varredura é barata na
      prática, mas **ninguém mediu**. Se for grande, a mitigação documentada (`NOT VALID` +
      `VALIDATE CONSTRAINT` em janela própria) existe — e o ADR registra corretamente que `NOT VALID` não
      deve ser o estado **final**.

    Nenhum dos dois é bloqueante para L0. Ambos devem ser resolvidos **antes do primeiro deploy**, não
    antes do L2.

13. **O furo irmão do L3** (ADR §4.3 / DELTA §13): o `PLAN-022` continua **não declarando** se o evento de
    membership `ACTIVE` carrega `companyId` no payload. O DELTA §13 registra corretamente que a FORE
    composta transforma o desvio em **falha alta com 23503** — mas que "falhar alto" ≠ "não estar errado":
    com `company_id` vindo do `CompanyContext`/ThreadLocal em vez do par do evento, a criação da área
    pessoal **falharia para o usuário correto**. **Decisão de L3, não de L0** — e o registro está feito no
    lugar certo.

---

## 11. Vereditos por foco

| # | Foco | Veredito |
|---|---|---|
| 1 | Ordem das migrations | ✅ **Sem risco.** `identity` está em `locations`; Flyway ordena por versão; sem colisão; `outOfOrder=false`; ordens checadas em dois níveis (filename e `installed_rank`). A interleaving de diretórios não pode quebrar a ordem |
| 2 | `DROP CONSTRAINT IF EXISTS` | ✅ Nome **correto** (medido); ✅ atômico (transação única + `ACCESS EXCLUSIVE` retido). 🟡-1: se existir com outro nome, o no-op é silencioso e **nada o detecta** — garantia intacta, entulho invisível |
| 3 | As 3 provas por mutação | ✅ **Reais.** A discriminação IT-51 (sim) vs IT-52/53 (não) é **correta por desenho**; e a mutação (c) **tem** de ter sido executada na gramática correta, porque só assim `23503` × 10 é possível |
| 4 | **Fragilidade do pin textual** | 🟡 **Não é 🔴.** `--` é strippado (a preocupação era bem posta: 64 linhas de comentário citam todos os tokens). `/* */` **não** é strippado — furo teórico, nenhum block comment existe hoje. E o pin **não é load-bearing**: `pg_constraint` em banco real + IT-51/52/53 provam a estrutura e a semântica. Hardening: 🟡-2, 🟡-3 |
| 5 | IT-53 fabrica a violação | ✅ **Mecanismo correto, testando o gate.** Falha alto nas 3 camadas (pré-condição na entrada, `DROP` sem `IF EXISTS`, pós-condição no `finally`). Pior caso de interrupção é **vermelho, não verde**. 🟡-4: a 3ª cópia do DDL pode divergir em silêncio |
| 6 | As 2 asserções alteradas | ✅ **Ambas legítimas.** A de `FolderOwnerUniquenessIT` é consequência **inevitável** — medi que a mensagem nomeia o par `(company_id, id)`, nunca a coluna. A de `AclSnapshotConsistencyIT`: **ancorar é melhor que contar**, e `installed_rank` afirma a ordem *efetiva*, não a nominal. Contagem 27 **verificada por fora** |
| 7 | IT-53 em L0 vs L7 | ✅ **Aceitar em L0.** É a única das três que é co-necessária com a mitigação de L0; deixar para L7 abre a janela silenciosa por 7 lotes. Custo marginal: 1 classe. 🟡-5: corrigir o ADR §6 |
| 8 | Contagem | ✅ **1506 confirmado** (897 + 609), 19/19 diretórios de relatório presentes, 0 fail / 0 err / 0 skip, 0 fontes de teste sem relatório, `mtime` de uma única execução coerente. A reconciliação `+10 +1` está **exata**; o 1499 original estava errado em 4 |

---

## 12. Conclusão

**APPROVED com correções 🟡.** Nenhum item bloqueia o lote. O ADR-023 foi implementado conforme decidido, e
o que o ADR pedia que fosse implementado, foi.

Antes do **L2** (primeiro escritor da coluna, limite duro que o próprio ADR §7 fixou), feche:

- 🟡-1 — asseverar a **ausência** da FORE simples (1 linha, em banco real);
- 🟡-4 — asseverar que o DDL restaurado por `PersonalFolderGateIT` é o da migration (elimina a 3ª cópia);
- 🟡-5 — reconciliar `ADR-023 §6` × `DELTA-SPEC §10` sobre o lote de IT-53.

Depois, e sem bloquear:

- 🟡-2 / 🟡-3 — endurecimento do pin estático (`stripComments` para bloco; tying ao arquivo; lookbehind);
- 🟡-6 — registrar no relatório a query de precondição que **eu executei** e que passa;
- 🟢-1 a 🟢-5.

Antes do **primeiro deploy em produção**: os dois `[A CONFIRMAR]` que o ADR levantou e ninguém executou —
`EXPLAIN` da consulta de RI (ADR §3.3) e o tamanho de `folders` para o `ACCESS EXCLUSIVE` da validação
(ADR §3.1). Nenhum dos dois é exigido para L0, e ambos são `@A CONFIRMAR` legítimos, não esquecimentos.

```json
{
  "approval_status": "APPROVED_WITH_CONDITIONS",
  "critical_issues_count": 0,
  "attention_issues_count": 6,
  "suggestion_issues_count": 5,
  "test_count_verified": 1506,
  "test_count_unit": 897,
  "test_count_it": 609,
  "must_fix_before_l2": [
    "AclSnapshotConsistencyIT: assertar folders_owner_company_user_id_fkey AUSENTE — o DROP IF EXISTS é no-op silencioso se a FORE simples existir com outro nome (garantia intacta, entulho invisivel)",
    "PersonalFolderGateIT: comparar pg_get_constraintdef antes do DROP e depois do ADD — a 3a copia do DDL da FK pode divergir da migration em silencio",
    "ADR-023 §6 x DELTA-SPEC §10: reconciliar o lote de IT-53 (ADR diz L7, implementacao e DELTA dizem L0)"
  ],
  "textual_pin_verdict": "NAO-E-BLOQUEANTE: stripComments remove comentarios '--' (a fonte de satisfacao por substring esta fechada), mas nao remove comentarios de bloco '/* */' — nenhum existe hoje. O pin nao e load-bearing: pg_constraint em banco real (AclSnapshotConsistencyIT) + IT-51/52/53 provam estrutura e semantica."
}
```
