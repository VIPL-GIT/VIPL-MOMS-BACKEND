-- Public healthcare discovery and online booking settings (5 Dec 2026).
-- Nothing becomes public by default: an organisation must switch discovery on, and each hospital must be listed by an
-- authorised administrator. Operational status (hospitals.status), public listing and online booking are independent.
-- Effective rules (computed in PublicDiscoveryService): platform switch AND organisation switch AND hospital switch.

CREATE TABLE organisation_public_settings (
    tenant_id UUID PRIMARY KEY,
    discovery_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    online_booking_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    online_payment_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE hospital_public_profiles (
    hospital_id UUID PRIMARY KEY REFERENCES hospitals(id),
    tenant_id UUID NOT NULL,
    listed BOOLEAN NOT NULL DEFAULT FALSE,
    online_booking_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    online_payment_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    payment_required BOOLEAN NOT NULL DEFAULT FALSE,
    online_consultation_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    show_contacts BOOLEAN NOT NULL DEFAULT TRUE,
    show_fees BOOLEAN NOT NULL DEFAULT TRUE,
    show_availability BOOLEAN NOT NULL DEFAULT TRUE,
    show_images BOOLEAN NOT NULL DEFAULT TRUE,
    publish_departments BOOLEAN NOT NULL DEFAULT TRUE,
    publish_doctors BOOLEAN NOT NULL DEFAULT TRUE,
    publish_services BOOLEAN NOT NULL DEFAULT TRUE,
    branch_name VARCHAR(150),
    locality VARCHAR(150),
    about VARCHAR(2000),
    facilities VARCHAR(1000),
    emergency_services BOOLEAN NOT NULL DEFAULT FALSE,
    emergency_phone VARCHAR(30),
    public_phone VARCHAR(30),
    public_email VARCHAR(200),
    image_file_ids VARCHAR(300),
    cancellation_policy VARCHAR(600),
    published_at TIMESTAMPTZ,
    published_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_public_profile_booking_needs_listing CHECK (NOT online_booking_enabled OR listed),
    CONSTRAINT ck_public_profile_payment_needs_booking CHECK (NOT online_payment_enabled OR online_booking_enabled),
    CONSTRAINT ck_public_profile_required_needs_payment CHECK (NOT payment_required OR online_payment_enabled)
);
CREATE INDEX idx_hospital_public_profiles_tenant ON hospital_public_profiles (tenant_id, listed);
CREATE INDEX idx_hospital_addresses_city_lower ON hospital_addresses (lower(city));
CREATE INDEX idx_hospital_addresses_postal_code ON hospital_addresses (postal_code);
