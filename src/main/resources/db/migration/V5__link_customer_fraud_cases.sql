-- Keep customer report records, linking them to the tenant's operational investigation queue.
ALTER TABLE sb_case ADD COLUMN fraud_report_id BIGINT NULL,
 ADD UNIQUE KEY uk_case_customer_report(tenant,fraud_report_id);
