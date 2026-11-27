-- Phase 16: a hospital's logo is a file in the central file store (records-service); only its id is kept here.
ALTER TABLE hospitals ADD COLUMN IF NOT EXISTS logo_file_id UUID;
