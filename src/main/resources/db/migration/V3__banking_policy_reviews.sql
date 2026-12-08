CREATE TABLE sb_bank_review (
 tenant VARCHAR(32) NOT NULL, kind VARCHAR(32) NOT NULL, target_id BIGINT NOT NULL,
 maker BIGINT NOT NULL, maker_decision VARCHAR(16) NOT NULL, maker_reason VARCHAR(500) NOT NULL,
 checker BIGINT, checker_decision VARCHAR(16), checker_reason VARCHAR(500),
 status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, decided_at TIMESTAMP NULL,
 PRIMARY KEY(tenant,kind,target_id), FOREIGN KEY(tenant) REFERENCES sb_organization(code)
);
