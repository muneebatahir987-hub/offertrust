# OfferTrust REST API

Base URL: `VITE_API_URL` (default `http://localhost:8080`).

**Auth:** `Authorization: Bearer <JWT>` from `/api/auth/login` or `/api/auth/register`. Tokens last 24 hours (`JWT_TTL_HOURS`).

**Errors:** every error has the shape `{ "status": 403, "error": "Forbidden", "message": "Recruiter is blacklisted", "timestamp": "…" }`.

**Status codes:**
- 400: validation error
- 401: missing or invalid token
- 403: wrong role, not the owner, blacklisted, or unverified Organization
- 404: not found
- 409: illegal state transition or duplicate
- 413: file larger than 10 MB

## Public (no token)

| Method & path | Purpose |
|---|---|
| `GET /api/health` | `{status, analysisProviders[]}` |
| `GET /api/verify/{offerCode}` | Offer ID lookup → `PublicVerification` (organization, role, verification status, SHA-256 hash proof, audit trail). **Never** returns salary or candidate identity. `{found:false, message}` when unknown. |
| `POST /api/verify/file` (multipart `file`) | Hashes the file and matches it against registered Offer Letters. Nothing is stored. |
| `GET /api/transparency/stats` | `{totalVerifiedOffers, organizationCount, stats:[{organizationId, organizationName, roleTitle, currency, verifiedCount, minCtc, medianCtc, maxCtc, avgFixed, avgVariable}]}`. VERIFIED Offers only. |
| `GET /api/ledger/verify` | `{valid, totalEntries, latestHash, firstInvalidSequence?, message}` |
| `GET /api/organizations` | List of Organizations: `{id, name, domain, type, verified, blacklisted, createdAt}` |
| `POST /api/auth/register` | `{email, password(≥8), fullName, role: CANDIDATE|RECRUITER, organizationId? \| organizationName+organizationDomain}` → `201 {token, user}`. A Recruiter's email domain must match the Organization domain. A new Organization starts unverified. |
| `POST /api/auth/login` | `{email, password, role?}` → `{token, user}`. When `role` is sent and differs from the account’s role → 403 "This account is registered as a …". |

## Any authenticated user

| Method & path | Purpose |
|---|---|
| `GET /api/auth/me` | `UserView` |
| `POST /api/fraud-reports` | `{targetType: OFFER|OFFER_LETTER|CANDIDATE|RECRUITER|ORGANIZATION, targetId? \| targetReference?, reason, evidenceText?}`. `targetReference` may be an Offer code, an email or an Organization domain. |
| `GET /api/fraud-reports` | Coordinators get all reports; everyone else gets the reports they filed |
| `GET /api/blacklist` | Coordinators get all entries; everyone else gets entries targeting themselves or their Organization |
| `POST /api/appeals` | `{blacklistEntryId, explanation}`. Only the blacklisted entity (or, for an Organization, a member Recruiter) may appeal; one PENDING Appeal per entry. |
| `GET /api/appeals` | Coordinators get all Appeals; everyone else gets their own |
| `GET /api/offers/letters/{letterId}/file` | Raw Offer Letter bytes. Allowed for the owning Candidate, Recruiters of the Organization, and Coordinators. |

## Candidate

| Method & path | Purpose |
|---|---|
| `POST /api/offers/upload` (multipart) | `file` (PDF/PNG/JPEG ≤10 MB) plus form fields: `organizationId`, **or**, if the Organization isn’t listed, `organizationName` + `organizationDomain` (found by domain or created **unverified**), and optionally `roleTitle`, `ctcAmount`, `fixedAmount`, `variableAmount`, `currency`, `expiresAt` (YYYY-MM-DD). Blank fields are taken from the AI extraction. → `201 OfferView` with `letter.{extracted, fraudScore, fraudSignals, duplicateOfOfferId, duplicateOfOfferCode}`. |
| `GET /api/offers/mine` | My Offers |
| `PATCH /api/offers/{offerId}/status` | `{status}`. Allowed: `OFFERED→ACCEPTED|DECLINED|WITHDRAWN|JOINED` and `ACCEPTED→JOINED|WITHDRAWN`. Owner only. |
| `GET /api/consent/requests` | Incoming Consent Requests |
| `POST /api/consent/requests/{id}/approve` · `/deny` · `/revoke` | `PENDING→APPROVED|DENIED`; `APPROVED|PENDING→REVOKED` |

## Recruiter

| Method & path | Purpose |
|---|---|
| `POST /api/offers/issue` | JSON or multipart: `{candidateEmail, roleTitle, ctcAmount, fixedAmount, variableAmount, currency?, expiresAt?}` plus optional `letterBody` (the edited draft, printed under the summary) or optional multipart `file` (used as-is). Without either, a summary-only PDF is generated. `fixed + variable` must equal `ctc` (±1 %). → `201`, already VERIFIED. Blocked if the Recruiter, the Organization or the Candidate is blacklisted, or the Organization is unverified. |
| `POST /api/offers/draft-letter` | `{candidateEmail, roleTitle, ctcAmount, fixedAmount, variableAmount, currency?, joiningDate?, expiresAt?, location?, notes?}` → `{provider: adaption-ai|gemini|template, model, text}`. Drafts a letter body for review. Nothing is saved. |
| `GET /api/offers/organization` | All Offers for my Organization |
| `GET /api/offers/pending` | Letters PENDING_VERIFICATION for my Organization (Coordinators see all) |
| `POST /api/offers/letters/{letterId}/verify` | Verify. Recruiter of the matching Organization or a Coordinator; same blacklist and verification rules as issuance. |
| `POST /api/offers/letters/{letterId}/reject` | `{reason}` |
| `POST /api/consent/requests` | `{candidateEmail, scope: EXISTENCE_ONLY|FULL_COMPENSATION}` |
| `GET /api/consent/requests` | My outgoing requests |
| `GET /api/consent/candidate-check?candidateEmail=` | `{hasConsent:false}` · `{hasConsent:true, scope:"EXISTENCE_ONLY", holdsVerifiedOffer, verifiedOfferCount}` · `{hasConsent:true, scope:"FULL_COMPENSATION", holdsVerifiedOffer, verifiedOfferCount, offers:[{offerCode, organizationName, roleTitle, ctcAmount, fixedAmount, variableAmount, currency, candidateStatus, verifiedAt}]}`. FULL takes precedence when both scopes are approved. Unknown emails return `{hasConsent:false}`, so the endpoint cannot be used to check whether an account exists. |

## Coordinator

| Method & path | Purpose |
|---|---|
| `POST /api/organizations` | `{name, domain, type}`. Created already verified. |
| `PATCH /api/organizations/{id}/verify` | `{verified: true|false}` |
| `PATCH /api/fraud-reports/{id}` | `{status: UNDER_REVIEW|CONFIRMED_FRAUD|DISMISSED, decisionReason}`. Allowed: `OPEN→UNDER_REVIEW`, and `OPEN|UNDER_REVIEW→CONFIRMED_FRAUD|DISMISSED`. Confirming fraud on an Offer or Offer Letter also sets the letter to REJECTED. |
| `POST /api/blacklist` | `{fraudReportId, reason, targetType?}`. The report must be CONFIRMED_FRAUD. `targetType` (CANDIDATE/RECRUITER/ORGANIZATION) chooses the party when the report targets an Offer or Offer Letter; it defaults to ORGANIZATION. |
| `POST /api/appeals/{id}/resolve` | `{status: UPHELD|OVERTURNED, decisionReason}` (reason mandatory). OVERTURNED deactivates the entry and clears `blacklisted`. |
| `GET /api/ledger/entries?limit=200` | Most recent Audit Entries, newest first |

## Audit ledger hash

```
entryHash = SHA-256( sequenceNumber | eventType | entityId | actorId-or-"SYSTEM" | payloadHash | createdAtEpochMillis | previousHash )
payloadHash = SHA-256( canonical JSON of the event payload, keys sorted )
previousHash of entry #1 = "GENESIS"
```
Events recorded on the ledger: `OFFER_ISSUED, LETTER_UPLOADED, LETTER_VERIFIED, LETTER_REJECTED, STATUS_UPDATED, CONSENT_CHANGED, FRAUD_CONFIRMED, BLACKLIST_CREATED, APPEAL_RESOLVED`.
