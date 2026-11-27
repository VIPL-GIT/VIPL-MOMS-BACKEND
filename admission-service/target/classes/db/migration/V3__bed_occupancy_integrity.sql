-- A bed can hold at most one live occupancy, and an admission at most one current bed.
-- These partial unique indexes make concurrent double-allocation impossible at the database level.
CREATE UNIQUE INDEX uk_bed_occupancy_live_bed ON bed_occupancies (ward_bed_id) WHERE released_at IS NULL;
CREATE UNIQUE INDEX uk_bed_occupancy_live_admission ON bed_occupancies (admission_id) WHERE released_at IS NULL;
ALTER TABLE bed_occupancies ADD CONSTRAINT ck_bed_occupancy_period CHECK (released_at IS NULL OR released_at >= occupied_at);

-- One active admission per patient per hospital.
CREATE UNIQUE INDEX uk_admissions_active_patient ON admissions (tenant_id, hospital_id, patient_id)
    WHERE status IN ('ADMITTED', 'DISCHARGE_INITIATED');

-- A discharged admission must have a disposition and summary.
ALTER TABLE admissions ADD CONSTRAINT ck_admissions_discharge
    CHECK (status <> 'DISCHARGED' OR (discharge_type IS NOT NULL AND discharged_at IS NOT NULL AND discharge_summary IS NOT NULL));
