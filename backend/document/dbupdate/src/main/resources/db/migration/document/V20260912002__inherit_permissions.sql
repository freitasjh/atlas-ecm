-- E1 access-control (BE-22 / ADR-014): inheritance flag on folders + documents.
-- Resolution: effective = max(own grants + ancestors); a node with
-- inherit_permissions=false only considers its own grants; walking up stops
-- inclusively at the first ancestor with inherit_permissions=false.
ALTER TABLE folders ADD COLUMN IF NOT EXISTS inherit_permissions BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE documents ADD COLUMN IF NOT EXISTS inherit_permissions BOOLEAN NOT NULL DEFAULT TRUE;
