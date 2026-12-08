-- Additive only: no data is dropped or rewritten.
-- 1) Link customer fraud reports that predate V5 to investigation cases (idempotent, skips already linked reports).
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='fraud_reports'), 'INSERT INTO sb_case(id,tenant,fraud_report_id,category,priority,status,description,deadline) SELECT UUID(), f.tenant_code, f.id, LEFT(f.category,50),        CASE WHEN f.category IN (''UNAUTHORIZED_TRANSACTION'',''ACCOUNT_TAKEOVER'',''LOST_DEVICE'') THEN ''HIGH'' ELSE ''MEDIUM'' END,        CASE f.status WHEN ''RESOLVED'' THEN ''RESOLVED'' WHEN ''REJECTED'' THEN ''RESOLVED'' WHEN ''INVESTIGATING'' THEN ''INVESTIGATING'' ELSE ''OPEN'' END,        LEFT(COALESCE(f.description,''Customer fraud report''),2000),        DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 48 HOUR) FROM fraud_reports f WHERE EXISTS(SELECT 1 FROM sb_organization o WHERE o.code=f.tenant_code)   AND NOT EXISTS(SELECT 1 FROM sb_case c WHERE c.tenant=f.tenant_code AND c.fraud_report_id=f.id)', 'SELECT 1');
PREPARE legacy_stmt FROM @ddl; EXECUTE legacy_stmt; DEALLOCATE PREPARE legacy_stmt;

-- 2) Balance adjustments on synthetic customers need maker-checker approval.
ALTER TABLE sb_demo_customer ADD COLUMN balance DECIMAL(19,2) NOT NULL DEFAULT 0;
CREATE TABLE sb_adjustment (
 id VARCHAR(36) PRIMARY KEY, tenant VARCHAR(32) NOT NULL, customer_ref VARCHAR(60) NOT NULL,
 amount DECIMAL(19,2) NOT NULL, reason VARCHAR(300) NOT NULL, status VARCHAR(16) NOT NULL,
 maker BIGINT NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(tenant,customer_ref) REFERENCES sb_demo_customer(tenant,external_id),
 INDEX idx_adjustment_tenant(tenant,status)
);
