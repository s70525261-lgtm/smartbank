# Database design
Flyway V1 creates additive workspace tables. Existing tables remain under legacy Hibernate update; do not switch ddl-auto to validate until a baseline of the actual legacy schema has been reviewed.
```mermaid
erDiagram
  SB_ORGANIZATION ||--o{ SB_MEMBERSHIP : includes
  SB_ORGANIZATION ||--o{ SB_POLICY : versions
  SB_ORGANIZATION ||--o{ SB_DEMO_CUSTOMER : owns
  SB_DEMO_CUSTOMER ||--o{ SB_DEMO_TRANSFER : requests
  SB_POLICY ||--o{ SB_DEMO_TRANSFER : evaluated_by
  SB_ORGANIZATION ||--o{ SB_CASE : owns
  SB_CASE ||--o{ SB_CASE_NOTE : has
  SB_ORGANIZATION ||--o{ SB_DOCUMENT : owns
  SB_DOCUMENT ||--o{ SB_CHUNK : contains
```
Additional tables: sb_approval, sb_audit, sb_import, sb_integration_event, sb_ai_event, sb_feedback, sb_login_challenge. Composite tenant/customer and tenant/policy foreign keys prevent cross-tenant simulated transfers. Membership deliberately does not reference legacy users in V1 because fresh installs create the legacy schema after Flyway; service creates membership and account in one transaction.
