# ADR-INDEX — prd-metadados-ricos

> Ledger 1:1 com `ADRs/**`: uma linha por ADR; a ordem é a de merge.
> **Duas regras do checker que já custaram correção em ciclos anteriores:**
>
> 1. **O índice nasce junto com a 1ª linha real e o dir dela.** Um `ADR-INDEX.md` **sem linhas
>    parseáveis** reprova `ADR-02` ("sem tabela/linhas de ADR parseáveis") — o ledger existe para
>    registrar ADR real, nunca para ficar vazio. Se a 1ª linha for criada depois, o índice é criado
>    no mesmo passo.
> 2. **Nenhuma linha sem dir correspondente** (`ADRs/ADR-00N-{slug}/` no disco) e **nenhum dir sem
>    linha**: órfão nos dois sentidos reprova `ADR-01` (1:1). A linha de exemplo abaixo está
>    **comentada** (`>`), logo não é lida como linha.

| order | id | title | status | depends_on | dir | branch | merge |
|---|---|---|---|---|---|---|---|
| 1 | ADR-001 | Modelo de campo rico e validação de metadado (C-03) | in-progress | — | ADRs/ADR-001-modelo-de-campo-e-validacao/ | adr/prd-metadados-ricos/01-modelo-de-campo-e-validacao | |

> **Nota de realidade — `branch` é INTENÇÃO DECLARADA, `merge` está vazio porque não houve merge.**
> Este repositório **não tem remote** (`git remote -v` vazio), então o rito do template ("1 ADR =
> 1 branch = 1 PR, merge humano") **não é operável aqui**: não há push, PR nem URL de compare. A
> coluna `branch` registra o nome **planejado** (válido pela regex `adr/<prd-id>/<nn>-<slug>`) para
> o dia em que houver remote. Nenhuma linha deste ledger afirma que a branch existe no remoto.
>
> `status` do ADR-001 é **in-progress**, não `merged`: o `ADR.md` correspondente declara
> **`Status: proposed`** — o merge é humano e ainda não ocorreu.

> Contrato das colunas (SPEC §4.2): `order` inteiro ≥1 · `status` ∈ todo|in-progress|merged|dropped ·
> `depends_on` declarado (`—` quando não há) · `dir` = `ADRs/ADR-00N-{slug}/` ·
> `branch` = `adr/{prd-id}/{nn}-{slug}` · `merge` preenchido **somente** quando `status=merged`.
