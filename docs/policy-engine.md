# Policy engine
Versioned per-tenant records contain minimum/maximum transfer, daily limit, high amount, medium/high scores, hold interval, dual approval and AI flag. Validation requires positive decimal amounts and forbids weaker risk thresholds or shorter holds than the legacy baseline. Draft maker submits version; a different bank administrator approves/rejects. Activation retires previous active version transactionally; simulated and banking transfer decisions store policy_version and risk evidence. For safety every held simulated transfer requires a separate checker even when dual_approval is false. Hold duration is stored but not yet enforced by a timed simulation release. Banking transfers enforce the approved amount bounds, per-day total, risk thresholds and hold duration. The default institution retains the lower environment daily limit and initial officer workflow. Separate officers must approve KYC and support release when dual review is enabled; customer OTP and timed releases remain explicitly distinct authorized mechanisms. No silent retroactive policy changes.
```mermaid
flowchart LR
 D[Draft] --> P[Submitted]
 P --> A[Approved active]
 P --> R[Rejected]
 A --> H[Retired by newer version]
```
