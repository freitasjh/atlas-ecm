# PROPOSAL — `acl-member-root-personal`

**Data:** 2026-10-14 · **Classificação:** Feature · **Contexto:** `document` + `access-control` + `identity` + frontend (`drive`)
**Insumos:** `.spec/analysis/acl-permissions/{REPORT,ARCHITECT-IMPACT,ARCHITECT-SPEC-INPUT,PRODUCT-REQS}.md` · `.spec/frontend/acl-member-root-personal/UX-PARECER.md`

## 1. Problema
1. **P1** — o membro comum **não acessa a raiz** da empresa (404 anti-oracle); o Drive fica inutilizável para a persona `COMPANY_MEMBER`. Causa: a raiz nasce só com grant de `COMPANY_ADMIN`+criador; sem `EVERYONE`; raiz `inherit=false` (`RootGrantSeederImpl.java:125-166`).
2. **P2** — **"Meus Documentos"** (pasta pessoal por usuário) **não existe em runtime**; a coluna `owner_company_user_id` existe sem escritor (`V20260928001:90-93`).
3. **P3** — **duas SPECs ativas se contradizem** sobre `EVERYONE` na raiz (`access-control/SPEC.md:232,663,720,794` × `acl-secure-by-default/SPEC.md:325-326`, fossilizado por `EveryOneOptInIT.java:138-149`). É a causa cultural do travamento.

## 2. Decisão (aprovada pelo usuário 2026-10-14)
- **A1 — baseline da raiz = `EVERYONE` nível WRITE (2)**: todo membro **lê e cria pasta na raiz**; **nunca** DELETE/MANAGE. Implementado como **exceção nominal escopada** ao endurecimento (não reversão) via `grant_origin='ROOT_BASELINE'`, avaliado **só no nó-alvo** ⇒ **não propaga** ao conteúdo (**B**). MANAGE da raiz segue só admin (invariante "admin ativo ⇒ raiz utilizável" preservada).
- **B1 — "Meus Documentos"**: pasta materializada por usuário, **provida na mesma transação do onboarding** (nunca lazy); **exclusiva do dono (usuário)** — **grupos e `EVERYONE` explicitamente excluídos**; **veto server-side**.
- **Pasta criada na raiz:** criador recebe **MANAGE da pasta** (`ensureCreatorManage`) e pode convidar membros/grupos. **Não** grava `owner_company_user_id` (senão viraria não-compartilhável).
- **Backfill** de usuários/empresas existentes no MVP. **Raiz** mantém **linha oculta**.
- **R-01** redação RF-01 = B literal. **R-02** baseline da raiz **imutável** (removê-lo ⇒ **409**).

## 3. Escopo
**Dentro:** A1 (seeder+migração+resolver node-local+reconciliação do IT) · B1 (evento de ativação, porta invertida de dono, provisioner same-tx, veto, migrations, ITs) · backfill · UX (seção fixada + ocultar "Permissões" na área pessoal) · ADR-024 + ADR-022 rev.3 · reconciliação documental das 2 SPECs.
**Fora:** raiz implícita/virtual · volume/árvore física em disco · controller do recovery port (`acl-root-admin-carrier-invariant`) · SMTP real · UX-B83-P1-01 (débito ortogonal no `BaseDataTable`).

## 4. Riscos
- A1 abre exceção a decisão recém-arquivada ⇒ **ADR-024** obrigatório; risco de "fossilização" ⇒ regra: teste asserta **propriedade por nó**, nunca **contagem global**.
- Exposição: **B** impede que o baseline alcance o conteúdo; se implementado errado, expõe a empresa inteira (guard de teste obrigatório).
- Área comum poluível (WRITE na raiz) — aceito; mitigar mostrando o criador.
- `replaceAll` poderia apagar o baseline ⇒ **409** (R-02).

## 5. Artefatos
`.spec/backend/acl-member-root-personal/{PROPOSAL,SPEC,PLAN,TASKS}.md` · `.spec/frontend/acl-member-root-personal/{UX-PARECER,SPEC,PLAN,TASKS}.md` · ADR-024 · atualização `access-control/SPEC.md` e `document/ADR-022`.
