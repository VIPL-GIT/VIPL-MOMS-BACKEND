-- Phase 17: the organisation's logo as a file in the central MOMS file store (records-service). logo_url stays for
-- existing external links; the portal prefers the stored file when both exist.
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS logo_file_id UUID;
