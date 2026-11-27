-- Phase 18: "Procedure in progress" step between Scheduled and Performed (patient is in the imaging room).
ALTER TABLE imaging_orders ADD COLUMN IF NOT EXISTS started_at TIMESTAMPTZ;
ALTER TABLE imaging_orders ADD COLUMN IF NOT EXISTS started_by UUID;
ALTER TABLE imaging_orders ADD COLUMN IF NOT EXISTS starter_name VARCHAR(200);

ALTER TABLE imaging_orders DROP CONSTRAINT IF EXISTS ck_imaging_orders_status;
ALTER TABLE imaging_orders ADD CONSTRAINT ck_imaging_orders_status
    CHECK (status IN ('ORDERED', 'SCHEDULED', 'IN_PROGRESS', 'PERFORMED', 'REPORTED', 'VERIFIED', 'CANCELLED'));
