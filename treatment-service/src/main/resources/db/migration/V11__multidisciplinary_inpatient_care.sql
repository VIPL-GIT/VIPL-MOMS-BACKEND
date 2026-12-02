-- Phase 25: multidisciplinary inpatient care.
--   1. Admission problem list: the conditions treated during this admission (primary / secondary), who diagnosed them,
--      which specialty is responsible, status, history. Encounter diagnoses and the longitudinal problem list
--      (records-service) are linked by ID, not copied into one text field.
--   2. Inpatient consultation requests: referrals gain the admission, requesting department, related problem, clinical
--      context, assignment history, consultation encounter and the specialist's structured note.
--   3. Orders and prescriptions may name the problem they are for; a repeat of the same test can be confirmed with a
--      reason (warning, never a hard block).
--   4. Result acknowledgment by the responsible doctor (separate from merely opening a result).
--   5. Hospital policy: consultant order mode, follow-up access, response targets (only if the hospital sets them),
--      duplicate-test window.

-- 1. -----------------------------------------------------------------------------------------------------------------
CREATE TABLE admission_problems (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    admission_id UUID NOT NULL,
    encounter_id UUID REFERENCES encounters (id),
    diagnosis_id UUID REFERENCES diagnoses (id),
    longitudinal_problem_id UUID,
    code VARCHAR(20),
    coding_system VARCHAR(20),
    description VARCHAR(500) NOT NULL,
    classification VARCHAR(10) NOT NULL,
    certainty VARCHAR(15) NOT NULL DEFAULT 'PROVISIONAL',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    onset_date DATE,
    recorded_at TIMESTAMPTZ NOT NULL,
    recorded_by UUID,
    recorded_by_name VARCHAR(200),
    responsible_department_id UUID,
    responsible_department_name VARCHAR(200),
    notes VARCHAR(1000),
    status_changed_at TIMESTAMPTZ,
    status_changed_by UUID,
    status_changed_by_name VARCHAR(200),
    status_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_admission_problems_class CHECK (classification IN ('PRIMARY', 'SECONDARY')),
    CONSTRAINT ck_admission_problems_certainty CHECK (certainty IN ('PROVISIONAL', 'CONFIRMED', 'DIFFERENTIAL')),
    CONSTRAINT ck_admission_problems_status CHECK (status IN ('ACTIVE', 'RESOLVED', 'RULED_OUT', 'ENTERED_IN_ERROR')),
    CONSTRAINT ck_admission_problems_system CHECK (coding_system IS NULL OR coding_system IN ('ICD-10', 'SNOMED-CT', 'LOCAL'))
);
CREATE UNIQUE INDEX uk_admission_problems_primary ON admission_problems (admission_id)
    WHERE classification = 'PRIMARY' AND status = 'ACTIVE';
CREATE INDEX idx_admission_problems_admission ON admission_problems (tenant_id, hospital_id, admission_id, recorded_at);
CREATE INDEX idx_admission_problems_patient ON admission_problems (tenant_id, hospital_id, patient_id);

-- Every change of a problem (added, classification, status, correction) with old and new value. Never updated.
CREATE TABLE admission_problem_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    problem_id UUID NOT NULL REFERENCES admission_problems (id),
    admission_id UUID NOT NULL,
    event VARCHAR(30) NOT NULL,
    old_value VARCHAR(200),
    new_value VARCHAR(200),
    reason VARCHAR(500),
    actor_id UUID,
    actor_name VARCHAR(200),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_admission_problem_events_problem ON admission_problem_events (problem_id, occurred_at);
CREATE FUNCTION admission_problem_events_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'admission_problem_events is append-only';
END $$;
CREATE TRIGGER trg_admission_problem_events_no_update BEFORE UPDATE OR DELETE ON admission_problem_events
    FOR EACH ROW EXECUTE FUNCTION admission_problem_events_immutable();

-- 2. -----------------------------------------------------------------------------------------------------------------
ALTER TABLE referrals
    ADD COLUMN admission_id UUID,
    ADD COLUMN requesting_department_id UUID,
    ADD COLUMN requesting_department_name VARCHAR(200),
    ADD COLUMN related_problem_id UUID REFERENCES admission_problems (id),
    ADD COLUMN clinical_context VARCHAR(2000),
    ADD COLUMN assigned_at TIMESTAMPTZ,
    ADD COLUMN assigned_by UUID,
    ADD COLUMN deferred_reason VARCHAR(500),
    ADD COLUMN consultation_started_at TIMESTAMPTZ,
    ADD COLUMN consultation_findings VARCHAR(4000),
    ADD COLUMN consultation_assessment VARCHAR(4000),
    ADD COLUMN consultation_recommendations VARCHAR(4000),
    ADD COLUMN follow_up_instructions VARCHAR(2000),
    ADD COLUMN completed_by UUID,
    ADD COLUMN completed_by_name VARCHAR(200),
    ADD COLUMN closed_reason VARCHAR(500),
    ADD COLUMN target_response_at TIMESTAMPTZ;
ALTER TABLE referrals DROP CONSTRAINT ck_referrals_status;
ALTER TABLE referrals ADD CONSTRAINT ck_referrals_status CHECK (status IN ('OPEN', 'ACCEPTED', 'IN_CONSULTATION', 'DEFERRED',
    'COMPLETED', 'DECLINED', 'CANCELLED', 'CLOSED'));
CREATE INDEX idx_referrals_admission ON referrals (tenant_id, hospital_id, admission_id, created_at DESC) WHERE admission_id IS NOT NULL;

-- One consultation encounter per request; the encounter remembers which request it answers.
ALTER TABLE encounters ADD COLUMN referral_id UUID REFERENCES referrals (id);
CREATE UNIQUE INDEX uk_encounters_referral ON encounters (referral_id) WHERE referral_id IS NOT NULL;

CREATE TABLE referral_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    referral_id UUID NOT NULL REFERENCES referrals (id),
    event VARCHAR(30) NOT NULL,
    from_status VARCHAR(20),
    to_status VARCHAR(20),
    from_doctor_id UUID,
    from_doctor_name VARCHAR(200),
    to_doctor_id UUID,
    to_doctor_name VARCHAR(200),
    note VARCHAR(1000),
    actor_id UUID,
    actor_name VARCHAR(200),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_referral_events_referral ON referral_events (referral_id, occurred_at);
CREATE FUNCTION referral_events_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'referral_events is append-only';
END $$;
CREATE TRIGGER trg_referral_events_no_update BEFORE UPDATE OR DELETE ON referral_events
    FOR EACH ROW EXECUTE FUNCTION referral_events_immutable();

-- 3. -----------------------------------------------------------------------------------------------------------------
ALTER TABLE clinical_orders
    ADD COLUMN problem_id UUID REFERENCES admission_problems (id),
    ADD COLUMN ordered_by_name VARCHAR(200),
    ADD COLUMN duplicate_reason VARCHAR(500);
ALTER TABLE prescriptions ADD COLUMN problem_id UUID REFERENCES admission_problems (id);
CREATE INDEX idx_clinical_orders_problem ON clinical_orders (problem_id) WHERE problem_id IS NOT NULL;
CREATE INDEX idx_clinical_orders_service ON clinical_orders (tenant_id, hospital_id, patient_id, service_id, ordered_at DESC);

-- 4. -----------------------------------------------------------------------------------------------------------------
CREATE TABLE order_result_acknowledgments (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    clinical_order_id UUID NOT NULL REFERENCES clinical_orders (id),
    patient_id UUID NOT NULL,
    admission_id UUID,
    acknowledged_by UUID NOT NULL,
    acknowledged_by_name VARCHAR(200),
    acknowledged_at TIMESTAMPTZ NOT NULL,
    note VARCHAR(1000),
    CONSTRAINT uk_order_result_ack UNIQUE (clinical_order_id, acknowledged_by)
);
CREATE INDEX idx_order_result_ack_admission ON order_result_acknowledgments (tenant_id, hospital_id, admission_id);

-- 5. -----------------------------------------------------------------------------------------------------------------
CREATE TABLE consultation_policies (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    consultant_order_mode VARCHAR(12) NOT NULL DEFAULT 'DIRECT',
    follow_up_access_hours INT NOT NULL DEFAULT 48,
    routine_response_minutes INT,
    urgent_response_minutes INT,
    stat_response_minutes INT,
    duplicate_window_hours INT NOT NULL DEFAULT 24,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_consultation_policies_hospital UNIQUE (tenant_id, hospital_id),
    CONSTRAINT ck_consultation_policies_mode CHECK (consultant_order_mode IN ('DIRECT', 'RECOMMEND')),
    CONSTRAINT ck_consultation_policies_follow_up CHECK (follow_up_access_hours BETWEEN 0 AND 336),
    CONSTRAINT ck_consultation_policies_window CHECK (duplicate_window_hours BETWEEN 0 AND 720),
    CONSTRAINT ck_consultation_policies_targets CHECK ((routine_response_minutes IS NULL OR routine_response_minutes > 0)
        AND (urgent_response_minutes IS NULL OR urgent_response_minutes > 0) AND (stat_response_minutes IS NULL OR stat_response_minutes > 0))
);
