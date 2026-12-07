-- Organisation subscription and hospital licence messages (4 Dec 2026): activation, licence allocated/released,
-- quantity changed, expiry reminders, grace period, expiry, renewal, suspension/reactivation, requests, all licences
-- in use. tenant-service writes the title and message; no clinical or personal data.
INSERT INTO notification_templates (id, tenant_id, hospital_id, code, notification_type, channel, locale, subject_template,
    body_template, content_type, provider_template_id, active, version_number, created_by, created_at, updated_at, version)
SELECT gen_random_uuid(), NULL, NULL, 'SUBSCRIPTION_NOTICE', 'SUBSCRIPTION_NOTICE', t.channel, 'en-IN', t.subject, t.body, 'TEXT', NULL, TRUE, 1,
       'flyway-seed', NOW(), NOW(), 0
FROM (VALUES
    ('EMAIL', 'MOMS: {{title}}', '{{message}}'),
    ('SMS', NULL, 'MOMS: {{title}}. {{message}}'),
    ('IN_APP', '{{title}}', '{{message}}'),
    ('PUSH', '{{title}}', '{{message}}')
) AS t(channel, subject, body)
WHERE NOT EXISTS (SELECT 1 FROM notification_templates x
                  WHERE x.code = 'SUBSCRIPTION_NOTICE' AND x.channel = t.channel AND x.tenant_id IS NULL AND x.hospital_id IS NULL);
