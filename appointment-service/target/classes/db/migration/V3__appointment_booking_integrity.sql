-- Database-level guarantee against double booking: within one doctor's slot, each capacity position
-- (slot_sequence 1..maxPatientsPerSlot) can be held by at most one live appointment, even under concurrent
-- requests from several receptionists or service replicas.
CREATE UNIQUE INDEX uk_appointments_slot_position
    ON appointments (tenant_id, hospital_id, doctor_id, appointment_date, start_time, slot_sequence)
    WHERE status IN ('BOOKED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED');

-- One queue token per doctor per day.
CREATE UNIQUE INDEX uk_appointments_token
    ON appointments (tenant_id, hospital_id, doctor_id, appointment_date, token_number)
    WHERE token_number IS NOT NULL;

ALTER TABLE appointments ADD CONSTRAINT ck_appointments_time CHECK (end_time > start_time);
ALTER TABLE appointments ADD CONSTRAINT ck_appointments_cancel_reason
    CHECK (status <> 'CANCELLED' OR cancellation_reason IS NOT NULL);
