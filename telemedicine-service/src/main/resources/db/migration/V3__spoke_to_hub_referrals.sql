-- Telemedicine, Phase 2 (Dec 2026): spoke-to-hub teleconsultation referrals and hub specialist rosters.
-- A medical officer / CHO at a spoke (AAM, PHC, CHC...) asks a specialist at a hub up the network for advice, either
-- live (video with the patient present at the spoke) or asynchronously (written advice). The referral belongs to the
-- organisation and is visible to exactly two hospitals at a time: the referring spoke and the current hub.

CREATE TABLE tele_roster_entries (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    specialty VARCHAR(40) NOT NULL,
    doctor_id UUID NOT NULL,
    doctor_name VARCHAR(200) NOT NULL,
    -- NULL = every day.
    day_of_week VARCHAR(10),
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_tele_roster_day CHECK (day_of_week IS NULL OR day_of_week IN
        ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY')),
    CONSTRAINT ck_tele_roster_times CHECK (end_time > start_time)
);
CREATE INDEX idx_tele_roster_hub ON tele_roster_entries (tenant_id, hospital_id, specialty);

CREATE TABLE tele_referrals (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    referral_number VARCHAR(30) NOT NULL,
    from_hospital_id UUID NOT NULL,
    from_hospital_name VARCHAR(250) NOT NULL,
    to_hospital_id UUID NOT NULL,
    to_hospital_name VARCHAR(250) NOT NULL,
    first_to_hospital_id UUID NOT NULL,
    specialty VARCHAR(40) NOT NULL,
    priority VARCHAR(20) NOT NULL,
    mode VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    patient_gender VARCHAR(20),
    patient_date_of_birth DATE,
    patient_mobile VARCHAR(15),
    spoke_encounter_id UUID,
    chief_complaint VARCHAR(500) NOT NULL,
    history VARCHAR(4000),
    vitals VARCHAR(1000),
    provisional_diagnosis VARCHAR(500),
    question VARCHAR(1000),
    consent_mode VARCHAR(30) NOT NULL,
    consent_recorded_at TIMESTAMPTZ NOT NULL,
    referred_by_user_id UUID,
    referred_by_staff_id UUID,
    referred_by_name VARCHAR(200),
    assigned_doctor_id UUID,
    assigned_doctor_name VARCHAR(200),
    accepted_at TIMESTAMPTZ,
    due_at TIMESTAMPTZ NOT NULL,
    escalation_count INT NOT NULL DEFAULT 0,
    escalated_at TIMESTAMPTZ,
    -- Set once the "overdue" notice went out and there was no higher hub to escalate to.
    overdue_notified BOOLEAN NOT NULL DEFAULT FALSE,
    session_id UUID,
    assessment VARCHAR(2000),
    advice VARCHAR(4000),
    suggested_medicines VARCHAR(2000),
    investigations VARCHAR(1000),
    follow_up VARCHAR(500),
    transfer_recommended BOOLEAN NOT NULL DEFAULT FALSE,
    advised_at TIMESTAMPTZ,
    decline_reason VARCHAR(500),
    cancel_reason VARCHAR(500),
    closing_note VARCHAR(500),
    closed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_tele_referrals_number UNIQUE (tenant_id, referral_number),
    CONSTRAINT ck_tele_referrals_hospitals CHECK (from_hospital_id <> to_hospital_id),
    CONSTRAINT ck_tele_referrals_priority CHECK (priority IN ('ROUTINE', 'URGENT', 'EMERGENCY')),
    CONSTRAINT ck_tele_referrals_mode CHECK (mode IN ('LIVE', 'ASYNC')),
    CONSTRAINT ck_tele_referrals_status CHECK (status IN ('REQUESTED', 'ACCEPTED', 'ADVISED', 'CLOSED', 'DECLINED', 'CANCELLED')),
    CONSTRAINT ck_tele_referrals_consent CHECK (consent_mode IN ('VERBAL', 'WRITTEN', 'ELECTRONIC'))
);
CREATE INDEX idx_tele_referrals_incoming ON tele_referrals (tenant_id, to_hospital_id, status, due_at);
CREATE INDEX idx_tele_referrals_outgoing ON tele_referrals (tenant_id, from_hospital_id, created_at DESC);
CREATE INDEX idx_tele_referrals_due ON tele_referrals (due_at) WHERE status = 'REQUESTED' AND NOT overdue_notified;

CREATE TABLE tele_referral_events (
    id UUID PRIMARY KEY,
    referral_id UUID NOT NULL REFERENCES tele_referrals (id) ON DELETE CASCADE,
    hospital_id UUID,
    event_type VARCHAR(40) NOT NULL,
    actor_user_id UUID,
    actor_name VARCHAR(200),
    note VARCHAR(500),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_tele_referral_events_referral ON tele_referral_events (referral_id, occurred_at);

-- A video session can now belong to a referral (held at the hub, joined from the spoke) instead of an appointment.
ALTER TABLE tele_sessions ALTER COLUMN appointment_id DROP NOT NULL;
ALTER TABLE tele_sessions ADD COLUMN referral_id UUID;
ALTER TABLE tele_sessions ADD CONSTRAINT ck_tele_sessions_source CHECK (appointment_id IS NOT NULL OR referral_id IS NOT NULL);
CREATE UNIQUE INDEX uk_tele_sessions_referral ON tele_sessions (tenant_id, referral_id) WHERE referral_id IS NOT NULL;
