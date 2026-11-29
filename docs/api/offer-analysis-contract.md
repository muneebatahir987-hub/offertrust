# Offer Letter Analysis Contract

Defines what spec §4A leaves open: how `OfferAnalysisService` calls **Adaption AI** (and Gemini), what it expects back, and how the stored `fraudScore` / `fraudSignals` / `extractedJson` are computed. See also [ADR-0003](../adr/0003-adaption-ai-primary-analysis-provider.md).

## 1. Pipeline order

Runs for every **Candidate** upload (`POST /api/offers/upload`). Recruiter-issued Offers skip it, because their data is already structured.

| Step | Provider | Enabled when | Failure behaviour |
|---|---|---|---|
| 0 | PDFBox text extraction | always (PDFs; `""` for images and scanned PDFs) | n/a |
| 1 | **Adaption AI** (`adaption-ai`) | `ADAPTION_AI_API_KEY` **or** `ADAPTION_AI_URL` is set | falls through to step 2 |
| 2 | Gemini (`gemini`) | `GEMINI_API_KEY` is set | falls through to step 3 |
| 3 | Heuristics (`heuristic`) | always | never fails |

The heuristic pass **always runs**, even when an AI provider succeeds:
- Any field the AI left `null` is filled from the regex extraction.
- Its text signals (fee requests, webmail addresses) always count toward the score.

A provider "fails" on: network error, timeout, non-2xx status, or a reply that contains no parseable JSON object.

## 2. Configuration

| Variable | Default | Notes |
|---|---|---|
| `ADAPTION_AI_URL` | *(empty → `https://api.prod.adaptionlabs.ai/api/v1`)* | Base URL; `/chat/completions` is appended. Setting it alone (no key) enables Adaption AI for self-hosted or proxy endpoints. |
| `ADAPTION_AI_API_KEY` | *(empty)* | Sent as `Authorization: Bearer <key>`. `ADAPTION_API_KEY` (the Adaption SDK's own name) is also accepted. |
| `ADAPTION_AI_MODEL` | `qwen3.8-27b` | Must accept text + image input so PNG/JPEG letters work. Other vision-capable Adaption models: `gemma-4-31b-it`, `glm-5.3-flash`, `qwen3.5-397b`. |
| `ADAPTION_AI_TIMEOUT_SECONDS` | `30` | Per request. |
| `GEMINI_API_KEY` | *(empty)* | Fallback provider. |
| `GEMINI_MODEL` | `gemini-flash-latest` | Alias that always points to the current Flash model. |

`GET /api/health` returns `analysisProviders`, the enabled chain, e.g. `["adaption-ai","heuristic"]`.

## 3. Adaption AI request

`POST {ADAPTION_AI_URL}/chat/completions` uses the OpenAI-compatible Chat Completions format.

```http
Authorization: Bearer pt_live_...
Content-Type: application/json
```
```json
{
  "model": "qwen3.8-27b",
  "temperature": 0,
  "max_tokens": 4000,
  "reasoning_effort": "low",
  "response_format": { "type": "json_object" },
  "messages": [
    { "role": "system", "content": "<extraction + fraud-forensics instructions, see AiPrompt.SYSTEM>" },
    { "role": "user", "content": [
      { "type": "text", "text": "Analyze this Offer Letter (file: offer.pdf).\n\nExtracted text:\n\"\"\"...\"\"\"" }
      /* plus ONE of the parts below, depending on the file */
    ]}
  ]
}
```

| File kind | Extra content part |
|---|---|
| PDF with a text layer | none (the text above is sent; cheapest, works with every model) |
| PNG / JPEG | `{ "type": "image_url", "image_url": { "url": "data:image/png;base64,..." } }` |
| Scanned PDF (no text layer) | `{ "type": "file", "file": { "filename": "x.pdf", "file_data": "data:application/pdf;base64,..." } }` |

`reasoning_effort: "low"` and the 4000-token budget matter: the default model is a *reasoning* model whose hidden thinking tokens count against `max_tokens`. With a small budget it can finish thinking but return **empty content**, which is treated as a failure.

If the endpoint answers **HTTP 400** (for example, the model does not support JSON mode), the request is retried **once** without `response_format` and `reasoning_effort`.

## 4. Expected model output

The service reads `choices[0].message.content`, which must contain one JSON object. Code fences and surrounding prose are tolerated: the parser takes the text from the first `{` to the last `}`.

```json
{
  "company":  "Acme Corp",
  "role":     "Software Engineer",
  "currency": "INR",
  "ctc":      1800000,
  "fixed":    1500000,
  "variable": 300000,
  "riskScore": 35,
  "signals":  ["Signature block appears pasted", "Joining date precedes issue date"]
}
```

- Every field is optional, and `null` means "not found".
- Numbers may arrive as strings (`"12,00,000"`); non-digits are stripped.
- `riskScore` is clamped to 0–100. At most 10 signals are kept, each truncated to 300 characters.
- Gemini uses the same output shape: `generateContent` with `responseMimeType: application/json` and the file sent as `inline_data`.

## 5. Fraud score (persisted `fraudScore`, 0–100)

The score is deterministic rule points plus 40 % of the AI provider's `riskScore`, capped at 100.

| Rule | Points | Signal text (persisted in `fraudSignals`) |
|---|---|---|
| Identical SHA-256 already registered | **+60** | `Identical file (same SHA-256) is already registered as offer OT-…` |
| Same Candidate + Organization + role already `VERIFIED`/`PENDING_VERIFICATION` (only if no hash duplicate) | +30 | `Candidate already has a verified or pending offer …` |
| `fixed + variable` differs from `ctc` by more than 1 % | **+25** | `Fixed (…) + variable (…) does not match CTC (…)` |
| Organization unverified, blacklisted or missing | **+15** | `Issuing organization is not verified on OfferTrust` |
| Extracted company name ≠ selected Organization | +15 | `Letter names 'X' but was submitted for 'Y'` |
| Letter asks for a fee or deposit (heuristic text match) | +20 | `Letter asks the candidate to pay a fee or deposit` |
| Free webmail issuer address in letter text | +10 | `Letter uses a free webmail address for the issuer` |
| AI `riskScore` | `round(riskScore × 0.4)` | `[Adaption AI] risk score N/100` plus each AI signal prefixed `[Adaption AI] ` (or `[Gemini] `) |

`duplicateOfOfferId` is set to the hash duplicate's Offer, or else the tuple duplicate's Offer.

## 6. Persisted `extractedJson`

```json
{ "provider": "adaption-ai", "model": "qwen3.8-27b", "company": "...", "role": "...",
  "currency": "INR", "ctc": 1800000, "fixed": 1500000, "variable": 300000 }
```
`provider` is one of `adaption-ai`, `gemini`, `heuristic`, or `issued` (for Recruiter-issued letters).

The fraud score supports the decision; it does not make it. Every uploaded letter stays `PENDING_VERIFICATION` until a Recruiter of the matching Organization, or a Coordinator, verifies or rejects it.
