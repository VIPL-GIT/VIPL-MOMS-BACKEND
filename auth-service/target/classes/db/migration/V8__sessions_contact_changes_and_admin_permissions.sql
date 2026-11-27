-- Session enforcement, two-stage contact changes, hospital-scoped administration and notification inbox permissions.
CREATE TABLE IF NOT EXISTS auth_contact_change_challenges (
    id UUID PRIMARY KEY, user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    initiated_by_user_id UUID NOT NULL REFERENCES auth_user_accounts(id), hospital_id UUID,
    mode VARCHAR(40) NOT NULL, channel VARCHAR(20) NOT NULL,
    old_contact_masked VARCHAR(200), old_contact_hash VARCHAR(128), old_verification_channel VARCHAR(20),
    old_otp_hash VARCHAR(128), old_verified_at TIMESTAMPTZ,
    new_contact_value VARCHAR(320) NOT NULL, normalized_new_contact VARCHAR(320) NOT NULL,
    new_contact_masked VARCHAR(200) NOT NULL, new_otp_hash VARCHAR(128), new_verified_at TIMESTAMPTZ,
    status VARCHAR(40) NOT NULL, expires_at TIMESTAMPTZ NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0, maximum_attempts INTEGER NOT NULL DEFAULT 5,
    device_hash VARCHAR(128), request_ip VARCHAR(64), reason VARCHAR(1000), reference_number VARCHAR(150),
    completed_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_contact_change_user_status ON auth_contact_change_challenges(user_account_id,status);
CREATE INDEX IF NOT EXISTS idx_contact_change_actor ON auth_contact_change_challenges(initiated_by_user_id,created_at);

CREATE TABLE IF NOT EXISTS auth_contact_verification_history (
    id UUID PRIMARY KEY, user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id), channel VARCHAR(20) NOT NULL,
    masked_contact VARCHAR(200) NOT NULL, verification_purpose VARCHAR(60) NOT NULL,
    verification_method VARCHAR(60) NOT NULL, verified_at TIMESTAMPTZ NOT NULL,
    performed_by_user_id UUID, admin_assisted BOOLEAN NOT NULL DEFAULT FALSE, hospital_id UUID,
    correlation_id VARCHAR(100), created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_contact_history_user_time ON auth_contact_verification_history(user_account_id,verified_at DESC);
CREATE INDEX IF NOT EXISTS idx_session_user_status ON auth_user_sessions(user_account_id,status);

INSERT INTO auth_roles(id,code,name,description,system_defined,status,created_at,updated_at,version)
VALUES ('00000000-0000-0000-0000-000000000004','HOSPITAL_SUPER_ADMIN','Hospital Super Administrator',
        'Hospital-scoped user, session, audit and assisted recovery administration',TRUE,'ACTIVE',NOW(),NOW(),0)
ON CONFLICT(code) DO NOTHING;

INSERT INTO auth_permissions(id,code,module_code,resource_code,action_code,description,status,created_at,updated_at,version) VALUES
('10000000-0000-0000-0001-000000000001','user.session.read','AUTH','session','read','View own sessions','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000002','user.session.revoke','AUTH','session','revoke','Revoke own sessions','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000003','user.contact.change','AUTH','contact','change','Change own verified contact','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000004','hospital.user.read','AUTH','hospital_user','read','View hospital users','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000005','hospital.user.create','AUTH','hospital_user','create','Create hospital staff','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000006','hospital.user.block','AUTH','hospital_user','block','Block hospital users','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000007','hospital.user.unblock','AUTH','hospital_user','unblock','Unblock hospital users','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000008','hospital.user.suspend','AUTH','hospital_user','suspend','Suspend hospital users','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000009','hospital.user.contact.change','AUTH','hospital_user_contact','change','Admin-assisted contact change with new-contact OTP','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000010','hospital.user.session.revoke','AUTH','hospital_user_session','revoke','Revoke hospital user sessions','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000011','hospital.audit.read','AUTH','hospital_audit','read','Read hospital authentication audit','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000012','platform.user.read','AUTH','platform_user','read','Read platform users','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000013','platform.user.manage','AUTH','platform_user','manage','Manage platform users','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000014','platform.user.contact.override','AUTH','platform_contact','override','Prime administrator contact recovery','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000015','platform.user.session.revoke','AUTH','platform_session','revoke','Revoke any user session','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000016','platform.audit.read','AUTH','platform_audit','read','Read platform audit','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000017','platform.security.manage','AUTH','platform_security','manage','Perform prime security operations','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000018','notification.inbox.read','NOTIFICATION','inbox','read','Read own notification inbox','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000019','notification.inbox.update','NOTIFICATION','inbox','update','Update own notification inbox','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000020','notification.preference.read','NOTIFICATION','preference','read','Read own notification preferences','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000021','notification.preference.update','NOTIFICATION','preference','update','Update own notification preferences','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000022','notification.hospital.read','NOTIFICATION','hospital','read','Read hospital notification operations','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000023','notification.hospital.send','NOTIFICATION','hospital','send','Send hospital notifications','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000024','notification.hospital.retry','NOTIFICATION','hospital','retry','Retry hospital notifications','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000025','notification.platform.read','NOTIFICATION','platform','read','Read all notification operations','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000026','notification.template.manage','NOTIFICATION','template','manage','Manage notification templates','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000027','notification.provider.manage','NOTIFICATION','provider','manage','Manage notification providers','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0001-000000000028','notification.delivery.manage','NOTIFICATION','delivery','manage','Manage notification deliveries','ACTIVE',NOW(),NOW(),0)
ON CONFLICT(code) DO NOTHING;

-- All users receive self-session/contact and inbox permissions through their base roles.
INSERT INTO auth_role_permissions(id,role_id,permission_id,effect,status,created_at,updated_at,version)
SELECT gen_random_uuid(),r.id,p.id,'ALLOW','ACTIVE',NOW(),NOW(),0 FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code IN ('HEALTHCARE_USER_CONSUMER','STAFF','HOSPITAL_SUPER_ADMIN','PLATFORM_ADMIN')
AND p.code IN ('user.session.read','user.session.revoke','user.contact.change','notification.inbox.read','notification.inbox.update','notification.preference.read','notification.preference.update')
ON CONFLICT(role_id,permission_id) DO NOTHING;

INSERT INTO auth_role_permissions(id,role_id,permission_id,effect,status,created_at,updated_at,version)
SELECT gen_random_uuid(),r.id,p.id,'ALLOW','ACTIVE',NOW(),NOW(),0 FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code='HOSPITAL_SUPER_ADMIN' AND (p.code LIKE 'hospital.%' OR p.code LIKE 'notification.hospital.%' OR p.code='auth.staff-user.create')
ON CONFLICT(role_id,permission_id) DO NOTHING;

INSERT INTO auth_role_permissions(id,role_id,permission_id,effect,status,created_at,updated_at,version)
SELECT gen_random_uuid(),r.id,p.id,'ALLOW','ACTIVE',NOW(),NOW(),0 FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code='PLATFORM_ADMIN' AND (p.code LIKE 'platform.%' OR p.code LIKE 'hospital.%' OR p.code LIKE 'notification.%')
ON CONFLICT(role_id,permission_id) DO NOTHING;
