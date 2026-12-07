-- Public online booking (5 Dec 2026).
-- PENDING_PAYMENT: a slot held for a patient who chose (or must) pay online. It counts against the slot's capacity
-- until it is paid (→ BOOKED) or the hold expires / is abandoned (→ CANCELLED). payment_status tracks the money side.
ALTER TABLE appointments DROP CONSTRAINT IF EXISTS ck_appointments_status;
ALTER TABLE appointments ADD CONSTRAINT ck_appointments_status
    CHECK (status IN ('PENDING_PAYMENT', 'BOOKED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED', 'CANCELLED', 'NO_SHOW', 'RESCHEDULED'));

DROP INDEX IF EXISTS uk_appointments_slot_position;
CREATE UNIQUE INDEX uk_appointments_slot_position
    ON appointments (tenant_id, hospital_id, doctor_id, appointment_date, start_time, slot_sequence)
    WHERE status IN ('PENDING_PAYMENT', 'BOOKED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED');

ALTER TABLE appointments ADD COLUMN IF NOT EXISTS hold_expires_at TIMESTAMPTZ;
ALTER TABLE appointments ADD COLUMN IF NOT EXISTS payment_status VARCHAR(30);
ALTER TABLE appointments ADD COLUMN IF NOT EXISTS payment_intent_id UUID;
ALTER TABLE appointments ADD COLUMN IF NOT EXISTS payment_reference VARCHAR(80);
ALTER TABLE appointments ADD COLUMN IF NOT EXISTS booked_by_user_id UUID;
ALTER TABLE appointments ADD CONSTRAINT ck_appointments_payment_status
    CHECK (payment_status IS NULL OR payment_status IN ('PAY_AT_HOSPITAL', 'PENDING', 'PAID', 'REFUND_PENDING', 'REFUNDED'));
ALTER TABLE appointments ADD CONSTRAINT ck_appointments_hold
    CHECK (status <> 'PENDING_PAYMENT' OR hold_expires_at IS NOT NULL);

CREATE INDEX IF NOT EXISTS idx_appointments_pending_hold ON appointments (hold_expires_at) WHERE status = 'PENDING_PAYMENT';
-- Same doctor across facilities of one organisation (doctor identity is the staff id).
CREATE INDEX IF NOT EXISTS idx_appointments_doctor_tenant_day ON appointments (tenant_id, doctor_id, appointment_date);
