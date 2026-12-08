package com.fayaz.smartbank.enterprise;

import org.springframework.stereotype.Component;
import java.util.Map;

/** Approved version read inside the banking operation. Existing default environment safeguards remain a floor. */
@Component
public class BankingPolicy {
    private final EnterpriseService core;
    public BankingPolicy(EnterpriseService core){this.core=core;}
    public record Snapshot(int version,EnterprisePolicy policy){}
    public Snapshot active(){
        Map<String,Object> row=core.activePolicy(TenantContext.current());
        return new Snapshot(((Number)row.get("version")).intValue(),EnterprisePolicy.from(row));
    }
    public boolean dualReview(){
        Snapshot value=active();
        // Existing institution retains its established initial workflow until administrators activate a new policy.
        return value.policy().dualApproval()&&(!EnterpriseAccess.DEFAULT.equals(TenantContext.current())||value.version()>1);
    }
}
