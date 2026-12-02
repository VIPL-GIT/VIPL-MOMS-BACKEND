-- Phase 23: when the doctor opened the round workspace. Orders the same doctor placed between started_at and the
-- signed round are shown as "orders made during this round" (a logical link: the orders live in treatment-service).
ALTER TABLE doctor_rounds ADD COLUMN started_at TIMESTAMPTZ;
CREATE INDEX idx_nursing_observations_latest ON nursing_observations (admission_id, observation_type, observed_at DESC);
