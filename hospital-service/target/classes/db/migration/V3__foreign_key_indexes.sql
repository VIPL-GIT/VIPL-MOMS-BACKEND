-- Phase 6 performance: PostgreSQL does not index foreign-key columns automatically. Without these, joins and
-- every delete or key update on the parent table scan the child table (found with pg_constraint / pg_index).
CREATE INDEX IF NOT EXISTS idx_hospital_addresses_hospital_id ON hospital_addresses (hospital_id);
CREATE INDEX IF NOT EXISTS idx_hospital_contacts_hospital_id ON hospital_contacts (hospital_id);
CREATE INDEX IF NOT EXISTS idx_hospital_accreditations_hospital_id ON hospital_accreditations (hospital_id);
CREATE INDEX IF NOT EXISTS idx_hospital_rooms_wing_id ON hospital_rooms (wing_id);
CREATE INDEX IF NOT EXISTS idx_hospital_service_locations_room_id ON hospital_service_locations (room_id);
