-- RoomCare: consolidated full database schema
-- MySQL 8.0+
-- Fresh install: mysql -u root -p < roomcare_full.sql
-- This script does not drop the database or insert demo accounts.

CREATE DATABASE IF NOT EXISTS RoomCare
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
USE RoomCare;

-- Core accounts and properties
CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(100) NULL UNIQUE,
    phone VARCHAR(20) NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    role ENUM('LANDLORD', 'TENANT', 'ADMIN') NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    email_verified BOOLEAN NOT NULL DEFAULT TRUE,
    email_verified_at DATETIME NULL,
    phone_verified BOOLEAN NOT NULL DEFAULT TRUE,
    phone_verified_at DATETIME NULL,
    token_version INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_users_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS properties (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    landlord_id BIGINT NOT NULL,
    name VARCHAR(255) NOT NULL,
    address VARCHAR(255) NOT NULL,
    description TEXT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_properties_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_properties_landlord (landlord_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS rooms (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    property_id BIGINT NOT NULL,
    room_code VARCHAR(50) NOT NULL,
    floor INT NOT NULL,
    area DECIMAL(10,2) NOT NULL,
    rent_price DECIMAL(15,2) NOT NULL,
    deposit DECIMAL(15,2) NOT NULL,
    capacity INT NOT NULL,
    amenities TEXT NULL,
    description TEXT NULL,
    image_url VARCHAR(255) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'VACANT',
    health_score INT NOT NULL DEFAULT 100,
    electricity_price DECIMAL(15,2) NULL,
    water_price DECIMAL(15,2) NULL,
    internet_fee DECIMAL(15,2) NULL,
    service_fee DECIMAL(15,2) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_rooms_property FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE,
    CONSTRAINT uk_rooms_property_code UNIQUE (property_id, room_code),
    INDEX idx_rooms_property (property_id),
    INDEX idx_rooms_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS tenants (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NULL,
    landlord_id BIGINT NOT NULL,
    property_id BIGINT NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    phone VARCHAR(20) NULL UNIQUE,
    email VARCHAR(100) NULL,
    identity_number VARCHAR(20) NULL UNIQUE,
    date_of_birth DATE NULL,
    address TEXT NULL,
    emergency_contact VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_tenants_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT fk_tenants_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_tenants_property FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE,
    INDEX idx_tenants_landlord (landlord_id),
    INDEX idx_tenants_property (property_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Booking and account verification
CREATE TABLE IF NOT EXISTS booking_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    room_id BIGINT NOT NULL,
    property_id BIGINT NOT NULL,
    landlord_id BIGINT NOT NULL,
    tenant_user_id BIGINT NOT NULL,
    request_type VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    tenant_name VARCHAR(100) NOT NULL,
    tenant_phone VARCHAR(20) NULL,
    tenant_email VARCHAR(100) NULL,
    identity_number VARCHAR(20) NULL,
    move_in_date DATE NULL,
    message TEXT NULL,
    landlord_note TEXT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_booking_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE CASCADE,
    CONSTRAINT fk_booking_property FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE,
    CONSTRAINT fk_booking_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_booking_tenant_user FOREIGN KEY (tenant_user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_booking_landlord_created (landlord_id, created_at),
    INDEX idx_booking_tenant_created (tenant_user_id, created_at),
    INDEX idx_booking_room_status (room_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS auth_verification_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    channel VARCHAR(20) NOT NULL,
    purpose VARCHAR(30) NOT NULL,
    target VARCHAR(100) NOT NULL,
    code_hash VARCHAR(64) NOT NULL,
    reset_ticket_hash VARCHAR(64) NULL,
    provider VARCHAR(30) NOT NULL DEFAULT 'LOCAL_HASH',
    provider_reference VARCHAR(120) NULL,
    client_ip VARCHAR(64) NULL,
    expires_at DATETIME NOT NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 5,
    used_at DATETIME NULL,
    invalidated BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_auth_tokens_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_otp_target_channel_purpose_created (target, channel, purpose, created_at),
    INDEX idx_otp_user_channel_purpose (user_id, channel, purpose),
    INDEX idx_otp_ip_channel_created (client_ip, channel, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Contracts, occupants, utility readings, invoices and payments
CREATE TABLE IF NOT EXISTS contracts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    contract_code VARCHAR(50) NOT NULL UNIQUE,
    landlord_id BIGINT NOT NULL,
    property_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    monthly_rent DECIMAL(15,2) NOT NULL,
    deposit_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    electricity_unit_price DECIMAL(15,2) NOT NULL DEFAULT 3500.00,
    water_unit_price DECIMAL(15,2) NOT NULL DEFAULT 15000.00,
    water_billing_mode VARCHAR(20) NOT NULL DEFAULT 'METERED',
    internet_fee DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    garbage_fee DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    service_fee DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    payment_day_of_month INT NOT NULL DEFAULT 5,
    terms TEXT NULL,
    document_url VARCHAR(500) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    signed_at DATETIME NULL,
    activated_at DATETIME NULL,
    terminated_at DATETIME NULL,
    termination_reason TEXT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_contracts_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_contracts_property FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE,
    CONSTRAINT fk_contracts_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE CASCADE,
    CONSTRAINT fk_contracts_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE CASCADE,
    INDEX idx_contract_landlord_status (landlord_id, status),
    INDEX idx_contract_room_status (room_id, status),
    INDEX idx_contract_tenant_status (tenant_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS contract_renewal_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    contract_id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    landlord_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    request_key CHAR(36) NOT NULL,
    pending_contract_id BIGINT NULL,
    tenant_message VARCHAR(1000) NULL,
    response_note VARCHAR(1000) NULL,
    renewal_contract_id BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    responded_at DATETIME NULL,
    CONSTRAINT uk_renewal_request_key UNIQUE (request_key),
    CONSTRAINT uk_renewal_pending_contract UNIQUE (pending_contract_id),
    CONSTRAINT uk_renewal_draft_contract UNIQUE (renewal_contract_id),
    CONSTRAINT fk_renewal_source_contract FOREIGN KEY (contract_id) REFERENCES contracts(id) ON DELETE CASCADE,
    CONSTRAINT fk_renewal_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE CASCADE,
    CONSTRAINT fk_renewal_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_renewal_new_contract FOREIGN KEY (renewal_contract_id) REFERENCES contracts(id) ON DELETE SET NULL,
    INDEX idx_renewal_landlord_status_created (landlord_id, status, created_at),
    INDEX idx_renewal_tenant_created (tenant_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS roommates (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    landlord_id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,
    contract_id BIGINT NULL,
    full_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NULL,
    identity_number VARCHAR(20) NULL,
    date_of_birth DATE NULL,
    relationship VARCHAR(60) NULL,
    move_in_date DATE NULL,
    is_representative BOOLEAN NOT NULL DEFAULT FALSE,
    has_portal_access BOOLEAN NOT NULL DEFAULT FALSE,
    consent_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    notes TEXT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_roommates_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_roommates_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE CASCADE,
    CONSTRAINT fk_roommates_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE CASCADE,
    CONSTRAINT fk_roommates_contract FOREIGN KEY (contract_id) REFERENCES contracts(id) ON DELETE SET NULL,
    INDEX idx_roommate_tenant (tenant_id),
    INDEX idx_roommate_room (room_id),
    INDEX idx_roommate_contract (contract_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS utility_records (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    landlord_id BIGINT NOT NULL,
    property_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,
    billing_month VARCHAR(7) NOT NULL,
    prev_electric_index DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    curr_electric_index DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    electric_usage DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    electric_unit_price DECIMAL(15,2) NOT NULL DEFAULT 3500.00,
    electricity_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    prev_water_index DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    curr_water_index DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    water_usage DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    water_unit_price DECIMAL(15,2) NOT NULL DEFAULT 15000.00,
    water_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    internet_fee DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    service_fee DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    total_utility_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    is_adjustment BOOLEAN NOT NULL DEFAULT FALSE,
    adjustment_reason TEXT NULL,
    notes TEXT NULL,
    history_log TEXT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_utility_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_utility_property FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE,
    CONSTRAINT fk_utility_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE CASCADE,
    CONSTRAINT uk_utility_room_month UNIQUE (room_id, billing_month),
    INDEX idx_utility_landlord_month (landlord_id, billing_month)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS invoices (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    invoice_code VARCHAR(40) NOT NULL UNIQUE,
    landlord_id BIGINT NOT NULL,
    property_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,
    tenant_id BIGINT NULL,
    contract_id BIGINT NULL,
    utility_record_id BIGINT NULL,
    prev_electric_index DECIMAL(12,2) NULL,
    curr_electric_index DECIMAL(12,2) NULL,
    electric_usage DECIMAL(12,2) NULL,
    electric_unit_price DECIMAL(15,2) NULL,
    prev_water_index DECIMAL(12,2) NULL,
    curr_water_index DECIMAL(12,2) NULL,
    water_usage DECIMAL(12,2) NULL,
    water_unit_price DECIMAL(15,2) NULL,
    water_billing_mode VARCHAR(20) NOT NULL DEFAULT 'METERED',
    occupant_count INT NOT NULL DEFAULT 1,
    billing_month VARCHAR(7) NOT NULL,
    room_rent DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    electricity_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    water_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    internet_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    garbage_fee DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    service_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    other_fees DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    adjustment_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    adjustment_reason TEXT NULL,
    adjustment_history TEXT NULL,
    previous_debt DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    discount_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    total_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    paid_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    remaining_amount DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    status VARCHAR(25) NOT NULL DEFAULT 'UNPAID',
    due_date DATE NOT NULL,
    notes TEXT NULL,
    published_at DATETIME NULL,
    cancelled_at DATETIME NULL,
    cancellation_reason TEXT NULL,
    payment_proof_note TEXT NULL,
    payment_proof_url VARCHAR(500) NULL,
    payment_proof_submitted_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_invoices_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_invoices_property FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE,
    CONSTRAINT fk_invoices_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE CASCADE,
    CONSTRAINT fk_invoices_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE SET NULL,
    CONSTRAINT fk_invoices_contract FOREIGN KEY (contract_id) REFERENCES contracts(id) ON DELETE SET NULL,
    CONSTRAINT uk_invoices_room_month UNIQUE (room_id, billing_month),
    INDEX idx_invoice_room_month (room_id, billing_month),
    INDEX idx_invoice_landlord_month (landlord_id, billing_month),
    INDEX idx_invoice_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS payments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    invoice_id BIGINT NOT NULL,
    landlord_id BIGINT NOT NULL,
    amount DECIMAL(15,2) NOT NULL,
    payment_method VARCHAR(20) NOT NULL,
    transaction_code VARCHAR(100) NULL,
    receipt_note TEXT NULL,
    paid_at DATETIME NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_payments_invoice FOREIGN KEY (invoice_id) REFERENCES invoices(id) ON DELETE CASCADE,
    CONSTRAINT fk_payments_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_payment_invoice (invoice_id),
    INDEX idx_payment_tx_code (transaction_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Tenant support, guest stays and notifications
CREATE TABLE IF NOT EXISTS incidents (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    room_id BIGINT NULL,
    type VARCHAR(20) NOT NULL,
    title VARCHAR(150) NOT NULL,
    description TEXT NOT NULL,
    priority VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'RECEIVED',
    image_url VARCHAR(1024) NULL,
    landlord_response TEXT NULL,
    resolved_by_id BIGINT NULL,
    resolved_by_name VARCHAR(100) NULL,
    resolved_at DATETIME(6) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_incidents_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE CASCADE,
    CONSTRAINT fk_incidents_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE SET NULL,
    INDEX idx_incident_tenant_created (tenant_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS guest_stays (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    room_id BIGINT NULL,
    landlord_id BIGINT NOT NULL,
    guest_full_name VARCHAR(120) NOT NULL,
    guest_identity_number VARCHAR(20) NOT NULL,
    guest_date_of_birth DATE NULL,
    guest_gender VARCHAR(20) NULL,
    guest_phone VARCHAR(20) NULL,
    relationship VARCHAR(20) NOT NULL DEFAULT 'FRIEND',
    stay_start_at DATETIME NOT NULL,
    stay_end_at DATETIME NOT NULL,
    note VARCHAR(1000) NULL,
    consent_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    qr_verified BOOLEAN NOT NULL DEFAULT FALSE,
    chip_verified BOOLEAN NOT NULL DEFAULT FALSE,
    front_image_url VARCHAR(500) NULL,
    back_image_url VARCHAR(500) NULL,
    guest_address VARCHAR(300) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    landlord_note VARCHAR(500) NULL,
    retention_until DATETIME NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_guest_stays_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE CASCADE,
    CONSTRAINT fk_guest_stays_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE SET NULL,
    CONSTRAINT fk_guest_stays_landlord FOREIGN KEY (landlord_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_guest_stays_tenant_created (tenant_id, created_at),
    INDEX idx_guest_stays_landlord_created (landlord_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS notifications (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    type VARCHAR(20) NOT NULL,
    title VARCHAR(255) NOT NULL,
    content TEXT NOT NULL,
    ref_id BIGINT NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_notifications_user_created (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Admin announcements
CREATE TABLE IF NOT EXISTS admin_broadcasts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    broadcast_code VARCHAR(30) NOT NULL UNIQUE,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    target_audience ENUM('ALL', 'ADMIN', 'LANDLORD', 'TENANT') NOT NULL DEFAULT 'ALL',
    status ENUM('DRAFT', 'SENT') NOT NULL DEFAULT 'DRAFT',
    recipient_count INT NOT NULL DEFAULT 0,
    created_by_id BIGINT NULL,
    created_by_name VARCHAR(100) NULL,
    sent_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_admin_broadcast_creator FOREIGN KEY (created_by_id) REFERENCES users(id) ON DELETE SET NULL,
    INDEX idx_admin_broadcasts_status (status, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Optional demo data from the Phase 2 SQL. Uncomment this block only on an empty database.
-- Demo password is intended to be 123456 (BCrypt hash copied from the original seed script).
/*
INSERT INTO users (full_name, email, phone, password, role) VALUES
('Landlord One', 'landlord1@example.com', '0901234567', '$2a$10$GiWwmnRbxhp0yNAQHemop.rTWz3.rueGEdUHGxks3GoY5UM/KuJfS', 'LANDLORD'),
('Landlord Two', 'landlord2@example.com', '0912345678', '$2a$10$GiWwmnRbxhp0yNAQHemop.rTWz3.rueGEdUHGxks3GoY5UM/KuJfS', 'LANDLORD'),
('Tenant One', 'tenant1@example.com', '0923456789', '$2a$10$GiWwmnRbxhp0yNAQHemop.rTWz3.rueGEdUHGxks3GoY5UM/KuJfS', 'TENANT');

INSERT INTO properties (landlord_id, name, address, description) VALUES
(1, 'Property One', '123 Nguyen Trai, District 5, Ho Chi Minh City', 'Sample rental property'),
(1, 'Property Two', '456 Le Van Sy, District 3, Ho Chi Minh City', 'Sample rental property'),
(2, 'Property Three', '789 Vo Van Tan, District 3, Ho Chi Minh City', 'Sample rental property');

INSERT INTO rooms (property_id, room_code, floor, area, rent_price, deposit, capacity, amenities, description, status) VALUES
(1, '101', 1, 20.00, 2500000, 2500000, 2, 'Air conditioning, water heater, bed, wardrobe', 'Sample room', 'VACANT'),
(1, '102', 1, 25.00, 3000000, 3000000, 3, 'Air conditioning, water heater, bed, wardrobe, balcony', 'Sample room', 'OCCUPIED'),
(1, '201', 2, 22.00, 2700000, 2700000, 2, 'Air conditioning, water heater, bed', 'Sample room', 'EXPIRING_SOON'),
(2, '1A', 1, 18.00, 2000000, 2000000, 2, 'Air conditioning, water heater', 'Sample room', 'VACANT'),
(2, '2B', 2, 20.00, 2300000, 2300000, 2, 'Air conditioning, water heater, bed, wardrobe', 'Sample room', 'NEEDS_ATTENTION'),
(3, 'A1', 1, 30.00, 4000000, 4000000, 4, 'Air conditioning, water heater, bed, wardrobe, kitchen, balcony', 'Sample room', 'VACANT');

INSERT INTO tenants (user_id, landlord_id, property_id, full_name, phone, email, identity_number, date_of_birth, address, emergency_contact) VALUES
(3, 1, 1, 'Tenant One', '0923456789', 'tenant1@example.com', '079012345678', '1995-05-15', 'Binh Duong', '0987654321'),
(NULL, 1, 2, 'Tenant Two', '0934567890', 'tenant2@example.com', '079123456789', '1998-08-20', 'Long An', '0976543210'),
(NULL, 2, 3, 'Tenant Three', '0945678901', 'tenant3@example.com', '079234567890', '1992-12-10', 'Dong Nai', '0965432109');
*/

-- Optional verification after import
SELECT table_name
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_type = 'BASE TABLE'
ORDER BY table_name;
