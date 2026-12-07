-- Public healthcare discovery (5 Dec 2026): a service (consultation, test, package…) is shown on the public hospital
-- page only after an authorised administrator lists it. New services are not public.
ALTER TABLE healthcare_services ADD COLUMN IF NOT EXISTS public_listed BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX IF NOT EXISTS idx_healthcare_services_public ON healthcare_services (hospital_id) WHERE public_listed;
