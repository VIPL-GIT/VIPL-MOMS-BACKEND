-- Wards and the facility hierarchy (hospital-service: campus > building > floor > wing > room > bed).
-- An IPD ward can now be set up from a wing (or from the rooms of a floor that are not in any wing): the ward
-- remembers that area, its beds are taken from it, and the facility page shows which wing is which ward.
-- area_id refers to hospital-service (no cross-database foreign key); area_label is the readable location kept here.
ALTER TABLE wards ADD COLUMN IF NOT EXISTS area_type VARCHAR(10);
ALTER TABLE wards ADD COLUMN IF NOT EXISTS area_id UUID;
ALTER TABLE wards ADD COLUMN IF NOT EXISTS area_label VARCHAR(400);
ALTER TABLE wards DROP CONSTRAINT IF EXISTS ck_wards_area;
ALTER TABLE wards ADD CONSTRAINT ck_wards_area CHECK ((area_type IS NULL AND area_id IS NULL)
    OR (area_type IN ('WING', 'FLOOR') AND area_id IS NOT NULL));
-- One active ward per wing / floor area.
CREATE UNIQUE INDEX IF NOT EXISTS uk_wards_active_area ON wards (tenant_id, hospital_id, area_id)
    WHERE area_id IS NOT NULL AND status = 'ACTIVE';
