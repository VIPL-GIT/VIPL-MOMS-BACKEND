-- Adds IN_APP inbox support and the auth/contact OTP templates used by Auth Service.
ALTER TABLE notification_templates DROP CONSTRAINT IF EXISTS ck_notification_template_channel;
ALTER TABLE notification_templates ADD CONSTRAINT ck_notification_template_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP','IN_APP'));
ALTER TABLE notification_deliveries DROP CONSTRAINT IF EXISTS ck_notification_delivery_channel;
ALTER TABLE notification_deliveries ADD CONSTRAINT ck_notification_delivery_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP','IN_APP'));
ALTER TABLE notification_preferences DROP CONSTRAINT IF EXISTS ck_notification_preference_channel;
ALTER TABLE notification_preferences ADD CONSTRAINT ck_notification_preference_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP','IN_APP'));
ALTER TABLE notification_deliveries ADD COLUMN IF NOT EXISTS archived_at TIMESTAMPTZ;
CREATE INDEX IF NOT EXISTS idx_notification_inbox_user_created ON notification_deliveries(recipient_user_id,channel,created_at DESC) WHERE channel='IN_APP';
CREATE INDEX IF NOT EXISTS idx_notification_inbox_unread ON notification_deliveries(recipient_user_id,read_at) WHERE channel='IN_APP' AND archived_at IS NULL;

INSERT INTO notification_templates (id,tenant_id,hospital_id,code,notification_type,channel,locale,subject_template,body_template,content_type,provider_template_id,active,version_number,created_by,created_at,updated_at,version) VALUES
(gen_random_uuid(),NULL,NULL,'AUTH_CONTACT_VERIFICATION_OTP','CONTACT_VERIFICATION_OTP','EMAIL','en-IN','Verify your MOMS contact','<p>Hello {{firstName}},</p><p>Your contact verification OTP is <strong>{{otp}}</strong>.</p><p>It expires in {{expiresInMinutes}} minutes.</p>','HTML',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'AUTH_CONTACT_VERIFICATION_OTP','CONTACT_VERIFICATION_OTP','SMS','en-IN',NULL,'Your MOMS contact verification OTP is {{otp}}. It expires in {{expiresInMinutes}} minutes.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'AUTH_CONTACT_CHANGE_OLD_OTP','CONTACT_CHANGE_OLD_OTP','EMAIL','en-IN','Confirm your MOMS contact change','<p>Hello {{firstName}},</p><p>Use OTP <strong>{{otp}}</strong> to confirm access to your existing contact.</p><p>It expires in {{expiresInMinutes}} minutes.</p>','HTML',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'AUTH_CONTACT_CHANGE_OLD_OTP','CONTACT_CHANGE_OLD_OTP','SMS','en-IN',NULL,'Use MOMS OTP {{otp}} to confirm access to your existing contact. Expires in {{expiresInMinutes}} minutes.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'AUTH_CONTACT_CHANGE_NEW_OTP','CONTACT_CHANGE_NEW_OTP','EMAIL','en-IN','Verify your new MOMS email','<p>Hello {{firstName}},</p><p>Use OTP <strong>{{otp}}</strong> to verify your new contact.</p><p>It expires in {{expiresInMinutes}} minutes.</p>','HTML',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'AUTH_CONTACT_CHANGE_NEW_OTP','CONTACT_CHANGE_NEW_OTP','SMS','en-IN',NULL,'Use MOMS OTP {{otp}} to verify your new contact. Expires in {{expiresInMinutes}} minutes.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'AUTH_SECURITY_ALERT_IN_APP','SECURITY_ALERT','IN_APP','en-IN','Security alert','{{message}}','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'AUTH_CONTACT_CHANGED_IN_APP','CONTACT_CHANGED','IN_APP','en-IN','Contact changed','Your {{channel}} contact was changed successfully.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'AUTH_NEW_LOGIN_IN_APP','NEW_LOGIN','IN_APP','en-IN','New login','A new login was detected on {{deviceName}}.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0),
(gen_random_uuid(),NULL,NULL,'AUTH_PASSWORD_CHANGED_IN_APP','PASSWORD_CHANGED','IN_APP','en-IN','Password changed','Your password was changed successfully.','TEXT',NULL,TRUE,1,'flyway-seed',NOW(),NOW(),0)
ON CONFLICT DO NOTHING;
