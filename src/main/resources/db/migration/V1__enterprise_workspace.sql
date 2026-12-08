-- Additive schema. Legacy customers/accounts/transactions remain authoritative
-- in the default institution; all demo financial data is isolated from that ledger.
CREATE TABLE sb_organization (
 code VARCHAR(32) PRIMARY KEY, name VARCHAR(120) NOT NULL, color VARCHAR(7) NOT NULL,
 email VARCHAR(120) NOT NULL, address VARCHAR(240) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 demo BOOLEAN NOT NULL DEFAULT TRUE, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
INSERT INTO sb_organization(code,name,color,email,address,demo) VALUES
 ('SMARTBANK','SmartBank','#146D66','support@smartbank.example','Default institution',FALSE),
 ('COOP','Cooperative Bank (simulation)','#486D38','coop@example.invalid','Synthetic institution',TRUE),
 ('REGIONAL','Regional Bank (simulation)','#245C92','regional@example.invalid','Synthetic institution',TRUE),
 ('DIGITAL','Digital Bank (simulation)','#6750A4','digital@example.invalid','Synthetic institution',TRUE);
CREATE TABLE sb_membership (
 user_id BIGINT PRIMARY KEY, tenant VARCHAR(32) NOT NULL,
 FOREIGN KEY(tenant) REFERENCES sb_organization(code)
);
CREATE TABLE sb_policy (
 tenant VARCHAR(32) NOT NULL, version INT NOT NULL, status VARCHAR(16) NOT NULL,
 min_amount DECIMAL(19,2) NOT NULL, max_amount DECIMAL(19,2) NOT NULL, daily_limit DECIMAL(19,2) NOT NULL,
 high_amount DECIMAL(19,2) NOT NULL, medium_score INT NOT NULL, high_score INT NOT NULL,
 hold_minutes INT NOT NULL, dual_approval BOOLEAN NOT NULL, ai_enabled BOOLEAN NOT NULL,
 maker BIGINT NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 activated_at TIMESTAMP NULL, PRIMARY KEY(tenant,version),
 FOREIGN KEY(tenant) REFERENCES sb_organization(code)
);
INSERT INTO sb_policy(tenant,version,status,min_amount,max_amount,daily_limit,high_amount,medium_score,high_score,hold_minutes,dual_approval,ai_enabled,maker,activated_at) VALUES
 ('SMARTBANK',1,'ACTIVE',1,100000,100000,50000,40,70,120,TRUE,TRUE,0,CURRENT_TIMESTAMP),
 ('COOP',1,'ACTIVE',1,20000,25000,10000,40,70,120,FALSE,FALSE,0,CURRENT_TIMESTAMP),
 ('REGIONAL',1,'ACTIVE',1,75000,100000,25000,35,65,180,TRUE,TRUE,0,CURRENT_TIMESTAMP),
 ('DIGITAL',1,'ACTIVE',1,50000,100000,20000,40,70,120,TRUE,TRUE,0,CURRENT_TIMESTAMP);
CREATE TABLE sb_approval (
 id VARCHAR(36) PRIMARY KEY, tenant VARCHAR(32) NOT NULL, kind VARCHAR(24) NOT NULL,
 target VARCHAR(64) NOT NULL, maker BIGINT NOT NULL, checker BIGINT NULL, status VARCHAR(16) NOT NULL,
 reason VARCHAR(500) NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, decided_at TIMESTAMP NULL,
 UNIQUE(tenant,kind,target), FOREIGN KEY(tenant) REFERENCES sb_organization(code),
 INDEX idx_approval_tenant_status(tenant,status)
);
CREATE TABLE sb_audit (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant VARCHAR(32) NOT NULL, actor BIGINT NOT NULL,
 actor_role VARCHAR(24) NOT NULL, event VARCHAR(48) NOT NULL, target VARCHAR(100) NOT NULL,
 outcome VARCHAR(16) NOT NULL, occurred_at VARCHAR(40) NOT NULL, correlation VARCHAR(36) NOT NULL,
 previous_hash VARCHAR(64) NOT NULL, event_hash VARCHAR(64) NOT NULL,
 FOREIGN KEY(tenant) REFERENCES sb_organization(code), INDEX idx_audit_tenant_id(tenant,id)
);
CREATE TABLE sb_import (
 id VARCHAR(36) PRIMARY KEY, tenant VARCHAR(32) NOT NULL, actor BIGINT NOT NULL,
 status VARCHAR(16) NOT NULL, total INT NOT NULL, valid_count INT NOT NULL, errors TEXT NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, FOREIGN KEY(tenant) REFERENCES sb_organization(code)
);
CREATE TABLE sb_demo_customer (
 tenant VARCHAR(32) NOT NULL, external_id VARCHAR(60) NOT NULL, name VARCHAR(120) NOT NULL,
 status VARCHAR(20) NOT NULL, import_id VARCHAR(36) NOT NULL, PRIMARY KEY(tenant,external_id),
 FOREIGN KEY(tenant) REFERENCES sb_organization(code), FOREIGN KEY(import_id) REFERENCES sb_import(id)
);
CREATE TABLE sb_demo_transfer (
 id VARCHAR(36) PRIMARY KEY, tenant VARCHAR(32) NOT NULL, customer_ref VARCHAR(60) NOT NULL,
 request_key VARCHAR(100) NOT NULL, amount DECIMAL(19,2) NOT NULL, status VARCHAR(24) NOT NULL,
 risk_score INT NOT NULL, risk_level VARCHAR(12) NOT NULL, risk_reason VARCHAR(500) NOT NULL,
 policy_version INT NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(tenant,request_key), FOREIGN KEY(tenant,customer_ref) REFERENCES sb_demo_customer(tenant,external_id),
 FOREIGN KEY(tenant,policy_version) REFERENCES sb_policy(tenant,version),
 INDEX idx_demo_transfer_tenant(tenant,status,created_at)
);
CREATE TABLE sb_integration_event (
 id VARCHAR(36) PRIMARY KEY, tenant VARCHAR(32) NOT NULL, provider VARCHAR(30) NOT NULL,
 request_key VARCHAR(100) NOT NULL, operation VARCHAR(40) NOT NULL, status VARCHAR(24) NOT NULL,
 reference VARCHAR(100) NOT NULL, detail VARCHAR(250) NOT NULL, latency_ms BIGINT NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(tenant,provider,request_key), FOREIGN KEY(tenant) REFERENCES sb_organization(code),
 INDEX idx_integration_tenant(tenant,created_at)
);
CREATE TABLE sb_case (
 id VARCHAR(36) PRIMARY KEY, tenant VARCHAR(32) NOT NULL, transfer_id VARCHAR(36) NULL,
 category VARCHAR(50) NOT NULL, priority VARCHAR(12) NOT NULL, status VARCHAR(24) NOT NULL,
 description VARCHAR(2000) NOT NULL, assignee BIGINT NULL, resolution VARCHAR(500) NULL,
 deadline TIMESTAMP NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(tenant) REFERENCES sb_organization(code), INDEX idx_case_tenant(tenant,status)
);
CREATE TABLE sb_case_note (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant VARCHAR(32) NOT NULL, case_id VARCHAR(36) NOT NULL,
 actor BIGINT NOT NULL, note VARCHAR(2000) NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(tenant) REFERENCES sb_organization(code), FOREIGN KEY(case_id) REFERENCES sb_case(id),
 INDEX idx_note_tenant_case(tenant,case_id)
);
CREATE TABLE sb_document (
 id VARCHAR(36) PRIMARY KEY, tenant VARCHAR(32) NOT NULL, title VARCHAR(120) NOT NULL,
 version INT NOT NULL, audience VARCHAR(12) NOT NULL, active BOOLEAN NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(tenant,title,version), FOREIGN KEY(tenant) REFERENCES sb_organization(code)
);
CREATE TABLE sb_chunk (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, document_id VARCHAR(36) NOT NULL, ordinal INT NOT NULL,
 page_number INT NOT NULL, passage VARCHAR(1600) NOT NULL,
 FOREIGN KEY(document_id) REFERENCES sb_document(id) ON DELETE CASCADE, UNIQUE(document_id,ordinal)
);
CREATE TABLE sb_ai_event (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant VARCHAR(32) NOT NULL, actor BIGINT NOT NULL,
 status VARCHAR(24) NOT NULL, source_count INT NOT NULL, latency_ms BIGINT NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(tenant) REFERENCES sb_organization(code), INDEX idx_ai_tenant(tenant,created_at)
);
CREATE TABLE sb_feedback (
 id VARCHAR(36) PRIMARY KEY, tenant VARCHAR(32) NOT NULL, actor BIGINT NOT NULL,
 category VARCHAR(32) NOT NULL, details VARCHAR(1000) NOT NULL, status VARCHAR(20) NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, FOREIGN KEY(tenant) REFERENCES sb_organization(code)
);
CREATE TABLE sb_login_challenge (
 id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL UNIQUE, otp_hash VARCHAR(100) NOT NULL,
 expires_at TIMESTAMP NOT NULL, attempts INT NOT NULL DEFAULT 0, consumed BOOLEAN NOT NULL DEFAULT FALSE
);
