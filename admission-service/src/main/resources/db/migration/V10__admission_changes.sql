-- Phase 22c: corrections to an open admission (attending doctor, department, admission type / source, provisional
-- diagnosis, expected discharge date). The admission row holds the current values; every change keeps the old and
-- new value, the reason and who made it. Rows are never updated or deleted. Ward / room / bed moves stay in
-- bed_occupancies (transfer history).
CREATE TABLE admission_changes (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    admission_id UUID NOT NULL REFERENCES admissions (id),
    change_group UUID NOT NULL,
    field VARCHAR(40) NOT NULL,
    old_value VARCHAR(600),
    new_value VARCHAR(600),
    reason VARCHAR(500) NOT NULL,
    changed_by UUID,
    changed_by_name VARCHAR(200),
    changed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_admission_changes_field CHECK (field IN ('ATTENDING_DOCTOR', 'DEPARTMENT', 'ADMISSION_TYPE',
        'ADMISSION_SOURCE', 'PROVISIONAL_DIAGNOSIS', 'EXPECTED_DISCHARGE_DATE'))
);
CREATE INDEX idx_admission_changes_admission ON admission_changes (admission_id, changed_at);
CREATE INDEX idx_admission_changes_group ON admission_changes (change_group);
