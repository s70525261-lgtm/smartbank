package com.fayaz.smartbank.enterprise;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import com.fayaz.smartbank.entity.*;
import java.util.*;

/** Caller must hold the domain row lock and share its transaction. */
@Service
public class BankReviewService {
    private final JdbcTemplate db;
    private final BankingPolicy policy;
    private final EnterpriseService core;
    public BankReviewService(JdbcTemplate db,BankingPolicy policy,EnterpriseService core){this.db=db;this.policy=policy;this.core=core;}
    public boolean review(String kind,long target,User officer,boolean approve,String reason){
        if(officer==null||officer.getRole()!=Role.BANK_OFFICER||officer.getStatus()!=UserStatus.ACTIVE)throw new AccessDeniedException("Officer review required.");
        if(reason==null||reason.isBlank()||reason.length()>500)throw new IllegalArgumentException("Review reason must be 1–500 characters.");
        String tenant=TenantContext.current(),decision=approve?"APPROVE":"REJECT";
        var rows=db.queryForList("SELECT * FROM sb_bank_review WHERE tenant=? AND kind=? AND target_id=? FOR UPDATE",tenant,kind,target);
        var scope=new EnterpriseAccess.Scope(tenant,officer.getId(),Role.BANK_OFFICER);
        if(rows.isEmpty()){
            if(!policy.dualReview())return true;
            db.update("INSERT INTO sb_bank_review(tenant,kind,target_id,maker,maker_decision,maker_reason) VALUES(?,?,?,?,?,?)",tenant,kind,target,officer.getId(),decision,reason);
            core.audit(scope,"BANK_REVIEW_REQUESTED",kind+":"+target);
            return false;
        }
        var row=rows.getFirst();
        if(!"PENDING".equals(row.get("status")))throw new IllegalStateException("Review already finalized.");
        if(((Number)row.get("maker")).longValue()==officer.getId())throw new AccessDeniedException("A different officer must review this request.");
        db.update("UPDATE sb_bank_review SET checker=?,checker_decision=?,checker_reason=?,status=?,decided_at=CURRENT_TIMESTAMP WHERE tenant=? AND kind=? AND target_id=?",officer.getId(),decision,reason,approve?"APPROVED":"REJECTED",tenant,kind,target);
        core.audit(scope,"BANK_REVIEW_FINALIZED",kind+":"+target);
        return true;
    }
    public void supersede(String kind,long target){
        db.update("UPDATE sb_bank_review SET status='SUPERSEDED',decided_at=CURRENT_TIMESTAMP WHERE tenant=? AND kind=? AND target_id=? AND status='PENDING'",TenantContext.current(),kind,target);
    }
    public List<Map<String,Object>> pending(EnterpriseAccess.Scope scope){
        scope.require(Role.BANK_ADMIN,Role.BANK_OFFICER,Role.RISK_ANALYST);
        return db.queryForList("SELECT kind,target_id,maker,maker_decision,maker_reason,status,created_at FROM sb_bank_review WHERE tenant=? AND status='PENDING' ORDER BY created_at LIMIT 200",scope.tenant());
    }
}
