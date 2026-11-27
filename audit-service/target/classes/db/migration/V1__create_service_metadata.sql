CREATE TABLE service_metadata (
    id UUID PRIMARY KEY,
    service_name VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
INSERT INTO service_metadata (id, service_name, description) VALUES
('00000000-0000-0000-0000-000000008100', 'audit-service', 'Append-only activity, patient-access, role-change, export and compliance audit records.');
