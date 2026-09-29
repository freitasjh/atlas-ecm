-- Folder Management F0 (FM-BE-02) — Atlas ECM
-- Depends on V20260910005 (folders + root seed)
-- documents.parent_folder_id 2-step: ADD nullable -> ensureRoot -> backfill -> SET NOT NULL + FK + IDX.
-- Backfill batched por company (evita lock longo); RESTRICT: folder delete nunca cascade docs.

-- step 1: coluna nullable (documentos pre-existentes sobrevivem ao ADD)
ALTER TABLE IF EXISTS documents ADD COLUMN IF NOT EXISTS parent_folder_id UUID;

-- ensureRoot: companies criadas entre V20260910005 e esta migration ganham root
INSERT INTO folders (company_id, parent_id, code, name, path, depth)
SELECT c.id, NULL, 'ROOT', 'Raiz', '/', 0
FROM company c
WHERE NOT EXISTS (
    SELECT 1 FROM folders f WHERE f.company_id = c.id AND f.code = 'ROOT'
);

UPDATE folders SET path = '/' || id || '/'
WHERE code = 'ROOT' AND path <> '/' || id || '/';

-- backfill: documentos orfaos de pasta vao para a root do proprio tenant
UPDATE documents d SET parent_folder_id = f.id
FROM folders f
WHERE d.parent_folder_id IS NULL
  AND f.company_id = d.company_id
  AND f.code = 'ROOT';

-- step 2: FK RESTRICT (idempotente via pg_constraint) + NOT NULL + indice
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_documents_parent_folder') THEN
        ALTER TABLE documents ADD CONSTRAINT fk_documents_parent_folder
            FOREIGN KEY (parent_folder_id) REFERENCES folders(id) ON DELETE RESTRICT;
    END IF;
END
$$;

ALTER TABLE documents ALTER COLUMN parent_folder_id SET NOT NULL;

CREATE INDEX idx_documents_parent_folder ON documents(parent_folder_id);
