# ADR-INDEX — prd-habilitacao-acl-l1

> Ledger 1:1 com `ADRs/**`: uma linha por ADR; a ordem é a de merge.
> **Antes de commitar:** toda linha REAL precisa do dir `ADRs/ADR-00N-{slug}/`
> correspondente no disco. A linha de exemplo abaixo está **comentada** (`>`),
> então o `ADR-01` não a lê. Este índice **nasce junto com a 1ª linha real e o
> dir dela**: descomente a linha de exemplo (tirando o `>`) e crie
> `ADRs/ADR-001-exemplo/` no mesmo passo. Um ledger **sem linhas** reprova o
> `ADR-02` — o `ADR-INDEX` só existe para registrar ADRs reais, nunca para
> ficar vazio.

| order | id | title | status | depends_on | dir | branch | merge |
|---|---|---|---|---|---|---|---|
| 1 | ADR-001 | Stage B do L1 como default de produto (configuração, não código) | in-progress | — | ADRs/ADR-001-default-stage-b-por-configuracao/ | adr/prd-habilitacao-acl-l1/01-default-stage-b | — |

> **Nota de realidade — `branch` e `merge` são INTENÇÃO DECLARADA, não artefato existente.**
> Este repositório **não tem remote configurado** (`git remote -v` vazio nesta rodada),
> então o rito do template ("1 ADR = 1 branch = 1 PR, merge humano") **não é operável aqui**:
> não foi criada branch, não há PR e não há URL de compare para imprimir. A coluna `branch`
> registra o nome **planejado** (válido pela regex `adr/<prd-id>/<nn>-<slug>`) para o dia em
> que houver remote e o rito voltar a ser executável; a coluna `merge` fica `—` enquanto o
> merge não acontecer. **Nenhuma linha deste ledger afirma que a branch existe.**

> Contrato das colunas (SPEC §4.2): `order` inteiro ≥1 · `status` ∈
> todo|in-progress|merged|dropped · `depends_on` declarado (`—` quando não há) ·
> `dir` = `ADRs/ADR-00N-{slug}/` · `branch` = `adr/{prd-id}/{nn}-{slug}` ·
> `merge` preenchido quando `status=merged`.
