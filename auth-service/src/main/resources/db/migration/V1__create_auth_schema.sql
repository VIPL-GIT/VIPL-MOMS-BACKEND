CREATE TABLE auth_user_accounts (
    id UUID PRIMARY KEY,
    person_id UUID,
    username VARCHAR(100) NOT NULL UNIQUE,
    normalized_username VARCHAR(100) NOT NULL UNIQUE,
    email VARCHAR(200),
    normalized_email VARCHAR(200) UNIQUE,
    mobile_number VARCHAR(30) UNIQUE,
    normalized_mobile VARCHAR(30) UNIQUE,
    user_type VARCHAR(30) NOT NULL,
    account_status VARCHAR(30) NOT NULL,
    organization_id UUID,
    primary_hospital_id UUID,
    otp_login_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    face_login_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    last_login_at TIMESTAMPTZ,
    last_failed_login_at TIMESTAMPTZ,
    failed_login_count INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_user_mobile ON auth_user_accounts(normalized_mobile);
CREATE INDEX idx_user_email ON auth_user_accounts(normalized_email);
CREATE INDEX idx_user_org_hospital ON auth_user_accounts(organization_id, primary_hospital_id);

CREATE TABLE auth_roles (
    id UUID PRIMARY KEY,
    code VARCHAR(100) NOT NULL UNIQUE,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(1000),
    system_defined BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE auth_permissions (
    id UUID PRIMARY KEY,
    code VARCHAR(160) NOT NULL UNIQUE,
    module_code VARCHAR(80) NOT NULL,
    resource_code VARCHAR(80) NOT NULL,
    action_code VARCHAR(80) NOT NULL,
    description VARCHAR(1000),
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE auth_role_permissions (
    id UUID PRIMARY KEY,
    role_id UUID NOT NULL REFERENCES auth_roles(id),
    permission_id UUID NOT NULL REFERENCES auth_permissions(id),
    effect VARCHAR(10) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_role_permission UNIQUE(role_id, permission_id)
);

CREATE TABLE auth_user_role_assignments (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    role_id UUID NOT NULL REFERENCES auth_roles(id),
    organization_id UUID,
    hospital_id UUID,
    department_id UUID,
    effective_from TIMESTAMPTZ NOT NULL,
    effective_until TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL,
    assigned_by UUID,
    revoked_at TIMESTAMPTZ,
    revoke_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_user_role_user_status ON auth_user_role_assignments(user_account_id, status);

CREATE TABLE auth_otp_challenges (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    channel VARCHAR(20) NOT NULL,
    purpose VARCHAR(20) NOT NULL,
    destination_masked VARCHAR(200) NOT NULL,
    code_hash VARCHAR(128) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    verified_at TIMESTAMPTZ,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    maximum_attempts INTEGER NOT NULL DEFAULT 5,
    status VARCHAR(20) NOT NULL,
    request_ip VARCHAR(64),
    device_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_otp_user_status ON auth_otp_challenges(user_account_id, status);

CREATE TABLE auth_biometric_enrollments (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL,
    template_ciphertext TEXT NOT NULL,
    algorithm_name VARCHAR(100) NOT NULL,
    algorithm_version VARCHAR(50) NOT NULL,
    quality_score DOUBLE PRECISION NOT NULL,
    minimum_match_threshold DOUBLE PRECISION NOT NULL,
    liveness_required BOOLEAN NOT NULL DEFAULT TRUE,
    consent_granted_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL,
    enrolled_at TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    revoke_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_biometric_user FOREIGN KEY(user_account_id) REFERENCES auth_user_accounts(id)
);
CREATE INDEX idx_biometric_user_status ON auth_biometric_enrollments(user_account_id, status);

CREATE TABLE auth_face_challenges (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    biometric_enrollment_id UUID NOT NULL REFERENCES auth_biometric_enrollments(id),
    nonce_hash VARCHAR(128) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL,
    request_ip VARCHAR(64),
    device_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE auth_face_attempts (
    id UUID PRIMARY KEY,
    challenge_id UUID NOT NULL REFERENCES auth_face_challenges(id),
    user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    biometric_enrollment_id UUID NOT NULL REFERENCES auth_biometric_enrollments(id),
    match_score DOUBLE PRECISION,
    required_threshold DOUBLE PRECISION,
    liveness_passed BOOLEAN NOT NULL DEFAULT FALSE,
    network_trusted BOOLEAN NOT NULL DEFAULT FALSE,
    device_trusted BOOLEAN NOT NULL DEFAULT FALSE,
    successful BOOLEAN NOT NULL DEFAULT FALSE,
    failure_reason VARCHAR(100),
    attempted_at TIMESTAMPTZ NOT NULL,
    request_ip VARCHAR(64),
    device_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE auth_user_sessions (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    login_method VARCHAR(20) NOT NULL,
    device_hash VARCHAR(128),
    ip_address VARCHAR(64),
    user_agent VARCHAR(1000),
    status VARCHAR(20) NOT NULL,
    authenticated_at TIMESTAMPTZ NOT NULL,
    last_activity_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    revoke_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE auth_refresh_tokens (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    session_id UUID NOT NULL REFERENCES auth_user_sessions(id),
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    token_family_id UUID NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL,
    rotated_to_id UUID,
    revoked_at TIMESTAMPTZ,
    revoke_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_refresh_family ON auth_refresh_tokens(token_family_id);

CREATE TABLE auth_allowed_networks (
    id UUID PRIMARY KEY,
    organization_id UUID,
    hospital_id UUID,
    name VARCHAR(150) NOT NULL,
    cidr VARCHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL,
    valid_from TIMESTAMPTZ,
    valid_until TIMESTAMPTZ,
    description VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE auth_registered_devices (
    id UUID PRIMARY KEY,
    user_account_id UUID REFERENCES auth_user_accounts(id),
    organization_id UUID,
    hospital_id UUID,
    name VARCHAR(150) NOT NULL,
    identifier_type VARCHAR(40) NOT NULL,
    identifier_hash VARCHAR(128) NOT NULL UNIQUE,
    ownership VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL,
    attestation_status VARCHAR(20) NOT NULL,
    shared_public_use BOOLEAN NOT NULL DEFAULT FALSE,
    valid_until TIMESTAMPTZ,
    last_seen_at TIMESTAMPTZ,
    last_ip_address VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE auth_user_access_policies (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL UNIQUE REFERENCES auth_user_accounts(id),
    access_mode VARCHAR(60) NOT NULL,
    require_device_attestation BOOLEAN NOT NULL DEFAULT TRUE,
    allow_shared_hospital_device BOOLEAN NOT NULL DEFAULT TRUE,
    effective_from TIMESTAMPTZ,
    effective_until TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE auth_login_attempts (
    id UUID PRIMARY KEY,
    user_account_id UUID REFERENCES auth_user_accounts(id),
    login_identifier VARCHAR(200),
    login_method VARCHAR(20) NOT NULL,
    successful BOOLEAN NOT NULL DEFAULT FALSE,
    failure_reason VARCHAR(40),
    ip_address VARCHAR(64),
    device_hash VARCHAR(128),
    attempted_at TIMESTAMPTZ NOT NULL,
    correlation_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE auth_security_events (
    id UUID PRIMARY KEY,
    user_account_id UUID,
    event_type VARCHAR(50) NOT NULL,
    severity VARCHAR(20) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    ip_address VARCHAR(64),
    device_hash VARCHAR(128),
    correlation_id VARCHAR(100),
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_security_event_user_time ON auth_security_events(user_account_id, occurred_at DESC);
