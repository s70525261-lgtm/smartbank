# Requirements traceability
| Requirement | Implementation evidence | Verification |
|---|---|---|
| Tenant isolation and roles | TenantContext, Hibernate TenantId, JWT membership, scoped JDBC | EnterpriseWorkflowTest, KycFlowTest |
| Configurable policies | sb_policy, draft/submit/decision, immutable banking and simulated decision version | EnterpriseWorkflowTest, EnterpriseRulesTest |
| Maker-checker | sb_approval and sb_bank_review; separate actor and row lock | EnterpriseWorkflowTest |
| Data migration | JSON/CSV/XLSX synthetic customer validation, atomic import and unused batch rollback | EnterpriseWorkflowTest |
| Integrations | CORE/PAYMENT/IDENTITY/CRM simulator, signed callback | EnterpriseWorkflowTest, signature unit test |
| Investigation | Case association, assignment, notes, state, deadlines | EnterpriseWorkflowTest |
| Retrieval | PDF/TXT passages, version/audience, source references | EnterpriseWorkflowTest |
| AI | Gemini only on opted-in public evidence; source references and local fallback | Rules test; provider verification pending |
| Classic customer workflow | Existing auth, KYC, balance, OTP and transfer tests | Existing CI suite |
| UI | EnterprisePortal, PlatformLanding, MFA | lint/build; four responsive browser smoke checks passed |
| Observability | Health, audit hash chain, integration and AI events | CI tests; production not verified |
| Real-time external integrations, full staff lifecycle, ledger migration, complete analytics, multi-dataset imports, live model benchmark | Not implemented | Do not claim complete |
