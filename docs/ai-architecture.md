# AI architecture
Existing SmartBot uses Gemini with bounded connection/read timeouts. New knowledge retrieval uses active tenant/audience documents, lexical overlap, at most three source passages with page and version, and pattern-based redaction. No raw KYC, case notes, or internal policy documents are sent to Gemini. Copilot returns actual stored risk evidence separately and optionally asks the existing Gemini client for generic guidance using allowlisted status and priority. Model output is advisory. Approved public customer documents may opt into Gemini generation: only redacted public excerpts and matching vocabulary from those excerpts are submitted (not free-form customer text). Output must cite valid supplied passage indices; otherwise extractive fallback is used. The customer SmartBot uses this same scoped retrieval with local safety guidance when no source matches. Provider accuracy and actual live availability remain unverified.
```mermaid
flowchart TD
 Q[Question] --> S[Authorized tenant audience]
 S --> R[Rank active passages]
 R --> C[Redact and cite]
 C --> E[Extractive fallback]
 C --> H[Consented public Gemini answer]
 K[Case review] --> F[Stored risk evidence]
 K --> G[Generic Gemini guidance or fallback]
```
