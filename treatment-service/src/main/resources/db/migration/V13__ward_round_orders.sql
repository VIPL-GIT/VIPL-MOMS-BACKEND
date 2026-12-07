-- IPD ward-round ordering (4 Dec 2026).
-- * department_status: the performing department's own step (laboratory: SAMPLE_COLLECTED, RECEIVED, RESULT_ENTERED,
--   VERIFIED...; radiology: SCHEDULED, IN_PROGRESS, PERFORMED, REPORTED, VERIFIED), sent back by that department, so
--   the doctor sees real progress. The order's own status (ORDERED / IN_PROGRESS / COMPLETED / CANCELLED) is unchanged.
-- * round_session_id: the ward round in which the order or prescription was placed (the same id is stored on the
--   round note in admission-service; no cross-database foreign key).
ALTER TABLE clinical_orders ADD COLUMN department_status VARCHAR(40);
ALTER TABLE clinical_orders ADD COLUMN department_status_at TIMESTAMPTZ;
ALTER TABLE clinical_orders ADD COLUMN round_session_id UUID;
ALTER TABLE prescriptions ADD COLUMN round_session_id UUID;
CREATE INDEX ix_clinical_orders_round_session ON clinical_orders (round_session_id) WHERE round_session_id IS NOT NULL;
CREATE INDEX ix_prescriptions_round_session ON prescriptions (round_session_id) WHERE round_session_id IS NOT NULL;
