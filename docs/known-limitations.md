# Known limitations

This branch is an enterprise implementation candidate, not a production-ready banking platform.

- Customer registration, accounts, KYC, transfers, ledgers and notifications use institution-scoped persistence. Existing records default to SMARTBANK. No real financial institution data has been migrated.
- Active policy versions apply to banking transfers; institution dual approvals apply to KYC and held transfers. The default institution retains its prior single-officer policy until a newer policy is activated. Employee grants and role/status changes use separate administrator approval; account balance adjustments do not yet have complete maker-checker coverage.
- Institution branding and staff grants/role/status changes are available. Role definitions are fixed, not fully dynamic; default legacy officer creation remains separately administered.
- Payment, core banking, identity and CRM adapters are simulations, not verified external-provider sandbox integrations. Non-default institutions cannot send to an unverified external beneficiary.
- Knowledge retrieval is lexical with document/page citations. Gemini generation is limited to explicitly approved public sources and public vocabulary; internal documents stay local. Actual provider accuracy, availability, and model performance have not been independently evaluated.
- Migration supports synthetic customer CSV/JSON/XLSX input; historical account/ledger data ingestion, full mapping and recovery beyond unused synthetic imports remain incomplete. No migration may change balances outside authorized accounting.
- Customer-reported fraud cases are linked to the investigation queue for new reports; previous unlinked cases retain their legacy view. Actual banking analytics and CSV exports are available alongside separate simulation counts. Comprehensive reconciliation worker, immutable external audit anchoring and load-test measurements remain outstanding.
- Flyway migrations are additive; legacy Hibernate updates and production database migration compatibility require rehearsal with a verified backup.
- Live camera capture is not certified biometric liveness detection. No external UAT, regulatory approval or real-money integration has been performed.
- Production release requires a verified database recovery point, latest green CI and controlled migration; the Railway database plan did not provide backup/restore access at last check.

## Status after V6
Closed in code: reconciliation report, maker-checker balance adjustments (synthetic customers only), legacy fraud report linking, structured officer copilot, README default credential removed.
Still open or external: the hold cancel key and KYC storage key still fall back to the JWT secret (making them mandatory needs those variables set on Railway first); no production backup has been taken, so this branch must not be merged or deployed to the live database before one; no k6 results from a live environment; no real Gemini accuracy evaluation (the 50 prompts are synthetic retrieval checks); no real provider sandboxes; no real user acceptance testing. Reconciliation runs on demand, not on a schedule.
