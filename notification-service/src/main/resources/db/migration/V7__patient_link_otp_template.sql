-- Phase 6: code that links a MOMS Patient app account to the hospital patient record (sent to the registered mobile).
INSERT INTO notification_templates (id, tenant_id, hospital_id, code, notification_type, channel, locale, subject_template,
    body_template, content_type, provider_template_id, active, version_number, created_by, created_at, updated_at, version) VALUES
(gen_random_uuid(),NULL,NULL,'PATIENT_LINK_OTP','PATIENT_LINK_OTP','SMS','en-IN',NULL,'{{otp}} is your MOMS code to link your hospital record to the app. It expires in {{expiresInMinutes}} minutes. Do not share it.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0)
ON CONFLICT DO NOTHING;
