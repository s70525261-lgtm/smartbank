import { useCallback, useEffect, useState } from "react";
import BankArt from "../components/BankArt";
import BankIcon from "../components/BankIcon";
import ThemeToggle from "../components/ThemeToggle";
import "../styles/enterprise.css";

const API = (import.meta.env.VITE_API_URL || "http://localhost:8081") + "/api/enterprise";
const options = {
  role: ["BANK_ADMIN", "BANK_OFFICER", "RISK_ANALYST"],
  employeeStatus: ["ACTIVE","LOCKED","SUSPENDED"],
  priority: ["LOW", "MEDIUM", "HIGH", "CRITICAL"],
  status: ["OPEN", "ASSIGNED", "INVESTIGATING", "AWAITING_CUSTOMER", "AWAITING_APPROVAL", "ESCALATED", "RESOLVED", "CLOSED", "REOPENED"],
  provider: ["CORE", "PAYMENT", "IDENTITY", "CRM"],
  operation: ["LOOKUP", "INITIATE", "VERIFY", "SYNC", "RECONCILE"],
  audience: ["CUSTOMER", "INTERNAL"],
};
const label = (s) => s.replace(/_/g, " ").replace(/([a-z])([A-Z])/g, "$1 $2").replace(/^./, x=>x.toUpperCase());
const show = (x) => x == null ? "—" : typeof x === "object" ? JSON.stringify(x) : String(x);
const tabs = [
  ["dashboard","Overview","home"],["policies","Policies","shield"],["approvals","Approvals","check"],["bank-reviews","Banking reviews","check"],["customers","Synthetic customers","users"],
  ["transfers","Simulated transfers","transfer"],["cases","Investigations","flag"],["integrations","Integrations","settings"],["reconciliation","Reconciliation","activity"],["adjustments","Balance adjustments","transfer"],
  ["documents","Knowledge base","file"],["knowledge","Policy assistant","bot"],["imports","Data migration","upload"],["employees","Employees","users"],["branding","Institution branding","settings"],
  ["audit","Audit trail","activity"],["feedback","Feedback","mail"],["health","System health","info"],
];
const adminTabs = new Set(["documents","imports","employees","branding","feedback","health"]);
function DataTable({ rows, columns, actions }) {
  const [query,setQuery]=useState("");
  const [page,setPage]=useState(0);
  if(!Array.isArray(rows)||!rows.length) return <div className="enterprise-empty"><BankArt kind="empty"/><p>No records yet.</p></div>;
  const filtered=rows.filter(r=>Object.values(r).some(v=>show(v).toLowerCase().includes(query.toLowerCase())));
  const max=Math.max(0,Math.ceil(filtered.length/15)-1),current=Math.min(page,max);
  const exportCsv=()=>{
    const escape=v=>'"'+show(v).replace(/^[=+\-@\t\r]/,"'$&").replaceAll('"','""')+'"';
    const data=[columns.join(","),...filtered.map(r=>columns.map(c=>escape(r[c])).join(","))].join("\n");
    const url=URL.createObjectURL(new Blob([data],{type:"text/csv"}));const a=document.createElement("a");a.href=url;a.download="smartbank-export.csv";a.click();URL.revokeObjectURL(url);
  };
  return <><div className="enterprise-toolbar"><label>Search records<input value={query} onChange={e=>{setQuery(e.target.value);setPage(0);}} placeholder="Search…"/></label><button onClick={exportCsv}><BankIcon name="download"/> Export CSV</button></div>
    <div className="enterprise-table-scroll" tabIndex="0" aria-label="Scrollable records"><table><thead><tr>{columns.map(c=><th key={c}>{label(c)}</th>)}{actions&&<th>Actions</th>}</tr></thead><tbody>{filtered.slice(current*15,current*15+15).map((r,i)=><tr key={r.id||r.code||r.external_id||r.version||i}>{columns.map(c=><td key={c}>{show(r[c])}</td>)}{actions&&<td>{actions(r)}</td>}</tr>)}</tbody></table></div>
    <div className="enterprise-toolbar"><small>{filtered.length} records • Page {current+1} of {max+1}</small><button disabled={current===0} onClick={()=>setPage(current-1)}>Previous</button><button disabled={current===max} onClick={()=>setPage(current+1)}>Next</button></div></>;
}
function downloadCsv(filename, rows) {
  if (!rows.length) return;
  const columns=Object.keys(rows[0]);
  const quote=v=>{let text=v&&typeof v==="object"?JSON.stringify(v):String(v??"");if(/^[\s]*[=+@-]/.test(text))text="'"+text;return '"'+text.replaceAll('"','""')+'"';};
  const csv=[columns.map(quote).join(","),...rows.map(r=>columns.map(k=>quote(r[k])).join(","))].join("\r\n");
  const url=URL.createObjectURL(new Blob([csv],{type:"text/csv;charset=utf-8"}));
  const link=document.createElement("a");link.href=url;link.download=filename;link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);
}
function BankingAnalytics({data}) {
  const metrics=Object.entries(data).filter(([,v])=>typeof v==="number");
  const activity=data.dailyActivity??[];
  const max=Math.max(1,...activity.map(r=>r.total));
  return <><section className="enterprise-panel"><div className="enterprise-actions"><h2>Institution overview</h2><button onClick={()=>downloadCsv("institution-metrics.csv",metrics.map(([metric,value])=>({metric,value})))}>Export metrics CSV</button></div><p>Banking records and synthetic simulation metrics are reported separately.</p><div className="enterprise-metrics">{metrics.map(([k,v])=><article key={k}><small>{label(k)}</small><strong>{v.toLocaleString()}</strong></article>)}</div></section>
  <section className="enterprise-panel"><h2>Banking transfer risk distribution</h2>{data.riskDistribution?.length?<div className="enterprise-metrics">{data.riskDistribution.map(r=><article key={r.risk_level}><small>{r.risk_level}</small><strong>{r.total}</strong></article>)}</div>:<p>No banking transfers yet.</p>}</section>
  <section className="enterprise-panel"><div className="enterprise-actions"><h2>30-day banking transfer activity</h2><button disabled={!activity.length} onClick={()=>downloadCsv("banking-activity.csv",activity)}>Export activity CSV</button></div>{activity.length?<div className="enterprise-activity" aria-label="Daily transfer totals">{activity.map(r=><div key={r.day}><span>{String(r.day).slice(0,10)}</span><div className="enterprise-bar"><span style={{width:(100*r.total/max)+"%"}}/></div><strong>{r.total}</strong></div>)}</div>:<p>No recent banking activity.</p>}</section>
  <section className="enterprise-panel"><h2>AI assistance modes</h2><DataTable rows={data.aiModes??[]} columns={["status","total"]}/></section></>;
}
function CopilotPanel({result}) {
  if(!result||result.humanReview!==true)return null;
  const list=(title,items)=>items?.length?<section><h4>{title}</h4><ul>{items.map((x,i)=><li key={i}>{x}</li>)}</ul></section>:null;
  return <section className="enterprise-panel" aria-label="Officer copilot guidance"><h3>Officer copilot</h3>
    <p><strong>Summary</strong> <small>({label(result.mode)})</small></p><p>{result.guidance}</p>
    {result.evidence&&<p>Risk evidence: score {show(result.evidence.risk_score)} ({show(result.evidence.risk_level)}) under policy v{show(result.evidence.policy_version)}.</p>}
    {list("Policy references",result.policyReferences)}{list("Missing information",result.missingInformation)}{list("Suggested next steps",result.nextSteps)}
    <small>Advisory only. A human officer decides; the copilot never releases or reverses a payment.</small></section>;
}
function Fields({ specs, submit, button="Save", busy }) {
  const [values,setValues]=useState(()=>Object.fromEntries(specs.map(([key,type,initial])=>[key,initial??(type==="checkbox"?false:type==="select"?(options[key]?.[0]||""):"")])));
  return <form className="enterprise-form" onSubmit={e=>{e.preventDefault();submit(values);}}>
    {specs.map(([key,type,,required=true])=><label key={key} className={type==="checkbox"?"enterprise-check":""}>{label(key)}{type==="checkbox"?<input type="checkbox" checked={values[key]} onChange={e=>setValues(v=>({...v,[key]:e.target.checked}))}/>:type==="select"?<select required={required} value={values[key]} onChange={e=>setValues(v=>({...v,[key]:e.target.value}))}>{options[key].map(o=><option key={o}>{o}</option>)}</select>:type==="textarea"?<textarea required={required} rows={3} maxLength={2000} value={values[key]} onChange={e=>setValues(v=>({...v,[key]:e.target.value}))}/>:<input required={required} type={type} min={type==="number"?1:undefined} step={type==="number"?"any":undefined} maxLength={type==="password"?64:undefined} autoComplete={type==="password"?"new-password":"off"} value={values[key]} onChange={e=>setValues(v=>({...v,[key]:type==="number"?Number(e.target.value):e.target.value}))}/>}</label>)}
    <button className="primary-action-button" disabled={busy} type="submit">{busy?"Working…":button}</button></form>;
}
const policyFields=[["minAmount","number",1],["maxAmount","number",50000],["dailyLimit","number",100000],["highAmount","number",25000],["mediumScore","number",40],["highScore","number",70],["holdMinutes","number",120],["dualApproval","checkbox",true],["aiEnabled","checkbox",true]];
const employeeFields=[["username","text"],["email","email"],["password","password"],["role","select"]];
function FloatingPolicyAssistant({request}) {
  const [open,setOpen]=useState(false),[question,setQuestion]=useState(""),[answer,setAnswer]=useState(null),[busy,setBusy]=useState(false),[error,setError]=useState("");
  async function ask(event){
    event.preventDefault();
    if(!question.trim()||busy)return;
    setBusy(true);setError("");setAnswer(null);
    try{setAnswer(await request("/knowledge/ask","POST",{question:question.trim()}));}
    catch(e){setError(e.message);}finally{setBusy(false);}
  }
  return <div className="enterprise-assistant">
    {open&&<section className="enterprise-assistant-panel" aria-label="Policy assistant">
      <header><div><strong>SmartBot</strong><small>Institution policy evidence</small></div><button type="button" aria-label="Close assistant" onClick={()=>setOpen(false)}>×</button></header>
      <form onSubmit={ask}><label htmlFor="enterprise-question">Ask about an authorized policy</label><textarea id="enterprise-question" rows={3} maxLength={500} required value={question} onChange={e=>setQuestion(e.target.value)} placeholder="How are held transfers reviewed?"/><button disabled={busy||!question.trim()} type="submit">{busy?"Retrieving…":"Ask SmartBot"}</button></form>
      {error&&<p role="alert">{error}</p>}
      {answer&&<div aria-live="polite"><p>{answer.answer}</p>{answer.sources?.map((source,i)=><article key={i}><strong>{source.title} · v{source.version} · p. {source.page}</strong><p>{source.passage}</p></article>)}</div>}
      <small>Advisory only. Never enter passwords, account numbers or private customer information.</small>
    </section>}
    <button type="button" className="enterprise-assistant-toggle" aria-label={open?"Hide SmartBot":"Open SmartBot"} aria-expanded={open} onClick={()=>setOpen(v=>!v)}><BankIcon name="bot"/></button>
  </div>;
}

export default function EnterprisePortal({token,session,onLogout,onLegacy}) {
  const platform=session.role==="PLATFORM_ADMIN",admin=session.role==="BANK_ADMIN",operator=admin||session.role==="BANK_OFFICER";
  const visible=platform?[["organizations","Institutions","home"],["health","System health","info"]]:tabs.filter(([key])=>admin||!adminTabs.has(key));
  const [tab,setTab]=useState(visible[0][0]),[data,setData]=useState(null),[busy,setBusy]=useState(false),[error,setError]=useState(""),[notice,setNotice]=useState(""),[result,setResult]=useState(null),[selected,setSelected]=useState(null);
  const request=useCallback(async(path,method="GET",body,signal)=>{
    const res=await fetch(API+path,{method,signal,headers:{Authorization:"Bearer "+token,...(body&&!(body instanceof FormData)?{"Content-Type":"application/json"}:{})},body:body==null?undefined:body instanceof FormData?body:JSON.stringify(body)});
    if(!res.ok){const d=await res.json().catch(()=>({}));throw new Error(d.message||"Request failed ("+res.status+")");}
    return res.headers.get("content-type")?.includes("json")?res.json():null;
  },[token]);
  const load=useCallback(async(signal)=>{
    if(tab==="knowledge"){setData([]);return;}
    setData(null);setError("");
    try{const value=await request("/"+tab,"GET",undefined,signal);if(!signal?.aborted)setData(value);}
    catch(e){if(e.name!=="AbortError"){setError(e.message);setData([]);}}
  },[request,tab,setData,setError]);
  useEffect(()=>{const c=new AbortController();queueMicrotask(()=>{if(!c.signal.aborted)load(c.signal);});return()=>c.abort();},[load]);
  const change=(next)=>{setTab(next);setSelected(null);setResult(null);setNotice("");setError("");};
  async function action(path,method,body,{refresh=true,display=true}={}){
    setBusy(true);setError("");setNotice("");try{const value=await request(path,method,body);if(display)setResult(value);setNotice("Operation completed.");if(refresh)await load();return value;}catch(e){setError(e.message);return null;}finally{setBusy(false);}
  }
  const demo=session.tenant!=="SMARTBANK";
  const selectCase=async(r)=>{setSelected(r);setResult(await action("/cases/"+r.id,"GET",undefined,{refresh:false}));};
  const [importText,setImportText]=useState(""),[preview,setPreview]=useState(null),[syntheticCount,setSyntheticCount]=useState(1000);
  function importRows(){
    if(importText.trim().startsWith("["))return JSON.parse(importText);
    const lines=importText.trim().split(/\r?\n/);
    if(lines.shift()?.trim()!=="externalId,name,status")throw new Error("Use CSV header externalId,name,status or JSON array.");
    return lines.filter(Boolean).map(l=>{const [externalId,name,status,...extra]=l.split(",").map(v=>v.trim());if(extra.length)throw new Error("Use simple unquoted CSV or JSON for complex values.");return {externalId,name,status};});
  }
  async function sendImport(commit){try{const r=await action("/imports/customers","POST",{rows:importRows(),commit},{refresh:commit,display:false});setPreview(r);}catch(e){setError(e.message);}}
  return <main className="enterprise-shell">
    <aside className="enterprise-nav"><div className="enterprise-brand"><div className="enterprise-logo" style={/^#[0-9a-fA-F]{6}$/.test(session.institutionColor??"")?{backgroundColor:session.institutionColor}:undefined}>₹</div><div><strong>{session.institutionName||"SmartBank"}</strong><small>Enterprise operations</small></div></div><p className="enterprise-tenant">{session.tenant} · {label(session.role)}</p>
      <nav aria-label="Enterprise navigation">{visible.map(([key,title,icon])=><button key={key} aria-current={tab===key?"page":undefined} onClick={()=>change(key)}><BankIcon name={icon}/>{title}</button>)}</nav>
      <div className="enterprise-nav-footer">{onLegacy&&<button onClick={onLegacy}>Customer banking operations</button>}<button onClick={onLogout}>Sign out</button></div></aside>
    <section className="enterprise-content"><header className="enterprise-top"><span>Enterprise workspace / {visible.find(t=>t[0]===tab)?.[1]}</span><ThemeToggle/></header>
      <div className="page-heading illustrated-heading enterprise-hero"><div><span className="eyebrow">{platform?"PLATFORM CONTROL":demo?"INSTITUTION WORKSPACE":"DEFAULT INSTITUTION"}</span><h1>{visible.find(t=>t[0]===tab)?.[1]}</h1><p>{platform?"Manage institutions without accessing private customer data.":"Tenant-scoped operations, policy evidence and human review. No simulated transfer settles real funds."}</p></div><BankArt kind={tab==="knowledge"?"assistant":tab==="transfers"?"transfer":tab==="cases"?"safety":"activity"}/></div>
      {error&&<p className="enterprise-error" role="alert">{error}</p>}{notice&&<p className="enterprise-notice" role="status">{notice}</p>}
      {data===null?<div className="enterprise-panel" role="status">Loading workspace…</div>:<>
        {tab==="dashboard"&&<BankingAnalytics data={data}/> }
        {tab==="organizations"&&<><section className="enterprise-panel"><h2>Create institution</h2><Fields specs={[["code","text"],["name","text"],["color","color","#146d66"],["email","email"],["address","text"]]} busy={busy} submit={v=>action("/organizations","POST",v)}/></section><section className="enterprise-panel"><h2>Institutions</h2><DataTable rows={data} columns={["code","name","active","demo","email"]} actions={r=><div className="enterprise-actions"><button onClick={()=>setSelected(r)}>Create administrator</button>{r.demo&&<button disabled={busy} onClick={()=>{if(window.confirm("Change institution availability?"))action("/organizations/"+r.code+"?active="+!r.active,"PATCH");}}>{r.active?"Suspend":"Activate"}</button>}</div>}/>{selected&&<><h3>Update institution {selected.code}</h3><Fields key={"brand-"+selected.code} specs={[["name","text",selected.name],["color","color",selected.color],["email","email",selected.email],["address","text",selected.address]]} busy={busy} submit={v=>action("/organizations/"+selected.code+"/branding","PATCH",v)}/><h3>Administrator for {selected.code}</h3><Fields key={selected.code} specs={employeeFields.slice(0,3)} busy={busy} submit={v=>action("/organizations/"+selected.code+"/administrators","POST",{...v,role:"BANK_ADMIN"})}/></>}</section></>}
        {tab==="policies"&&<>{admin&&<section className="enterprise-panel"><h2>Draft policy</h2><p>Security thresholds cannot be weakened below the platform minimum. Policy changes require a different administrator to approve.</p><Fields specs={policyFields} button="Create draft" submit={v=>action("/policies","POST",v)} busy={busy}/></section>}<section className="enterprise-panel"><h2>Versions</h2><DataTable rows={data} columns={["version","status","min_amount","max_amount","daily_limit","high_amount","medium_score","high_score","hold_minutes","dual_approval","ai_enabled"]} actions={admin?r=>r.status==="DRAFT"&&<button disabled={busy} onClick={()=>action("/policies/"+r.version+"/submit","POST")}>Submit to checker</button>:null}/></section></>}
        {tab==="bank-reviews"&&<section className="enterprise-panel"><h2>Pending banking reviews</h2><p>A second officer must review the same KYC submission or held transfer using the banking portal.</p><DataTable rows={data} columns={["kind","target_id","maker","maker_decision","maker_reason","created_at"]}/>{onLegacy&&<button onClick={onLegacy}>Open banking portal</button>}</section>}
        {tab==="approvals"&&<section className="enterprise-panel"><h2>Approval queue</h2><DataTable rows={data} columns={["kind","target","maker","checker","status","reason","created_at"]} actions={operator?r=>r.status==="PENDING"&&<button onClick={()=>setSelected(r)}>Review</button>:null}/>{selected&&<><h3>Decision: {selected.kind} {selected.target}</h3><Fields key={selected.id} specs={[["approve","checkbox",false],["reason","textarea"]]} button="Submit decision (unchecked = reject)" busy={busy} submit={v=>action("/approvals/"+selected.id+"/decision","POST",v)}/></>}</section>}
        {tab==="customers"&&<section className="enterprise-panel"><h2>Synthetic customer register</h2><DataTable rows={data} columns={["external_id","name","status","balance"]}/></section>}
        {tab==="reconciliation"&&<section className="enterprise-panel"><div className="enterprise-actions"><h2>Payment reconciliation</h2><button disabled={busy} onClick={()=>load()}>Run again</button></div><p>Compares simulated transfers with provider events. Findings need human review; nothing is corrected automatically.</p><p>{data.checked??0} transfers checked, {data.findings?.length??0} findings.</p><DataTable rows={data.findings??[]} columns={["transferId","eventId","local","provider","amount","issue"]}/></section>}
        {tab==="adjustments"&&<>{operator&&demo&&<section className="enterprise-panel"><h2>Request balance adjustment</h2><p>A different officer or administrator must approve it in the Approvals tab before the balance changes.</p><Fields specs={[["customerRef","text"],["amount","number"],["reason","text"]]} submit={v=>action("/adjustments","POST",{...v,amount:Number(v.amount)},{display:false})} busy={busy} button="Submit for approval"/></section>}<section className="enterprise-panel"><h2>Adjustment requests</h2><DataTable rows={data} columns={["id","customer_ref","amount","reason","status","maker","created_at"]}/></section></>}
        {tab==="transfers"&&<>{operator&&demo&&<section className="enterprise-panel"><h2>Start simulated risk assessment</h2><Fields specs={[["customerRef","text"],["requestKey","text",crypto.randomUUID()],["amount","number",1000],["newDevice","checkbox",false],["newPayee","checkbox",false],["frequent","checkbox",false],["scam","checkbox",false]]} busy={busy} submit={v=>action("/transfers","POST",v)} button="Assess simulated transfer"/></section>}<section className="enterprise-panel"><h2>Simulation records</h2><DataTable rows={data} columns={["id","customer_ref","amount","status","risk_level","risk_score","risk_reason","policy_version"]}/></section></>}
        {tab==="cases"&&<>{demo&&<section className="enterprise-panel"><h2>Create synthetic investigation</h2><Fields specs={[["category","text"],["priority","select","MEDIUM"],["description","textarea"],["transferId","text","",false]]} submit={v=>action("/cases","POST",v)} busy={busy} button="Open case"/></section>}<section className="enterprise-panel"><div className="enterprise-actions"><h2>Investigation queue</h2><button disabled={!data.length} onClick={()=>downloadCsv("investigation-queue.csv",data)}>Export case register CSV</button></div><DataTable rows={data} columns={["id","fraud_report_id","category","priority","status","assignee","deadline"]} actions={r=><button onClick={()=>selectCase(r)}>Review case</button>}/>{selected&&<><h3>Case {selected.id}</h3><Fields key={selected.id} specs={[["status","select",selected.status],["priority","select",selected.priority],["assignMe","checkbox",false],["note","textarea","",false],["resolution","textarea","",false]]} submit={v=>action("/cases/"+selected.id,"PATCH",v)} busy={busy} button="Save investigation"/><button disabled={busy} onClick={()=>action("/cases/"+selected.id+"/copilot","POST",undefined,{refresh:false})}><BankIcon name="bot"/> Get copilot guidance</button><CopilotPanel result={result}/></>}</section></>}
        {tab==="integrations"&&<>{demo&&operator&&<section className="enterprise-panel"><h2>Test simulated adapter</h2><p>Use a synthetic customer ID for CORE/IDENTITY, a case ID for CRM, or a ready transfer ID for PAYMENT. Payment settlement requires a signed callback.</p><Fields specs={[["provider","select"],["operation","select"],["reference","text"],["requestKey","text",crypto.randomUUID()],["simulateFailure","checkbox",false]]} button="Run simulator" busy={busy} submit={v=>action("/integrations","POST",v)}/></section>}<section className="enterprise-panel"><h2>Integration events</h2><DataTable rows={data} columns={["provider","operation","status","reference","detail","latency_ms","created_at"]}/></section></>}
        {tab==="documents"&&<section className="enterprise-panel"><h2>Upload policy document</h2><form className="enterprise-form" onSubmit={e=>{e.preventDefault();action("/documents","POST",new FormData(e.currentTarget));}}><label>Title<input name="title" required maxLength={120}/></label><label>Audience<select name="audience"><option>INTERNAL</option><option>CUSTOMER</option></select></label><label>Approve public policy text for Gemini generation<select name="externalApproved"><option value="false">No — local retrieval only</option><option value="true">Yes — public and non-sensitive only</option></select></label><label>PDF or UTF-8 text (max 1 MB)<input name="file" type="file" accept=".txt,.pdf" required/></label><button className="primary-action-button" disabled={busy}>Upload inactive version</button></form><DataTable rows={data} columns={["title","version","audience","active","external_approved","created_at"]} actions={r=><div className="enterprise-actions"><button disabled={busy} onClick={()=>action("/documents/"+r.id+"?active="+!r.active,"PATCH")}>{r.active?"Deactivate":"Activate"}</button><button disabled={busy} onClick={()=>{if(window.confirm("Delete this knowledge document?"))action("/documents/"+r.id,"DELETE");}}>Delete</button></div>}/></section>}
        {tab==="knowledge"&&<section className="enterprise-panel"><h2>Search authorized policy passages</h2><p>Answers include stored source references. Content is advisory; no AI action executes banking operations.</p><Fields specs={[["question","textarea"]]} busy={busy} button="Retrieve policy evidence" submit={v=>action("/knowledge/ask","POST",v,{refresh:false})}/></section>}
        {tab==="imports"&&<section className="enterprise-panel"><h2>Data migration: synthetic customers</h2><p>Use XLSX, JSON or simple CSV. Excel column headers may appear in any order. Names must begin with Synthetic and IDs must begin SYN-. A dry run does not persist anything. No balance or ledger imports.</p><div className="enterprise-actions"><label>CSV/JSON/Excel file<input type="file" accept=".csv,.json,.xlsx" onChange={async e=>{const f=e.target.files[0];if(f?.size>2000000){setError("File exceeds 2 MB");return;}if(f){setPreview(null);setError("");setBusy(true);try{if(f.name.toLowerCase().endsWith(".xlsx")){const form=new FormData();form.append("file",f);setImportText(JSON.stringify(await request("/imports/excel","POST",form)));}else setImportText(await f.text());}catch(err){setError(err.message);}finally{setBusy(false);}}}}/></label><label>Record count<input type="number" min="1" max="10000" value={syntheticCount} onChange={e=>setSyntheticCount(Number(e.target.value))}/></label><button disabled={syntheticCount<1||syntheticCount>10000||!Number.isInteger(syntheticCount)} onClick={()=>{setImportText("externalId,name,status\n"+Array.from({length:syntheticCount},(_,i)=>"SYN-"+String(i+1).padStart(4,"0")+",Synthetic Customer "+(i+1)+","+(i%3===0?"ACTIVE":"PENDING_KYC")).join("\n"));setPreview(null);}}>Generate synthetic records</button></div><textarea aria-label="Import data" rows={8} value={importText} onChange={e=>{setImportText(e.target.value);setPreview(null);}}/><div className="enterprise-actions"><button disabled={busy||!importText} onClick={()=>sendImport(false)}>Validate dry run</button><button className="primary-action-button" disabled={busy||!preview||preview.errors.length>0||preview.committed} onClick={()=>{if(window.confirm("Commit validated synthetic records?"))sendImport(true);}}>Commit import</button></div>{preview&&<><p role="status">{preview.valid} valid / {preview.total} records · {preview.committed?"Committed":"Preview"}</p><button disabled={!preview.errors.length} onClick={()=>downloadCsv("import-errors.csv",preview.errors.map(error=>({error})))}>Download all validation errors</button><ul>{preview.errors.slice(0,20).map((x,i)=><li key={i}>{x}</li>)}</ul></>}<DataTable rows={data} columns={["id","status","total","valid_count","created_at","errors"]} actions={r=>r.status==="COMPLETED"&&<button disabled={busy} onClick={()=>{if(window.confirm("Undo this unused synthetic import? Imports with linked transfer history cannot be rolled back."))action("/imports/"+r.id+"/rollback","POST");}}>Roll back unused import</button>}/></section>}
        {tab==="employees"&&<section className="enterprise-panel"><h2>Create institution employee</h2><p>New staff remain locked until a separate administrator approves their grant. Use a unique username and a private password of at least 16 characters; never share credentials publicly.</p><Fields specs={employeeFields} busy={busy} submit={v=>action("/employees","POST",v)}/><DataTable rows={data} columns={["id","username","role","status"]} actions={r=><button onClick={()=>setSelected(r)}>Request role/status change</button>}/>{selected&&<><h3>Change access for {selected.username}</h3><Fields key={selected.id} specs={[["role","select",selected.role],["employeeStatus","select",selected.status]]} button="Request checker approval" submit={v=>action("/employees/"+selected.id+"/change","POST",{role:v.role,status:v.employeeStatus})} busy={busy}/></>}</section>}
        {tab==="branding"&&<section className="enterprise-panel"><h2>Institution branding</h2><p>Changes are logged in the audit trail. Sign in again to see the updated workspace branding.</p><Fields specs={[["name","text",data.name],["color","color",data.color],["email","email",data.email],["address","text",data.address]]} busy={busy} submit={v=>action("/branding","PATCH",v)}/></section>}
        {tab==="audit"&&<section className="enterprise-panel"><div className="enterprise-actions"><h2>Append-only enterprise audit</h2><button disabled={!data.length} onClick={()=>downloadCsv("enterprise-audit.csv",data)}>Export audit CSV</button></div><DataTable rows={data} columns={["id","actor","actor_role","event","target","occurred_at","correlation","event_hash"]}/></section>}
        {tab==="feedback"&&<section className="enterprise-panel"><h2>Feedback and issue resolution</h2><Fields specs={[["category","text"],["details","textarea"]]} busy={busy} submit={v=>action("/feedback","POST",v)}/><DataTable rows={data} columns={["category","details","status","created_at"]} actions={r=>r.status==="OPEN"&&<button disabled={busy} onClick={()=>action("/feedback/"+r.id,"PATCH")}>Resolve</button>}/></section>}
        {tab==="health"&&<section className="enterprise-panel"><h2>Service health</h2><dl>{Object.entries(data).map(([k,v])=><div key={k}><dt>{label(k)}</dt><dd>{show(v)}</dd></div>)}</dl><button onClick={()=>load()}>Refresh health</button></section>}
      </>}
      {result&&<section className="enterprise-panel" aria-live="polite"><h2>Operation result</h2>{result.answer?<><p>{result.answer}</p>{result.sources?.map((s,i)=><article className="enterprise-source" key={i}><strong>{s.title} · v{s.version} · page {s.page}</strong><p>{s.passage}</p></article>)}</>:<pre>{JSON.stringify(result,null,2)}</pre>}</section>}
    </section>
    {!platform&&<FloatingPolicyAssistant request={request}/>}
  </main>;
}
