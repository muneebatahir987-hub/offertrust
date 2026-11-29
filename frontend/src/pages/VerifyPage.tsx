import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { Building2, CheckCircle2, FileSearch, Fingerprint, Search, XCircle } from 'lucide-react';
import { api } from '../lib/api';
import type { PublicVerification } from '../lib/types';
import { date, dateTime, humanize, shortHash } from '../lib/format';
import { Alert, CandidateStatusPill, Pill, Spinner, VerificationBadge } from '../components/ui';
import { LedgerBadge } from '../components/LedgerBadge';

export function VerificationResult({ r }: { r: PublicVerification }) {
  if (!r.found) {
    return (
      <div className="card border-rose-200">
        <div className="flex items-center gap-2 font-semibold text-rose-700"><XCircle className="h-5 w-5" /> Not found</div>
        <p className="mt-1 text-sm text-slate-600">{r.message}</p>
        {r.sha256Hash && <p className="mt-2 text-xs text-slate-500">File SHA-256: <span className="mono">{r.sha256Hash}</span></p>}
        <p className="mt-3 text-sm text-slate-600">If someone sent you this offer, treat it with caution and consider filing a Fraud Report.</p>
      </div>
    );
  }
  return (
    <div className="card">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <div className="font-mono text-sm text-slate-500">{r.offerCode}</div>
          <h3 className="text-xl font-bold">{r.roleTitle}</h3>
          <div className="mt-1 flex items-center gap-2 text-slate-600">
            <Building2 className="h-4 w-4" /> {r.organizationName}
            {r.organizationVerified ? <Pill tone="green">Verified Organization</Pill> : <Pill tone="amber">Unverified Organization</Pill>}
          </div>
        </div>
        <VerificationBadge status={r.verificationStatus} large />
      </div>
      <div className="mt-4 grid gap-4 text-sm sm:grid-cols-4">
        <div><span className="label">Candidate status</span>{r.candidateStatus && <CandidateStatusPill status={r.candidateStatus} />}</div>
        <div><span className="label">Issued</span>{date(r.issuedAt)}</div>
        <div><span className="label">Verified</span>{dateTime(r.verifiedAt)}</div>
        <div><span className="label">Source</span>{r.issuedDirectly ? 'Issued by Recruiter on OfferTrust' : 'Uploaded by Candidate'}</div>
      </div>
      <div className="mt-4">
        <span className="label flex items-center gap-1"><Fingerprint className="h-3 w-3" /> Offer Letter SHA-256 (hash proof)</span>
        <div className="mono rounded-lg bg-slate-50 p-2">{r.sha256Hash ?? '—'}</div>
      </div>
      {r.auditTrail && r.auditTrail.length > 0 && (
        <div className="mt-4">
          <span className="label">Audit trail on the ledger</span>
          <ol className="space-y-1.5">
            {r.auditTrail.map((e) => (
              <li key={e.sequenceNumber} className="flex flex-wrap items-center gap-2 rounded-lg border border-slate-100 px-3 py-2 text-xs">
                <span className="font-mono font-semibold text-slate-500">#{e.sequenceNumber}</span>
                <Pill tone="blue">{humanize(e.eventType)}</Pill>
                <span className="text-slate-500">{dateTime(e.createdAt)}</span>
                <span className="ml-auto font-mono text-slate-400" title={e.entryHash}>{shortHash(e.entryHash, 8)}</span>
              </li>
            ))}
          </ol>
        </div>
      )}
      <div className="mt-4 flex items-center gap-2 text-xs text-slate-500">
        <CheckCircle2 className="h-4 w-4 text-emerald-600" /> Salary and candidate identity are never shown publicly.
      </div>
    </div>
  );
}

export function OfferLookup({ initial = '' }: { initial?: string }) {
  const [code, setCode] = useState(initial);
  const [result, setResult] = useState<PublicVerification | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const lookup = async (c: string) => {
    if (!c.trim()) return;
    setLoading(true);
    setError(null);
    try {
      setResult(await api.verifyOffer(c));
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (initial) lookup(initial);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [initial]);

  return (
    <div className="space-y-4">
      <form onSubmit={(e) => { e.preventDefault(); lookup(code); }} className="flex gap-2">
        <div className="relative flex-1">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input className="input pl-9 font-mono uppercase" value={code} onChange={(e) => setCode(e.target.value)}
            placeholder="OT-2026-8F3A1C" aria-label="Offer ID" />
        </div>
        <button className="btn-primary" disabled={loading}>Verify</button>
      </form>
      {loading && <Spinner label="Checking ledger…" />}
      {error && <Alert tone="error">{error}</Alert>}
      {result && !loading && <VerificationResult r={result} />}
    </div>
  );
}

function FileLookup() {
  const [result, setResult] = useState<PublicVerification | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const onFile = async (f: File | undefined) => {
    if (!f) return;
    setLoading(true);
    setError(null);
    try {
      setResult(await api.verifyFile(f));
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="space-y-4">
      <label className="flex cursor-pointer flex-col items-center gap-2 rounded-xl border-2 border-dashed border-slate-300 bg-white p-6 text-center text-sm text-slate-600 hover:border-brand-500">
        <FileSearch className="h-8 w-8 text-brand-600" />
        <span><strong>Drop or choose an Offer Letter</strong> (PDF, PNG, JPEG)</span>
        <span className="text-xs text-slate-500">We compute its SHA-256 and match it against the registry. The file is not stored.</span>
        <input type="file" className="hidden" accept=".pdf,.png,.jpg,.jpeg" onChange={(e) => onFile(e.target.files?.[0])} />
      </label>
      {loading && <Spinner label="Hashing & matching…" />}
      {error && <Alert tone="error">{error}</Alert>}
      {result && !loading && <VerificationResult r={result} />}
    </div>
  );
}

export function VerifyPage() {
  const [params] = useSearchParams();
  const [mode, setMode] = useState<'id' | 'file'>('id');
  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="text-2xl font-bold">Verify an Offer</h1>
          <p className="text-sm text-slate-500">Look up an Offer ID, or check whether a letter file matches a registered Offer Letter.</p>
        </div>
        <LedgerBadge />
      </div>
      <div className="flex gap-1 rounded-lg bg-slate-100 p-1 text-sm">
        <button className={`flex-1 rounded-md py-1.5 ${mode === 'id' ? 'bg-white shadow' : ''}`} onClick={() => setMode('id')}>By Offer ID</button>
        <button className={`flex-1 rounded-md py-1.5 ${mode === 'file' ? 'bg-white shadow' : ''}`} onClick={() => setMode('file')}>By letter file</button>
      </div>
      {mode === 'id' ? <OfferLookup initial={params.get('code') ?? ''} /> : <FileLookup />}
    </div>
  );
}
