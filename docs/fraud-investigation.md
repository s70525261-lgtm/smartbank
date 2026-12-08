# Fraud investigation
Synthetic case creation associates only a same-tenant simulated transfer. Priority, assignment, deadline, status, internal note and resolution are persisted. Review exposes risk score, reason and policy version; copilot guidance has no execution authority. Resolved/closed cases must be reopened before investigating. The existing customer fraud reporting and officer replies remain separate in the default legacy bank. Synthetic case linkage to customer notifications, evidence attachments, SLA worker and PDF reports not implemented.
```mermaid
flowchart TD
 C[Open synthetic case] --> A[Assign investigator]
 A --> R[Review stored risk evidence]
 R --> N[Record notes and decision]
 N --> X[Resolve or escalate]
```


V5 adds a link from actual customer fraud reports to the tenant investigation queue. New customer complaints open an assigned operational case with priority and deadline, authorized stored transaction evidence, internal notes and audit events. Operational status changes update the customer report and enqueue a notification. Previous legacy reports without a link remain in the previous officer view.

## V6 additions
- Customer fraud reports that predate V5 are backfilled into the tenant investigation queue by an idempotent, additive migration (skipped when `fraud_reports` does not exist yet).
- The officer copilot returns a structured result: summary, risk evidence, policy references, missing information and suggested next steps. It is advisory, always marked `humanReview: true`, and never releases or reverses a payment.
