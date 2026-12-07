-- Local QA 5 Dec 2026: the APPOINTMENT_CANCELLED SMS, email and WhatsApp templates required {{reason}}, which the
-- appointment service did not send. notification-service refused the whole message (missing template variable), so the
-- patient was never told and the appointment's reminders were never withdrawn. The reason is now optional ([[ ... ]]),
-- and the appointment service sends it when one was given.
UPDATE notification_templates
SET body_template = 'Your appointment {{appointmentNumber}} on {{appointmentDate}} was cancelled.[[ Reason: {{reason}}.]]', updated_at = NOW()
WHERE tenant_id IS NULL AND hospital_id IS NULL AND code = 'APPOINTMENT_CANCELLED' AND channel IN ('SMS', 'WHATSAPP') AND locale = 'en-IN';

UPDATE notification_templates
SET body_template = '<p>Your appointment <strong>{{appointmentNumber}}</strong> on {{appointmentDate}} was cancelled.</p>[[<p>Reason: {{reason}}</p>]]',
    updated_at = NOW()
WHERE tenant_id IS NULL AND hospital_id IS NULL AND code = 'APPOINTMENT_CANCELLED' AND channel = 'EMAIL' AND locale = 'en-IN';
