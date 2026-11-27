-- Phase 17: a picture of the item / equipment in the central MOMS file store (records-service).
ALTER TABLE inventory_items ADD COLUMN IF NOT EXISTS image_file_id UUID;
