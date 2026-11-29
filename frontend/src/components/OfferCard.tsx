import { useState, type ReactNode } from 'react';
import { AlertTriangle, Building2, ChevronDown, ChevronUp, Copy, FileText, Sparkles } from 'lucide-react';
import type { Offer } from '../lib/types';
import { api } from '../lib/api';
import { bytes, date, dateTime, money } from '../lib/format';
import { CandidateStatusPill, FraudMeter, Pill, VerificationBadge } from './ui';

const providerLabel: Record<string, string> = {
  'adaption-ai': 'Adaption AI',
  gemini: 'Gemini',
  heuristic: 'PDFBox + heuristics',
  issued: 'Issued by Recruiter',
};

export function OfferCard({ offer, actions, showCandidate, defaultOpen }: {
  offer: Offer; actions?: ReactNode; showCandidate?: boolean; defaultOpen?: boolean;
}) {
  const [open, setOpen] = useState(!!defaultOpen);
  const l = offer.letter;
  const ex = l?.extracted;

  return (
    <div className="card">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <h3 className="text-base font-semibold">{offer.roleTitle}</h3>
            <VerificationBadge status={l?.verificationStatus} />
            <CandidateStatusPill status={offer.candidateStatus} />
            {offer.issuedDirectly ? <Pill tone="blue">Issued on OfferTrust</Pill> : <Pill>Candidate upload</Pill>}
          </div>
          <div className="mt-1 flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-slate-600">
            <span className="flex items-center gap-1"><Building2 className="h-4 w-4" />{offer.organizationName}
              {!offer.organizationVerified && <Pill tone="amber">Unverified org</Pill>}
            </span>
            <button
              type="button"
              className="flex items-center gap-1 font-mono text-xs text-brand-700 hover:underline"
              onClick={() => navigator.clipboard?.writeText(offer.offerCode)}
              title="Copy Offer ID"
            >
              {offer.offerCode} <Copy className="h-3 w-3" />
            </button>
            {showCandidate && <span>{offer.candidateName} · {offer.candidateEmail}</span>}
          </div>
        </div>
        <div className="text-right">
          <div className="text-xl font-bold">{money(offer.ctcAmount, offer.currency)}</div>
          <div className="text-xs text-slate-500">
            Fixed {money(offer.fixedAmount, offer.currency)} · Variable {money(offer.variableAmount, offer.currency)}
          </div>
        </div>
      </div>

      {l && !offer.issuedDirectly && (
        <div className="mt-4 grid gap-3 md:grid-cols-2">
          <FraudMeter score={l.fraudScore} />
          {l.duplicateOfOfferCode && (
            <div className="flex items-center gap-2 rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-800">
              <AlertTriangle className="h-4 w-4" /> Possible duplicate of <span className="font-mono">{l.duplicateOfOfferCode}</span>
            </div>
          )}
        </div>
      )}

      {l?.rejectionReason && (
        <p className="mt-3 text-sm text-rose-700"><strong>Rejection reason:</strong> {l.rejectionReason}</p>
      )}

      <div className="mt-4 flex flex-wrap items-center gap-2">
        {actions}
        {l && (
          <button className="btn-secondary px-3 py-1.5" onClick={() => api.openLetter(l.id).catch((e) => alert(e.message))}>
            <FileText className="h-4 w-4" /> Open letter
          </button>
        )}
        <button className="btn-secondary px-3 py-1.5" onClick={() => setOpen(!open)}>
          {open ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />} Details
        </button>
      </div>

      {open && l && (
        <div className="mt-4 grid gap-4 border-t border-slate-100 pt-4 text-sm md:grid-cols-2">
          <div className="space-y-2">
            <div><span className="label">SHA-256</span><div className="mono">{l.sha256Hash}</div></div>
            <div className="flex gap-6">
              <div><span className="label">File</span>{l.fileName} · {bytes(l.fileSize)}</div>
              <div><span className="label">Uploaded</span>{dateTime(l.uploadedAt)}</div>
            </div>
            <div className="flex gap-6">
              <div><span className="label">Verified at</span>{dateTime(l.verifiedAt)}</div>
              <div><span className="label">Expires</span>{date(offer.expiresAt)}</div>
            </div>
          </div>
          <div className="space-y-2">
            {ex && (
              <div>
                <span className="label flex items-center gap-1"><Sparkles className="h-3 w-3" /> Extracted by {providerLabel[ex.provider] ?? ex.provider}{ex.model ? ` (${ex.model})` : ''}</span>
                <dl className="grid grid-cols-2 gap-x-4 gap-y-1 rounded-lg bg-slate-50 p-3 text-xs">
                  <dt className="text-slate-500">Company</dt><dd>{ex.company ?? '—'}</dd>
                  <dt className="text-slate-500">Role</dt><dd>{ex.role ?? '—'}</dd>
                  <dt className="text-slate-500">CTC</dt><dd>{money(ex.ctc ?? null, ex.currency ?? offer.currency)}</dd>
                  <dt className="text-slate-500">Fixed</dt><dd>{money(ex.fixed ?? null, ex.currency ?? offer.currency)}</dd>
                  <dt className="text-slate-500">Variable</dt><dd>{money(ex.variable ?? null, ex.currency ?? offer.currency)}</dd>
                </dl>
              </div>
            )}
            {l.fraudSignals.length > 0 && (
              <div>
                <span className="label">Fraud signals</span>
                <ul className="list-disc space-y-0.5 pl-5 text-xs text-slate-700">
                  {l.fraudSignals.map((s, i) => <li key={i}>{s}</li>)}
                </ul>
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
