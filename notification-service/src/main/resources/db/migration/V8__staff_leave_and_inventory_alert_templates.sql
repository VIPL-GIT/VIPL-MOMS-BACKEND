-- Phase 9: staff leave decisions and inventory alerts (MOMS Staff push + in-app). Texts contain no leave reason,
-- no medical detail and no amounts; item names are operational stock names only.
INSERT INTO notification_templates (id, tenant_id, hospital_id, code, notification_type, channel, locale, subject_template,
    body_template, content_type, provider_template_id, active, version_number, created_by, created_at, updated_at, version)
SELECT gen_random_uuid(), NULL, NULL, t.code, t.code, t.channel, 'en-IN', t.subject, t.body, 'TEXT', NULL, TRUE, 1, 'flyway-seed',
       NOW(), NOW(), 0
FROM (VALUES
    ('STAFF_LEAVE_DECIDED', 'PUSH', 'Leave request {{decision}}', 'Your leave from {{fromDate}} was {{decision}}.'),
    ('STAFF_LEAVE_DECIDED', 'IN_APP', 'Leave request {{decision}}', 'Your leave request from {{fromDate}} to {{toDate}} was {{decision}}.'),
    ('STAFF_LEAVE_WITHDRAWN', 'PUSH', 'Leave request withdrawn', 'A leave request was withdrawn.'),
    ('STAFF_LEAVE_WITHDRAWN', 'IN_APP', 'Leave request withdrawn', 'A leave request from {{fromDate}} was withdrawn by the staff member.'),
    ('INVENTORY_ALERT', 'PUSH', 'Stock alert', '{{message}}'),
    ('INVENTORY_ALERT', 'IN_APP', 'Stock alert', '{{message}}')
) AS t(code, channel, subject, body)
WHERE NOT EXISTS (SELECT 1 FROM notification_templates x
                  WHERE x.code = t.code AND x.channel = t.channel AND x.tenant_id IS NULL AND x.hospital_id IS NULL);
