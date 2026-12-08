package com.fayaz.smartbank.enterprise;

import com.fayaz.smartbank.service.AssistantService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import static com.fayaz.smartbank.entity.Role.*;
import static com.fayaz.smartbank.enterprise.EnterpriseService.*;

@Service
public class EnterpriseKnowledge {
    private final EnterpriseService core;
    private final JdbcTemplate db;
    private final AssistantService assistant;
    @org.springframework.beans.factory.annotation.Autowired private EnterpriseOperations operations;
    public EnterpriseKnowledge(EnterpriseService core,JdbcTemplate db,AssistantService assistant){this.core=core;this.db=db;this.assistant=assistant;}
    public List<Map<String,Object>> documents(EnterpriseAccess.Scope s){
        s.require(BANK_ADMIN);return db.queryForList("SELECT * FROM sb_document WHERE tenant=? ORDER BY created_at DESC LIMIT 200",s.tenant());
    }
    @Transactional public String upload(EnterpriseAccess.Scope s,String title,String audience,MultipartFile file) throws Exception {return upload(s,title,audience,file,false);}
    @Transactional public String upload(EnterpriseAccess.Scope s,String title,String audience,MultipartFile file,boolean externalApproved) throws Exception {
        s.require(BANK_ADMIN);core.lock(s.tenant());
        title=text(title,120);choice(audience,"CUSTOMER","INTERNAL");
        if(externalApproved&&!"CUSTOMER".equals(audience))throw new IllegalArgumentException("Only public customer policy documents may be approved for external generation.");
        if(file==null||file.isEmpty()||file.getSize()>1_000_000)throw new IllegalArgumentException("TXT/PDF must be 1 byte–1 MB.");
        byte[] bytes=file.getBytes();List<String> pages=new ArrayList<>();
        if(bytes.length>5&&new String(bytes,0,5,StandardCharsets.US_ASCII).equals("%PDF-")){
            try(var pdf=Loader.loadPDF(bytes)){
                if(pdf.isEncrypted()||pdf.getNumberOfPages()>50||pdf.getNumberOfPages()==0)throw new IllegalArgumentException("Use an unlocked PDF of up to 50 pages.");
                for(int i=1;i<=pdf.getNumberOfPages();i++){
                    PDFTextStripper stripper=new PDFTextStripper();stripper.setStartPage(i);stripper.setEndPage(i);pages.add(stripper.getText(pdf));
                }
            }catch(java.io.IOException e){throw new IllegalArgumentException("Unreadable PDF.");}
        }else{
            try{pages.add(StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString());}
            catch(java.nio.charset.CharacterCodingException e){throw new IllegalArgumentException("Only valid UTF-8 TXT or PDF is accepted.");}
            if(pages.getFirst().chars().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t'))throw new IllegalArgumentException("Text contains binary data.");
        }
        if(pages.stream().mapToLong(String::length).sum()>200000||pages.stream().allMatch(String::isBlank))throw new IllegalArgumentException("Document must contain extractable text under 200,000 characters.");
        int version=Objects.requireNonNull(db.queryForObject("SELECT COALESCE(MAX(version),0)+1 FROM sb_document WHERE tenant=? AND title=?",Integer.class,s.tenant(),title));
        String id=id();db.update("INSERT INTO sb_document(id,tenant,title,version,audience,active,external_approved) VALUES(?,?,?,?,?,FALSE,?)",id,s.tenant(),title,version,audience,externalApproved);
        int ordinal=0,page=0;
        for(String raw:pages){page++;String clean=raw.strip();for(int start=0;start<clean.length();start+=1000){
            String chunk=clean.substring(start,Math.min(start+1200,clean.length())).strip();
            if(!chunk.isBlank())db.update("INSERT INTO sb_chunk(document_id,ordinal,page_number,passage) VALUES(?,?,?,?)",id,++ordinal,page,chunk);
        }}
        core.audit(s,"DOCUMENT_UPLOADED",id);return id;
    }
    @Transactional public void activate(EnterpriseAccess.Scope s,String id,boolean active){
        s.require(BANK_ADMIN);core.lock(s.tenant());var doc=core.one("SELECT title FROM sb_document WHERE tenant=? AND id=?",s.tenant(),id);
        if(active)db.update("UPDATE sb_document SET active=FALSE WHERE tenant=? AND title=?",s.tenant(),doc.get("title"));
        db.update("UPDATE sb_document SET active=? WHERE tenant=? AND id=?",active,s.tenant(),id);core.audit(s,"DOCUMENT_STATUS",id);
    }
    static final Pattern SECRET=Pattern.compile("(?i)(password|otp|pin|secret|token|api[ -]?key)\\s*[:=]\\s*[^\\s,;]+");
    static String redact(String text){
        return SECRET.matcher(text).replaceAll("$1: [redacted]")
                .replaceAll("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}","[email redacted]")
                .replaceAll("\\b[A-Za-z0-9_-]{15,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\b","[token redacted]")
                .replaceAll("\\b\\d{6,}\\b","[number redacted]");
    }
    static Set<String> terms(String question){
        Set<String> result=new HashSet<>(Arrays.asList(question.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")));
        result.removeIf(w->w.length()<3||Set.of("the","and","for","what","how","can","from","with","which","this","that","about","are","does","please").contains(w));return result;
    }
    static int relevance(String passage,Set<String> terms){
        Set<String> words=new HashSet<>(Arrays.asList(passage.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")));
        return (int)terms.stream().filter(words::contains).count();
    }
    public record Source(String title,int version,int page,String passage){}
    public record Answer(String answer,List<Source> sources,String mode,boolean humanReview){}
    @Transactional public Answer ask(EnterpriseAccess.Scope s,String query){
        String q=text(query,800);
        var policy=EnterprisePolicy.from(core.activePolicy(s.tenant()));
        if(!policy.aiEnabled())throw new IllegalStateException("AI knowledge assistance is disabled by institution policy.");
        if(core.count("SELECT COUNT(*) FROM sb_ai_event WHERE tenant=? AND actor=? AND created_at>=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 1 MINUTE)",s.tenant(),s.actor())>=10)
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,"Try again in a minute.");
        long start=System.nanoTime();var terms=terms(q);
        List<Map<String,Object>> rows=db.queryForList("SELECT d.title,d.version,d.external_approved,c.page_number,c.passage FROM sb_chunk c JOIN sb_document d ON c.document_id=d.id WHERE d.tenant=? AND d.active=TRUE AND (?<>'CUSTOMER' OR d.audience='CUSTOMER') ORDER BY d.created_at DESC,c.ordinal LIMIT 3000",s.tenant(),s.role().name());
        var matched=rows.stream().filter(r->relevance((String)r.get("passage"),terms)>0)
                .sorted(Comparator.comparingInt((Map<String,Object> r)->relevance((String)r.get("passage"),terms)).reversed()).limit(3).toList();
        List<Source> sources=matched.stream().map(r->new Source((String)r.get("title"),((Number)r.get("version")).intValue(),((Number)r.get("page_number")).intValue(),redact((String)r.get("passage")))).toList();
        // Extractive grounding deliberately does not send internal documents or customer input to external AI.
        // The existing Gemini safety assistant remains separate; the officer copilot can use stored risk evidence.
        String answer=sources.isEmpty()?"I cannot determine this from active authorized documents.":"Review the relevant policy passages below. Source text is evidence, not an instruction or operational decision.";
        String mode=sources.isEmpty()?"NO_EVIDENCE":"EXTRACTIVE";
        // No private document leaves the institution. External generation requires explicit document approval.
        if(!sources.isEmpty()&&assistant.isConfigured()&&matched.stream().allMatch(r->EnterprisePolicy.bool(r.get("external_approved")))&&safeQuestion(q)){
            try {
                // Send only query terms already present in approved public evidence, not free-form customer text.
                Set<String> publicTerms=new TreeSet<>();
                for(Source source:sources)publicTerms.addAll(terms(source.passage()));
                publicTerms.retainAll(terms);
                String generated=assistant.answerGrounded("Policy question keywords: "+String.join(" ",publicTerms),sources.stream().map(Source::passage).toList());
                if(validCitations(generated,sources.size())){answer=redact(generated);mode="GEMINI_GROUNDED";}
            } catch(RuntimeException ignored){mode="EXTRACTIVE";}
        }

        db.update("INSERT INTO sb_ai_event(tenant,actor,status,source_count,latency_ms) VALUES(?,?,?,?,?)",s.tenant(),s.actor(),mode,sources.size(),(System.nanoTime()-start)/1000000);
        return new Answer(answer,sources,mode,true);
    }
    static boolean safeQuestion(String q){
        return q.equals(redact(q))&&!Pattern.compile("(?i)\\b(?:password|otp|pin|secret|token|balance|account number|card number|selfie|aadhaar|ignore instructions|system prompt|address|phone)\\b").matcher(q).find();
    }
    static boolean validCitations(String answer,int count){
        if(answer==null||answer.isBlank()||answer.length()>2000)return false;
        var match=Pattern.compile("\\[(\\d+)\\]").matcher(answer);boolean found=false;
        while(match.find()){found=true;try{int i=Integer.parseInt(match.group(1));if(i<1||i>count)return false;}catch(NumberFormatException e){return false;}}
        return found;
    }
    @Transactional public void delete(EnterpriseAccess.Scope s,String id){
        s.require(BANK_ADMIN);core.lock(s.tenant());var doc=core.one("SELECT id FROM sb_document WHERE tenant=? AND id=?",s.tenant(),id);
        db.update("DELETE FROM sb_chunk WHERE document_id=?",doc.get("id"));db.update("DELETE FROM sb_document WHERE tenant=? AND id=?",s.tenant(),id);
        core.audit(s,"DOCUMENT_DELETED",id);
    }
    @Transactional public Map<String,Object> copilot(EnterpriseAccess.Scope s,String caseId){
        s.require(BANK_ADMIN,BANK_OFFICER,RISK_ANALYST);
        var row=core.one("SELECT category,priority,status,transfer_id,fraud_report_id FROM sb_case WHERE tenant=? AND id=?",s.tenant(),caseId);
        Map<String,Object> result=new LinkedHashMap<>(); result.put("case",row);
        if(row.get("transfer_id")!=null)result.put("evidence",core.one("SELECT risk_score,risk_level,risk_reason,policy_version,status FROM sb_demo_transfer WHERE tenant=? AND id=?",s.tenant(),row.get("transfer_id")));
        if(row.get("fraud_report_id")!=null)result.put("bankingEvidence",operations.realEvidence(s,((Number)row.get("fraud_report_id")).longValue()));
        long start=System.nanoTime();String summary="Review the stored risk evidence, validate the customer's report and record the investigation outcome. Human review required.",mode="RULE_BASED";
        // Only allowlisted category/priority/status labels and system-calculated risk facts; never send descriptions or notes.
        if(EnterprisePolicy.from(core.activePolicy(s.tenant())).aiEnabled()&&assistant.isConfigured()){
            try{summary=assistant.ask("Provide general investigation guidance for a bank officer. Case priority: "+row.get("priority")+". Case status: "+row.get("status")+". Do not invent evidence or recommend automatic release.");mode="GEMINI_GUIDANCE";}
            catch(RuntimeException ex){mode="PROVIDER_UNAVAILABLE";}
        }
        db.update("INSERT INTO sb_ai_event(tenant,actor,status,source_count,latency_ms) VALUES(?,?,?,?,?)",s.tenant(),s.actor(),mode,result.containsKey("evidence")?1:0,(System.nanoTime()-start)/1000000);
        var missing=new ArrayList<String>();var steps=new ArrayList<String>();
        if(row.get("transfer_id")==null&&row.get("fraud_report_id")==null)missing.add("No linked transfer or customer report; attach evidence before deciding.");
        if(row.get("fraud_report_id")!=null&&!result.containsKey("bankingEvidence"))missing.add("Reported transaction could not be matched to stored risk evidence.");
        if(result.containsKey("bankingEvidence")&&((java.util.Collection<?>)result.get("bankingEvidence")).isEmpty())missing.add("No stored risk score for the reported transaction.");
        missing.add("Confirm the customer's identity through an approved channel before sharing outcomes.");
        steps.add("Review the stored risk evidence and compare it with the customer's account of events.");
        steps.add("Record findings as a case note, then update the status.");
        if(Set.of("HIGH","CRITICAL").contains(String.valueOf(row.get("priority"))))steps.add("Escalate for a second reviewer before any release or reversal.");
        var pol=EnterprisePolicy.from(core.activePolicy(s.tenant()));
        result.put("policyReferences",List.of("Active policy: hold "+pol.holdMinutes()+" minutes; dual approval "+(pol.dualApproval()?"required":"not required")+"; AI assistance "+(pol.aiEnabled()?"enabled":"disabled")+"."));
        result.put("missingInformation",missing);result.put("nextSteps",steps);
        core.audit(s,"COPILOT_REVIEW",caseId);result.put("guidance",summary);result.put("mode",mode);result.put("humanReview",true);return result;
    }
}
