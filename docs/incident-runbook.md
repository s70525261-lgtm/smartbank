# Incident runbook
1. Confirm scope and timestamps; do not paste secrets in logs or screenshots.
2. Check Railway deployment/health, CI and database connectivity. If deployment unhealthy, inspect bounded logs. Preserve live database.
3. For simulated payment stuck PENDING, reconcile by existing ID; do not resubmit with a new idempotency key. Signed callback is required.
4. For missing AI, use local evidence; do not bypass access restrictions.
5. For login MFA outage, restore relay; do not disable verification. For schema issues stop rollout and review backup/restore, never drop tables.
6. Record issue, action, outcome and verified recovery. Customer notifications and incident communications require approval.
