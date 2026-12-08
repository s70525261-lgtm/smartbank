package com.fayaz.smartbank.enterprise;

import com.fayaz.smartbank.entity.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
import static com.fayaz.smartbank.entity.Role.*;

@RestController
@io.swagger.v3.oas.annotations.security.SecurityRequirement(name="bearerAuth")
@RequestMapping("/api/enterprise")
public class EnterpriseController {
    private final EnterpriseAccess access;
    private final EnterpriseService core;
    private final EnterpriseOperations ops;
    private final EnterpriseKnowledge knowledge;
    @org.springframework.beans.factory.annotation.Autowired private BankReviewService bankReviews;
    public EnterpriseController(EnterpriseAccess access,EnterpriseService core,EnterpriseOperations ops,EnterpriseKnowledge knowledge){
        this.access=access;this.core=core;this.ops=ops;this.knowledge=knowledge;
    }
    private EnterpriseAccess.Scope scope(Authentication a){return access.tenant(a);}
    private User platform(Authentication a){User u=access.user(a);if(u.getRole()!=PLATFORM_ADMIN)throw new org.springframework.security.access.AccessDeniedException("Platform administrator required.");return u;}
    @GetMapping("/session") public Map<String,Object> session(Authentication a){User u=access.user(a);if(u.getRole()==PLATFORM_ADMIN)return Map.of("role",u.getRole(),"username",u.getUsername(),"tenant","PLATFORM");var tenant=scope(a).tenant();var brand=core.branding(tenant);return Map.of("role",u.getRole(),"username",u.getUsername(),"tenant",tenant,"institutionName",brand.get("name"),"institutionColor",brand.get("color"));}
    @GetMapping("/organizations") public List<Map<String,Object>> organizations(Authentication a){platform(a);return core.organizations();}
    @PostMapping("/organizations") public void organization(Authentication a,@RequestBody EnterpriseService.Organization r){core.createOrganization(platform(a).getId(),r);}
    @PatchMapping("/organizations/{code}/branding") public void updateOrganization(Authentication a,@PathVariable String code,@RequestBody EnterpriseService.Organization r){core.updateBranding(new EnterpriseAccess.Scope(code,platform(a).getId(),PLATFORM_ADMIN),r);}
    @PatchMapping("/organizations/{code}") public void status(Authentication a,@PathVariable String code,@RequestParam boolean active){core.setActive(platform(a).getId(),code,active);}
    @PostMapping("/organizations/{code}/administrators") public void admin(Authentication a,@PathVariable String code,@RequestBody EnterpriseService.Employee r){core.createEmployee(new EnterpriseAccess.Scope(code,platform(a).getId(),PLATFORM_ADMIN),r);}
    @GetMapping("/dashboard") public Map<String,Object> dashboard(Authentication a){return core.dashboard(scope(a));}
    @GetMapping("/branding") public Object branding(Authentication a){var s=scope(a);s.require(BANK_ADMIN);return core.branding(s.tenant());}
    @PatchMapping("/branding") public void branding(Authentication a,@RequestBody EnterpriseService.Organization r){core.updateBranding(scope(a),r);}
    @PostMapping("/employees/{id}/change") public Object employeeChange(Authentication a,@PathVariable long id,@RequestBody EnterpriseService.EmployeeChange r){return Map.of("id",core.requestEmployeeChange(scope(a),id,r));}
    @GetMapping("/employees") public List<Map<String,Object>> employees(Authentication a){return core.employees(scope(a));}
    @PostMapping("/employees") public void employee(Authentication a,@RequestBody EnterpriseService.Employee r){core.createEmployee(scope(a),r);}
    @GetMapping("/policies") public List<Map<String,Object>> policies(Authentication a){return core.policies(scope(a));}
    @PostMapping("/policies") public Map<String,Object> draft(Authentication a,@RequestBody EnterprisePolicy p){return Map.of("version",core.draft(scope(a),p));}
    @PostMapping("/policies/{version}/submit") public Map<String,Object> submit(Authentication a,@PathVariable int version){return Map.of("id",core.requestPolicy(scope(a),version));}
    @GetMapping("/bank-reviews") public Object bankReviews(Authentication a){return bankReviews.pending(scope(a));}
    @GetMapping("/approvals") public List<Map<String,Object>> approvals(Authentication a){return core.approvals(scope(a));}
    @PostMapping("/approvals/{id}/decision") public void decision(Authentication a,@PathVariable String id,@RequestBody EnterpriseService.Decision d){core.decide(scope(a),id,d);}
    @GetMapping("/transfers") public List<Map<String,Object>> transfers(Authentication a){return core.transfers(scope(a));}
    @PostMapping("/transfers") public Map<String,Object> transfer(Authentication a,@RequestBody EnterpriseService.Transfer t){return core.transfer(scope(a),t);}
    @GetMapping("/customers") public List<Map<String,Object>> customers(Authentication a){return ops.customers(scope(a));}
    @GetMapping("/imports") public List<Map<String,Object>> imports(Authentication a){return ops.imports(scope(a));}
    @PostMapping("/imports/excel") public Object excel(Authentication a,@RequestParam MultipartFile file)throws java.io.IOException{return ops.readExcel(scope(a),file);}
    @PostMapping("/imports/{id}/rollback") public void rollbackImport(Authentication a,@PathVariable String id){ops.rollbackImport(scope(a),id);}
    @PostMapping("/imports/customers") public EnterpriseOperations.ImportResult importCustomers(Authentication a,@RequestBody EnterpriseOperations.ImportRequest r){return ops.importCustomers(scope(a),r);}
    @GetMapping("/cases") public List<Map<String,Object>> cases(Authentication a){return ops.cases(scope(a));}
    @PostMapping("/cases") public Map<String,Object> createCase(Authentication a,@RequestBody EnterpriseOperations.CaseRequest r){return Map.of("id",ops.createCase(scope(a),r));}
    @GetMapping("/cases/{id}") public Map<String,Object> caseDetail(Authentication a,@PathVariable String id){return ops.caseDetail(scope(a),id);}
    @PatchMapping("/cases/{id}") public void updateCase(Authentication a,@PathVariable String id,@RequestBody EnterpriseOperations.CaseUpdate r){ops.updateCase(scope(a),id,r);}
    @PostMapping("/cases/{id}/copilot") public Map<String,Object> copilot(Authentication a,@PathVariable String id){return knowledge.copilot(scope(a),id);}
    @GetMapping("/integrations") public List<Map<String,Object>> integrations(Authentication a){return ops.integrations(scope(a));}
    @PostMapping("/integrations") public Map<String,Object> integration(Authentication a,@RequestBody EnterpriseOperations.IntegrationRequest r){return ops.simulate(scope(a),r);}
    @PostMapping("/integrations/payment/callback") public Map<String,Object> callback(Authentication a,@RequestBody EnterpriseOperations.Callback r,@RequestHeader("X-SmartBank-Signature") String signature){return ops.callback(scope(a),r,signature);}
    @GetMapping("/reconciliation") public Map<String,Object> reconciliation(Authentication a){return ops.reconcile(scope(a));}
    @GetMapping("/adjustments") public List<Map<String,Object>> adjustments(Authentication a){return core.adjustments(scope(a));}
    @PostMapping("/adjustments") public Map<String,Object> adjustment(Authentication a,@RequestBody EnterpriseService.AdjustmentRequest r){return Map.of("id",core.requestAdjustment(scope(a),r));}
    @GetMapping("/documents") public List<Map<String,Object>> documents(Authentication a){return knowledge.documents(scope(a));}
    @PostMapping("/documents") public Map<String,Object> documents(Authentication a,@RequestParam String title,@RequestParam String audience,@RequestParam MultipartFile file,@RequestParam(defaultValue="false") boolean externalApproved) throws Exception{return Map.of("id",knowledge.upload(scope(a),title,audience,file,externalApproved));}
    @PatchMapping("/documents/{id}") public void documentState(Authentication a,@PathVariable String id,@RequestParam boolean active){knowledge.activate(scope(a),id,active);}
    @DeleteMapping("/documents/{id}") public void deleteDocument(Authentication a,@PathVariable String id){knowledge.delete(scope(a),id);}
    @PostMapping("/knowledge/ask") public EnterpriseKnowledge.Answer ask(Authentication a,@RequestBody Map<String,String> r){return knowledge.ask(scope(a),r.get("question"));}
    @GetMapping("/audit") public List<Map<String,Object>> audit(Authentication a){return core.audit(scope(a));}
    @PostMapping("/feedback") public void submitFeedback(Authentication a,@RequestBody Map<String,String> r){ops.feedback(scope(a),r.get("category"),r.get("details"));}
    @GetMapping("/feedback") public List<Map<String,Object>> feedback(Authentication a){return ops.feedback(scope(a));}
    @PatchMapping("/feedback/{id}") public void resolveFeedback(Authentication a,@PathVariable String id){ops.resolveFeedback(scope(a),id);}
    @GetMapping("/health") public Map<String,Object> health(Authentication a){
        var u=access.user(a);
        if(u.getRole()!=PLATFORM_ADMIN)scope(a).require(BANK_ADMIN);
        return Map.of("database",core.count("SELECT 1")==1?"UP":"DOWN","scope",u.getRole()==PLATFORM_ADMIN?"platform":"institution","simulator","LOCAL","note","No live provider connectivity implied.");
    }
}
