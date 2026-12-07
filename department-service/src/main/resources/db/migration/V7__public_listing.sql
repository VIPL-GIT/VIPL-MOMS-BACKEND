-- Public healthcare discovery (5 Dec 2026): a department appears on the public hospital page only when an
-- authorised administrator lists it. New departments are not public. public_description is the patient-facing
-- text; the internal description is never published.
ALTER TABLE departments ADD COLUMN IF NOT EXISTS public_listed BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE departments ADD COLUMN IF NOT EXISTS public_description VARCHAR(600);
CREATE INDEX IF NOT EXISTS idx_departments_public ON departments (hospital_id) WHERE public_listed AND NOT deleted;
