# Rebaseline 2026-11-18 — calendário do PRD atlas-ecm-beta

- **data:** 2026-11-18
- **decidido_por:** owner — decisão textual: **“Realize o Recomendado”** em 2026-11-18
- **objeto:** rebaseline de calendário do PRD `atlas-ecm-beta` sem mudança de escopo
- **motivo:** aceitar os **+2 dias úteis** decorrentes do fatamento C-05a/C-05b (C-05 original: 2 dias úteis; C-05a + C-05b: 4 dias úteis); não cortar escopo
- **proveniência:** este artefato é a fonte da verdade para datas, somatórios e marcos rebaselineados em 2026-11-18

## 1. Correções old → new aplicadas

| Item | Antes | Depois | Motivo |
|---|---|---|---|
| C-05b | 19/11 → 21/11 | 19/11 → 20/11 | o fim original caía em sábado |
| C-06 | 22/11 → 26/11 | 23/11 → 26/11 | o início original caía em domingo |
| C-07 | 27/11 → 02/12 | 27/11 → 02/12 | mantido |
| Onda 1 | 29/10 → 30/11 | 29/10 → 02/12 | cascata do fatamento + correção de fim de semana |
| C-21 | PRD 22/06→13/07; .doc 18/06→09/07 | 22/06→13/07 | cascata +2 no PRD e convergência do .doc |
| C-22 | 12/07 → 02/08 | 14/07 → 04/08 | cascata + correção de fim de semana |
| C-24 | PRD 18/08→23/08; .doc 16/08→19/08 | 18/08→23/08 | cascata +2 no PRD e convergência do .doc |
| C-25 | 20/08 → 01/09 | 24/08 → 03/09 | cascata + correção de fim de semana |
| Onda 7 | 22/06 → 02/08 | 22/06 → 04/08 | cascata + correção de fim de semana |
| Onda 8 | 03/08 → 01/09 | 05/08 → 03/09 | cascata + correção de fim de semana |

O PRD materializado em 17/11 já continha a cascata +2 para C-21/C-24; o .doc de origem permanecia com as datas antigas. O rebaseline unifica os dois documentos.

## 2. Ondas revisadas (9 ondas)

| Onda | Janela revisada | Capacidades | Σ | Dias úteis |
|---|---|---|---:|---:|
| 0 — Habilitação P0 | 19/10/2026 → 28/10/2026 | C-01, C-02 | 8u | 8 |
| 1 — Conteúdo rico, versionado e instalável | 29/10/2026 → 02/12/2026 | C-03, C-04, C-05a, C-05b, C-06, C-07 | 24u | 25 |
| 2 — Ciclo de vida controlado, auditável e conforme | 03/12/2026 → 25/01/2027 | C-08, C-09, C-10, C-11 | 36u | 36 |
| 3 — Encontrar | 26/01/2027 → 03/03/2027 | C-12, C-13 | 25u | 25 |
| 4 — Digitalizar e visualizar | 04/03/2027 → 21/04/2027 | C-14, C-15, C-16 | 34u | 34 |
| 5 — Escala de armazenamento e planos SaaS | 22/04/2027 → 17/05/2027 | C-17, C-18 | 18u | 18 |
| 6 — Identidade e segurança comercial | 18/05/2027 → 21/06/2027 | C-20 → C-19 (C-20 antes de C-19) | 25u | 25 |
| 7 — Multi-tenant em escala e distribuição | 22/06/2027 → 04/08/2027 | C-21, C-22 | 32u | 32 |
| 8 — API pública e integração M2M (condicional) | 05/08/2027 → 03/09/2027 | C-23, C-24, C-25 | 22u | 22 |
| **Total** | **19/10/2026 → 03/09/2027** | **C-01…C-25 (C-05 fatiada)** | **224u** | **225 dias úteis** |

Antes: **222,5u / 223 dias úteis**. Depois: **224u / 225 dias úteis**. Onda 1 passa a ter folga de **+1u** sobre 25 dias úteis (`S = 1,5u` arredondado para 2 dias em C-05a e C-05b).

## 3. Capacidades revisadas (sequência serial em dias úteis)

Feriados não-avançáveis mantidos: **2026-12-25**, **2027-01-01**, **2027-02-08**, **2027-02-09**, **2027-03-26**. Sábado e domingo também são pulados.

| ID | Esforço | Janela revisada |
|---|---|---|
| C-01 | M | 2026-10-19 → 2026-10-22 |
| C-02 | M | 2026-10-23 → 2026-10-28 |
| C-03 | L | 2026-10-29 → 2026-11-10 |
| C-04 | M | 2026-11-11 → 2026-11-16 |
| C-05a | S | 2026-11-17 → 2026-11-18 |
| C-05b | S | 2026-11-19 → 2026-11-20 |
| C-06 | M | 2026-11-23 → 2026-11-26 |
| C-07 | M | 2026-11-27 → 2026-12-02 |
| C-08 | L | 2026-12-03 → 2026-12-15 |
| C-09 | L | 2026-12-16 → 2026-12-29 |
| C-10 | L | 2026-12-30 → 2027-01-12 |
| C-11 | L | 2027-01-13 → 2027-01-25 |
| C-12 | L | 2027-01-26 → 2027-02-05 |
| C-13 | XL | 2027-02-10 → 2027-03-03 |
| C-14 | XL | 2027-03-04 → 2027-03-25 |
| C-15 | L | 2027-03-29 → 2027-04-08 |
| C-16 | L | 2027-04-09 → 2027-04-21 |
| C-17 | L | 2027-04-22 → 2027-05-04 |
| C-18 | L | 2027-05-05 → 2027-05-17 |
| C-20 | L | 2027-05-18 → 2027-05-28 |
| C-19 | XL | 2027-05-31 → 2027-06-21 |
| C-21 | XL | 2027-06-22 → 2027-07-13 |
| C-22 | XL | 2027-07-14 → 2027-08-04 |
| C-23 | L | 2027-08-05 → 2027-08-17 |
| C-24 | M | 2027-08-18 → 2027-08-23 |
| C-25 | L | 2027-08-24 → 2027-09-03 |

## 4. Derivação do marco (reserva inalterada de 24 dias úteis)

| Cenário | Término do plano | + reserva | Marco rebaselineado |
|---|---|---|---|
| 8 ondas (sem onda 8) | 2027-08-04 | +24 dias úteis | **2027-09-07** |
| 9 ondas (com a onda 8 condicional) | 2027-09-03 | +24 dias úteis | **2027-10-07** |

Conta verificada: `2027-09-03 + 24 dias úteis = 2027-10-07`; `2027-08-04 + 24 dias úteis = 2027-09-07`. Nenhum dos cinco feriados nomeados cai depois de 2027-03-26, logo a reserva não é afetada. **P-10 continua escolhendo a variante**; a rota A (deslocar o marco, escopo intacto) permanece a decisão de P-12.

## 5. Invariantes e proveniência

**Escopo, dependências, esforços S/M/L/XL, fatores de confiança e critérios de pronto §9.2 permanecem intactos; apenas datas e somatórios mudam.**

Este artefato prevalece sobre as linhas conflitantes de `.spec/prd/atlas-ecm-beta/PRD.md`, `.doc/roadmap-produto.md` e `workflow-state.json` até novo rebaseline.
