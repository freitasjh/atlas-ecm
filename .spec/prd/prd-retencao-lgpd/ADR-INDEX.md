# ADR-INDEX — prd-retencao-lgpd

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
| 1 | ADR-001 | Politica de retencao, legal hold e purge auditado (C-11) | merged | — | ADRs/ADR-001-politica-purge/ | adr/prd-retencao-lgpd/01-politica-purge | merged local b9d4b03 (2026-12-15, aprovado pelo owner) |
| 2 | ADR-002 | LGPD: tombstone de app_user, trilha intacta e client_ip guardado (C-11) | merged | ADR-001 | ADRs/ADR-002-anonimizacao-lgpd/ | adr/prd-retencao-lgpd/02-anonimizacao-lgpd | merged local 5251126 (2026-12-15, aprovado pelo owner) |

> **Nota de rito — branch 01 existe; branch 02 planejada não criada.** Este índice nasce em
> 2026-12-15 junto com os 2 dirs reais (`ADRs/ADR-001-politica-purge/`,
> `ADRs/ADR-002-anonimizacao-lgpd/`) e suas 2 linhas parseáveis, na fase P1 do C-11 (pós-§16
> aprovado em 2026-12-15 + spike S1–S3 GO condicionado, commitados em `c86b90b`). A branch
> `adr/prd-retencao-lgpd/01-politica-purge` **já existe localmente** (`@c86b90b`, com PRD+RESEARCH+
> SPIKE). Na retomada de 2026-12-15 (ordem do owner: retomar completo), o rito executado é o do
> C-10: commit `proposed` na branch 01 → merge local na `master` com aprovação do owner → só
> então `accepted`+`merged`; a branch `02` nasce do merge do ADR-001, pela mesma forma. A coluna
> `branch` registra o nome planejado conforme o padrão `^adr/[slug]/NN-slug$` de `ADR-02` até o
> nascimento observável. A coluna `merge` registra
> `aguardando revisão humana` enquanto ambos os ADRs estão `proposed` (índice `todo`): a
> aprovação é **humana no merge**, e nenhum ADR deste ciclo sai de `proposed`/`todo` sem esse
> evento observável.
>
> **Estado medido do repositório (2026-12-15):** branch corrente
> `adr/prd-retencao-lgpd/01-politica-purge` (`git branch --show-current`); `git remote -v` **não
> está vazio** (`origin git@github.com:freitasjh/atlas-ecm.git`) — ao contrário do precedente
> `prd-metadados-ricos`, escrito quando o remote era vazio, e igual ao C-10 (que também tinha
> remote e nenhuma branch criada). Na retomada, o rito é executado na forma do C-10 (merge local
> na `master` com aprovação do owner — sem PR remoto, como `0607fc7`/`21cb90b`): a branch 02 é
> criada a partir do merge do ADR-001, o merge humano ocorre, e só então `status` do ADR.md passa
> a `accepted` e a linha do índice a `merged` com o registro real do merge local.
>
> | Campo | Contrato |
> |---|---|
> | `order` | inteiro ≥1, sequência de merge |
> | `id` | `ADR-00N` único |
> | `status` | `todo` enquanto `proposed`; `merged` só após merge humano (checker: `todo|in-progress|merged|dropped`) |
> | `depends_on` | `—` quando não há; ADR-002 depende de ADR-001 |
> | `dir` | `ADRs/ADR-00N-{slug}/` existente no disco, com `ADR.md` |
> | `branch` | 01 **existente** local `@c86b90b`; 02 planejada `adr/prd-retencao-lgpd/02-anonimizacao-lgpd` — criada do merge do ADR-001 na retomada |
> | `merge` | `aguardando revisão humana` enquanto `todo`; preenchido na transição para `merged` |
