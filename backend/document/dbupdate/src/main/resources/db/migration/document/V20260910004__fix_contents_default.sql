-- Document 006 amend — corrective only, never edits V20260910003 (applied).
-- New content rows are inserted with ref_count=1 explicitly via
-- ContentRepository.storeReference (INSERT ... ON CONFLICT DO NOTHING + atomic +1),
-- so the column default must be 0: a row must never appear with an implicit
-- count of 1 without an owning reference.
ALTER TABLE IF EXISTS contents ALTER COLUMN ref_count SET DEFAULT 0;
