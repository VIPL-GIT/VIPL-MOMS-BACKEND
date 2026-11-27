-- Phase 7 performance: patient name search at one hospital (measured in docs/PERFORMANCE.md, section "Phase 7").
-- The registration row carries the patient's searchable text (lower-case first name, last name and UHID), so a
-- name search reads only this hospital's matching registrations through one (hospital_id, trigram) index instead
-- of matching names across every patient of the organisation and then joining. Measured on the 5-lakh data set:
-- name search 111 ms -> 17 ms, two-word name 192 ms -> 20 ms (single user, no parallel workers).
--
-- The column is maintained by the database itself, so no application path can leave it stale:
--   * a registration gets its patient's text when inserted or moved to another patient (merge);
--   * a change to a patient's first name, last name or UHID updates all of that patient's registrations.
-- btree_gin is a trusted extension (the database owner can create it), needed for the combined index in V10.
CREATE EXTENSION IF NOT EXISTS btree_gin;

ALTER TABLE patient_registrations ADD COLUMN IF NOT EXISTS search_text TEXT;

CREATE OR REPLACE FUNCTION patient_search_text(first_name TEXT, last_name TEXT, uhid TEXT) RETURNS TEXT
    LANGUAGE sql IMMUTABLE AS $$ SELECT lower(coalesce(first_name, '') || ' ' || coalesce(last_name, '') || ' ' || coalesce(uhid, '')) $$;

CREATE OR REPLACE FUNCTION trg_registration_search_text() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT patient_search_text(p.first_name, p.last_name, p.uhid) INTO NEW.search_text FROM patients p WHERE p.id = NEW.patient_id;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION trg_patient_search_text() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE patient_registrations SET search_text = patient_search_text(NEW.first_name, NEW.last_name, NEW.uhid)
    WHERE patient_id = NEW.id;
    RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS registration_search_text ON patient_registrations;
CREATE TRIGGER registration_search_text BEFORE INSERT OR UPDATE OF patient_id ON patient_registrations
    FOR EACH ROW EXECUTE FUNCTION trg_registration_search_text();

DROP TRIGGER IF EXISTS patient_search_text ON patients;
CREATE TRIGGER patient_search_text AFTER UPDATE OF first_name, last_name, uhid ON patients
    FOR EACH ROW WHEN (OLD.first_name IS DISTINCT FROM NEW.first_name OR OLD.last_name IS DISTINCT FROM NEW.last_name
                       OR OLD.uhid IS DISTINCT FROM NEW.uhid)
    EXECUTE FUNCTION trg_patient_search_text();

-- Backfill existing registrations (about 40 s for 5,94,010 registrations on the development machine).
UPDATE patient_registrations r SET search_text = patient_search_text(p.first_name, p.last_name, p.uhid)
FROM patients p WHERE p.id = r.patient_id AND r.search_text IS DISTINCT FROM patient_search_text(p.first_name, p.last_name, p.uhid);
