-- ========================================================
-- ProjectPulse Flyway V2 Migration: Organization Invitations
-- Additive-only migration; preserves all existing tables and data.
-- ========================================================

CREATE TABLE organization_invitations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    organization_id BIGINT NOT NULL,
    invited_by_user_id BIGINT NOT NULL,
    email VARCHAR(191) NOT NULL,
    role VARCHAR(50) NOT NULL,
    token VARCHAR(128) NOT NULL UNIQUE,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    expires_at TIMESTAMP NOT NULL,
    accepted_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_inv_org FOREIGN KEY (organization_id) REFERENCES organizations(id) ON DELETE CASCADE,
    CONSTRAINT fk_inv_by_user FOREIGN KEY (invited_by_user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX idx_inv_org_email ON organization_invitations(organization_id, email);
CREATE INDEX idx_inv_token ON organization_invitations(token);
