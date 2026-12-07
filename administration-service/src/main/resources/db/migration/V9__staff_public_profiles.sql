-- Public healthcare discovery (5 Dec 2026): a doctor appears publicly only after an authorised administrator
-- publishes their profile. Only the fields below (and the doctor's name, specialty and qualification titles) are
-- ever shown; contact details, registration numbers, addresses and documents stay private.
CREATE TABLE IF NOT EXISTS staff_public_profiles (
    staff_id UUID PRIMARY KEY REFERENCES staff(id),
    tenant_id UUID NOT NULL,
    listed BOOLEAN NOT NULL DEFAULT FALSE,
    bio VARCHAR(1500),
    languages VARCHAR(300),
    experience_years INTEGER CHECK (experience_years IS NULL OR experience_years BETWEEN 0 AND 70),
    show_photo BOOLEAN NOT NULL DEFAULT TRUE,
    show_qualifications BOOLEAN NOT NULL DEFAULT TRUE,
    online_consultation BOOLEAN NOT NULL DEFAULT FALSE,
    published_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_staff_public_profiles_listed ON staff_public_profiles (tenant_id) WHERE listed;
