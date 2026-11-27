-- Phase 6: Firebase Cloud Messaging (push) through notification-service.

-- 1. PUSH is a delivery channel like SMS or IN_APP.
ALTER TABLE notification_templates DROP CONSTRAINT IF EXISTS ck_notification_template_channel;
ALTER TABLE notification_templates ADD CONSTRAINT ck_notification_template_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP','IN_APP','PUSH'));
ALTER TABLE notification_deliveries DROP CONSTRAINT IF EXISTS ck_notification_delivery_channel;
ALTER TABLE notification_deliveries ADD CONSTRAINT ck_notification_delivery_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP','IN_APP','PUSH'));
ALTER TABLE notification_preferences DROP CONSTRAINT IF EXISTS ck_notification_preference_channel;
ALTER TABLE notification_preferences ADD CONSTRAINT ck_notification_preference_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP','IN_APP','PUSH'));

-- 2. Device tokens. One row per FCM registration token; the token is re-pointed when another user signs in on the
--    same device. Tokens are scoped to the tenant, and staff/web tokens to the hospital they were registered under,
--    so a push can never reach a device signed in to a different organisation or hospital.
CREATE TABLE notification_device_tokens (
    id              UUID PRIMARY KEY,
    tenant_id       UUID,
    hospital_id     UUID,
    user_id         UUID         NOT NULL,
    session_id      UUID,
    app             VARCHAR(20)  NOT NULL,
    platform        VARCHAR(20)  NOT NULL,
    token           VARCHAR(4096) NOT NULL,
    token_hash      VARCHAR(64)  NOT NULL,
    device_id       VARCHAR(200),
    device_name     VARCHAR(200),
    app_version     VARCHAR(50),
    locale          VARCHAR(20),
    status          VARCHAR(20)  NOT NULL,
    last_seen_at    TIMESTAMPTZ  NOT NULL,
    revoked_at      TIMESTAMPTZ,
    revoked_reason  VARCHAR(60),
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_device_token_app CHECK (app IN ('PATIENT','STAFF','WEB')),
    CONSTRAINT ck_device_token_platform CHECK (platform IN ('ANDROID','IOS','WEB')),
    CONSTRAINT ck_device_token_status CHECK (status IN ('ACTIVE','REVOKED'))
);
CREATE UNIQUE INDEX ux_device_token_hash ON notification_device_tokens (token_hash);
CREATE INDEX ix_device_token_user_active ON notification_device_tokens (user_id, tenant_id) WHERE status = 'ACTIVE';

-- 3. One row per (delivery, device): a retry sends only to devices that have not received this push yet, so a
--    device never gets the same notification twice.
CREATE TABLE notification_push_sends (
    id              UUID PRIMARY KEY,
    delivery_id     UUID        NOT NULL REFERENCES notification_deliveries(id) ON DELETE CASCADE,
    device_token_id UUID        NOT NULL REFERENCES notification_device_tokens(id) ON DELETE CASCADE,
    status          VARCHAR(20) NOT NULL,
    fcm_message_id  VARCHAR(250),
    error_code      VARCHAR(60),
    attempted_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_push_send_status CHECK (status IN ('SENT','FAILED','INVALID_TOKEN')),
    CONSTRAINT ux_push_send UNIQUE (delivery_id, device_token_id)
);
CREATE INDEX ix_push_send_device ON notification_push_sends (device_token_id);

-- 4. Reminder timings per hospital, edited in the web portal (minutes before the appointment).
CREATE TABLE notification_reminder_settings (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL,
    hospital_id     UUID         NOT NULL,
    reminder_type   VARCHAR(40)  NOT NULL,
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    offsets_minutes VARCHAR(200) NOT NULL,
    channels        VARCHAR(100) NOT NULL,
    quiet_start     TIME,
    quiet_end       TIME,
    updated_by      VARCHAR(150) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_reminder_type CHECK (reminder_type IN ('APPOINTMENT')),
    CONSTRAINT ux_reminder_settings UNIQUE (tenant_id, hospital_id, reminder_type)
);

-- 5. Push templates. Push text appears on lock screens: no diagnosis, test, medicine, department or amount.
--    Only date/time/hospital/token number may appear; everything else stays inside the authenticated app.
INSERT INTO notification_templates (id, tenant_id, hospital_id, code, notification_type, channel, locale, subject_template,
    body_template, content_type, provider_template_id, active, version_number, created_by, created_at, updated_at, version) VALUES
(gen_random_uuid(),NULL,NULL,'APPOINTMENT_CONFIRMED','APPOINTMENT_CONFIRMED','PUSH','en-IN','Appointment confirmed','Your appointment on {{appointmentDate}} at {{appointmentTime}} is confirmed.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'APPOINTMENT_REMINDER','APPOINTMENT_REMINDER','PUSH','en-IN','Appointment reminder','Reminder: you have an appointment on {{appointmentDate}} at {{appointmentTime}}.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'APPOINTMENT_CANCELLED','APPOINTMENT_CANCELLED','PUSH','en-IN','Appointment cancelled','Your appointment on {{appointmentDate}} was cancelled. Open the app for details.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'LAB_REPORT_READY','LAB_REPORT_READY','PUSH','en-IN','New report available','A new report is ready. Open the MOMS app to view it.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'PRESCRIPTION_READY','PRESCRIPTION_READY','PUSH','en-IN','Prescription available','Your prescription is ready. Open the MOMS app to view it.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'PAYMENT_RECEIPT','PAYMENT_RECEIPT','PUSH','en-IN','Billing update','You have a new billing update. Open the MOMS app to view it.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'STAFF_TASK_ASSIGNED','STAFF_TASK_ASSIGNED','PUSH','en-IN','New task','You have a new task. Open MOMS Staff to view it.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'STAFF_WORKLIST_ITEM','STAFF_WORKLIST_ITEM','PUSH','en-IN','New work item','A new item is waiting in your worklist.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'STAFF_SHIFT_ASSIGNED','STAFF_SHIFT_ASSIGNED','PUSH','en-IN','Shift update','Your shift on {{shiftDate}} was assigned or changed.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'STAFF_APPROVAL_REQUIRED','STAFF_APPROVAL_REQUIRED','PUSH','en-IN','Approval needed','An item is waiting for your approval.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
-- Matching in-app inbox entries (shown only inside the authenticated app).
(gen_random_uuid(),NULL,NULL,'APPOINTMENT_REMINDER','APPOINTMENT_REMINDER','IN_APP','en-IN','Appointment reminder','Reminder: you have an appointment on {{appointmentDate}} at {{appointmentTime}}.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'APPOINTMENT_CONFIRMED','APPOINTMENT_CONFIRMED','IN_APP','en-IN','Appointment confirmed','Your appointment on {{appointmentDate}} at {{appointmentTime}} is confirmed.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'APPOINTMENT_CANCELLED','APPOINTMENT_CANCELLED','IN_APP','en-IN','Appointment cancelled','Your appointment on {{appointmentDate}} was cancelled.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'LAB_REPORT_READY','LAB_REPORT_READY','IN_APP','en-IN','New report available','A new report is available in your records.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'PRESCRIPTION_READY','PRESCRIPTION_READY','IN_APP','en-IN','Prescription available','Your prescription is available in your records.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'PAYMENT_RECEIPT','PAYMENT_RECEIPT','IN_APP','en-IN','Billing update','A new billing update is available.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'STAFF_TASK_ASSIGNED','STAFF_TASK_ASSIGNED','IN_APP','en-IN','New task','You have a new task.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'STAFF_WORKLIST_ITEM','STAFF_WORKLIST_ITEM','IN_APP','en-IN','New work item','A new item is waiting in your worklist.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'STAFF_SHIFT_ASSIGNED','STAFF_SHIFT_ASSIGNED','IN_APP','en-IN','Shift update','Your shift on {{shiftDate}} was assigned or changed.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'STAFF_APPROVAL_REQUIRED','STAFF_APPROVAL_REQUIRED','IN_APP','en-IN','Approval needed','An item is waiting for your approval.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0)
ON CONFLICT DO NOTHING;
