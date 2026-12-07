-- Local QA 5 Dec 2026: a parent with a child on the same Swastya account could not tell whose appointment a message was
-- about ("Your appointment on 12 Dec 2026 at 10:30 am is confirmed"). The in-app messages (read inside the signed-in
-- app or patient portal) now name the patient and the doctor. [[ ... ]] is an optional section: it is left out when a
-- sender does not provide the variable, so older senders keep working. Push (lock screen), SMS and email are unchanged.
UPDATE notification_templates
SET body_template = 'Appointment[[ for {{patientName}}]][[ with {{doctorName}}]] on {{appointmentDate}} at {{appointmentTime}} is confirmed.',
    updated_at = NOW()
WHERE tenant_id IS NULL AND hospital_id IS NULL AND code = 'APPOINTMENT_CONFIRMED' AND channel = 'IN_APP' AND locale = 'en-IN';

UPDATE notification_templates
SET body_template = 'Reminder[[ for {{patientName}}]]: appointment[[ with {{doctorName}}]] on {{appointmentDate}} at {{appointmentTime}}.',
    updated_at = NOW()
WHERE tenant_id IS NULL AND hospital_id IS NULL AND code = 'APPOINTMENT_REMINDER' AND channel = 'IN_APP' AND locale = 'en-IN';

UPDATE notification_templates
SET body_template = 'Appointment[[ for {{patientName}}]][[ with {{doctorName}}]] on {{appointmentDate}} at {{appointmentTime}} was cancelled.',
    updated_at = NOW()
WHERE tenant_id IS NULL AND hospital_id IS NULL AND code = 'APPOINTMENT_CANCELLED' AND channel = 'IN_APP' AND locale = 'en-IN';
