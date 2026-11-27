-- Phase 9: staff leave notifications. Rows are written in the same transaction as the leave change and sent to
-- notification-service by StaffNotificationRelay with retries, so a notification outage never loses or blocks
-- a leave decision. The idempotency key also deduplicates on the notification-service side.
CREATE TABLE IF NOT EXISTS administration_notification_outbox (
    id              UUID         PRIMARY KEY,
    idempotency_key VARCHAR(200) NOT NULL UNIQUE,
    payload         TEXT         NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    attempts        INT          NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    last_error      VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    sent_at         TIMESTAMPTZ,
    CONSTRAINT ck_admin_outbox_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);
CREATE INDEX IF NOT EXISTS idx_admin_outbox_due ON administration_notification_outbox (next_attempt_at)
    WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_leave_staff_dates ON staff_leave_records (staff_id, from_date, to_date);
