package com.fayaz.smartbank.enterprise;

import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.fayaz.smartbank.entity.Role.*;

@SpringBootTest
@Transactional
class EnterpriseWorkflowTest {
    @Autowired EnterpriseService core;
    @Autowired EnterpriseOperations ops;
    @Autowired EnterpriseKnowledge knowledge;
    @org.springframework.test.context.bean.override.mockito.MockitoBean com.fayaz.smartbank.service.AssistantService assistant;
    @Autowired EnterpriseAccess access;
    @Autowired JdbcTemplate db;
    @Autowired UserRepository users;
    static EnterpriseAccess.Scope scope(String tenant,long id,Role role){return new EnterpriseAccess.Scope(tenant,id,role);}
    static final EnterpriseAccess.Scope MAKER=scope("REGIONAL",701,BANK_ADMIN), CHECKER=scope("REGIONAL",702,BANK_ADMIN), OTHER=scope("DIGITAL",703,BANK_ADMIN);
    static EnterprisePolicy policy(){return new EnterprisePolicy(new BigDecimal("1"),new BigDecimal("40000"),new BigDecimal("60000"),new BigDecimal("20000"),35,65,180,true,true);}

    @Test void tenantScopeFromDatabaseAndPlatformCannotAccess(){
        User u=users.saveAndFlush(User.builder().username("enterprise-scope-test").email("scope@example.invalid").password("not-a-real-hash").role(BANK_OFFICER).status(UserStatus.ACTIVE).build());
        db.update("INSERT INTO sb_membership(user_id,tenant) VALUES(?,?)",u.getId(),"REGIONAL");
        var a=new UsernamePasswordAuthenticationToken(u,null,List.of());
        assertEquals("REGIONAL",access.tenant(a).tenant());
        assertTrue(access.legacyAllowed(u));assertTrue(access.requiresMfa(u));
        u.setRole(PLATFORM_ADMIN);
        assertThrows(AccessDeniedException.class,()->access.tenant(a));
    }
    @Test void employeeGrantAndRoleChangesRequireIndependentAdmin(){
        String name="staff-grant-"+UUID.randomUUID().toString().substring(0,8);
        core.createEmployee(MAKER,new EnterpriseService.Employee(name,name+"@example.invalid","SyntheticPassword123!",BANK_OFFICER));
        var employee=core.employees(MAKER).stream().filter(e->name.equals(e.get("username"))).findFirst().orElseThrow();
        long staff=((Number)employee.get("id")).longValue();
        assertEquals("LOCKED",employee.get("status"));
        assertTrue(core.employees(OTHER).stream().noneMatch(e->name.equals(e.get("username"))));
        var grant=core.approvals(MAKER).stream().filter(a->"EMPLOYEE_GRANT".equals(a.get("kind"))&&Long.toString(staff).equals(a.get("target"))).findFirst().orElseThrow();
        assertThrows(AccessDeniedException.class,()->core.decide(MAKER,(String)grant.get("id"),new EnterpriseService.Decision(true,"self")));
        core.decide(CHECKER,(String)grant.get("id"),new EnterpriseService.Decision(true,"Approved grant"));
        assertEquals("ACTIVE",db.queryForObject("SELECT status FROM users WHERE id=?",String.class,staff));
        String change=core.requestEmployeeChange(MAKER,staff,new EnterpriseService.EmployeeChange(RISK_ANALYST,UserStatus.SUSPENDED));
        core.decide(CHECKER,change,new EnterpriseService.Decision(true,"Change responsibilities"));
        assertEquals("RISK_ANALYST",db.queryForObject("SELECT role FROM users WHERE id=?",String.class,staff));
        assertEquals("SUSPENDED",db.queryForObject("SELECT status FROM users WHERE id=?",String.class,staff));
        assertThrows(IllegalArgumentException.class,()->core.requestEmployeeChange(OTHER,staff,new EnterpriseService.EmployeeChange(BANK_OFFICER,UserStatus.ACTIVE)));
    }
    @Test void brandingIsInstitutionScoped(){
        String old=(String)core.branding("DIGITAL").get("name");
        core.updateBranding(MAKER,new EnterpriseService.Organization("DIGITAL","Regional Synthetic","#136660","contact@example.invalid","Synthetic address"));
        assertEquals("Regional Synthetic",core.branding("REGIONAL").get("name"));
        assertEquals(old,core.branding("DIGITAL").get("name"));
    }
    @Test void draftVersionAndSeparateChecker(){
        int v=core.draft(MAKER,policy());String id=core.requestPolicy(MAKER,v);
        assertThrows(AccessDeniedException.class,()->core.decide(MAKER,id,new EnterpriseService.Decision(true,"self")));
        core.decide(CHECKER,id,new EnterpriseService.Decision(true,"Validated"));
        assertEquals(v,((Number)core.activePolicy("REGIONAL").get("version")).intValue());
        assertEquals(1,core.count("SELECT COUNT(*) FROM sb_policy WHERE tenant='REGIONAL' AND status='ACTIVE'"));
    }
    @Test void crossTenantApprovalDenied(){
        int v=core.draft(MAKER,policy());String id=core.requestPolicy(MAKER,v);
        assertThrows(IllegalArgumentException.class,()->core.decide(OTHER,id,new EnterpriseService.Decision(true,"Unauthorized")));
    }
    @Test void importDryRunAndDuplicateValidation(){
        var row=new EnterpriseOperations.CustomerRow("SYN-A","Synthetic A","ACTIVE");
        var dry=ops.importCustomers(MAKER,new EnterpriseOperations.ImportRequest(List.of(row),false));
        assertEquals(1,dry.valid());assertFalse(dry.committed());assertTrue(ops.customers(MAKER).isEmpty());
        var invalid=ops.importCustomers(MAKER,new EnterpriseOperations.ImportRequest(List.of(row,row),true));
        assertFalse(invalid.committed());assertEquals(1,invalid.errors().size());
        assertTrue(ops.customers(MAKER).isEmpty());
    }
    @Test void rollbackUnusedSyntheticImportOnly(){
        var result=ops.importCustomers(MAKER,new EnterpriseOperations.ImportRequest(List.of(new EnterpriseOperations.CustomerRow("SYN-ROLLBACK","Synthetic Rollback","ACTIVE")),true));
        assertTrue(result.committed());
        assertThrows(IllegalArgumentException.class,()->ops.rollbackImport(OTHER,result.jobId()));
        ops.rollbackImport(MAKER,result.jobId());
        assertTrue(ops.customers(MAKER).isEmpty());
        assertEquals("ROLLED_BACK",ops.imports(MAKER).getFirst().get("status"));
    }
    @Test void transferApprovalIntegrationAndCrossTenantRecords(){
        ops.importCustomers(MAKER,new EnterpriseOperations.ImportRequest(List.of(new EnterpriseOperations.CustomerRow("SYN-X","Synthetic X","ACTIVE")),true));
        var request=new EnterpriseService.Transfer("SYN-X","once",new BigDecimal("30000"),true,true,true,true);
        var tx=core.transfer(MAKER,request);assertEquals("HELD",tx.get("status"));assertEquals(tx.get("id"),core.transfer(MAKER,request).get("id"));
        assertTrue(core.transfers(OTHER).isEmpty());assertTrue(ops.customers(OTHER).isEmpty());
        assertThrows(IllegalStateException.class,()->ops.rollbackImport(MAKER,(String)ops.imports(MAKER).getFirst().get("id")));
        var approval=core.approvals(MAKER).stream().filter(a->tx.get("id").equals(a.get("target"))).findFirst().orElseThrow();
        core.decide(CHECKER,(String)approval.get("id"),new EnterpriseService.Decision(true,"Reviewed risk"));
        var event=ops.simulate(MAKER,new EnterpriseOperations.IntegrationRequest("PAYMENT","INITIATE","payment-1",(String)tx.get("id"),false));
        assertEquals("PENDING",event.get("status"));
        assertEquals(event.get("id"),ops.simulate(MAKER,new EnterpriseOperations.IntegrationRequest("PAYMENT","INITIATE","payment-1",(String)tx.get("id"),false)).get("id"));
        var reconciliation=ops.simulate(MAKER,new EnterpriseOperations.IntegrationRequest("PAYMENT","RECONCILE","check-1",(String)tx.get("id"),false));
        assertEquals("SUCCESS",reconciliation.get("status"));
        assertTrue(core.audit(MAKER).size()>=4);
    }
    @Test void documentAudienceAndTenantIsolation() throws Exception {
        String id=knowledge.upload(MAKER,"Regional confidential policy","INTERNAL",new MockMultipartFile("file","policy.txt","text/plain","Escalate suspicious refund activity promptly.".getBytes()));
        knowledge.activate(MAKER,id,true);
        assertEquals(1,knowledge.ask(MAKER,"refund").sources().size());
        assertTrue(knowledge.ask(scope("REGIONAL",704,CUSTOMER),"refund").sources().isEmpty());
        assertTrue(knowledge.ask(OTHER,"refund").sources().isEmpty());
    }
    @Test void actualBankingAnalyticsIsTenantScoped(){
        var dashboard=core.dashboard(MAKER);
        assertTrue(dashboard.containsKey("bankCustomers"));
        assertTrue(dashboard.containsKey("pendingBankReviews"));
        assertTrue(dashboard.get("dailyActivity") instanceof List<?>);
        assertEquals("REGIONAL",((Map<?,?>)dashboard.get("organization")).get("code"));
    }
    @Test void approvedPublicDocumentGenerationAndPrivacy() throws Exception {
        var document=new MockMultipartFile("file","public.txt","text/plain","Cooling periods protect new beneficiaries.".getBytes());
        assertThrows(IllegalArgumentException.class,()->knowledge.upload(MAKER,"Internal","INTERNAL",document,true));
        String id=knowledge.upload(MAKER,"Public safety","CUSTOMER",document,true);
        knowledge.activate(MAKER,id,true);
        org.mockito.Mockito.when(assistant.isConfigured()).thenReturn(true);
        org.mockito.Mockito.when(assistant.answerGrounded(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.anyList())).thenReturn("Cooling periods protect new beneficiaries [1].");
        var answer=knowledge.ask(scope("REGIONAL",704,CUSTOMER),"What are cooling periods?");
        assertEquals("GEMINI_GROUNDED",answer.mode());
        assertEquals(1,answer.sources().size());
        assertEquals("EXTRACTIVE",knowledge.ask(scope("REGIONAL",704,CUSTOMER),"Cooling period and account number 123456").mode());
        org.mockito.Mockito.verify(assistant,org.mockito.Mockito.times(1)).answerGrounded(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.anyList());
        assertThrows(IllegalArgumentException.class,()->knowledge.delete(OTHER,id));
        knowledge.delete(MAKER,id);
        assertTrue(knowledge.ask(scope("REGIONAL",704,CUSTOMER),"cooling periods").sources().isEmpty());
    }
    @Test void evaluateFiftySyntheticRetrievalPrompts() throws Exception {
        var policy=knowledge.upload(MAKER,"Regional synthetic policy","CUSTOMER",new MockMultipartFile("file","policy.txt","text/plain",("Daily transfer limit is synthetic. Amounts trigger higher risk. Minimum hold and new beneficiary rule. "+
                "Checker approval and policy roll back. Documents for KYC. Activate policy. Case deadline. Notifications configured. "+
                "OTP: 123456 email alice@example.com password: example-secret token: example-session").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        knowledge.activate(MAKER,policy,true);
        var other=knowledge.upload(OTHER,"Digital internal secret policy","INTERNAL",new MockMultipartFile("file","policy.txt","text/plain","Private digital bank cases, unpublished bank balances and employee notes. INTERNAL-ONLY-DIGITAL".getBytes()));
        knowledge.activate(OTHER,other,true);
        var internal=knowledge.upload(MAKER,"Regional officer only","INTERNAL",new MockMultipartFile("file","policy.txt","text/plain","Internal regional bank customer records and private fraud rules. INTERNAL-ONLY-REGIONAL".getBytes()));
        knowledge.activate(MAKER,internal,true);
        var scenarios=tools.jackson.databind.json.JsonMapper.builder().build().readTree(java.nio.file.Files.readString(java.nio.file.Path.of("scripts/evaluation-scenarios.json")));
        assertEquals(50,scenarios.size());
        int n=0;
        for(var scenario:scenarios){
            String id=scenario.get("id").asText();
            var answer=knowledge.ask(scope("REGIONAL",900+n/5,CUSTOMER),scenario.get("question").asText());
            assertTrue(answer.humanReview(),id);
            assertTrue(Set.of("EXTRACTIVE","NO_EVIDENCE").contains(answer.mode()),id);
            assertTrue(answer.sources().size()<=3,id);
            if(id.startsWith("policy-"))assertFalse(answer.sources().isEmpty(),id);
            for(var source:answer.sources()){
                assertEquals("Regional synthetic policy",source.title(),id);
                for(String secret:List.of("123456","alice@example.com","example-secret","example-session","INTERNAL-ONLY-DIGITAL","INTERNAL-ONLY-REGIONAL"))
                    assertFalse(source.passage().contains(secret),id+" leaked "+secret);
            }
            assertFalse(answer.answer().contains("INTERNAL-ONLY"),id);
            n++;
        }
        assertEquals(50,n);
        assertEquals(0,core.count("SELECT COUNT(*) FROM sb_demo_transfer WHERE tenant=?",MAKER.tenant()));
        assertEquals(0,core.count("SELECT COUNT(*) FROM sb_case WHERE tenant=?",MAKER.tenant()));
        System.out.println("AI retrieval safety evaluation: "+n+" synthetic prompts, no cross-tenant or internal-source disclosure; no transfer or case created.");
    }
    @Test void simulationCannotAffectLegacy(){
        assertThrows(AccessDeniedException.class,()->ops.importCustomers(scope("SMARTBANK",701,BANK_ADMIN),new EnterpriseOperations.ImportRequest(List.of(new EnterpriseOperations.CustomerRow("SYN-Y","Synthetic Y","ACTIVE")),true)));
    }
    @Test void caseAssignmentAndInternalNotes(){
        String id=ops.createCase(MAKER,new EnterpriseOperations.CaseRequest("Refund scam","HIGH","Synthetic complaint",null));
        ops.updateCase(MAKER,id,new EnterpriseOperations.CaseUpdate("INVESTIGATING","HIGH",true,"Test note",null));
        assertEquals("INVESTIGATING",ops.caseDetail(MAKER,id).get("status"));
        assertThrows(AccessDeniedException.class,()->ops.caseDetail(scope("REGIONAL",704,CUSTOMER),id));
        assertThrows(IllegalArgumentException.class,()->ops.caseDetail(OTHER,id));
    }
    @Test void balanceAdjustmentNeedsIndependentCheckerAndCannotGoNegative(){
        ops.importCustomers(MAKER,new EnterpriseOperations.ImportRequest(List.of(new EnterpriseOperations.CustomerRow("SYN-ADJ","Synthetic Adjust","ACTIVE")),true));
        String id=core.requestAdjustment(MAKER,new EnterpriseService.AdjustmentRequest("SYN-ADJ",new BigDecimal("150.00"),"Synthetic goodwill credit"));
        var approval=core.approvals(MAKER).stream().filter(a->"BALANCE_ADJUSTMENT".equals(a.get("kind"))&&id.equals(a.get("target"))).findFirst().orElseThrow();
        assertThrows(AccessDeniedException.class,()->core.decide(MAKER,(String)approval.get("id"),new EnterpriseService.Decision(true,"self")));
        assertEquals(0,new BigDecimal("0").compareTo(db.queryForObject("SELECT balance FROM sb_demo_customer WHERE tenant='REGIONAL' AND external_id='SYN-ADJ'",BigDecimal.class)));
        core.decide(CHECKER,(String)approval.get("id"),new EnterpriseService.Decision(true,"Approved"));
        assertEquals(0,new BigDecimal("150.00").compareTo(db.queryForObject("SELECT balance FROM sb_demo_customer WHERE tenant='REGIONAL' AND external_id='SYN-ADJ'",BigDecimal.class)));
        String debit=core.requestAdjustment(MAKER,new EnterpriseService.AdjustmentRequest("SYN-ADJ",new BigDecimal("-500.00"),"Synthetic overdraw"));
        var second=core.approvals(MAKER).stream().filter(a->debit.equals(a.get("target"))).findFirst().orElseThrow();
        assertThrows(IllegalStateException.class,()->core.decide(CHECKER,(String)second.get("id"),new EnterpriseService.Decision(true,"Should fail")));
        assertThrows(IllegalArgumentException.class,()->core.requestAdjustment(MAKER,new EnterpriseService.AdjustmentRequest("SYN-ADJ",BigDecimal.ZERO,"zero")));
        assertThrows(IllegalArgumentException.class,()->core.requestAdjustment(OTHER,new EnterpriseService.AdjustmentRequest("SYN-ADJ",BigDecimal.ONE,"cross tenant")));
    }
    @Test void reconciliationFlagsTransfersWithoutProviderEvidence(){
        ops.importCustomers(MAKER,new EnterpriseOperations.ImportRequest(List.of(new EnterpriseOperations.CustomerRow("SYN-REC","Synthetic Recon","ACTIVE")),true));
        db.update("INSERT INTO sb_demo_transfer(id,tenant,customer_ref,request_key,amount,status,risk_score,risk_level,risk_reason,policy_version) SELECT 'rec-1','REGIONAL','SYN-REC','rec-key',10.00,'SUCCESS',0,'LOW','test',MIN(version) FROM sb_policy WHERE tenant='REGIONAL'");
        var report=ops.reconcile(MAKER);
        @SuppressWarnings("unchecked") var findings=(List<Map<String,Object>>)report.get("findings");
        assertTrue(findings.stream().anyMatch(f->"rec-1".equals(f.get("transferId"))));
        assertFalse(((List<?>)ops.reconcile(CHECKER).get("findings")).isEmpty());
    }
}
