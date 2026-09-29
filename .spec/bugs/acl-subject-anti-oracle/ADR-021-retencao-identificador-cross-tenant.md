# ADR-021 — Retenção do identificador cross-tenant em `acl_audit_event`

**Batch**: B8.1-fix etapa 3 · **Data**: 2026-09-26 · **Origem**: review B8.1, item 🟡-4
**Status**: decisão de produto/privacidade registrada. **Nenhum código, migration, teste ou frontend
muda** — o comportamento já implementado é o decidido; o que faltava era o registro.

> **Nota de escopo (H3.6 / Delta Specs).** O projeto mantém as ADRs como seções `### ADR-0NN` de
> `.spec/backend/acl-secure-by-default/SPEC.md`. O `developer-engineer` não altera SPEC/PLAN/TASKS de
> SDD (regra do agente), então esta ADR é escrita como documento autônomo neste diretório de bug e
> **precisa ser mesclada na SPEC §2 pelo `sdd-compiler` na Fase 5 (Archive)**. A entrada de Delta Specs
> correspondente está em `TASKS.md` deste diretório.

---

## 1. Contexto

O anti-oracle de sujeito (ADR-018 §3, RF-SEC-05) recusa, com `404` genérico, uma concessão cujo
sujeito (`company_user` ou grupo) pertence a **outro** tenant. Como a negação é um evento de
segurança (OWASP A09), `PermissionApplicationServiceImpl` grava a operação como `REJECTED` com
`error_code = 'ACL_SUBJECT_CROSS_TENANT'` e um child por sujeito do pedido recusado.

O child é gravado em `acl_audit_event`, e para `subject_type = 'COMPANY_USER'` o identificador
persistido é o **`subject_user_id` do tenant sondado** — o `company_user` do tenant **B** gravado
na linha de auditoria do tenant **A**, com `retention_until` de 7 anos.

Isso é inevitável dado o objetivo da tabela: sem o identificador, a linha registraria *"alguém
tentou"* sem responder *"quem"*, e o requisito A09 ("rastreabilidade de eventos de segurança") seria
insatisfeito. A pergunta de produto/privacidade não é se o dado existe, e sim se ele pode ser
retido e com que garantias.

## 2. Decisão

**O identificador cross-tenant é retido, e a retenção é declarada, não acidental.**

1. **Finalidade limitada e declarada**: a linha existe exclusivamente para responder "quem sondou um
   identificador de outro tenant, quantas vezes, por qual recurso". Ela não é usada para autorização,
   não alimenta o gate de permissão, não é exposta em resposta de API e não é copiada para nenhuma
   outra tabela. Nenhuma leitura de ACL consulta `acl_audit_event`.
2. **Pseudonimização**: `subject_user_id` é um identificador interno de membership (`company_user.id`),
   **não** um dado pessoal direto — não é nome, e-mail, telefone, documento ou endereço. A linha não
   contém PII direta; a associação `company_user → app_user → nome/e-mail` existe em `identity`, e
   nenhuma consulta de auditoria a percorre. Qualquer relatório que precise exibir identidade a um
   operador autenticado deve resolver essa associação **no momento da leitura**, sob controle de acesso,
   e nunca materializá-la na tabela de auditoria.
3. **Base legal e necessity test (OWASP / LGPD art. 7º, IX e art. 46)**: legítimo interesse da
   plataforma em detectar e investigar sondagem cross-tenant (fraude de autorização e
   reconhecimento de identificadores). A retenção é o menor prazo que serve a essa finalidade:
   7 anos, o mesmo prazo de `retention_until` já adotado para as duas tabelas de auditoria ACL
   (SPEC §6.3 / RF-SEC-27). Como o dado é pseudonimizado e a finalidade é de segurança, não há base
   para retenção além disso e não há, hoje, purge automático (SPEC §5.1: purge futuro exige SDD,
   auditoria, dry-run, snapshot e procedimento próprio).
4. **Ausência de transferência**: o dado não sai do tenant audited; a linha vive em
   `acl_audit_event`, no mesmo banco e no mesmo `company_id` de quem sondou. Uma exportação de
   auditoria para analytics é vedada sem SDD próprio.
5. **Direito de descarte**: um pedido de eliminação do titular (art. 18 LGPD) **não** pode ser
   atendido por cascade nesta tabela, porque a eliminação destruiria a prova de segurança. O
   procedimento correto é anonimização do campo `subject_user_id` preservando a linha e sua
   `occurred_at`/`resource_id`, e esse procedimento **não existe ainda** — está registrado como
   pendência de produto, não como dívida técnica de código (ver §4).

## 3. O que NÃO muda

- Nenhuma migration. Nenhuma coluna nova, nenhum CHECK novo, nenhum índice novo.
- Nenhum código. A gravação de `subject_user_id` em uma negação permanece exatamente como está.
- Nenhum teste. A linha é comportamento já coberto por `SubjectTenantIT` (que asserem
  `ACL_SUBJECT_CROSS_TENANT` e a matriz de `event_action`/`outcome`).
- Nenhum frontend.

## 4. Efeito de leitura e pendências declaradas

- **Consumidores devem filtrar por `outcome`.** A mesma linha que carrega o identificador
  cross-tenant é a que carrega `EVERYONE_EXPOSE` com `outcome = 'REJECTED'` (ver ADR-019 §2 e o
  comentário de `PermissionApplicationServiceImpl#rejectedEvents`): uma contagem de
  `event_action = 'EVERYONE_EXPOSE'` sem `AND outcome = 'SUCCESS'` reporta exposição pública
  inexistente.
- **Pendência de produto registrada (não é dívida técnica desta entrega)**: procedimento de
  anonimização por pedido do titular, e definição de quem pode ler `subject_user_id` em um relatório
  de auditoria. Ambos exigem SDD próprio e revisão de privacidade; nenhum deles bloqueia B8.1.
- **Obrigação de revisões futuras**: qualquer proposta de reter esse identificador por mais de 7 anos,
  de copiá-lo para fora de `acl_audit_event`, ou de expô-lo em resposta de API é uma mudança de
  produto e precisa de ADR nova, não de ajuste de implementação.

## 5. Rastreabilidade

| Item | Onde |
|---|---|
| Decisão registrada | este documento (a ser mesclada na SPEC §2 como `### ADR-021`) |
| Comportamento observado | `SubjectTenantIT` (negação auditada, `subject_user_id` do tenant sondado) |
| Requisito de consumo por `outcome` | `PermissionApplicationServiceImpl#rejectedEvents` (javadoc) + `SubjectTenantIT#whenEveryOneIsRequestedWithAForeignSubject_thenTheRejectionRowIsExposeWithRejectedOutcome` |
| Retenção de 7 anos | SPEC §6.3 / RF-SEC-27, `retention_until` |
