CREATE TABLE hospitals (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL, hospital_code VARCHAR(50) NOT NULL,
 hospital_name VARCHAR(200) NOT NULL, legal_name VARCHAR(250), hospital_type VARCHAR(40) NOT NULL,
 registration_number VARCHAR(100), tax_number VARCHAR(100), email VARCHAR(200), mobile VARCHAR(30),
 website VARCHAR(300), timezone VARCHAR(80) NOT NULL, status VARCHAR(40) NOT NULL,
 opened_on DATE, activated_at TIMESTAMPTZ, suspended_at TIMESTAMPTZ, closed_at TIMESTAMPTZ,
 archived_at TIMESTAMPTZ, deleted BOOLEAN NOT NULL DEFAULT FALSE,
 created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0,
 CONSTRAINT uk_tenant_hospital_code UNIQUE(tenant_id,hospital_code)
);
CREATE INDEX idx_hospital_tenant_status ON hospitals(tenant_id,status);
CREATE INDEX idx_hospital_name ON hospitals(hospital_name);

CREATE TABLE hospital_addresses (
 id UUID PRIMARY KEY,hospital_id UUID NOT NULL REFERENCES hospitals(id),address_line1 VARCHAR(250) NOT NULL,address_line2 VARCHAR(250),
 city VARCHAR(100) NOT NULL,district VARCHAR(100),state VARCHAR(100) NOT NULL,country VARCHAR(100) NOT NULL,postal_code VARCHAR(20) NOT NULL,
 latitude DOUBLE PRECISION,longitude DOUBLE PRECISION,primary_address BOOLEAN NOT NULL DEFAULT TRUE,active BOOLEAN NOT NULL DEFAULT TRUE,
 created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0
);
CREATE TABLE hospital_contacts (
 id UUID PRIMARY KEY,hospital_id UUID NOT NULL REFERENCES hospitals(id),contact_type VARCHAR(40) NOT NULL,contact_name VARCHAR(150) NOT NULL,
 designation VARCHAR(120),email VARCHAR(200),mobile VARCHAR(30),alternate_mobile VARCHAR(30),primary_contact BOOLEAN NOT NULL DEFAULT FALSE,
 active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0
);
CREATE TABLE hospital_licenses (
 id UUID PRIMARY KEY,hospital_id UUID NOT NULL REFERENCES hospitals(id),license_type VARCHAR(100) NOT NULL,license_number VARCHAR(150) NOT NULL,
 issuing_authority VARCHAR(200) NOT NULL,issued_on DATE,valid_until DATE,document_url VARCHAR(1000),verified BOOLEAN NOT NULL DEFAULT FALSE,
 active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0,
 CONSTRAINT uk_hospital_license UNIQUE(hospital_id,license_type,license_number)
);
CREATE TABLE hospital_accreditations (
 id UUID PRIMARY KEY,hospital_id UUID NOT NULL REFERENCES hospitals(id),accreditation_body VARCHAR(200) NOT NULL,certificate_number VARCHAR(150) NOT NULL,
 valid_from DATE,valid_until DATE,document_url VARCHAR(1000),active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,
 updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0
);
CREATE TABLE hospital_operating_hours (
 id UUID PRIMARY KEY,hospital_id UUID NOT NULL REFERENCES hospitals(id),day_of_week VARCHAR(20) NOT NULL,opens_at TIME,closes_at TIME,
 open_24_hours BOOLEAN NOT NULL DEFAULT FALSE,closed BOOLEAN NOT NULL DEFAULT FALSE,created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0,CONSTRAINT uk_hospital_day UNIQUE(hospital_id,day_of_week)
);
CREATE TABLE hospital_status_history (
 id UUID PRIMARY KEY,hospital_id UUID NOT NULL REFERENCES hospitals(id),from_status VARCHAR(40),to_status VARCHAR(40) NOT NULL,
 reason VARCHAR(500) NOT NULL,changed_by UUID NOT NULL,created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_hospital_status_history ON hospital_status_history(hospital_id,created_at);
CREATE TABLE hospital_audit_logs (
 id UUID PRIMARY KEY,tenant_id UUID NOT NULL,hospital_id UUID NOT NULL,actor_id UUID NOT NULL,action VARCHAR(100) NOT NULL,
 entity_type VARCHAR(100) NOT NULL,entity_id UUID,description VARCHAR(1000),correlation_id VARCHAR(100),
 created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_hospital_audit ON hospital_audit_logs(hospital_id,created_at);

CREATE TABLE hospital_campuses (
 id UUID PRIMARY KEY,hospital_id UUID NOT NULL REFERENCES hospitals(id),campus_code VARCHAR(50) NOT NULL,campus_name VARCHAR(150) NOT NULL,
 description VARCHAR(500),main_campus BOOLEAN NOT NULL DEFAULT FALSE,active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,
 updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0,
 CONSTRAINT uk_hospital_campus_code UNIQUE(hospital_id,campus_code)
);
CREATE TABLE hospital_buildings (
 id UUID PRIMARY KEY,campus_id UUID NOT NULL REFERENCES hospital_campuses(id),building_code VARCHAR(50) NOT NULL,building_name VARCHAR(150) NOT NULL,
 number_of_floors INTEGER,description VARCHAR(500),active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,
 updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0,
 CONSTRAINT uk_campus_building_code UNIQUE(campus_id,building_code)
);
CREATE TABLE hospital_floors (
 id UUID PRIMARY KEY,building_id UUID NOT NULL REFERENCES hospital_buildings(id),floor_code VARCHAR(50) NOT NULL,floor_name VARCHAR(150) NOT NULL,
 floor_number INTEGER,active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0,CONSTRAINT uk_building_floor_code UNIQUE(building_id,floor_code)
);
CREATE TABLE hospital_wings (
 id UUID PRIMARY KEY,floor_id UUID NOT NULL REFERENCES hospital_floors(id),wing_code VARCHAR(50) NOT NULL,wing_name VARCHAR(150) NOT NULL,
 active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,
 version BIGINT NOT NULL DEFAULT 0,CONSTRAINT uk_floor_wing_code UNIQUE(floor_id,wing_code)
);
CREATE TABLE hospital_rooms (
 id UUID PRIMARY KEY,floor_id UUID NOT NULL REFERENCES hospital_floors(id),wing_id UUID REFERENCES hospital_wings(id),department_id UUID,
 room_number VARCHAR(50) NOT NULL,room_name VARCHAR(150),room_type VARCHAR(40) NOT NULL,status VARCHAR(30) NOT NULL,maximum_occupancy INTEGER,
 active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,
 version BIGINT NOT NULL DEFAULT 0,CONSTRAINT uk_floor_room_number UNIQUE(floor_id,room_number)
);
CREATE TABLE hospital_beds (
 id UUID PRIMARY KEY,room_id UUID NOT NULL REFERENCES hospital_rooms(id),bed_number VARCHAR(50) NOT NULL,bed_type VARCHAR(80),
 status VARCHAR(30) NOT NULL,charge_category VARCHAR(80),active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,
 updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,version BIGINT NOT NULL DEFAULT 0,
 CONSTRAINT uk_room_bed_number UNIQUE(room_id,bed_number)
);
CREATE TABLE hospital_service_locations (
 id UUID PRIMARY KEY,hospital_id UUID NOT NULL REFERENCES hospitals(id),room_id UUID REFERENCES hospital_rooms(id),department_id UUID,
 location_code VARCHAR(60) NOT NULL,location_name VARCHAR(150) NOT NULL,location_type VARCHAR(40) NOT NULL,description VARCHAR(500),
 active BOOLEAN NOT NULL DEFAULT TRUE,created_at TIMESTAMPTZ NOT NULL,updated_at TIMESTAMPTZ NOT NULL,created_by UUID,updated_by UUID,
 version BIGINT NOT NULL DEFAULT 0,CONSTRAINT uk_hospital_service_location_code UNIQUE(hospital_id,location_code)
);
