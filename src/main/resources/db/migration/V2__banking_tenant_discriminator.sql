-- Existing installations: add immutable tenant discriminator with a default for legacy records.
-- Fresh installations: Hibernate creates the columns with the entity mappings.

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='accounts') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='accounts' AND column_name='tenant_code'), 'ALTER TABLE `accounts` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_accounts_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='audit_events') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='audit_events' AND column_name='tenant_code'), 'ALTER TABLE `audit_events` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_audit_events_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='beneficiaries') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='beneficiaries' AND column_name='tenant_code'), 'ALTER TABLE `beneficiaries` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_beneficiaries_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='customers') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='customers' AND column_name='tenant_code'), 'ALTER TABLE `customers` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_customers_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='customer_notifications') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='customer_notifications' AND column_name='tenant_code'), 'ALTER TABLE `customer_notifications` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_customer_notifications_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='devices') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='devices' AND column_name='tenant_code'), 'ALTER TABLE `devices` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_devices_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='fraud_reports') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='fraud_reports' AND column_name='tenant_code'), 'ALTER TABLE `fraud_reports` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_fraud_reports_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='fraud_report_messages') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='fraud_report_messages' AND column_name='tenant_code'), 'ALTER TABLE `fraud_report_messages` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_fraud_report_messages_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='kyc_documents') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='kyc_documents' AND column_name='tenant_code'), 'ALTER TABLE `kyc_documents` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_kyc_documents_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='kyc_submissions') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='kyc_submissions' AND column_name='tenant_code'), 'ALTER TABLE `kyc_submissions` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_kyc_submissions_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='ledger_entries') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ledger_entries' AND column_name='tenant_code'), 'ALTER TABLE `ledger_entries` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_ledger_entries_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='risk_assessments') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='risk_assessments' AND column_name='tenant_code'), 'ALTER TABLE `risk_assessments` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_risk_assessments_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='transactions') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='transactions' AND column_name='tenant_code'), 'ALTER TABLE `transactions` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_transactions_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='transfer_audit') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='transfer_audit' AND column_name='tenant_code'), 'ALTER TABLE `transfer_audit` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_transfer_audit_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='transfer_otp') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='transfer_otp' AND column_name='tenant_code'), 'ALTER TABLE `transfer_otp` ADD COLUMN tenant_code VARCHAR(32) NOT NULL DEFAULT ''SMARTBANK'', ADD INDEX idx_transfer_otp_tenant (tenant_code)', 'SELECT 1');
PREPARE tenant_stmt FROM @ddl; EXECUTE tenant_stmt; DEALLOCATE PREPARE tenant_stmt;

CREATE TABLE sb_registration_tenant (
 email VARCHAR(100) PRIMARY KEY, tenant VARCHAR(32) NOT NULL,
 FOREIGN KEY(tenant) REFERENCES sb_organization(code)
);
