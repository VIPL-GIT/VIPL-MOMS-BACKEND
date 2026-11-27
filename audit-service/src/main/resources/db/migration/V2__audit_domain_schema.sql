-- audit-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE audit_records (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    event_id UUID NOT NULL,
    source_service VARCHAR(60) NOT NULL,
    category VARCHAR(40) NOT NULL,
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(100) NOT NULL,
    entity_id UUID,
    patient_id UUID,
    actor_id UUID,
    actor_name VARCHAR(150),
    description VARCHAR(1000),
    trace_id VARCHAR(100),
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_audit_records_category CHECK (category IN ('SECURITY', 'DATA_CHANGE', 'CLINICAL_ACCESS', 'CLINICAL_ACTION', 'FINANCIAL', 'EXPORT', 'SYSTEM')),
    CONSTRAINT uk_audit_records_event UNIQUE (event_id)
);
CREATE INDEX idx_audit_records_scope ON audit_records (tenant_id, hospital_id);
CREATE INDEX idx_audit_patient ON audit_records (tenant_id, hospital_id, patient_id, occurred_at);
CREATE INDEX idx_audit_entity ON audit_records (entity_type, entity_id);
CREATE INDEX idx_audit_actor ON audit_records (tenant_id, actor_id, occurred_at);
CREATE INDEX idx_audit_time ON audit_records (tenant_id, hospital_id, occurred_at);
