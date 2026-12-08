# Architecture
SmartBank stays a modular Spring Boot monolith with React/Vite and MySQL. Legacy banking maintains the authoritative ledger; the enterprise workspace uses isolated synthetic records. No service is added to Railway.
```mermaid
flowchart TD
  UI[React portals] --> AUTH[JWT and role gate]
  AUTH --> LEG[Legacy banking]
  AUTH --> ENT[Enterprise services]
  LEG --> DB[(MySQL legacy ledger)]
  ENT --> DEMO[(MySQL tenant workspace)]
  ENT --> AI[Gemini general guidance]
  LEG --> MAIL[Existing email relay]
```
The default institution represents existing legacy records logically; no legacy tenant column migration was performed. Non-default employees cannot call legacy APIs. See multi-tenancy.md for the resulting boundary.
