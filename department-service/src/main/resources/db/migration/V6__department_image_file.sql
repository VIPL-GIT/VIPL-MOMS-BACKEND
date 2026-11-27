-- Phase 17: a department / facility picture in the central MOMS file store (records-service).
ALTER TABLE departments ADD COLUMN IF NOT EXISTS image_file_id UUID;
