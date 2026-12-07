-- IPD ward-round ordering (4 Dec 2026): the round workspace gives each round an id; orders and prescriptions placed
-- during the round carry the same id in treatment-service (clinical_orders / prescriptions.round_session_id), so the
-- round note and the orders made in it can be shown together. No cross-database foreign key.
ALTER TABLE doctor_rounds ADD COLUMN round_session_id UUID;
CREATE INDEX ix_doctor_rounds_session ON doctor_rounds (round_session_id) WHERE round_session_id IS NOT NULL;
