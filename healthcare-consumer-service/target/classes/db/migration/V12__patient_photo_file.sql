-- Phase 16: a patient's photograph is a file in the central file store (records-service); only its id is kept here.
ALTER TABLE patients ADD COLUMN IF NOT EXISTS photo_file_id UUID;
