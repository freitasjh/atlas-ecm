# B8.2 — `brain_store` PENDENTE (Brain MCP indisponivel)

**Data**: 2026-09-27 · **Motivo**: `brain_ping` -> `MCP error -32001: Request timed out`;
`brain_brain_status` / `brain_brain_store` -> `Error POSTing to endpoint (HTTP 410)`.
O endpoint do Brain MCP esta fora do ar (410 Gone) durante toda a sessao do B8.2.

**Acao requerida**: o orchestrator (ou a proxima sessao com Brain de pe) deve replayar o conteudo
abaixo via `brain_brain_store(layer="regras", path="atlas-ecm/qa/armadilhas-de-medicao-e-mutacao",
scope="global", tags=["qa","postgres","performance","teste","mutacao","type/regra"])`.

---

## Duas armadilhas de medicao que custaram rodada em QA (Atlas ECM B8.2)

### 1. EXTRACT(EPOCH FROM interval) diverge da semantica de '=' do PostgreSQL para intervalos em anos

**Contexto**: ao provar RF-SEC-27 (retencao de 7 anos do audit ACL), a assercao
`EXTRACT(EPOCH FROM (retention_until - occurred_at - INTERVAL '7 years')) = 0` leu **21600.0
(exatamente 6h)** sobre uma linha byte-identica ao mandato: `occurred_at = 2026-09-27
10:05:43.502804`, `retention_until = 2033-09-27 10:05:43.502804`, e o proprio
`occurred_at + INTERVAL '7 years'` do PostgreSQL devolvia o valor armazenado. O CHECK
`retention_until = occurred_at + INTERVAL '7 years'` aceitava todo insert.

**Causa raiz**: `EXTRACT(EPOCH FROM interval)` justifica meses a 30 dias. 7 anos = 84 meses =
2520 dias, enquanto 84 meses *calendario* nesta janela sao 2557 dias (2 anos bissextos). A
diferenca de dias bissextos colapsa num artefato de 6h na normalizacao mista dia/mes. A comparacao
`=` do PostgreSQL para `timestamptz + interval` usa aritmetica de calendario e nao sofre disto.

**Solucao**: usar a **mesma expressao que o CHECK impoe** —
`retention_until IS DISTINCT FROM (occurred_at + INTERVAL '7 years')` — e, adicionalmente, fixar a
janela numa faixa de dias (2555..2558) que so um mandato de 7 anos ocupa.

**Prevencao**: nunca medir um intervalo em anos/semanas com `EXTRACT(EPOCH)`. Comparar com a
expressao do CHECK, ou medir a diferenca como `interval` (`retention_until - occurred_at`), nunca
convertida para segundos.

**Escopo**: global (vale para qualquer retencao/TTL/SLA em Postgres).

### 2. Prova de nao-vacuo por mutacao exige reinstalar os modulos dependentes

**Contexto**: mutacao de producao como prova de nao-vacuo (quebrar `plusYears(7)` para
`plusYears(6)` e conferir que o IT falha). A primeira tentativa rodou **verde** mesmo com a mutacao
aplicada.

**Causa raiz**: `./mvnw -o verify -pl bootstrap` compila apenas `bootstrap`; o IT carrega o
**artefato instalado** de `access-control/api` no `~/.m2`, que ainda era o pre-mutacao. A mutacao
nunca entrou no classpath do teste. Com `install` dos modulos dependentes antes, os 4 testes
passaram a falhar como esperado.

**Prevencao**: antes de usar mutacao como prova, rodar
`./mvnw -o install -pl <modulo-api>,<modulo-impl> -DskipTests` e so entao o
`verify -pl bootstrap`. Uma "prova de nao-vacuo" que passa sem a mutacao nao prova nada — e o risco
real e reportar falso-verde.

**Escopo**: global (qualquer monólito Maven multi-modulo).

### 3. O proprio gate pode expor defeito do fixture, nao do produto

`AclSecuritySweepIT` ganhou a propriedade "toda rota enumerada tem uma recusa". Ela falhou de
imediato porque `routes()` e `refusals()` geravam o path do DELETE com `UUID.randomUUID()`
independente em cada lista — as rotas nunca casavam. O gate fez o trabalho pretendido no batch (e nao
no fixture). Licao: um sweep que compara dois lados precisa de ids **estaveis** nos dois lados.
