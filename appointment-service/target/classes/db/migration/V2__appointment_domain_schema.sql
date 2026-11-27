-- appointment-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE doctor_schedules (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    doctor_id UUID NOT NULL,
    doctor_name VARCHAR(200) NOT NULL,
    department_id UUID NOT NULL,
    day_of_week VARCHAR(40) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    slot_minutes INTEGER NOT NULL,
    max_patients_per_slot INTEGER NOT NULL DEFAULT 1,
    consultation_service_id UUID,
    valid_from DATE NOT NULL,
    valid_to DATE,
    location VARCHAR(150),
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_doctor_schedules_day_of_week CHECK (day_of_week IN ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY')),
    CONSTRAINT ck_doctor_schedules_slot_minutes_min CHECK (slot_minutes IS NULL OR slot_minutes >= 5),
    CONSTRAINT ck_doctor_schedules_max_patients_per_slot_min CHECK (max_patients_per_slot IS NULL OR max_patients_per_slot >= 1),
    CONSTRAINT ck_doctor_schedules_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_doctor_schedules_time CHECK (end_time > start_time),
    CONSTRAINT ck_doctor_schedules_validity CHECK (valid_to IS NULL OR valid_to >= valid_from)
);
CREATE INDEX idx_doctor_schedules_scope ON doctor_schedules (tenant_id, hospital_id, status);
CREATE INDEX idx_doctor_schedules_doctor ON doctor_schedules (tenant_id, hospital_id, doctor_id, day_of_week);
CREATE INDEX idx_doctor_schedules_department ON doctor_schedules (tenant_id, hospital_id, department_id);

CREATE TABLE schedule_exceptions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    doctor_id UUID NOT NULL,
    exception_date DATE NOT NULL,
    full_day BOOLEAN NOT NULL DEFAULT TRUE,
    start_time TIME,
    end_time TIME,
    exception_type VARCHAR(40) NOT NULL,
    reason VARCHAR(300),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_schedule_exceptions_exception_type CHECK (exception_type IN ('LEAVE', 'HOLIDAY', 'BLOCKED', 'EMERGENCY_DUTY', 'CONFERENCE')),
    CONSTRAINT ck_schedule_exceptions_window CHECK (full_day = TRUE OR (start_time IS NOT NULL AND end_time IS NOT NULL AND end_time > start_time))
);
CREATE INDEX idx_schedule_exceptions_scope ON schedule_exceptions (tenant_id, hospital_id);
CREATE INDEX idx_schedule_exceptions_lookup ON schedule_exceptions (tenant_id, hospital_id, doctor_id, exception_date);

CREATE TABLE appointments (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    appointment_number VARCHAR(30) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    patient_mrn VARCHAR(30),
    patient_mobile VARCHAR(10),
    doctor_id UUID NOT NULL,
    doctor_name VARCHAR(200) NOT NULL,
    department_id UUID NOT NULL,
    schedule_id UUID NOT NULL REFERENCES doctor_schedules(id),
    appointment_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    slot_sequence INTEGER NOT NULL,
    visit_type VARCHAR(40) NOT NULL,
    booking_source VARCHAR(40) NOT NULL,
    priority VARCHAR(40) NOT NULL DEFAULT 'NORMAL',
    status VARCHAR(40) NOT NULL DEFAULT 'BOOKED',
    reason_for_visit VARCHAR(500),
    token_number INTEGER,
    checked_in_at TIMESTAMPTZ,
    consultation_started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,
    cancellation_reason VARCHAR(500),
    rescheduled_from_id UUID,
    rescheduled_to_id UUID,
    encounter_id UUID,
    consultation_service_id UUID,
    consultation_fee NUMERIC(12,2),
    charge_posted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_appointments_slot_sequence_min CHECK (slot_sequence IS NULL OR slot_sequence >= 1),
    CONSTRAINT ck_appointments_visit_type CHECK (visit_type IN ('NEW', 'FOLLOW_UP', 'REVIEW', 'TELECONSULTATION', 'PROCEDURE')),
    CONSTRAINT ck_appointments_booking_source CHECK (booking_source IN ('WALK_IN', 'PHONE', 'FRONT_DESK', 'ONLINE', 'REFERRAL', 'PATIENT_PORTAL')),
    CONSTRAINT ck_appointments_priority CHECK (priority IN ('NORMAL', 'PRIORITY', 'SENIOR_CITIZEN', 'EMERGENCY')),
    CONSTRAINT ck_appointments_status CHECK (status IN ('BOOKED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED', 'CANCELLED', 'NO_SHOW', 'RESCHEDULED')),
    CONSTRAINT ck_appointments_token_number_min CHECK (token_number IS NULL OR token_number >= 1),
    CONSTRAINT ck_appointments_consultation_fee_min CHECK (consultation_fee IS NULL OR consultation_fee >= 0),
    CONSTRAINT uk_appointments_appointment_number UNIQUE (tenant_id, hospital_id, appointment_number)
);
CREATE INDEX idx_appointments_scope ON appointments (tenant_id, hospital_id, status);
CREATE INDEX idx_appointments_schedule_id ON appointments (schedule_id);
CREATE INDEX idx_appointments_doctor_day ON appointments (tenant_id, hospital_id, doctor_id, appointment_date, status);
CREATE INDEX idx_appointments_patient ON appointments (tenant_id, hospital_id, patient_id, appointment_date);
CREATE INDEX idx_appointments_date ON appointments (tenant_id, hospital_id, appointment_date, status);
