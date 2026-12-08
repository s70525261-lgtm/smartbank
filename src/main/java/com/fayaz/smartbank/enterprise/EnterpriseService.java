package com.fayaz.smartbank.enterprise;

import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.repository.UserRepository;
import com.fayaz.smartbank.service.RiskAssessmentService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

import static com.fayaz.smartbank.entity.Role.*;

@Service
public class EnterpriseService {
    final JdbcTemplate db;
    final UserRepository users;
    final PasswordEncoder passwords;
    final RiskAssessmentService risk;
    public EnterpriseService(JdbcTemplate db, UserRepository users, PasswordEncoder passwords, RiskAssessmentService risk) {
        this.db=db;this.users=users;this.passwords=passwords;this.risk=risk;
    }
    static String id(){return UUID.randomUUID().toString();}
    static String text(String value,int max){
        if(value==null || value.isBlank() || value.length()>max) throw new IllegalArgumentException("Required text must be 1–"+max+" characters.");
        return value.strip();
    }
    static String choice(String value,String... options){
        if(!Arrays.asList(options).contains(value))throw new IllegalArgumentException("Invalid option.");
        return value;
    }
    Map<String,Object> one(String sql,Object... args){
        var rows=db.queryForList(sql,args);if(rows.size()!=1)throw new IllegalArgumentException("Resource not found.");return rows.getFirst();
    }
    long count(String sql,Object... args){return Objects.requireNonNull(db.queryForObject(sql,Long.class,args));}
    void lock(String tenant){one("SELECT code FROM sb_organization WHERE code=? FOR UPDATE",tenant);}
    void demo(EnterpriseAccess.Scope s){
        if(!EnterprisePolicy.bool(one("SELECT demo FROM sb_organization WHERE code=?",s.tenant()).get("demo")))
            throw new AccessDeniedException("Synthetic operations are not allowed in the legacy institution.");
    }
    static String hash(String value){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception e){throw new IllegalStateException("Hashing unavailable.");}
    }
    // Serialize per organization; hashes cover immutable event metadata, not private payloads.
    void audit(EnterpriseAccess.Scope s,String event,String target){
        lock(s.tenant());
        var hashes=db.queryForList("SELECT event_hash FROM sb_audit WHERE tenant=? ORDER BY id DESC LIMIT 1",String.class,s.tenant());
        String prev=hashes.isEmpty()?"GENESIS":hashes.getFirst(), at=Instant.now().toString(), correlation=id();
        String value=hash(String.join("|",prev,s.tenant(),Long.toString(s.actor()),s.role().name(),event,target,"SUCCESS",at,correlation));
        db.update("INSERT INTO sb_audit(tenant,actor,actor_role,event,target,outcome,occurred_at,correlation,previous_hash,event_hash) VALUES(?,?,?,?,?,?,?,?,?,?)",
                s.tenant(),s.actor(),s.role().name(),event,target,"SUCCESS",at,correlation,prev,value);
    }
    public List<Map<String,Object>> organizations(){return db.queryForList("SELECT code,name,color,email,address,active,demo FROM sb_organization ORDER BY code");}
    public record Organization(String code,String name,String color,String email,String address){}
    @Transactional public void createOrganization(long actor,Organization r){
        String code=text(r.code(),32).toUpperCase(Locale.ROOT);
        if(!code.matches("[A-Z][A-Z0-9_-]{2,31}") || r.color()==null || !r.color().matches("#[0-9a-fA-F]{6}"))
            throw new IllegalArgumentException("Invalid organization code or branding color.");
        db.update("INSERT INTO sb_organization(code,name,color,email,address,demo) VALUES(?,?,?,?,?,TRUE)",code,text(r.name(),120),r.color(),text(r.email(),120),text(r.address(),240));
        db.update("INSERT INTO sb_policy(tenant,version,status,min_amount,max_amount,daily_limit,high_amount,medium_score,high_score,hold_minutes,dual_approval,ai_enabled,maker,activated_at) VALUES(?,1,'ACTIVE',1,50000,100000,25000,40,70,120,TRUE,FALSE,?,CURRENT_TIMESTAMP)",code,actor);
        audit(new EnterpriseAccess.Scope(code,actor,PLATFORM_ADMIN),"ORGANIZATION_CREATED",code);
    }
    @Transactional public void setActive(long actor,String code,boolean active){
        if(EnterpriseAccess.DEFAULT.equals(code))throw new IllegalArgumentException("The default legacy institution cannot be suspended here.");
        lock(code);db.update("UPDATE sb_organization SET active=? WHERE code=?",active,code);
        audit(new EnterpriseAccess.Scope(code,actor,PLATFORM_ADMIN),"ORGANIZATION_STATUS",code);
    }
    public Map<String,Object> branding(String tenant){return one("SELECT code,name,color,email,address FROM sb_organization WHERE code=?",tenant);}
    @Transactional public void updateBranding(EnterpriseAccess.Scope s,Organization r){
        s.require(PLATFORM_ADMIN,BANK_ADMIN);lock(s.tenant());
        if(r.color()==null||!r.color().matches("#[0-9a-fA-F]{6}"))throw new IllegalArgumentException("Invalid branding color.");
        db.update("UPDATE sb_organization SET name=?,color=?,email=?,address=? WHERE code=?",text(r.name(),120),r.color(),text(r.email(),120),text(r.address(),240),s.tenant());
        audit(s,"ORGANIZATION_BRANDING",s.tenant());
    }
    public record Employee(String username,String email,String password,Role role){}
    @Transactional public void createEmployee(EnterpriseAccess.Scope s,Employee e){
        s.require(PLATFORM_ADMIN,BANK_ADMIN);
        if(s.role()==PLATFORM_ADMIN && e.role()!=BANK_ADMIN || s.role()==BANK_ADMIN && !Set.of(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST).contains(e.role()))
            throw new AccessDeniedException("Cannot assign this role.");
        // Creating legacy officer/customer accounts would bypass established onboarding.
        if(EnterpriseAccess.DEFAULT.equals(s.tenant()) && e.role()!=BANK_ADMIN)
            throw new IllegalArgumentException("Use existing onboarding for the default institution.");
        lock(s.tenant());
        String username=text(e.username(),50),email=text(e.email(),100).toLowerCase(Locale.ROOT);
        if(!username.matches("[A-Za-z0-9_.-]{3,50}") || !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") ||
                e.password()==null || e.password().length()<16 || e.password().getBytes(StandardCharsets.UTF_8).length>72)
            throw new IllegalArgumentException("Valid username, email and 16–72 byte password required.");
        if(users.existsByUsername(username)||users.existsByEmail(email))throw new IllegalArgumentException("Username/email already in use.");
        User user=users.saveAndFlush(User.builder().username(username).email(email).password(passwords.encode(e.password())).role(e.role()).status(s.role()==PLATFORM_ADMIN?UserStatus.ACTIVE:UserStatus.LOCKED).build());
        db.update("INSERT INTO sb_membership(user_id,tenant) VALUES(?,?)",user.getId(),s.tenant());
        audit(s,"EMPLOYEE_CREATED",Long.toString(user.getId()));
        if(s.role()==BANK_ADMIN)approval(s,"EMPLOYEE_GRANT",Long.toString(user.getId()));
    }
    public List<Map<String,Object>> employees(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN);return db.queryForList("SELECT u.id,u.username,u.role,u.status FROM users u JOIN sb_membership m ON u.id=m.user_id WHERE m.tenant=? AND u.role IN ('BANK_ADMIN','BANK_OFFICER','RISK_ANALYST') ORDER BY u.username LIMIT 200",s.tenant());
    }
    private Map<String,Object> employee(EnterpriseAccess.Scope s,long userId){
        return one("SELECT u.id,u.role,u.status FROM users u JOIN sb_membership m ON m.user_id=u.id WHERE m.tenant=? AND u.id=? AND u.role IN ('BANK_ADMIN','BANK_OFFICER','RISK_ANALYST')",s.tenant(),userId);
    }
    public record EmployeeChange(Role role,UserStatus status){}
    @Transactional public String requestEmployeeChange(EnterpriseAccess.Scope s,long userId,EmployeeChange r){
        s.require(BANK_ADMIN);lock(s.tenant());
        if(userId==s.actor()||r.role()==null||!Set.of(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST).contains(r.role())||r.status()==null)throw new AccessDeniedException("Invalid employee change.");
        var old=employee(s,userId);
        if(old.get("role").equals(r.role().name())&&old.get("status").equals(r.status().name()))throw new IllegalArgumentException("No employee change requested.");
        if(count("SELECT COUNT(*) FROM sb_approval WHERE tenant=? AND status='PENDING' AND ((kind='EMPLOYEE_GRANT' AND target=?) OR (kind='EMPLOYEE_CHANGE' AND target LIKE ?))",s.tenant(),Long.toString(userId),userId+":%")>0)throw new IllegalStateException("An employee request is already pending.");
        return approval(s,"EMPLOYEE_CHANGE",userId+":"+r.role().name()+":"+r.status().name()+":"+id().substring(0,8));
    }
    public List<Map<String,Object>> policies(EnterpriseAccess.Scope s){
        return db.queryForList("SELECT * FROM sb_policy WHERE tenant=? ORDER BY version DESC LIMIT 200",s.tenant());
    }
    Map<String,Object> activePolicy(String tenant){return one("SELECT * FROM sb_policy WHERE tenant=? AND status='ACTIVE'",tenant);}
    @Transactional public int draft(EnterpriseAccess.Scope s,EnterprisePolicy p){
        s.require(BANK_ADMIN);p.validate();lock(s.tenant());
        int v=Objects.requireNonNull(db.queryForObject("SELECT COALESCE(MAX(version),0)+1 FROM sb_policy WHERE tenant=?",Integer.class,s.tenant()));
        db.update("INSERT INTO sb_policy(tenant,version,status,min_amount,max_amount,daily_limit,high_amount,medium_score,high_score,hold_minutes,dual_approval,ai_enabled,maker) VALUES(?,?,'DRAFT',?,?,?,?,?,?,?,?,?,?)",
                s.tenant(),v,p.minAmount(),p.maxAmount(),p.dailyLimit(),p.highAmount(),p.mediumScore(),p.highScore(),p.holdMinutes(),p.dualApproval(),p.aiEnabled(),s.actor());
        audit(s,"POLICY_DRAFT",Integer.toString(v));return v;
    }
    @Transactional public String requestPolicy(EnterpriseAccess.Scope s,int v){
        s.require(BANK_ADMIN);lock(s.tenant());
        var p=one("SELECT status,maker FROM sb_policy WHERE tenant=? AND version=?",s.tenant(),v);
        if(!"DRAFT".equals(p.get("status")) || ((Number)p.get("maker")).longValue()!=s.actor())
            throw new IllegalArgumentException("Only the draft maker may submit it.");
        db.update("UPDATE sb_policy SET status='PENDING' WHERE tenant=? AND version=?",s.tenant(),v);
        return approval(s,"POLICY",Integer.toString(v));
    }
    String approval(EnterpriseAccess.Scope s,String kind,String target){
        String ref=id();
        db.update("INSERT INTO sb_approval(id,tenant,kind,target,maker,status) VALUES(?,?,?,?,?,'PENDING')",ref,s.tenant(),kind,target,s.actor());
        audit(s,"APPROVAL_REQUESTED",ref);return ref;
    }
    public List<Map<String,Object>> approvals(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);
        return db.queryForList("SELECT * FROM sb_approval WHERE tenant=? ORDER BY created_at DESC LIMIT 200",s.tenant());
    }
    public record AdjustmentRequest(String customerRef,BigDecimal amount,String reason){}
    /** Balance changes are never applied by the maker; a different officer or administrator must approve. */
    @Transactional public String requestAdjustment(EnterpriseAccess.Scope s,AdjustmentRequest r){
        s.require(BANK_ADMIN,BANK_OFFICER);demo(s);lock(s.tenant());
        if(r.amount()==null||r.amount().signum()==0||r.amount().abs().compareTo(new BigDecimal("1000000"))>0||r.amount().scale()>2)throw new IllegalArgumentException("Amount must be non-zero, up to 2 decimals and at most 1,000,000.");
        String ref=text(r.customerRef(),60),reason=text(r.reason(),300);
        one("SELECT external_id FROM sb_demo_customer WHERE tenant=? AND external_id=?",s.tenant(),ref);
        String id=id();
        db.update("INSERT INTO sb_adjustment(id,tenant,customer_ref,amount,reason,status,maker) VALUES(?,?,?,?,?,'PENDING',?)",id,s.tenant(),ref,r.amount(),reason,s.actor());
        approval(s,"BALANCE_ADJUSTMENT",id);return id;
    }
    public List<Map<String,Object>> adjustments(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);return db.queryForList("SELECT * FROM sb_adjustment WHERE tenant=? ORDER BY created_at DESC LIMIT 200",s.tenant());
    }
    public record Decision(boolean approve,String reason){}
    @Transactional public void decide(EnterpriseAccess.Scope s,String id,Decision decision){
        s.require(BANK_ADMIN,BANK_OFFICER);lock(s.tenant());
        var a=one("SELECT * FROM sb_approval WHERE tenant=? AND id=? FOR UPDATE",s.tenant(),id);
        if(!"PENDING".equals(a.get("status")) || ((Number)a.get("maker")).longValue()==s.actor())throw new AccessDeniedException("A separate checker is required; request must be pending.");
        String reason=text(decision.reason(),500),target=(String)a.get("target");
        if("POLICY".equals(a.get("kind"))){
            s.require(BANK_ADMIN);int version=Integer.parseInt(target);
            if(!"PENDING".equals(one("SELECT status FROM sb_policy WHERE tenant=? AND version=?",s.tenant(),version).get("status")))throw new IllegalStateException("Policy is not pending.");
            if(decision.approve()) db.update("UPDATE sb_policy SET status='RETIRED' WHERE tenant=? AND status='ACTIVE'",s.tenant());
            db.update("UPDATE sb_policy SET status=?,activated_at="+(decision.approve()?"CURRENT_TIMESTAMP":"NULL")+" WHERE tenant=? AND version=?",decision.approve()?"ACTIVE":"REJECTED",s.tenant(),version);
        }else if("EMPLOYEE_GRANT".equals(a.get("kind"))||"EMPLOYEE_CHANGE".equals(a.get("kind"))){
            s.require(BANK_ADMIN);
            boolean grant="EMPLOYEE_GRANT".equals(a.get("kind"));
            String[] change=target.split(":");long userId=Long.parseLong(change[0]);
            if(userId==s.actor())throw new AccessDeniedException("Cannot approve changes to your own privileges.");
            var old=employee(s,userId);
            if(decision.approve()){
                if(grant&&!"LOCKED".equals(old.get("status")))throw new IllegalStateException("Employee grant is no longer pending.");
                String role=grant?(String)old.get("role"):change[1],status=grant?"ACTIVE":change[2];
                if("BANK_ADMIN".equals(old.get("role"))&&"ACTIVE".equals(old.get("status"))&&(!"BANK_ADMIN".equals(role)||!"ACTIVE".equals(status))&&count("SELECT COUNT(*) FROM users u JOIN sb_membership m ON m.user_id=u.id WHERE m.tenant=? AND u.role='BANK_ADMIN' AND u.status='ACTIVE'",s.tenant())<=1)
                    throw new IllegalStateException("At least one active institution administrator is required.");
                db.update("UPDATE users SET role=?,status=? WHERE id=?",role,status,userId);
                audit(s,"EMPLOYEE_PRIVILEGES_CHANGED",Long.toString(userId));
            }
        }else if("BALANCE_ADJUSTMENT".equals(a.get("kind"))){
            demo(s);var adj=one("SELECT * FROM sb_adjustment WHERE tenant=? AND id=? FOR UPDATE",s.tenant(),target);
            if(!"PENDING".equals(adj.get("status")))throw new IllegalStateException("Adjustment is no longer pending.");
            if(decision.approve()&&db.update("UPDATE sb_demo_customer SET balance=balance+? WHERE tenant=? AND external_id=? AND balance+?>=0",adj.get("amount"),s.tenant(),adj.get("customer_ref"),adj.get("amount"))!=1)
                throw new IllegalStateException("Adjustment would make the balance negative.");
            db.update("UPDATE sb_adjustment SET status=? WHERE tenant=? AND id=?",decision.approve()?"APPLIED":"REJECTED",s.tenant(),target);
        }else if("TRANSFER".equals(a.get("kind"))){
            demo(s);int updated=db.update("UPDATE sb_demo_transfer SET status=? WHERE tenant=? AND id=? AND status='HELD'",decision.approve()?"READY":"REJECTED",s.tenant(),target);
            if(updated!=1)throw new IllegalStateException("Transfer is no longer held.");
        }else throw new IllegalStateException("Unknown approval type.");
        db.update("UPDATE sb_approval SET status=?,checker=?,reason=?,decided_at=CURRENT_TIMESTAMP WHERE tenant=? AND id=?",decision.approve()?"APPROVED":"REJECTED",s.actor(),reason,s.tenant(),id);
        audit(s,decision.approve()?"APPROVAL_APPROVED":"APPROVAL_REJECTED",id);
    }
    public record Transfer(String customerRef,String requestKey,BigDecimal amount,boolean newDevice,boolean newPayee,boolean frequent,boolean scam){}
    @Transactional public Map<String,Object> transfer(EnterpriseAccess.Scope s,Transfer t){
        s.require(BANK_ADMIN,BANK_OFFICER);demo(s);lock(s.tenant());
        String key=text(t.requestKey(),100),customer=text(t.customerRef(),60);
        var previous=db.queryForList("SELECT * FROM sb_demo_transfer WHERE tenant=? AND request_key=?",s.tenant(),key);
        if(!previous.isEmpty()){
            var old=previous.getFirst();
            if(!customer.equals(old.get("customer_ref"))||t.amount()==null||t.amount().compareTo((BigDecimal)old.get("amount"))!=0)throw new IllegalStateException("Request key reused with different transfer data.");
            return old;
        }
        if(!"ACTIVE".equals(one("SELECT status FROM sb_demo_customer WHERE tenant=? AND external_id=?",s.tenant(),customer).get("status")))throw new IllegalStateException("Synthetic customer is pending KYC.");
        var policy=activePolicy(s.tenant());var p=EnterprisePolicy.from(policy);
        if(t.amount()==null||t.amount().scale()>2||t.amount().compareTo(p.minAmount())<0||t.amount().compareTo(p.maxAmount())>0)
            throw new IllegalArgumentException("Amount is outside the active policy.");
        BigDecimal sum=db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM sb_demo_transfer WHERE tenant=? AND customer_ref=? AND created_at>=CURRENT_DATE AND status NOT IN ('REJECTED','FAILED')",BigDecimal.class,s.tenant(),customer);
        if(sum.add(t.amount()).compareTo(p.dailyLimit())>0)throw new IllegalArgumentException("Daily limit exceeded.");
        var r=risk.calculateRisk(t.newDevice(),t.newPayee(),t.amount().compareTo(p.highAmount())>=0,t.frequent(),true,false,false,t.scam());
        String level=r.score()>=p.highScore()?"HIGH":r.score()>=p.mediumScore()?"MEDIUM":"LOW";
        String state=!level.equals("LOW")||r.requiresVerification()?"HELD":"READY";
        String ref=id();
        db.update("INSERT INTO sb_demo_transfer(id,tenant,customer_ref,request_key,amount,status,risk_score,risk_level,risk_reason,policy_version) VALUES(?,?,?,?,?,?,?,?,?,?)",
                ref,s.tenant(),customer,key,t.amount(),state,r.score(),level,r.reasons(),policy.get("version"));
        if("HELD".equals(state))approval(s,"TRANSFER",ref);
        audit(s,"SIMULATED_TRANSFER",ref);
        return one("SELECT * FROM sb_demo_transfer WHERE tenant=? AND id=?",s.tenant(),ref);
    }
    public List<Map<String,Object>> transfers(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);return db.queryForList("SELECT * FROM sb_demo_transfer WHERE tenant=? ORDER BY created_at DESC LIMIT 200",s.tenant());
    }
    public List<Map<String,Object>> audit(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);return db.queryForList("SELECT * FROM sb_audit WHERE tenant=? ORDER BY id DESC LIMIT 200",s.tenant());
    }
    public Map<String,Object> dashboard(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);
        String t=s.tenant();Map<String,Object> m=new LinkedHashMap<>();
        m.put("organization",one("SELECT code,name,color,demo,active FROM sb_organization WHERE code=?",t));
        m.put("syntheticCustomers",count("SELECT COUNT(*) FROM sb_demo_customer WHERE tenant=?",t));
        m.put("simulatedTransfers",count("SELECT COUNT(*) FROM sb_demo_transfer WHERE tenant=?",t));
        m.put("heldTransfers",count("SELECT COUNT(*) FROM sb_demo_transfer WHERE tenant=? AND status='HELD'",t));
        m.put("openCases",count("SELECT COUNT(*) FROM sb_case WHERE tenant=? AND status NOT IN ('RESOLVED','CLOSED')",t));
        m.put("pendingApprovals",count("SELECT COUNT(*) FROM sb_approval WHERE tenant=? AND status='PENDING'",t));
        m.put("integrationFailures",count("SELECT COUNT(*) FROM sb_integration_event WHERE tenant=? AND status='FAILED'",t));
        m.put("aiRequests",count("SELECT COUNT(*) FROM sb_ai_event WHERE tenant=?",t));
        m.put("bankCustomers",count("SELECT COUNT(*) FROM customers WHERE tenant_code=?",t));
        m.put("verifiedCustomers",count("SELECT COUNT(*) FROM customers WHERE tenant_code=? AND kyc_status='VERIFIED'",t));
        m.put("activeAccounts",count("SELECT COUNT(*) FROM accounts WHERE tenant_code=? AND status='ACTIVE'",t));
        m.put("pendingKyc",count("SELECT COUNT(*) FROM kyc_submissions WHERE tenant_code=? AND status='SUBMITTED'",t));
        m.put("bankingTransfers",count("SELECT COUNT(*) FROM transactions WHERE tenant_code=? AND transaction_type='TRANSFER'",t));
        m.put("bankingHeld",count("SELECT COUNT(*) FROM transactions WHERE tenant_code=? AND transaction_type='TRANSFER' AND status IN ('PENDING','BLOCKED')",t));
        m.put("pendingBankReviews",count("SELECT COUNT(*) FROM sb_bank_review WHERE tenant=? AND status='PENDING'",t));
        m.put("riskDistribution",db.queryForList("SELECT CASE WHEN x.risk_score>=COALESCE(p.high_score,70) THEN 'HIGH' WHEN x.risk_score>=COALESCE(p.medium_score,40) THEN 'MEDIUM' ELSE 'LOW' END AS risk_level,COUNT(*) AS total FROM transactions x LEFT JOIN sb_policy p ON p.tenant=x.tenant_code AND p.version=x.policy_version WHERE x.tenant_code=? AND x.transaction_type='TRANSFER' GROUP BY 1",t));
        m.put("dailyActivity",db.queryForList("SELECT DATE(created_at) AS day, COUNT(*) AS total FROM transactions WHERE tenant_code=? AND transaction_type='TRANSFER' AND created_at>=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 30 DAY) GROUP BY DATE(created_at) ORDER BY day",t));
        m.put("aiModes",db.queryForList("SELECT status,COUNT(*) AS total FROM sb_ai_event WHERE tenant=? GROUP BY status",t));
        return m;
    }
}
