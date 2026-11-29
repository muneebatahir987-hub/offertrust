# OfferTrust

OfferTrust is a consent-based platform for verifying recruitment offers and reporting fraud.

## For judges: try it in 1 click

Open the deployed app, click **Sign in**, choose a role card, then click the **1-click demo** account.
All demo passwords are `Demo@1234`.

| Role | Email | Try this |
|---|---|---|
| **Coordinator** | `coordinator@offertrust.demo` | Fraud Reports → confirm fraud on *QuickHire Global* → Blacklist; Audit Ledger → Re-verify chain |
| **Recruiter (Acme)** | `recruiter@acme.demo` | Issue Offer → **✨ Draft with Adaption AI** → Issue → Open letter |
| **Recruiter (Nimbus)** | `recruiter@nimbus.demo` | Pending verification → review the AI fraud analysis → Verify |
| **Candidate** | `alice@student.demo` | Upload Offer Letter (try re-uploading a downloaded letter to see duplicate detection) → Consent Requests |

**Public, no login:** *Verify* any Offer ID (e.g. one issued above) and *Transparency* for privacy-preserving salary ranges.

**Where the AI is used ([Adaption AI](docs/adr/0003-adaption-ai-primary-analysis-provider.md)):**
1. **Offer Letter forensics:** extracts company, role and CTC breakdown, and flags tampering and fraud signals.
2. **Offer Letter drafting:** writes a professional letter for the Recruiter to edit.

If the AI is unavailable, uploads fall back to Gemini and then to deterministic PDFBox rules, so they never fail.

- **Recruiters** from verified **Organizations** issue **Offers** that anyone can check by Offer ID.
- **Candidates** upload **Offer Letters** received elsewhere. Each letter is hashed, checked for duplicates, and analyzed by AI (**Adaption AI**, then Gemini, then deterministic rules) for tampering, before the issuing Organization verifies it.
- **Recruiters** can see a Candidate's other offers only through an explicit, revocable **Consent Request**.
- **Coordinators** verify Organizations, review **Fraud Reports**, and manage **Blacklist Entries** and **Appeals**.
- Every critical decision is written to a tamper-evident SHA-256 hash-chained **audit ledger** ([ADR-0002](docs/adr/0002-hash-chain-ledger-instead-of-blockchain.md)).

| Layer | Stack |
|---|---|
| `backend/` | Spring Boot 3.3 · Java 17 · Maven · Spring Security (JWT) · JPA · PostgreSQL (H2 for tests/local) · Apache PDFBox |
| `frontend/` | React 18 · TypeScript · Vite · Tailwind CSS · React Router · Lucide |

Docs:
- [GLOSSARY.md](GLOSSARY.md): domain language
- [docs/adr/](docs/adr/): architecture decisions
- [docs/api/rest-api.md](docs/api/rest-api.md): REST API reference
- [docs/api/offer-analysis-contract.md](docs/api/offer-analysis-contract.md): AI/OCR pipeline and fraud scoring

---

## Run locally

Prerequisites: Java 17, Maven 3.9+, Node 18+, and Docker for PostgreSQL.

```bash
# 1. PostgreSQL 16 with a persistent volume
docker-compose up -d

# 2. Backend on http://localhost:8080 (seeds demo data on first start)
cd backend
mvn spring-boot:run

# 3. Frontend on http://localhost:5173
cd frontend
cp .env.example .env          # VITE_API_URL=http://localhost:8080
npm install
npm run dev
```

**No Docker?** Run the backend on a file-based H2 database instead: `mvn spring-boot:run -Dspring-boot.run.profiles=local`. Data goes to `backend/data/`, which is gitignored.

### Demo accounts

The `/login` page has 1-click buttons. The password for all demo accounts is `Demo@1234`.

| Role | Email |
|---|---|
| Coordinator | `coordinator@offertrust.demo` |
| Recruiter (Acme Corp) | `recruiter@acme.demo` |
| Recruiter (Nimbus Labs) | `recruiter@nimbus.demo` (has a pending uploaded letter to verify) |
| Candidate | `alice@student.demo`, `bob@student.demo` |

The seed data also includes:
- an unverified Organization, *QuickHire Global*, with an open Fraud Report against it
- a pending FULL_COMPENSATION Consent Request
- an approved EXISTENCE_ONLY Consent Request

Demo data seeds only when the `users` table is empty. Set `SEED_DEMO_DATA=false` to disable it.

### Enable Adaption AI

```bash
export ADAPTION_AI_API_KEY=pt_live_...        # from your Adaption account
export ADAPTION_AI_MODEL=qwen3.8-27b          # optional; must be vision-capable for PNG/JPEG letters
```

To confirm it is active, `GET /api/health` should list `"analysisProviders":["adaption-ai","heuristic"]`. If Adaption is unreachable, uploads still work: they fall back to Gemini (when `GEMINI_API_KEY` is set) and then to the deterministic PDFBox heuristics.

### Tests

```bash
cd backend && mvn test        # 31 tests
cd frontend && npm run build  # strict TypeScript + production bundle
```

The tests cover:
- auth and roles
- issuance, upload extraction, duplicate detection and scoring
- consent enforcement
- the full fraud → blacklist → appeal flow
- ledger chaining and tamper detection
- the Adaption AI request/response contract, against a local fake server

---

## Deploy for 24/7 availability

### Quickest: one service on Render (frontend + API on one URL)
1. Create a free **Neon** Postgres database and copy its connection string.
2. On Render, choose **New → Web Service**, select this repo, set **Runtime: Docker** (it uses the root `Dockerfile`) and **Plan: Free**. Alternatively, use **New → Blueprint** with `render.yaml`.
3. Set these environment variables:
   - `DATABASE_URL` (Neon)
   - `JWT_SECRET` (any long random string)
   - `ADAPTION_AI_API_KEY`
   - `GEMINI_API_KEY` (optional)
4. Deploy. The app and API are served at `https://<service>.onrender.com`, and the health check is `/api/health`.

### Alternative: separate frontend and backend

Every piece of state lives in PostgreSQL, including uploaded Offer Letter bytes (`bytea`). Nothing depends on a laptop staying on.

### 1. Database: Neon or Supabase (free tier)
Create a Postgres database and copy its connection string, e.g. `postgres://user:pass@host/db?sslmode=require`.

### 2. Backend: Render, Railway or Fly.io
Deploy `backend/` with its `Dockerfile`. Set these environment variables:

| Variable | Value |
|---|---|
| `DATABASE_URL` | the Neon/Supabase URL (`postgres://…` and `jdbc:postgresql://…` both work). Alternatively set `SPRING_DATASOURCE_URL` / `_USERNAME` / `_PASSWORD`. |
| `JWT_SECRET` | a long random string |
| `CORS_ALLOWED_ORIGINS` | your frontend origin, e.g. `https://offertrust.vercel.app` (comma-separate multiple; wildcards like `https://*.vercel.app` work) |
| `ADAPTION_AI_API_KEY` | your Adaption key (optional) |
| `GEMINI_API_KEY` | optional fallback |

`PORT` is read automatically. For the health check path, use `/api/health`.

### 3. Frontend: Vercel or Netlify
Import `frontend/` and set `VITE_API_URL=https://<your-backend-host>`.
- Build command: `npm run build`
- Output directory: `dist`

`vercel.json` (Vercel) and `public/_redirects` (Netlify) provide the SPA fallback.

---

## Repository rules (hackathon)
- Single branch: `main` only.
- Repository under 10 MB: build output, `node_modules`, jars, local DB files and `.env` files are gitignored. No binary fixtures are committed; tests generate tiny PDFs at runtime.
