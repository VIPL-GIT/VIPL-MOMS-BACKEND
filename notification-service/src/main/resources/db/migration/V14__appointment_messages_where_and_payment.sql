-- Public online booking (5 Dec 2026): appointment messages say where to go (hospital, address, room) and, when paid
-- online, the payment reference; a moved appointment says it was rescheduled. Every addition is an optional
-- [[ ... ]] section, so senders that do not provide the values keep working. WhatsApp templates are pre-approved
-- with the provider and are left unchanged.
UPDATE notification_templates
SET body_template = '[[{{changeNote}}: ]]Appointment[[ for {{patientName}}]][[ with {{doctorName}}]] on {{appointmentDate}} at {{appointmentTime}} is confirmed[[ at {{hospitalName}}]][[, {{location}}]].[[ {{paymentNote}}.]]',
    updated_at = NOW()
WHERE tenant_id IS NULL AND hospital_id IS NULL AND code = 'APPOINTMENT_CONFIRMED' AND channel = 'IN_APP' AND locale = 'en-IN';

UPDATE notification_templates
SET body_template = '[[{{changeNote}}: ]]Appointment confirmed with Dr. {{doctorName}} on {{appointmentDate}} at {{appointmentTime}}[[ at {{hospitalName}}]]. Ref: {{appointmentNumber}}.',
    updated_at = NOW()
WHERE tenant_id IS NULL AND hospital_id IS NULL AND code = 'APPOINTMENT_CONFIRMED' AND channel = 'SMS' AND locale = 'en-IN';

UPDATE notification_templates
SET body_template = '<p>[[<strong>{{changeNote}}.</strong> ]]Your appointment with <strong>Dr. {{doctorName}}</strong> is confirmed.</p><p>{{appointmentDate}} at {{appointmentTime}}</p>[[<p>{{hospitalName}}</p>]][[<p>{{hospitalAddress}}</p>]][[<p>Where: {{location}}</p>]][[<p>{{paymentNote}}</p>]]<p>Reference: {{appointmentNumber}}</p>',
    updated_at = NOW()
WHERE tenant_id IS NULL AND hospital_id IS NULL AND code = 'APPOINTMENT_CONFIRMED' AND channel = 'EMAIL' AND locale = 'en-IN';

UPDATE notification_templates
SET body_template = 'Reminder[[ for {{patientName}}]]: appointment[[ with {{doctorName}}]] on {{appointmentDate}} at {{appointmentTime}}[[ at {{hospitalName}}]][[, {{location}}]].',
    updated_at = NOW()
WHERE tenant_id IS NULL AND hospital_id IS NULL AND code = 'APPOINTMENT_REMINDER' AND channel = 'IN_APP' AND locale = 'en-IN';
