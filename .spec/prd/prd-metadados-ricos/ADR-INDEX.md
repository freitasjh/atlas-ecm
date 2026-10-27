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
| 1 | ADR-001 | Modelo de campo rico e validação de metadado (C-03) | merged | — | ADRs/ADR-001-modelo-de-campo-e-validacao/ | adr/prd-metadados-ricos/01-modelo-de-campo-e-validacao | local 2ba6ec7 (sem remote) |
| 2 | ADR-002 | Schema versionado, herança entre tipos e tombstone de campo (C-04) | merged | ADR-001 | ADRs/ADR-002-schema-versionado-e-heranca/ | adr/prd-metadados-ricos/02-schema-versionado-e-heranca | local 9e9a24f (sem remote) |
| 3 | ADR-003 | Índice GIN do metadado e consumidor do filtro (C-05) | merged | ADR-001, ADR-002 | ADRs/ADR-003-indice-gin-e-consumidor/ | adr/prd-metadados-ricos/03-indice-gin-e-consumidor | local 1de1bc0 (sem remote) |

> **Nota de realidade — o rito "1 ADR = 1 branch = 1 PR" é adaptado, e está declarado.**
> Este repositório **não tem remote** (`git remote -v` vazio): não há push, PR nem URL de compare
> (`RF-09` não é operável aqui). O que existe de fato:
>
> - a branch `adr/prd-metadados-ricos/01-modelo-de-campo-e-validacao` **existe localmente** e contém
>   o commit `786d5aa` com o ADR-001;
> - a **revisão humana** ocorreu no portão de 2026-10-27 (o owner aprovou o merge);
> - o **merge local** foi feito em `master` no commit `2ba6ec7` (`--no-ff`), que é o registro da
>   aprovação enquanto não existir remote;
> - o `ADR.md` passou de `proposed` para **`accepted`** no mesmo passo.
>
> A coluna `merge` registra `local 2ba6ec7 (sem remote)` — não é um ID de PR, e este ledger não
> afirma nada sobre remoto. Se um remote for criado, a linha passa a apontar para o merge real.

> Contrato das colunas (SPEC §4.2): `order` inteiro ≥1 · `status` ∈ todo|in-progress|merged|dropped ·
> `depends_on` declarado (`—` quando não há) · `dir` = `ADRs/ADR-00N-{slug}/` ·
> `branch` = `adr/{prd-id}/{nn}-{slug}` · `merge` preenchido **somente** quando `status=merged`.
