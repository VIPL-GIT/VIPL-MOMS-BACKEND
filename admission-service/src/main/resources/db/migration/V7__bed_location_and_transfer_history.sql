-- Phase 18: readable bed location (from the hospital facility register) and who moved the patient.
-- The facility register (hospital-service) stays authoritative; these columns are a refreshed copy so ward
-- boards, worklists and admission lists can show "Campus › Building › Floor › Room" without a call per row.
ALTER TABLE ward_beds ADD COLUMN IF NOT EXISTS room_id UUID;
ALTER TABLE ward_beds ADD COLUMN IF NOT EXISTS room_name VARCHAR(150);
ALTER TABLE ward_beds ADD COLUMN IF NOT EXISTS bed_type VARCHAR(80);
ALTER TABLE ward_beds ADD COLUMN IF NOT EXISTS location_path VARCHAR(600);
ALTER TABLE ward_beds ADD COLUMN IF NOT EXISTS location_synced_at TIMESTAMPTZ;
CREATE INDEX IF NOT EXISTS idx_ward_beds_room ON ward_beds (ward_id, room_id);

-- Every bed period keeps the bed it came from and the staff member who made the move (history is never rewritten).
ALTER TABLE bed_occupancies ADD COLUMN IF NOT EXISTS from_ward_bed_id UUID REFERENCES ward_beds (id);
ALTER TABLE bed_occupancies ADD COLUMN IF NOT EXISTS moved_by UUID;
ALTER TABLE bed_occupancies ADD COLUMN IF NOT EXISTS moved_by_name VARCHAR(200);
CREATE INDEX IF NOT EXISTS idx_bed_occupancies_from_bed ON bed_occupancies (from_ward_bed_id) WHERE from_ward_bed_id IS NOT NULL;
