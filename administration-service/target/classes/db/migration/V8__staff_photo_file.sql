-- Phase 16: a staff member's photograph is a file in the central file store (records-service); only its id is kept.
-- Staff documents keep "file:<id>" in storage_key when their file is in the central store.
ALTER TABLE staff ADD COLUMN IF NOT EXISTS photo_file_id UUID;
