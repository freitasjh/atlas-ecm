-- Add missing 'plan' column to company table
ALTER TABLE company ADD COLUMN IF NOT EXISTS plan VARCHAR(32);
