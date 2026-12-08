# Authorization matrix
| Operation | Platform admin | Bank admin | Officer | Risk analyst | Customer |
|---|---|---|---|---|---|
| Organization management | Yes | No | No | No | No |
| Tenant staff creation | Bank admin only | Yes | No | No | No |
| Policy draft/check | No | Yes | No | No | No |
| Simulated transaction initiation | No | Yes | Yes | No | No |
| Transaction approval | No | Yes | Yes | No | No |
| Investigations, risk, audit | No | Yes | Yes | Yes | No |
| Document management / import | No | Yes | No | No | No |
| Policy retrieval | No | Yes | Yes | Yes | Public-audience only |
Legacy permissions remain unchanged. New privileged users require email MFA with a 5-minute expiry and 5 attempts. No self-approval. Platform bootstrap requires explicit credentials and preserves preexisting user identities. Granular dynamic permission assignment and existing officer MFA are not implemented.


Institution-created employees start LOCKED, require a different administrator to approve their grant, and cannot approve changes to their own privileges. Role/status changes likewise require independent approval; the last active administrator cannot be disabled/demoted by this workflow. Platform bootstrap administrator creation is the exception. Legacy default officer onboarding is retained; other institutions must use approved staff onboarding. Customer membership does not confer employee-list access.
