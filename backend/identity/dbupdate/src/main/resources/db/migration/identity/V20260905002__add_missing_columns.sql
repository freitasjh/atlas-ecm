-- Add missing columns for Hibernate 7 compatibility
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS created_by UUID REFERENCES app_user(id) ON DELETE SET NULL;
ALTER TABLE company_user_role ADD COLUMN IF NOT EXISTS granted_by UUID REFERENCES app_user(id) ON DELETE SET NULL;
