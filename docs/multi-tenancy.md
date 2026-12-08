# Tenant boundaries
Existing SMARTBANK records are preserved under the default institution by V2. COOP, REGIONAL and DIGITAL are isolated institutions. Authenticated users resolve their institution from membership in the database; registration selects an active institution and binds the selection to its email OTP. Hibernate @TenantId scopes 15 banking entities, while enterprise JDBC queries explicitly include tenant. The request session opens after JWT membership validation; scheduled jobs select tenant before opening transactions, and asynchronous fraud mail receives an explicit tenant.
Integration-tested boundaries: registration, KYC file access, primary-key customer/account lookup and officer review. The synthetic import records remain separate from authenticated customer data. Institution branding is still partial. Production migration has not run.
```mermaid
flowchart TD
 A[Verified JWT] --> B[Load user and membership]
 B --> C{Platform role?}
 C -- yes --> D[Organization administration only]
 C -- no --> E[Check organization active]
 E --> F[Scoped enterprise queries]
 E --> G{Authorized banking role?}
 G -- yes --> H[Tenant-scoped banking APIs]
 G -- no --> I[403]
```
