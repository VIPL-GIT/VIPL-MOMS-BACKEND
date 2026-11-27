SELECT installed_rank, version, description, success
FROM public.flyway_schema_history
ORDER BY installed_rank;

SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'public'
  AND table_name LIKE 'notification%'
ORDER BY table_name;

SELECT code, channel, locale, active, version_number
FROM notification_templates
ORDER BY code, channel, version_number DESC;
