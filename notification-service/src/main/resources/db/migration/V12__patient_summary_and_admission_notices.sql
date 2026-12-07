-- Patient app notices (local QA 5 Dec 2026): the patient, or the family member who looks after them on the same Swastya
-- account, is told when a visit or discharge summary is ready and when a hospital stay begins or ends.
-- In-app text (read inside the signed-in app or patient portal) names the patient; push text (lock screen) does not.
-- [[ ... ]] is an optional section, left out when the sender does not provide the variable.
INSERT INTO notification_templates (id, tenant_id, hospital_id, code, notification_type, channel, locale, subject_template,
    body_template, content_type, provider_template_id, active, version_number, created_by, created_at, updated_at, version)
SELECT gen_random_uuid(), NULL, NULL, t.code, t.code, t.channel, 'en-IN', t.subject, t.body, 'TEXT', NULL, TRUE, 1, 'flyway-seed',
       NOW(), NOW(), 0
FROM (VALUES
    ('RECORD_SUMMARY_READY', 'IN_APP', '{{summaryKind}} ready',
     '{{summaryKind}}[[ for {{patientName}}]] is ready. Open Health records to read or download it.'),
    ('RECORD_SUMMARY_READY', 'PUSH', 'New summary available',
     'A summary from your hospital visit is ready. Open the Swastya app to view it.'),
    ('ADMISSION_UPDATE', 'IN_APP', 'Hospital stay update',
     '{{update}}[[: {{patientName}}]].'),
    ('ADMISSION_UPDATE', 'PUSH', 'Hospital stay update',
     'There is an update about a hospital stay. Open the Swastya app for details.')
) AS t(code, channel, subject, body)
WHERE NOT EXISTS (SELECT 1 FROM notification_templates x WHERE x.tenant_id IS NULL AND x.hospital_id IS NULL
                  AND x.code = t.code AND x.channel = t.channel AND x.locale = 'en-IN');
