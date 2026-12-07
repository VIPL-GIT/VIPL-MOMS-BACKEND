-- Public online booking (5 Dec 2026): a record created by the patient when booking at a new organisation is linked to
-- the account that created it (the account's verified contacts are on the record).
ALTER TABLE patient_app_links DROP CONSTRAINT IF EXISTS ck_patient_app_link_method;
ALTER TABLE patient_app_links ADD CONSTRAINT ck_patient_app_link_method
    CHECK (verification_method IN ('MOBILE_OTP', 'FRONT_DESK', 'ONLINE_REGISTRATION'));
