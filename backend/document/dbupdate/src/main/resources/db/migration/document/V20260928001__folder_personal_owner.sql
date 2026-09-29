-- 022 / L0 (D-B + ADR-023) — área pessoal: coluna de dono em folders, FORE COMPOSTA de mesmo
-- tenant, e índice único parcial por dono.
--
-- Prefeitura desta migration
-- -------------------------
-- M-12, na forma decidida por D-B: SOMENTE a coluna de dono e o índice de unicidade. NÃO existe
-- coluna `shareable` — o atributo de não-compartilhável é o predicado derivado
-- `owner_company_user_id IS NOT NULL`, para que não haja segunda fonte de verdade que possa divergir
-- da coluna de dono no primeiro UPDATE manual, seed novo ou restore de dump.
--
-- POR QUE A FORE DO DONO É COMPOSTA, E NÃO SIMPLES (ADR-023)
-- ----------------------------------------------------------
-- A forma simples — `REFERENCES company_user(id)` — só prova que a LINHA `company_user` existe. Não
-- prova que ela pertence à mesma empresa da pasta. Verificado em PostgreSQL real (REVIEW-L0-022
-- §1.3): com `company_id = B` e `owner_company_user_id` pertencente a A, o INSERT era ACEITO.
--
-- O índice único parcial NÃO cobre o furo, e é importante dizer por quê: a chave dele começa por
-- `company_id`, logo ele serializa a unicidade DENTRO do tenant (INV-01) e nada além disso. Uma
-- pasta do tenant B apontada para um dono do tenant A é uma linha perfeitamente válida para o
-- índice. Serializar não é impedir.
--
-- E o dano não é o mesmo do pai alienígena (`parent_id`, dívida 13), que por decisão R-2 é
-- detectado por gate. No owner o par `company_id`/`owner` não é metadado de estrutura: é o SUJEITO
-- DE AUTORIZAÇÃO. Uma pasta com dono de fora é `owner IS NOT NULL`, logo — por D-B — é área pessoal:
-- não compartilha (INV-04), não herda (INV-17/INV-18), e tem um único `MANAGE` cujo sujeito pertence a
-- outra empresa. Nenhum membro de B a encontra, INV-02 impede chegar por qualquer outro caminho, e
-- o nó é invisível para o tenant que o contém. O pai alienígena se denuncia na árvore; o nó morto
-- não se denuncia em lugar nenhum. A regra adotada (ADR-023 §4.4, T-1): referência que carrega
-- identidade/autorização tem coincidência de tenant IMPOSTA por FORE composta; referência que
-- carrega estrutura pode ser imposta por gate. `parent_id` é a exceção nomeada, não o padrão.
--
-- A habilitadora `uq_company_user_company_id_id` (TAUTOLÓGICA, porque `id` é PK) vive em
-- `identity/dbupdate`, migration `V20260925001`, e precisa ser aplicada ANTES desta — a ordem é
-- garantida pelo prefixo de versão.
--
-- MATCH SIMPLE — e por que ele é obrigatório, não conveniência
-- ----------------------------------------------------------
-- A FORE é composta e cobre `company_id`, e `folders.company_id` é `NOT NULL`. Ainda assim,
-- `MATCH SIMPLE` (implícito) faz a FORE ser IGNORADA sempre que `owner_company_user_id IS NULL` —
-- que é exatamente o estado de toda pasta corporativa e da raiz. Sem isso, a árvore corporativa
-- inteira e a provisão de raiz em toda criação de tenant seriam derrubadas. A contrapartida é que
-- essa folga NÃO é garantida por esta migration: é garantida por teste — IT-52 (espelho de IT-46,
-- pelo motivo de R-16), porque a correção que fecha o furo é justamente a que pode derrubar a
-- provisão de raiz.
--
-- ON DELETE: RESTRICT — e a escolha é deliberada, porque o padrão errado já existe no schema
-- (`folders.created_by` é ON DELETE SET NULL, em V20260910005:19) e é fácil copiar por conveniência:
--
--   * ON DELETE CASCADE  — apagaria a área pessoal e a subárvore inteira. Contraria RF-10/INV-12
--                         (a área sobrevive a REMOVED/BLOCKED) e transforma um bug de membership em
--                         perda de dado.
--   * ON DELETE SET NULL — faria a área pessoal voltar a ser pasta corporativa comum EM SILÊNCIO,
--                         porque `owner IS NULL` é exatamente o estado de toda pasta corporativa. O
--                         isolamento (INV-02) e o rótulo fixo evaporam sem erro, sem exceção e sem
--                         nenhuma IT deste lote acusar. É o pior dos três porque falha em silêncio.
--   * ON DELETE RESTRICT — a remoção física da membership dona FALHA ALTO, exigindo decisão
--                         explícita e plano de tratamento de dados. Coerente com `folders.parent_id`,
--                         que já é RESTRICT (V20260910005:14), e com a imutabilidade da raiz: o
--                         caminho lento e explícito é o que o produto exige quando o dado é de
--                         identidade de dono. Em runtime o status vai a REMOVED (UPDATE), que é
--                         justamente o caminho que RF-10/INV-12 querem — a linha continua lá.
--
-- NOT DEFERRABLE, e sem MATCH FULL. MATCH FULL obrigaria `company_id` a ser NULL junto com o dono,
-- o que é impossível numa coluna NOT NULL e derrubaria toda a árvore corporativa. NOT VALID é
-- deliberadamente NÃO usado: deixaria a garantia mais fraca justamente para poder ser esquecida.
--
-- [A CONFIRMAR] — efeito colateral PRÉ-EXISTENTE, não introduzido aqui: a FORE não tem índice de
-- suporte no lado pai. A verificação de RI dispara `SELECT ... FROM folders WHERE ...` e o único
-- índice sobre o par é o `uq_folders_personal_owner`, PARCIAL, cujo predicado a query de RI não
-- implica — tende a varredura sequencial em `DELETE FROM company_user`. Como não há caminho de
-- runtime que apague `company_user` (a remoção é `UPDATE` para `REMOVED`), o custo é teórico e
-- nenhum índice é adicionado aqui. Confirmar com `EXPLAIN` antes de decidir o contrário.
--
-- Invariante que o índice impõe (INV-01): no máximo uma pasta pessoal por company_user por tenant.
-- O índice é PARCIAL de propósito: `owner IS NULL` (todas as pastas corporativas e a raiz) fica fora
-- do predicado, então Postgres não trata NULLs como duplicados (semântica de NULL) e a árvore
-- corporativa continua sem restrição extra.
--
-- ROLLBACK NOMEADO (ADR-023 §6) — inverso simétrico, sem perda e sem tocar linha:
--
--   ALTER TABLE folders DROP CONSTRAINT IF EXISTS fk_folders_owner_same_tenant;
--   ALTER TABLE company_user DROP CONSTRAINT IF EXISTS uq_company_user_company_id_id;
--   ALTER TABLE folders ADD CONSTRAINT folders_owner_company_user_id_fkey
--       FOREIGN KEY (owner_company_user_id) REFERENCES company_user(id) ON DELETE RESTRICT;
--
-- O `DROP` não apaga dado, então a perda é zero. O que some é a GARANTIA, em silêncio: depois de
-- L2/L3 o dado sobrevive ao rollback, mas o owner volta a poder ser cross-tenant, e quem avisa é o
-- gate G-01 / IT-53 (detecção nomeada em base já violada).
--
-- Aditiva e idempotente. Nenhum backfill aqui — o backfill dos membros ACTIVE é V{B} (M-14, lote
-- L2), e a criação em runtime é o caminho de escrita da pasta pessoal (L3). Sem detecção e sem
-- fail-closed: a coluna nasce vazia e a constraint habilitadora é tautológica, logo não existe
-- forma de linha a verificar (ADR-023 §3.1, e a razão pela qual a IT-47 não é exigida).

-- 1) coluna plain — a FORE entra nomeada no passo 3, para haver UMA fonte de verdade.
ALTER TABLE folders
    ADD COLUMN IF NOT EXISTS owner_company_user_id UUID;

-- 2) drop defensivo da FORE simples, caso uma base já tenha a coluna com a FORE embutida.
--    Idempotente e sem custo, e é o que torna a migration robusta às duas situações (ADR-023 §5.1,
--    passo 4). Rodar mesmo sem a coluna, não há o que remover.
ALTER TABLE folders
    DROP CONSTRAINT IF EXISTS folders_owner_company_user_id_fkey;

-- 3) a FORE composta — a garantia de que o dono é do mesmo tenant que a pasta.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'folders'::regclass
          AND conname = 'fk_folders_owner_same_tenant'
    ) THEN
        ALTER TABLE folders
            ADD CONSTRAINT fk_folders_owner_same_tenant
                FOREIGN KEY (company_id, owner_company_user_id)
                REFERENCES company_user (company_id, id)
                ON DELETE RESTRICT
                NOT DEFERRABLE;
    END IF;
END
$$;

-- 4) Índice único parcial de dono (INV-01 em banco; ADR §3.2.2). NÃO é tocado por esta FORE, e
--    continua cobrindo a consulta de leitura de "minha área pessoal" (company_id + owner), que é o
--    predicado derivado de D-B.
CREATE UNIQUE INDEX IF NOT EXISTS uq_folders_personal_owner
    ON folders (company_id, owner_company_user_id)
    WHERE owner_company_user_id IS NOT NULL;
