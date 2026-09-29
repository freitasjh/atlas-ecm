-- 022 / L0 (ADR-023) — constraint HABILITADORA para a FORE composta do dono de pasta pessoal.
--
-- O que esta migration faz
-- -----------------------
-- Acrescenta `UNIQUE (company_id, id)` em `company_user`. É o alvo composto que a FOREIGN KEY
-- `fk_folders_owner_same_tenant` (V20260928001, contexto `document`) precisa referenciar, porque
-- `company_user` só tinha PK em `id` e `UNIQUE (company_id, user_id)` — nenhuma das duas é
-- referenciável pelo par (empresa, membership).
--
-- POR QUE ESTA CONSTRAINT É TAUTOLÓGICA
-- ------------------------------------
-- `id` é a PRIMARY KEY de `company_user`. Logo nenhuma linha legal da tabela pode violar a
-- unicidade de `(company_id, id)`: para ter o mesmo par, teria de ter o mesmo `id`. Isto não é uma
-- regra de negócio — é um habilitador técnico, e é por isso que:
--
--   * NÃO rejeita nada que antes fosse aceito (zero superfície nova de rejeição);
--   * NÃO exige backfill, NÃO exige detecção prévia e NÃO tem fase de fail-closed sobre dado
--     violador — toda linha já existente satisfaz a constraint por construção da PK;
--   * NÃO é fail-closed por escolha: se alguém apagar esta constraint, a FORE composta de
--     `folders` passa a falhar na criação (alvo inexistente) — ou seja, a ausência desta constraint
--     é barulhenta, e nunca silenciosa.
--
-- Custo: um índice a mais numa tabela de baixo volume de escrita (membership é criada no invite e
-- atualizada em mudança de `status`). `ACCESS EXCLUSIVE` curto durante o build do índice.
--
-- ORDEM DE VERSÃO (contratada pelo ADR-023 §5.1)
-- --------------------------------------------
-- `V20260925001` (identity) < `V20260928001` (document). O `identity` já está em
-- `spring.flyway.locations`, e o Flyway ordena por versão e não por location, então a constraint
-- precisa existir antes de a FORE composta ser declarada. Se esta versão for renumerada para cima
-- de `20260928001`, a migration de `document` passa a falhar — e a falha é o comportamento correto.
--
-- [A CONFIRMAR] — efeito colateral pré-existente, NÃO introduzido aqui: a verificação de RI de
-- `folders → company_user` não tem índice de suporte no lado pai. O único índice sobre o par é o
-- `uq_folders_personal_owner`, PARCIAL, cujo predicado (`owner_company_user_id IS NOT NULL`) a query
-- de RI não implica. Como não existe caminho de runtime que execute `DELETE FROM company_user`
-- (a remoção é `UPDATE` de status para `REMOVED`), o custo é teórico e nenhum índice é adicionado
-- aqui. Confirmar com `EXPLAIN` antes de decidir o contrário.
--
-- Idempotente: `ADD CONSTRAINT` não aceita `IF NOT EXISTS`, logo a checagem vai em bloco `DO`,
-- no mesmo padrão de `V20260910006` (document).

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'company_user'::regclass
          AND conname = 'uq_company_user_company_id_id'
    ) THEN
        ALTER TABLE company_user
            ADD CONSTRAINT uq_company_user_company_id_id UNIQUE (company_id, id);
    END IF;
END
$$;
