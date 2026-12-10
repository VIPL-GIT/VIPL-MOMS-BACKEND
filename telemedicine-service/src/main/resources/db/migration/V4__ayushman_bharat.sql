-- Phase 3: Ayushman Bharat.
--  * PM-JAY: which network hospitals are empanelled, and the patient's beneficiary status on a referral (checked by
--    staff on the beneficiary identification system or the Ayushman card; never inferred from ABHA).
--  * Ayushman Arogya Mandir (AAM): which SHC / PHC / UPHC are designated AAM, and the CPHC service package of each
--    teleconsultation and referral, for AAM reporting.

ALTER TABLE tele_facilities
    ADD COLUMN pmjay_empanelled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN aam_designated   BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE tele_sessions
    ADD COLUMN service_package VARCHAR(40);

ALTER TABLE tele_referrals
    ADD COLUMN service_package       VARCHAR(40),
    ADD COLUMN pmjay_status          VARCHAR(20) NOT NULL DEFAULT 'NOT_CHECKED',
    ADD COLUMN pmjay_beneficiary_id  VARCHAR(30),
    ADD COLUMN pmjay_checked_at      TIMESTAMPTZ,
    ADD COLUMN pmjay_checked_by_name VARCHAR(200),
    ADD CONSTRAINT ck_tele_referrals_pmjay_status CHECK (pmjay_status IN ('NOT_CHECKED', 'BENEFICIARY', 'NOT_BENEFICIARY')),
    ADD CONSTRAINT ck_tele_referrals_pmjay_id CHECK (pmjay_status <> 'BENEFICIARY' OR pmjay_beneficiary_id IS NOT NULL);

CREATE INDEX ix_tele_sessions_package ON tele_sessions (tenant_id, scheduled_date, service_package) WHERE service_package IS NOT NULL;
CREATE INDEX ix_tele_referrals_package ON tele_referrals (tenant_id, created_at, service_package) WHERE service_package IS NOT NULL;
