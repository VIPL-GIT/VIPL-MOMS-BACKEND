-- Patient app linking by mobile/email (4 Dec 2026).
--  * PATIENT_LINK_OTP by email: the code can go to the email on the hospital record when the app account found the
--    record by email, or the record has no mobile number.
--  * PATIENT_APP_LINKED: safety notice to the record's own mobile/email whenever the record is linked to an app
--    account (by the patient or by the front desk). Names no clinical detail.
--  * PATIENT_APP_INVITATION: the front desk invites a registered patient to the Swastya app.
INSERT INTO notification_templates (id, tenant_id, hospital_id, code, notification_type, channel, locale, subject_template,
    body_template, content_type, provider_template_id, active, version_number, created_by, created_at, updated_at, version)
SELECT gen_random_uuid(), NULL, NULL, t.code, t.code, t.channel, 'en-IN', t.subject, t.body, 'TEXT', NULL, TRUE, 1, 'flyway-seed',
       NOW(), NOW(), 0
FROM (VALUES
    ('PATIENT_LINK_OTP', 'EMAIL', 'Your code to link your hospital record',
     '{{otp}} is your code to link your hospital record at {{organisation}} to the Swastya app. It expires in {{expiresInMinutes}} minutes. Do not share it with anyone, including hospital staff.'),
    ('PATIENT_APP_LINKED', 'SMS', NULL,
     'Your record at {{organisation}} (UHID ending {{uhidLast4}}) was linked to a Swastya app account on {{linkedOn}}. Not you? Contact the hospital front desk.'),
    ('PATIENT_APP_LINKED', 'EMAIL', 'Your hospital record was linked to the Swastya app',
     'Your patient record at {{organisation}} (UHID ending {{uhidLast4}}) was linked to a Swastya app account on {{linkedOn}} ({{linkedBy}}). The app account can now see this record''s reports, bills and visits. If this was not you, contact the hospital front desk so they can remove the link.'),
    ('PATIENT_APP_INVITATION', 'SMS', NULL,
     '{{hospital}}: your UHID is {{uhid}}. See your reports, bills and visits in the Swastya app {{appUrl}} - sign up with this mobile number.'),
    ('PATIENT_APP_INVITATION', 'EMAIL', 'Your records from {{hospital}} in the Swastya app',
     'You are registered at {{hospital}}. Your UHID is {{uhid}}. Install the Swastya app ({{appUrl}}) and sign up with this email or your mobile number; your record will be shown to you to confirm with your date of birth.')
) AS t(code, channel, subject, body)
WHERE NOT EXISTS (SELECT 1 FROM notification_templates x
                  WHERE x.code = t.code AND x.channel = t.channel AND x.tenant_id IS NULL AND x.hospital_id IS NULL);
