# OfferTrust — Finalized Implementation Specification

> **For Claude Code / Implementing Agent:** Read [`CLAUDE.md`](../../CLAUDE.md), [`GLOSSARY.md`](../../GLOSSARY.md), and [`docs/adr/`](../../docs/adr/) before writing code. Use the exact canonical terms from `GLOSSARY.md` (`Candidate`, `Organization`, `Recruiter`, `Coordinator`, `Offer`, `Offer Letter`, `Consent Request`, `Audit Entry`, `Fraud Report`, `Blacklist Entry`, `Appeal`).

---

## 1. Hard Repository & Hackathon Constraints

1. **Single Branch Only**: The Git repository MUST have **only 1 branch (`main`)**. Never create feature branches, `gh-pages`, or `dev` branches.
2. **Maximum Repo Size < 10 MB**: The entire repository (tracked files + `.git`) MUST stay **strictly under 10 MB**.
   - Add a root `.gitignore` before the first commit excluding: `backend/target/`, `frontend/node_modules/`, `frontend/dist/`, `*.jar`, `*.war`, `*.class`, `data/`, `*.mv.db`, `.env`, `.env.*` (except `.env.example`), `.idea/`, `.vscode/`, `*.log`.
   - Do not commit large sample PDFs, images, or binary assets (generate tiny test PDFs programmatically in tests/seeder if needed).
3. **24/7 Cloud Availability**: Nothing may depend on the developer's laptop being on.
   - All state and uploaded **Offer Letter** files MUST be stored in **PostgreSQL** (`bytea`), never on local disk.
   - Backend MUST include a production `Dockerfile` (for Render / Railway / Fly.io) and read `DATABASE_URL` (or `SPRING_DATASOURCE_*`), `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, and optional `ADAPTION_AI_URL` / `ADAPTION_AI_API_KEY` / `ADAPTION_AI_MODEL` and `GEMINI_API_KEY` from environment variables (analysis contract: [`docs/api/offer-analysis-contract.md`](../../docs/api/offer-analysis-contract.md)).
   - Frontend MUST read `VITE_API_URL` from environment variables and include `vercel.json` (SPA fallback rewrite) for Vercel/Netlify deployment.

---

## 2. Tech Stack & Project Layout

```text
/
├── .gitignore
├── docker-compose.yml          # Local PostgreSQL 16 with persistent volume
├── CLAUDE.md
├── GLOSSARY.md
├── docs/
│   ├── adr/
│   └── agents/
├── .scratch/offertrust/spec.md
├── backend/                    # Spring Boot 3.x (Java 17, Maven)
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/offertrust/...
└── frontend/                   # React 18 + TypeScript + Vite + Tailwind CSS
    ├── package.json
    ├── vercel.json
    └── src/...
```

- **Backend**: Java 17, Spring Boot 3 (Web, Security, Data JPA, Validation), PostgreSQL driver, H2 (for tests + optional `local` profile), `jjwt` (JWT auth), Apache PDFBox (deterministic PDF text extraction fallback).
- **Frontend**: React 18, TypeScript, Vite, Tailwind CSS, React Router, Lucide React icons.

---

## 3. Domain Data Model (PostgreSQL / JPA)

Use canonical names from `GLOSSARY.md`:

1. **`User`**
   - `id` (UUID), `email` (unique), `passwordHash` (BCrypt), `fullName`, `role` (`CANDIDATE | RECRUITER | COORDINATOR`), `organizationId` (nullable FK for `RECRUITER`), `blacklisted` (boolean), `createdAt`.
2. **`Organization`**
   - `id` (UUID), `name`, `domain` (e.g. `acme.com`), `type` (`EMPLOYER | UNIVERSITY`), `verified` (boolean), `blacklisted` (boolean), `createdAt`.
3. **`Offer`**
   - `id` (UUID), `offerCode` (unique human-readable ID, e.g. `OT-2026-8F3A1C`), `candidateId` (FK `User`), `organizationId` (FK `Organization`), `issuedByRecruiterId` (nullable FK `User`), `roleTitle`, `ctcAmount` (BigDecimal), `fixedAmount` (BigDecimal), `variableAmount` (BigDecimal), `currency` (default `INR`), `candidateStatus` (`OFFERED | ACCEPTED | DECLINED | WITHDRAWN | JOINED`), `issuedAt`, `expiresAt`.
4. **`OfferLetter`**
   - `id` (UUID), `offerId` (FK `Offer`), `fileName`, `contentType`, `fileSize`, `fileData` (`bytea` / `@Lob`), `sha256Hash` (String, indexed), `verificationStatus` (`PENDING_VERIFICATION | VERIFIED | REJECTED | EXPIRED`), `extractedJson` (Text/JSON: OCR-extracted company, role, CTC, fixed, variable), `fraudScore` (int 0–100), `fraudSignals` (Text/JSON array of reasons), `duplicateOfOfferId` (nullable UUID), `verifiedByUserId` (nullable FK `User`), `verifiedAt`, `uploadedAt`.
5. **`ConsentRequest`**
   - `id` (UUID), `recruiterId` (FK `User`), `candidateId` (FK `User`), `scope` (`EXISTENCE_ONLY | FULL_COMPENSATION`), `status` (`PENDING | APPROVED | DENIED | REVOKED`), `requestedAt`, `respondedAt`.
6. **`AuditEntry`** (Tamper-evident hash-chain ledger)
   - `id` (UUID), `sequenceNumber` (long, unique), `eventType` (`OFFER_ISSUED | LETTER_UPLOADED | LETTER_VERIFIED | LETTER_REJECTED | STATUS_UPDATED | CONSENT_CHANGED | FRAUD_CONFIRMED | BLACKLIST_CREATED | APPEAL_RESOLVED`), `entityType`, `entityId`, `actorId`, `payloadHash` (SHA-256), `previousHash` (SHA-256, `"GENESIS"` for #1), `entryHash` (`SHA-256(sequenceNumber + eventType + entityId + actorId + payloadHash + timestamp + previousHash)`), `createdAt`.
7. **`FraudReport`**
   - `id` (UUID), `reporterId` (FK `User`), `targetType` (`OFFER | OFFER_LETTER | CANDIDATE | RECRUITER | ORGANIZATION`), `targetId` (UUID), `reason`, `evidenceText`, `status` (`OPEN | UNDER_REVIEW | CONFIRMED_FRAUD | DISMISSED`), `reviewedByCoordinatorId` (nullable FK `User`), `decisionReason`, `createdAt`, `reviewedAt`.
8. **`BlacklistEntry`**
   - `id` (UUID), `targetType` (`CANDIDATE | RECRUITER | ORGANIZATION`), `targetId` (UUID), `fraudReportId` (FK `FraudReport`), `reason`, `active` (boolean), `createdByCoordinatorId` (FK `User`), `createdAt`.
9. **`Appeal`**
   - `id` (UUID), `blacklistEntryId` (FK `BlacklistEntry`), `appellantId` (FK `User`), `explanation`, `status` (`PENDING | UPHELD | OVERTURNED`), `resolvedByCoordinatorId` (nullable FK `User`), `decisionReason`, `createdAt`, `resolvedAt`.

---

## 4. Core Business Rules & Workflows

### A. Offer Issuance & Verification
- **Direct Recruiter Issuance** (`POST /api/offers/issue`):
  - Blocked if the **Recruiter** or their **Organization** has an active `BlacklistEntry` or unverified Organization.
  - Creates `Offer` + `OfferLetter` (generated summary PDF or attached PDF), sets `verificationStatus = VERIFIED`, generates `offerCode`, computes `sha256Hash`, and appends an `AuditEntry`.
- **Candidate Upload** (`POST /api/offers/upload`):
  - Blocked if the **Candidate** has an active `BlacklistEntry`.
  - Computes `sha256Hash` of uploaded file.
  - **Duplicate Detection**: Flags `duplicateOfOfferId` if (a) any `OfferLetter` already has the same `sha256Hash`, OR (b) the same `(candidateId, organizationId, roleTitle)` already has a `VERIFIED` or `PENDING_VERIFICATION` offer.
  - **AI / OCR Extraction & Fraud Scoring** (`OfferAnalysisService` pluggable pipeline):
    1. If `ADAPTION_AI_URL` (+ optional `ADAPTION_AI_API_KEY`) is configured, call the Adaption AI endpoint for offer-letter extraction & fraud-signal classification.
    2. Else if `GEMINI_API_KEY` is configured, call Gemini API to extract `{company, role, ctc, fixed, variable}` and assess tampering/anomalies.
    3. Always support deterministic fallback using **Apache PDFBox** text extraction + regex parsing + heuristic fraud-signal scoring (e.g. duplicate hash +60, fixed+variable mismatch with CTC +25, missing/unverified org +15).
  - Starts in `PENDING_VERIFICATION` until a **Recruiter** from the matching **Organization** (or a **Coordinator**) verifies or rejects it.
- **Candidate Lifecycle Status** (`PATCH /api/offers/{id}/status`):
  - Only the owning **Candidate** can update `Offered -> Accepted | Declined | Withdrawn | Joined` (records `AuditEntry`).

### B. Consent-Based Compensation Sharing
- A **Recruiter** submits a `ConsentRequest` (`EXISTENCE_ONLY` or `FULL_COMPENSATION`) for a **Candidate** (by email/ID).
- The **Candidate** approves, denies, or later revokes any `ConsentRequest`.
- When a **Recruiter** queries `GET /api/consent/candidate-check?candidateEmail=...`:
  - Returns **only** what the active `APPROVED` `ConsentRequest` permits:
    - No active approval → `{ hasConsent: false }`.
    - `EXISTENCE_ONLY` → `{ hasConsent: true, holdsVerifiedOffer: true/false, verifiedOfferCount: N }` (no salary or company details).
    - `FULL_COMPENSATION` → verified offers with organization, role, CTC, fixed, variable, and status.

### C. Transparency Dashboard (Privacy-Preserving)
- `GET /api/transparency/stats`:
  - Aggregates **only `VERIFIED` offers**, grouped by `Organization` + `roleTitle`.
  - Returns `verifiedCount`, `minCtc`, `medianCtc`, `maxCtc`, `avgFixed`, `avgVariable`.
  - **Never** returns candidate names, emails, or raw `OfferLetter` bytes.

### D. Fraud Reporting, Blacklisting & Appeals
- Any authenticated user can file a `FraudReport`.
- Only a **Coordinator** can transition `FraudReport` to `UNDER_REVIEW`, `CONFIRMED_FRAUD`, or `DISMISSED` with a `decisionReason`.
- Only `CONFIRMED_FRAUD` can create a `BlacklistEntry` (sets `blacklisted = true` on target, blocks offer issuance/verification, logs `AuditEntry`).
- A blacklisted entity can submit an `Appeal`; a **Coordinator** resolves it (`UPHELD` or `OVERTURNED`, which deactivates the `BlacklistEntry` and restores `blacklisted = false`) with a mandatory `decisionReason`.

### E. Tamper-Evident Audit Ledger
- Every critical mutation appends an `AuditEntry` chained to the previous `entryHash`.
- Public endpoint `GET /api/ledger/verify` recomputes every `entryHash` from `#1` onward and returns `{ valid: boolean, totalEntries: N, latestHash: "..." }`.

---

## 5. Seeded Demo Data & Auth

- On startup, an idempotent `DataSeeder` (runs **only** when `users` table is empty) creates:
  - 1 **Coordinator** (`coordinator@offertrust.demo`)
  - 2 verified **Organizations** (`Acme Corp`, `Nimbus Labs`) + 1 unverified **Organization**
  - 2 **Recruiters** (`recruiter@acme.demo`, `recruiter@nimbus.demo`)
  - 2 **Candidates** (`alice@student.demo`, `bob@student.demo`)
  - Sample verified **Offers**, a `PENDING_VERIFICATION` uploaded **Offer Letter**, a `ConsentRequest`, a `FraudReport`, and chained `AuditEntry` records.
- Frontend `/login` page includes **1-click Demo Login** buttons for Coordinator, Recruiter (Acme), Recruiter (Nimbus), and Candidate (Alice).

---

## 6. Frontend Pages & UX

1. **Public Verification & Transparency (`/`, `/verify`, `/transparency`)**:
   - Instant **Offer ID Lookup** (`OT-2026-...`) showing verification status, issuing organization, hash proof, and live **Ledger Integrity** badge.
   - **Transparency Dashboard** with company/role compensation comparison cards & charts.
2. **Candidate Portal (`/candidate`)**:
   - Upload Offer Letter (shows AI/OCR extracted fields, fraud score, duplicate warning), track/update Offer statuses, manage incoming Consent Requests, file Fraud Reports.
3. **Recruiter / Organization Portal (`/recruiter`)**:
   - Issue official verified Offers, verify/reject Candidate-uploaded Offer Letters, request & view Candidate compensation (subject to consent), file Fraud Reports.
4. **Coordinator Portal (`/coordinator`)**:
   - Verify Organizations, review Fraud Reports, manage Blacklist Entries & Appeals, inspect the full Audit Ledger.

---

## 7. Verification Checklist (Must Pass Before Finishing)

- [ ] `cd backend && mvn test` passes (covering auth, offer verification, duplicate detection, consent enforcement, fraud/blacklist/appeal, and ledger hash-chain verification).
- [ ] `cd frontend && npm run build` passes with zero TypeScript errors.
- [ ] `git branch` has **only `main`**.
- [ ] Total repo size is **< 10 MB** (`git count-objects -vH` + working tree excluding gitignored build dirs).
- [ ] Root `README.md` documents local run (`docker-compose up -d` + `mvn spring-boot:run` + `npm run dev`) and 24/7 cloud deployment (Neon/Supabase Postgres + Render/Railway `Dockerfile` + Vercel).
