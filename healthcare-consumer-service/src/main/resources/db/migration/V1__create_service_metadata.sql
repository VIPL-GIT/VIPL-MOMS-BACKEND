CREATE TABLE service_metadata (
    id UUID PRIMARY KEY,
    service_name VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
INSERT INTO service_metadata (id, service_name, description) VALUES
('00000000-0000-0000-0000-000000008086', 'healthcare-consumer-service', 'Healthcare consumers, patients, families, representatives, consent and hospital registrations.');
