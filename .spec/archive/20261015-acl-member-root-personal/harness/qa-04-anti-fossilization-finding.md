# QA-04 — anti-fossilizacao + idempotencia: estado e achado

## Aplicado e verde (H1)
- EveryOneOptInIT (6/0) — `whenNoSeederNorMigrationCreatedEveryoneGrant_thenNoEveryOneRowExists` esta em forma
  **por no** (`everyoneRowsOf(FIXTURE_FOLDER)`, `everyoneRowsOf(FIXTURE_ROOT)`, `systemOriginRowsOf(FIXTURE_ROOT)`),
  NAO em contagem global. OK.
- Replay M3 no-op: PersonalFolderBackfillIT.whenTheBackfillIsReplayed_thenItIsIdempotent (verde).
- Evento reentregue no-op: PersonalFolderProvisioningIT.whenTheSameActivationIsRedelivered_thenItIsANoOp (verde).

## 🔴 ACHADO (severidade MEDIA) — anti-fossilizacao NAO e nao-vacua
A regra ADR-024 diz "teste de ACL asserta propriedade, nunca contagem global". O teste foi reescrito por no,
mas **nao prova** que uma regressao para contagem global seria pega:
- Na fixture de `EveryOneOptInIT` NAO existe baseline legitimo (a propria fixture assere 0 EVERYONE).
  Logo uma contagem GLOBAL no escopo da empresa tambem daria 0 => o teste passa mesmo se reescrito para global.
  Ou seja, o par "por-no vs global" e indistinguivel nesta fixture: a prova e vacua.
- Fix (receita): semear um `ROOT_BASELINE` legitimo (ex.: em FIXTURE_ROOT) e asserir que o no alvo
  (FIXTURE_FOLDER) continua 0 -> contagem global = 1, per-no = 0; reverter para global fica RED e nomeia a regressao.
  Manter o assert de "sem baseline implicito" como teste separado (sem baseline semeado), pois mede outra propriedade.
- Nenhum IT do repo hoje semeia baseline e entao conta por no (grep: `ROOT_BASELINE` em ITs nao faz essa combinacao).
