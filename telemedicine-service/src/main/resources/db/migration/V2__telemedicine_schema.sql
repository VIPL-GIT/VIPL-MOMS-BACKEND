-- Telemedicine, Phase 1 (Dec 2026): teleconsultation sessions and the hub-and-spoke facility network.
-- Public health hierarchy (India): State hub / Medical College -> District Hospital -> Sub-District Hospital -> CHC
-- -> PHC -> Ayushman Arogya Mandir (sub-health-centre level). Each MOMS hospital of the organisation can be placed in
-- this network; hospital-service itself is not changed.

CREATE TABLE tele_facilities (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    hospital_name VARCHAR(250) NOT NULL,
    facility_level VARCHAR(40) NOT NULL,
    -- The facility this one escalates to (its hub). NULL for the top of the network.
    parent_hospital_id UUID,
    -- True when this facility provides specialists to the facilities below it.
    hub BOOLEAN NOT NULL DEFAULT FALSE,
    -- Ayushman Bharat Digital Mission Health Facility Registry ID, when the facility is registered.
    hfr_id VARCHAR(40),
    district VARCHAR(120),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_tele_facilities_hospital UNIQUE (tenant_id, hospital_id),
    CONSTRAINT ck_tele_facilities_level CHECK (facility_level IN ('STATE_HUB', 'MEDICAL_COLLEGE', 'DISTRICT_HOSPITAL',
        'SUB_DISTRICT_HOSPITAL', 'CHC', 'PHC', 'AAM_SHC', 'OTHER')),
    CONSTRAINT ck_tele_facilities_not_own_parent CHECK (parent_hospital_id IS NULL OR parent_hospital_id <> hospital_id)
);
CREATE INDEX idx_tele_facilities_parent ON tele_facilities (tenant_id, parent_hospital_id);

CREATE TABLE tele_sessions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    session_number VARCHAR(30) NOT NULL,
    appointment_id UUID NOT NULL,
    appointment_number VARCHAR(30),
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    patient_mobile VARCHAR(10),
    doctor_id UUID NOT NULL,
    doctor_name VARCHAR(200) NOT NULL,
    department_id UUID,
    scheduled_date DATE NOT NULL,
    scheduled_start TIME NOT NULL,
    scheduled_end TIME,
    mode VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    provider VARCHAR(20) NOT NULL,
    -- Unguessable room name on the video server; never derived from patient data.
    room_name VARCHAR(80) NOT NULL,
    consent_mode VARCHAR(30),
    consent_recorded_at TIMESTAMPTZ,
    consent_recorded_by UUID,
    doctor_joined_at TIMESTAMPTZ,
    patient_joined_at TIMESTAMPTZ,
    assisted_joined_at TIMESTAMPTZ,
    started_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    end_note VARCHAR(500),
    cancelled_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_tele_sessions_appointment UNIQUE (tenant_id, appointment_id),
    CONSTRAINT uk_tele_sessions_room UNIQUE (room_name),
    CONSTRAINT uk_tele_sessions_number UNIQUE (tenant_id, hospital_id, session_number),
    CONSTRAINT ck_tele_sessions_mode CHECK (mode IN ('VIDEO', 'AUDIO')),
    CONSTRAINT ck_tele_sessions_status CHECK (status IN ('SCHEDULED', 'WAITING', 'LIVE', 'ENDED', 'CANCELLED')),
    CONSTRAINT ck_tele_sessions_provider CHECK (provider IN ('JITSI')),
    CONSTRAINT ck_tele_sessions_consent CHECK (consent_mode IS NULL OR consent_mode IN ('PATIENT_INITIATED', 'VERBAL', 'WRITTEN', 'ELECTRONIC'))
);
CREATE INDEX idx_tele_sessions_day ON tele_sessions (tenant_id, hospital_id, scheduled_date, scheduled_start);
CREATE INDEX idx_tele_sessions_doctor_day ON tele_sessions (tenant_id, hospital_id, doctor_id, scheduled_date);
CREATE INDEX idx_tele_sessions_patient ON tele_sessions (tenant_id, patient_id, scheduled_date DESC);

-- Who did what in a session (Telemedicine Practice Guidelines 2020 expect a record of the consultation).
CREATE TABLE tele_session_events (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES tele_sessions (id) ON DELETE CASCADE,
    event_type VARCHAR(40) NOT NULL,
    actor_role VARCHAR(20) NOT NULL,
    actor_user_id UUID,
    actor_name VARCHAR(200),
    note VARCHAR(500),
    occurred_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_tele_session_events_role CHECK (actor_role IN ('DOCTOR', 'ASSISTANT', 'PATIENT', 'STAFF', 'SYSTEM'))
);
CREATE INDEX idx_tele_session_events_session ON tele_session_events (session_id, occurred_at);
