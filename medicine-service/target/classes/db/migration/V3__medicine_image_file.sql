-- Phase 16: a medicine's picture is a file in the central file store (records-service); only its id is kept here.
ALTER TABLE medicines ADD COLUMN IF NOT EXISTS image_file_id UUID;
