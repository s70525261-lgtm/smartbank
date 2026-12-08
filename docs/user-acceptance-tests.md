# User acceptance test script
Use private provisioned demo staff credentials and authorized inbox, never public passwords.
1. Platform admin: MFA login, view institutions; create bank administrator; cannot get tenant financial records.
2. Bank admin A: log in, import synthetic active customers, create draft version, submit; self approval denied.
3. Bank admin B: approve, verify previous version retired. Create officer and risk analyst.
4. Officer: simulate high-risk transfer, observe HELD and exact risk facts; second checker approves, then initiate mock payment; reconcile pending status.
5. Risk analyst: create investigation with same-tenant transfer ID, assign, note, review copilot evidence, resolve.
6. Admin: upload policy TXT/PDF, activate; search for relevant words and source page; another tenant must receive no source.
7. Customer: existing registration through KYC approval/transfer/OTP and fraud report in default bank. Demo customers do not yet log in.
8. Negative: cross-tenant IDs, wrong role, bad webhook signature, duplicate import, repeated payment.
External stakeholder UAT remains pending.
