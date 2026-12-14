-- Add persistent, idempotent contract renewal requests (MySQL 8+).
-- Safe for an existing RoomCare database; does not alter active contracts.
USE RoomCare;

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
