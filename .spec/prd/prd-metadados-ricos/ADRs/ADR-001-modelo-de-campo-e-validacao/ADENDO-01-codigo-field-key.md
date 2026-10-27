# ADENDO 01 — código de erro da imutabilidade de `field_key` (ADR-001)

> **Status**: `accepted` — decisão do owner em **2026-10-27**, na opção **(c)** do portão aberto pela
> revisão independente da SPEC `.spec/backend/metadata-rich-fields/SPEC.md` (achado `C1`/`Q-01`).
> **Natureza**: adendo **sem reescrita** do corpo do ADR-001. Este arquivo é a fonte única do par de
> códigos; §3.6 e §8 do ADR-001 apontam para cá.

## 1. O conflito que existia

Duas passagens do **mesmo** ADR, ambas `accepted`, davam códigos diferentes para a **mesma** chave:

| Onde | Texto | Código |
|---|---|---|
| `ADR.md:287-289` (§3.6) | "corpo com `key` divergente, após `FieldKey.normalize`, ⇒ `422` `FIELD_KEY_IMMUTABLE`" | **422** |
| `ADR.md:441` (§8, sub-item **(g)** da linha `MetadataFieldTypeIT`) | "recusa `field_key`/`field_type`/`is_multi`/`lookup_type_id` (**409** `FIELD_IMMUTABLE`)" | **409** |

Nenhuma das duas leituras é absurda — e é por isso que não se resolveu por "bom senso": escolher uma
sem emenda deixaria a outra falsa no documento que governa a implementação.

## 2. Decisão — o par definitivo

| Situação | Status | `code` |
|---|---|---|
| Corpo traz `key` **divergente** do `{key}` do path (após `FieldKey.normalize`) | **`422`** | `FIELD_KEY_IMMUTABLE` |
| Corpo tenta mudar `field_type` | **`409`** | `FIELD_IMMUTABLE` |
| Corpo tenta mudar `is_multi` | **`409`** | `FIELD_IMMUTABLE` |
| Corpo tenta mudar `lookup_type_id` | **`409`** | `FIELD_IMMUTABLE` |

**Regra em uma linha:** divergência **corpo × path** é falha de **forma do pedido** (`422`); tentativa
de mudar **estado imutável** é **conflito com o estado atual** (`409`).

**Por que esta e não a outra:** §3.6 é a **interface congelada** do ADR-001 e é o texto que a
implementação transcreve; §8 é a tabela de provas e agrupou os quatro campos numa frase só, sem
distinguir os dois casos. Preservar a interface congelada e corrigir a generalização da tabela custa
menos risco de contrariar o que o merge aprovou.

## 3. Efeito sobre os dois textos do ADR-001

- **§3.6** (`ADR.md:277-301`) — **inalterado**. Já está correto.
- **§8, sub-item (g)** (`ADR.md:441`) — recebeu **ponteiro** para este adendo. A frase original foi
  mantida e precedida da remissão; a redação não foi reescrita.

## 4. Obrigação de prova (vinculante para o ciclo `metadata-rich-fields`)

`MetadataFieldTypeIT` **deve** exercitar os **dois** códigos, com um caso cada:

1. `PUT /internal/types/{id}/fields/{key}` com corpo `key` **diferente** do path ⇒ **`422`** +
   `code = FIELD_KEY_IMMUTABLE` (e o campo **não** é alterado);
2. `PUT` com corpo `key` igual ao path e `fieldType` **alterado** ⇒ **`409`** +
   `code = FIELD_IMMUTABLE` (e o campo **não** é alterado);
3. (cobertura dos outros dois imutáveis) `is_multi` e `lookup_type_id` alterados ⇒ **`409`**
   `FIELD_IMMUTABLE`, mesmo corpo de erro do caso 2.

Um IT que prove só um dos códigos **não** satisfaz este adendo.

## 5. Proveniência

- Achado: `REVIEW-SPEC.md` §críticos **C1** (`Q-01`).
- Portão humano: 2026-10-27, opção **(c)** — "adendo datado ao ADR-001 que declare o par definitivo e
  mande os dois textos apontarem para ele".
- O erro de leitura que **retirou** a `Q-01` por engano (linha truncada por `cut -c1-200`, escondendo
  os sub-itens (d)..(h)) está retratado no cabeçalho da SPEC, com o mecanismo nomeado. Este adendo
  existe porque eu errei ao ler o ADR, não porque o ADR errou primeiro.
