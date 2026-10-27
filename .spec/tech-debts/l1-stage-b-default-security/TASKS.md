# Tech Debt — follow-ups da Fase 4.5 (`l1-stage-b-default`)

> Origem: **Security Verify da Fase 4.5** (skill `security-review` + auditoria `security-engineer`), 2026-10-26.
> Veredito da fase: **`partial`, 0 falhas bloqueantes** — nada aqui bloqueou o ciclo.
> Dono: orquestrador. Sem dono declarado, o item fica como débito aberto (H2.3).
> Registro da fase: `workflow-state.json` → `l1_stage_b_security_verify_p45`.
>
> **Escopo deste arquivo:** só os dois itens que exigem **código ou teste**.
> Os dois itens de evidência/documentação foram corrigidos na hora, não viraram débito:
> `security-standard.md:32` (drift `:84-131` → `:88-135`) e `.spec/backend/l1-stage-b-default/harness/h1-counts.json`
> (835 → 838 com `countsNote` declarando o método e o `xmlSum`).

---

## TD-SEC-D13-L2 — negação de autorização no L2 não emite evento (P2)

**Classificação:** P2 (não bloqueia archive; viola §3.1.16 da régua numa superfície que **cresceu** neste ciclo).

### O fato (medido, não deduzido)

- **Antes da virada:** as 10 rotas de grants e de escrita de conteúdo recusavam no **L1**, e o
  `PermissionInterceptor.deny:96-97` emitia `WARN "Forbidden: access to {} required permission={}"`.
  A negação era auditada.
- **Depois da virada (stage B):** o membro passa o L1 e a recusa vem do **L2** —
  `AclManageGuard:74` → `NodeAccessDeniedException` (403) e `AclGateImpl:87-93` (404/403).
- `grep -rn 'NodeAccessDeniedException' backend --include='*.java'` ⇒ **nenhum branch** em
  `GlobalExceptionHandler`: não há handler, logo **não há log**.
- O próprio `AclSecuritySweepIT` documenta o efeito e precisou de uma âncora em L1
  (`PLATFORM_SUPPORT`) para a asserção de log não ficar vácua — ou seja, o teste **confirma** o buraco.

### Por que é dívida e não bloqueio

`D-13` (`.agents/rules/security-standard.md` §5) já declarava como remanescente a ausência de evento para
*negação de autorização*; a falha de **autenticação** continua logada. O ciclo não introduziu código sem log —
ele **moveu 10 recusas** de um caminho logado para um não logado. O débito cresceu de superfície, não de causa.

### Correção pretendida

1. Um único ponto de emissão de `WARN` para negação de autorização, sem duplicar com o
   `PermissionInterceptor` (que já loga o L1): no `AclManageGuard`/`AclGateImpl`, ou num
   handler de `NodeAccessDeniedException`.
2. Conteúdo do log: código de operação + tipo do nó + nível exigido + nível efetivo. **Nunca** id do
   sujeito, nunca id do nó em claro além do que a régua já admite (§3.1.16 / ADR-021 — anti log injection).
3. Asserção de teste **não vácua**: o teste precisa provar que a recusa de L2 gera a linha (mutação:
   remover o log ⇒ teste vermelho).

### Critério de aceite

- IT que força recusa **de L2** (não de L1) e captura a linha de log com `ListAppender`.
- `AclSecuritySweepIT` deixa de precisar da âncora L1 para a asserção de negação.
- Atualizar §5 da régua: `D-13` ganha a nota de que a superfície L2 passou a ser coberta.
- Suíte completa verde (`mvn clean install` de `backend/`, JDK 21, Docker).

---

## TD-SEC-RATE-MEMBER-IT — nenhum IT leva um **membro** a 429 na raiz (P2)

**Classificação:** P2 (lacuna de **cobertura**, não de mecanismo).

### O fato

- `FolderServiceImpl.create:187` chama `RootFolderCreationGuard.check` para `parent.code == ROOT`,
  **depois** do L2 e **antes do insert** (quota 50/tenant + 50/membro, janela de 1 min ⇒ `429`).
  O guard é subject-agnóstico e roda incondicionalmente — o 201 do membro no harness (`RF-01/C7`)
  atravessa a mesma linha, então o mecanismo **existe** no caminho novo.
- `AclMemberRootPersonalSecMatrixIT.SEC-MR-08` (2 testes) usa token **admin**.
- `RootFolderQuotaRateLimitIT` declara em comentário: *"the member path has no dedicated IT in this wave"*.

### Por que é dívida

O ciclo ampliou o privilégio do membro exatamente nesse caminho. Um guard que ninguém exercita com o
sujeito **novo** é um guard cuja ligação com o caminho novo só existe por leitura de código. Regressão
futura (ex.: mover o `check` para depois do insert, ou condicioná-lo a `isAdmin`) passaria com a suíte verde.

### Correção pretendida

- IT com token de `COMPANY_MEMBER` ativo: criar pastas na raiz até estourar o limite do **membro**
  (distinto do limite do tenant) e exigir **429** + `Retry-After`, com o banco **inalterado** além do
  limite (contagem de `folder` por `company_id`).
- Caso irmão: o limite **do tenant** com dois membros distintos (prova de que o eixo não é só por usuário).

### Critério de aceite

- Os 2 casos acima verdes, com asserção de banco (não só de status).
- `RootFolderQuotaRateLimitIT` deixa de conter a ressalva "no dedicated IT in this wave".
- Suíte completa verde.

---

## Fora de escopo deste arquivo (declarado, não esquecido)

| Item | Onde está |
|---|---|
| `D-01` `NoOpMalwareScanner` — agora também atingido pelo upload do membro | `.agents/rules/security-standard.md` §5, 🔴 aberto |
| `D-02` quota de storage sem enforcement | idem |
| `D-03/04/06/07` ciclo de vida do token | idem |
| `D-08` Swagger alcançável por qualquer autenticado | idem |
| `D-09/10/11` headers, CORS, token em `localStorage` | idem |
| `D-12` rate limiters in-memory | idem |
| `D-15` sem tooling de auditoria de dependências | idem |
| Itens 7 e 12 da Fase 4.5 `not verifiable` (TLS sem perfil de produção; CVE sem tooling) | `workflow-state.json` → `l1_stage_b_security_verify_p45.nao_verificado_declarado` |
