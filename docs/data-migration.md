# Data ingestion
Generate synthetic CSV: python scripts/generate_synthetic.py --count 1000 > customers.csv. Import portal accepts JSON arrays, simple CSV with header externalId,name,status, or a data-only XLSX workbook (sheet1.xml) with the same headers in any order, up to 2 MB and 10,000 records. Names begin Synthetic, IDs SYN-, status ACTIVE/PENDING_KYC. Dry run validates format, duplicates and existing IDs without database writes; commit repeats validation under tenant lock and inserts only if all valid. Persisted job includes counts and row errors on rejected commits. No account/ledger imports, no real identities. Excel checks actual ZIP structure, bounded decompression, rejects formulas, macros and external links, and disables external XML entities. The UI generates 1–10,000 synthetic customers and exports validation errors. Administrators can roll back completed unused imports; linked transfer history prevents rollback. Complex multi-dataset mapping and historical account/transaction/ledger ingestion remain outstanding.
```mermaid
flowchart TD
 F[CSV, JSON or XLSX] --> V[Validate rows and IDs]
 V --> P[Dry-run summary]
 P --> C[Explicit commit]
 C --> L[Lock and revalidate]
 L --> S[Atomic insert or rejection]
```
