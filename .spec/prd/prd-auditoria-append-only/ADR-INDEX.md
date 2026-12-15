# ADR-INDEX — prd-auditoria-append-only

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
>
> | order | id | title | status | depends_on | dir | branch | merge |
> |---|---|---|---|---|---|---|---|
> exemplo comentado — não é uma linha real |

| order | id | title | status | depends_on | dir | branch | merge |
|---|---|---|---|---|---|---|---|
| 1 | ADR-001 | Modelo audit_event e imutabilidade no banco (C-10) | merged | — | ADRs/ADR-001-modelo-imutabilidade/ | adr/prd-auditoria-append-only/01-modelo-imutabilidade | merged local 0607fc7 (2026-12-15, aprovado pelo owner) |
| 2 | ADR-002 | Cobertura de escrita, download auditado e consulta AUDIT_READ (C-10) | merged | ADR-001 | ADRs/ADR-002-cobertura-download/ | adr/prd-auditoria-append-only/02-cobertura-download | merged local 21cb90b (2026-12-15, aprovado pelo owner) |

> **Nota de desvio de rito — nenhuma branch foi criada.** Este índice nasce em 2026-12-15 junto
> com os 2 dirs reais (`ADRs/ADR-001-modelo-imutabilidade/`, `ADRs/ADR-002-cobertura-download/`),
> por decisão do lead (P1 do C-10): **sem branch, sem commit** nesta fase. A coluna `branch`
> registra o nome **planejado** (`adr/prd-auditoria-append-only/01-modelo-imutabilidade` e
> `02-cobertura-download`), conforme o padrão `^adr/[slug]/NN-slug$` de `ADR-02`; **nenhuma linha
> deste ledger afirma que a branch existe**. A coluna `merge` registra `aguardando revisão humana`
> enquanto ambos os ADRs estão `proposed` (índice `todo`): a aprovação é **humana no merge**, e
> nenhum ADR deste ciclo sai de `proposed`/`todo` sem esse evento observável.
>
> **Estado medido do repositório (2026-12-15):** `git branch` = `master`; `git remote -v` **não
> está vazio** (`origin git@github.com:freitasjh/atlas-ecm.git`) — ao contrário do precedente
> `prd-metadados-ricos`, escrito quando o remote era vazio. O desvio aqui **não** é "sem remote":
> é "branch planejada não criada por ordem explícita da fase P1" (`NÃO crie branch, NÃO commite`).
> Quando o rito for executado (1 ADR = 1 branch = 1 PR = 1 revisão humana), a branch correspondente
> é criada, o merge humano ocorre, e só então `status` do ADR.md passa a `accepted`, a linha do
> índice a `merged` e `merge` ao registro real (PR ou commit local, conforme o destino).
>
> | Campo | Contrato |
> |---|---|
> | `order` | inteiro ≥1, sequência de merge |
> | `id` | `ADR-00N` único |
> | `status` | `todo` enquanto `proposed`; `merged` só após merge humano (checker: `todo|in-progress|merged|dropped`) |
> | `depends_on` | `—` quando não há; ADR-002 depende de ADR-001 |
> | `dir` | `ADRs/ADR-00N-{slug}/` existente no disco, com `ADR.md` |
> | `branch` | planejada `adr/prd-auditoria-append-only/NN-slug` — **não criada** nesta fase |
> | `merge` | `aguardando revisão humana` enquanto `todo`; preenchido na transição para `merged` |
