package com.fayaz.smartbank.enterprise;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static com.fayaz.smartbank.entity.Role.*;
import static com.fayaz.smartbank.enterprise.EnterpriseService.*;

@Service
public class EnterpriseOperations {
    private final EnterpriseService core;
    private final JdbcTemplate db;
    @Value("${smartbank.enterprise.webhook-key:}") private String webhookKey;
    public EnterpriseOperations(EnterpriseService core,JdbcTemplate db){this.core=core;this.db=db;}
    public record CustomerRow(String externalId,String name,String status){}
    public record ImportRequest(List<CustomerRow> rows,boolean commit){}
    public record ImportResult(String jobId,int total,int valid,List<String> errors,boolean committed){}
    @Transactional public ImportResult importCustomers(EnterpriseAccess.Scope s,ImportRequest req){
        s.require(BANK_ADMIN);core.demo(s);core.lock(s.tenant());
        if(req.rows()==null||req.rows().isEmpty()||req.rows().size()>10000)throw new IllegalArgumentException("Import 1–10,000 synthetic customer rows.");
        List<String> errors=new ArrayList<>();Set<String> ids=new HashSet<>(db.queryForList("SELECT external_id FROM sb_demo_customer WHERE tenant=?",String.class,s.tenant()));
        List<CustomerRow> valid=new ArrayList<>();int row=0;
        for(var r:req.rows()){
            row++;
            // Demo imports reject real-looking personal data by requiring synthetic identifiers/names.
            if(r==null||r.externalId()==null||!r.externalId().matches("SYN-[A-Za-z0-9_-]{1,55}")||r.name()==null||!r.name().matches("Synthetic [A-Za-z0-9 _-]{1,100}")||!Set.of("PENDING_KYC","ACTIVE").contains(Objects.toString(r.status(),""))){
                errors.add("Row "+row+": use SYN- identifier, Synthetic name, and ACTIVE or PENDING_KYC status.");continue;
            }
            if(!ids.add(r.externalId())){errors.add("Row "+row+": duplicate external ID.");continue;}
            valid.add(r);
        }
        if(!req.commit())return new ImportResult(null,row,valid.size(),errors,false);
        String job=id();boolean done=errors.isEmpty();
        db.update("INSERT INTO sb_import(id,tenant,actor,status,total,valid_count,errors) VALUES(?,?,?,?,?,?,?)",job,s.tenant(),s.actor(),done?"COMPLETED":"REJECTED",row,valid.size(),String.join("\n",errors).substring(0,Math.min(60000,String.join("\n",errors).length())));
        if(done)db.batchUpdate("INSERT INTO sb_demo_customer(tenant,external_id,name,status,import_id) VALUES(?,?,?,?,?)",valid,500,(ps,r)->{ps.setString(1,s.tenant());ps.setString(2,r.externalId());ps.setString(3,r.name());ps.setString(4,r.status());ps.setString(5,job);});
        core.audit(s,done?"IMPORT_COMPLETED":"IMPORT_REJECTED",job);
        return new ImportResult(job,row,valid.size(),errors,done);
    }
    public List<CustomerRow> readExcel(EnterpriseAccess.Scope s,org.springframework.web.multipart.MultipartFile file)throws java.io.IOException{
        s.require(BANK_ADMIN);core.demo(s);
        if(file==null||file.isEmpty()||file.getSize()>2_000_000)throw new IllegalArgumentException("Use XLSX under 2 MB.");
        return SyntheticWorkbook.read(file.getBytes());
    }
    /** Undo only an unused synthetic import. Financial records are never silently deleted. */
    @Transactional public void rollbackImport(EnterpriseAccess.Scope s,String job){
        s.require(BANK_ADMIN);core.demo(s);core.lock(s.tenant());
        var row=core.one("SELECT status FROM sb_import WHERE tenant=? AND id=? FOR UPDATE",s.tenant(),job);
        if(!"COMPLETED".equals(row.get("status")))throw new IllegalArgumentException("Only completed imports can be rolled back.");
        if(core.count("SELECT COUNT(*) FROM sb_demo_transfer t JOIN sb_demo_customer c ON c.tenant=t.tenant AND c.external_id=t.customer_ref WHERE c.tenant=? AND c.import_id=?",s.tenant(),job)>0)
            throw new IllegalStateException("Import has linked transfer history; rollback is unsafe.");
        db.update("DELETE FROM sb_demo_customer WHERE tenant=? AND import_id=?",s.tenant(),job);
        db.update("UPDATE sb_import SET status='ROLLED_BACK' WHERE tenant=? AND id=?",s.tenant(),job);
        core.audit(s,"IMPORT_ROLLED_BACK",job);
    }
    public List<Map<String,Object>> imports(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN);return db.queryForList("SELECT * FROM sb_import WHERE tenant=? ORDER BY created_at DESC LIMIT 100",s.tenant());
    }
    public List<Map<String,Object>> customers(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);return db.queryForList("SELECT external_id,name,status,balance FROM sb_demo_customer WHERE tenant=? ORDER BY external_id LIMIT 200",s.tenant());
    }
    public record CaseRequest(String category,String priority,String description,String transferId){}
    @Transactional public String createCase(EnterpriseAccess.Scope s,CaseRequest r){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);core.demo(s);core.lock(s.tenant());
        String priority=choice(r.priority(),"LOW","MEDIUM","HIGH","CRITICAL");
        String transfer=r.transferId()==null||r.transferId().isBlank()?null:text(r.transferId(),36);
        if(transfer!=null)core.one("SELECT id FROM sb_demo_transfer WHERE tenant=? AND id=?",s.tenant(),transfer);
        String id=id();
        db.update("INSERT INTO sb_case(id,tenant,transfer_id,category,priority,status,description,deadline) VALUES(?,?,?,?,?,'OPEN',?,DATE_ADD(CURRENT_TIMESTAMP,INTERVAL ? HOUR))",id,s.tenant(),transfer,text(r.category(),50),priority,text(r.description(),2000),priority.equals("CRITICAL")?4:48);
        core.audit(s,"CASE_CREATED",id);return id;
    }
    /** Customer-created reports become real, scoped investigation cases; no synthetic balance is touched. */
    @Transactional public String registerReport(EnterpriseAccess.Scope s,com.fayaz.smartbank.entity.FraudReport report){
        s.require(CUSTOMER);core.lock(s.tenant());
        String priority=Set.of("UNAUTHORIZED_TRANSACTION","ACCOUNT_TAKEOVER","LOST_DEVICE").contains(report.getCategory())?"HIGH":"MEDIUM";
        String ref=id();
        db.update("INSERT INTO sb_case(id,tenant,fraud_report_id,category,priority,status,description,deadline) VALUES(?,?,?,?,?,'OPEN',?,DATE_ADD(CURRENT_TIMESTAMP,INTERVAL ? HOUR))",ref,s.tenant(),report.getId(),report.getCategory(),priority,report.getDescription(),priority.equals("HIGH")?24:48);
        core.audit(s,"CUSTOMER_REPORT_CREATED",ref);
        return ref;
    }
    @Transactional public void syncLegacyReport(EnterpriseAccess.Scope s,com.fayaz.smartbank.entity.FraudReport report,boolean changed){
        s.require(BANK_OFFICER,RISK_ANALYST);core.lock(s.tenant());
        var matches=db.queryForList("SELECT id,assignee FROM sb_case WHERE tenant=? AND fraud_report_id=? FOR UPDATE",s.tenant(),report.getId());
        if(matches.isEmpty())return; // Existing legacy reports predate the link.
        var row=matches.getFirst();
        if(row.get("assignee")!=null&&((Number)row.get("assignee")).longValue()!=s.actor())throw new org.springframework.security.access.AccessDeniedException("This case is assigned to another investigator.");
        if(changed){
            String status=switch(report.getStatus()){case "RESOLVED","REJECTED"->"RESOLVED";case "INVESTIGATING"->"INVESTIGATING";default->"OPEN";};
            db.update("UPDATE sb_case SET status=?,assignee=?,updated_at=CURRENT_TIMESTAMP WHERE tenant=? AND id=?",status,s.actor(),s.tenant(),row.get("id"));
            notifyReport(s,report.getId(),report.getStatus());
        }
        core.audit(s,"CUSTOMER_REPORT_REVIEWED",String.valueOf(row.get("id")));
    }
    void notifyReport(EnterpriseAccess.Scope s,long reportId,String status){
        db.update("INSERT INTO customer_notifications(customer_id,email,reference,title,message,created_at,next_attempt_at,email_attempts,tenant_code) SELECT c.id,u.email,?,'Fraud report updated',?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,0,? FROM fraud_reports f JOIN customers c ON c.user_id=f.reporter_user_id AND c.tenant_code=f.tenant_code JOIN users u ON u.id=c.user_id WHERE f.tenant_code=? AND f.id=?", "CASE-"+reportId,"The status of your fraud report is now "+status+". Open Safety Center for details.",s.tenant(),s.tenant(),reportId);
    }
    public List<Map<String,Object>> realEvidence(EnterpriseAccess.Scope s,long reportId){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);
        return db.queryForList("SELECT t.risk_score,t.risk_codes,t.status,t.policy_version FROM fraud_reports f JOIN transactions t ON t.transaction_reference=f.transaction_reference AND t.tenant_code=f.tenant_code JOIN accounts a ON a.id=t.source_account_id AND a.tenant_code=f.tenant_code JOIN customers c ON c.id=a.customer_id AND c.tenant_code=f.tenant_code AND c.user_id=f.reporter_user_id WHERE f.tenant_code=? AND f.id=?",s.tenant(),reportId);
    }
    public List<Map<String,Object>> cases(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);return db.queryForList("SELECT * FROM sb_case WHERE tenant=? ORDER BY created_at DESC LIMIT 200",s.tenant());
    }
    public Map<String,Object> caseDetail(EnterpriseAccess.Scope s,String id){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);
        var row=new LinkedHashMap<>(core.one("SELECT * FROM sb_case WHERE tenant=? AND id=?",s.tenant(),id));
        row.put("notes",db.queryForList("SELECT actor,note,created_at FROM sb_case_note WHERE tenant=? AND case_id=? ORDER BY id",s.tenant(),id));
        if(row.get("fraud_report_id")!=null)row.put("bankingEvidence",realEvidence(s,((Number)row.get("fraud_report_id")).longValue()));
        if(row.get("transfer_id")!=null)row.put("evidence",core.one("SELECT id,risk_score,risk_level,risk_reason,policy_version,status FROM sb_demo_transfer WHERE tenant=? AND id=?",s.tenant(),row.get("transfer_id")));
        return row;
    }
    public record CaseUpdate(String status,String priority,boolean assignMe,String note,String resolution){}
    @Transactional public void updateCase(EnterpriseAccess.Scope s,String id,CaseUpdate r){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);core.lock(s.tenant());
        var old=core.one("SELECT * FROM sb_case WHERE tenant=? AND id=? FOR UPDATE",s.tenant(),id);
        if(old.get("fraud_report_id")==null)core.demo(s);
        String next=choice(r.status(),"OPEN","ASSIGNED","INVESTIGATING","AWAITING_CUSTOMER","AWAITING_APPROVAL","ESCALATED","RESOLVED","CLOSED","REOPENED");
        if(Set.of("CLOSED","RESOLVED").contains(old.get("status"))&&!Set.of("CLOSED","REOPENED").contains(next))throw new IllegalArgumentException("Reopen the case first.");
        if(old.get("assignee")!=null && ((Number)old.get("assignee")).longValue()!=s.actor()&&s.role()!=BANK_ADMIN)throw new org.springframework.security.access.AccessDeniedException("Case belongs to another investigator.");
        String resolution=Set.of("RESOLVED","CLOSED").contains(next)?text(r.resolution(),500):null;
        db.update("UPDATE sb_case SET status=?,priority=?,assignee=?,resolution=?,updated_at=CURRENT_TIMESTAMP WHERE tenant=? AND id=?",next,choice(r.priority(),"LOW","MEDIUM","HIGH","CRITICAL"),r.assignMe()?s.actor():old.get("assignee"),resolution,s.tenant(),id);
        if(r.note()!=null&&!r.note().isBlank())db.update("INSERT INTO sb_case_note(tenant,case_id,actor,note) VALUES(?,?,?,?)",s.tenant(),id,s.actor(),text(r.note(),2000));
        if(old.get("fraud_report_id")!=null){
            long reportId=((Number)old.get("fraud_report_id")).longValue();
            String visible=switch(next){case "RESOLVED","CLOSED"->"RESOLVED";case "OPEN","ASSIGNED","REOPENED"->"OPEN";default->"INVESTIGATING";};
            db.update("UPDATE fraud_reports SET status=?,updated_at=CURRENT_TIMESTAMP WHERE tenant_code=? AND id=?",visible,s.tenant(),reportId);
            if(!next.equals(old.get("status")))notifyReport(s,reportId,visible);
        }
        core.audit(s,"CASE_UPDATED",id);
    }
    public record IntegrationRequest(String provider,String operation,String requestKey,String reference,boolean simulateFailure){}
    @Transactional public Map<String,Object> simulate(EnterpriseAccess.Scope s,IntegrationRequest r){
        s.require(BANK_ADMIN,BANK_OFFICER);core.demo(s);core.lock(s.tenant());
        String provider=choice(r.provider(),"CORE","PAYMENT","IDENTITY","CRM"),key=text(r.requestKey(),100),ref=text(r.reference(),100);
        String op=choice(r.operation(),"LOOKUP","INITIATE","VERIFY","SYNC","RECONCILE");
        var previous=db.queryForList("SELECT * FROM sb_integration_event WHERE tenant=? AND provider=? AND request_key=?",s.tenant(),provider,key);
        if(!previous.isEmpty()){
            var p=previous.getFirst();if(!ref.equals(p.get("reference"))||!op.equals(p.get("operation")))throw new IllegalArgumentException("Idempotency key conflict.");return p;
        }
        long started=System.nanoTime();String result=r.simulateFailure()?"FAILED":"SUCCESS",detail=r.simulateFailure()?"Simulated provider failure":"Simulated provider acknowledgement";
        if(provider.equals("PAYMENT")){
            var transfer=core.one("SELECT status FROM sb_demo_transfer WHERE tenant=? AND id=?",s.tenant(),ref);
            if(op.equals("INITIATE")){
                if(!"READY".equals(transfer.get("status")))throw new IllegalArgumentException("Transfer is not ready; review its current status first.");
                // Never retry an uncertain payment; use reconciliation/callback first.
                result=r.simulateFailure()?"FAILED":"PENDING";
                db.update("UPDATE sb_demo_transfer SET status=? WHERE tenant=? AND id=?",result,s.tenant(),ref);
                detail=result.equals("PENDING")?"Awaiting signed simulator callback":"Simulator rejected before execution";
            }else if(op.equals("RECONCILE")){result="SUCCESS";detail="Local simulated status: "+transfer.get("status");}
            else throw new IllegalArgumentException("Payment supports INITIATE or RECONCILE.");
        }else if(provider.equals("CORE"))core.one("SELECT external_id FROM sb_demo_customer WHERE tenant=? AND external_id=?",s.tenant(),ref);
        else if(provider.equals("IDENTITY")){core.one("SELECT external_id FROM sb_demo_customer WHERE tenant=? AND external_id=?",s.tenant(),ref);if(!r.simulateFailure()){result="MANUAL_REVIEW";detail="Mock identity verification; not a government or biometric check";}}
        else if(provider.equals("CRM"))core.one("SELECT id FROM sb_case WHERE tenant=? AND id=?",s.tenant(),ref);
        String event=id();db.update("INSERT INTO sb_integration_event(id,tenant,provider,request_key,operation,status,reference,detail,latency_ms) VALUES(?,?,?,?,?,?,?,?,?)",event,s.tenant(),provider,key,op,result,ref,detail,(System.nanoTime()-started)/1000000);
        core.audit(s,"INTEGRATION_EVENT",event);
        return core.one("SELECT * FROM sb_integration_event WHERE tenant=? AND id=?",s.tenant(),event);
    }
    public record Callback(String id,String requestKey,String outcome){}
    static String signature(String key,String tenant,Callback c){
        try{
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((tenant+"|"+c.id()+"|"+c.requestKey()+"|"+c.outcome()).getBytes(StandardCharsets.UTF_8)));
        }catch(Exception e){throw new IllegalStateException("Webhook signing unavailable.");}
    }
    @Transactional public Map<String,Object> callback(EnterpriseAccess.Scope s,Callback c,String signature){
        s.require(BANK_ADMIN);core.demo(s);core.lock(s.tenant());
        if(webhookKey==null||webhookKey.length()<32)throw new IllegalStateException("Simulator callback secret is not configured.");
        if(signature==null||!MessageDigest.isEqual(signature(webhookKey,s.tenant(),c).getBytes(StandardCharsets.UTF_8),signature.getBytes(StandardCharsets.UTF_8)))throw new org.springframework.security.access.AccessDeniedException("Invalid callback signature.");
        String key=text(c.requestKey(),100),state=choice(c.outcome(),"SUCCESS","FAILED");
        var previous=db.queryForList("SELECT * FROM sb_integration_event WHERE tenant=? AND provider='PAYMENT' AND request_key=?",s.tenant(),key);
        if(!previous.isEmpty()){var p=previous.getFirst();if(!"CALLBACK".equals(p.get("operation"))||!c.id().equals(p.get("reference"))||!state.equals(p.get("status")))throw new IllegalArgumentException("Callback key conflict.");return p;}
        if(db.update("UPDATE sb_demo_transfer SET status=? WHERE tenant=? AND id=? AND status='PENDING'",state,s.tenant(),c.id())!=1)throw new IllegalStateException("No pending simulated payment.");
        String event=id();db.update("INSERT INTO sb_integration_event(id,tenant,provider,request_key,operation,status,reference,detail,latency_ms) VALUES(?,?,'PAYMENT',?,'CALLBACK',?,?,'Signed simulator callback',0)",event,s.tenant(),key,state,c.id());
        core.audit(s,"PAYMENT_CALLBACK",event);return core.one("SELECT * FROM sb_integration_event WHERE tenant=? AND id=?",s.tenant(),event);
    }
    /** Read-only comparison of simulated transfers against provider events; every finding needs a human decision. */
    @Transactional public Map<String,Object> reconcile(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);core.demo(s);
        var findings=new ArrayList<Map<String,Object>>();
        for(var t:db.queryForList("SELECT t.id,t.status,t.amount,(SELECT e.status FROM sb_integration_event e WHERE e.tenant=t.tenant AND e.provider='PAYMENT' AND e.reference=t.id AND e.operation IN ('INITIATE','CALLBACK') ORDER BY e.created_at DESC,e.id DESC LIMIT 1) AS provider_status FROM sb_demo_transfer t WHERE t.tenant=? AND t.status IN ('PENDING','SUCCESS','FAILED') LIMIT 500",s.tenant())){
            String local=(String)t.get("status"),remote=(String)t.get("provider_status");String issue=null;
            if(remote==null)issue="No provider event recorded for this transfer.";
            else if(local.equals("PENDING")&&remote.equals("PENDING"))issue="Still awaiting provider callback.";
            else if(local.equals("SUCCESS")&&!remote.equals("SUCCESS"))issue="Local SUCCESS but provider reports "+remote+".";
            else if(local.equals("FAILED")&&remote.equals("SUCCESS"))issue="Local FAILED but provider reports SUCCESS.";
            if(issue!=null)findings.add(Map.of("transferId",t.get("id"),"local",local,"provider",remote==null?"NONE":remote,"amount",t.get("amount"),"issue",issue));
        }
        for(var e:db.queryForList("SELECT id,reference FROM sb_integration_event e WHERE e.tenant=? AND e.provider='PAYMENT' AND e.operation IN ('INITIATE','CALLBACK') AND NOT EXISTS(SELECT 1 FROM sb_demo_transfer t WHERE t.tenant=e.tenant AND t.id=e.reference) LIMIT 100",s.tenant()))
            findings.add(Map.of("eventId",e.get("id"),"local","NONE","provider","EVENT","amount",0,"issue","Provider event references an unknown transfer."));
        core.audit(s,"RECONCILIATION_RUN",findings.size()+" findings");
        return Map.of("checked",core.count("SELECT COUNT(*) FROM sb_demo_transfer WHERE tenant=?",s.tenant()),"findings",findings,"note","Simulator data only; corrections require a reviewed case or approval.");
    }
    public List<Map<String,Object>> integrations(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);return db.queryForList("SELECT * FROM sb_integration_event WHERE tenant=? ORDER BY created_at DESC LIMIT 200",s.tenant());
    }
    @Transactional public void feedback(EnterpriseAccess.Scope s,String category,String details){
        String id=id();db.update("INSERT INTO sb_feedback(id,tenant,actor,category,details,status) VALUES(?,?,?,?,?,'OPEN')",id,s.tenant(),s.actor(),text(category,32),text(details,1000));core.audit(s,"FEEDBACK_SUBMITTED",id);
    }
    public List<Map<String,Object>> feedback(EnterpriseAccess.Scope s){s.require(BANK_ADMIN);return db.queryForList("SELECT * FROM sb_feedback WHERE tenant=? ORDER BY created_at DESC LIMIT 100",s.tenant());}
    @Transactional public void resolveFeedback(EnterpriseAccess.Scope s,String id){s.require(BANK_ADMIN);core.lock(s.tenant());if(db.update("UPDATE sb_feedback SET status='RESOLVED' WHERE tenant=? AND id=?",s.tenant(),id)!=1)throw new IllegalArgumentException("Feedback not found.");core.audit(s,"FEEDBACK_RESOLVED",id);}
}
