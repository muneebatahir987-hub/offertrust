import { useState } from 'react';
import { Check, FileUp, Flag, GraduationCap, Handshake, Inbox, Loader2, PlusCircle, RotateCcw, Scale, Upload, X } from 'lucide-react';
import { api } from '../lib/api';
import { useAuth } from '../lib/auth';
import type { CandidateStatus, Offer } from '../lib/types';
import { dateTime, humanize } from '../lib/format';
import { OfferCard } from '../components/OfferCard';
import { FraudReportForm } from '../components/FraudReportForm';
import { PageHeader } from '../components/PageHeader';
import { useToast } from '../components/toast';
import { Alert, Empty, Pill, SectionTitle, Spinner, StatusPill, Tabs, useAction, useLoad } from '../components/ui';
import { AppealsPanel } from './shared/AppealsPanel';

const nextStatuses: Record<CandidateStatus, CandidateStatus[]> = {
  OFFERED: ['ACCEPTED', 'DECLINED', 'WITHDRAWN'],
  ACCEPTED: ['JOINED', 'WITHDRAWN'],
  DECLINED: [], WITHDRAWN: [], JOINED: [],
};

const NOT_LISTED = '__not_listed__';

function MyOffers({ onUpload }: { onUpload: () => void }) {
  const offers = useLoad(() => api.myOffers());
  const act = useAction();
  const toast = useToast();
  const update = async (o: Offer, s: CandidateStatus) => {
    const r = await act.run(() => api.updateStatus(o.id, s));
    if (r) {
      offers.setData((offers.data ?? []).map((x) => (x.id === r.id ? r : x)));
      toast('success', `Marked ${humanize(s)}`, `${o.roleTitle} at ${o.organizationName}. Recorded on the ledger.`);
    } else toast('error', 'Could not update status', act.lastError());
  };
  return (
    <div>
      <SectionTitle icon={<Inbox className="h-5 w-5" />} title="My Offers" subtitle="Track every Offer and keep its lifecycle status up to date."
        action={<button className="btn-primary" onClick={onUpload}><Upload className="h-4 w-4" /> Upload a letter</button>} />
      {offers.loading && <Spinner />}
      {offers.error && <Alert tone="error">{offers.error}</Alert>}
      {offers.data?.length === 0 && <Empty icon={<Inbox className="h-6 w-6" />}>No Offers yet. Upload an Offer Letter or ask your Recruiter to issue one on OfferTrust.</Empty>}
      <div className="space-y-4">
        {offers.data?.map((o) => (
          <OfferCard key={o.id} offer={o} actions={nextStatuses[o.candidateStatus].map((s) => (
            <button key={s} disabled={act.busy} onClick={() => update(o, s)}
              className={s === 'ACCEPTED' || s === 'JOINED' ? 'btn-success px-3 py-1.5' : 'btn-secondary px-3 py-1.5'}>
              Mark {humanize(s)}
            </button>
          ))} />
        ))}
      </div>
    </div>
  );
}

function UploadLetter({ onViewOffers }: { onViewOffers: () => void }) {
  const orgs = useLoad(() => api.organizations());
  const toast = useToast();
  const [file, setFile] = useState<File | null>(null);
  const [orgId, setOrgId] = useState('');
  const [newOrgName, setNewOrgName] = useState('');
  const [newOrgDomain, setNewOrgDomain] = useState('');
  const [roleTitle, setRoleTitle] = useState('');
  const [ctc, setCtc] = useState('');
  const [fixed, setFixed] = useState('');
  const [variable, setVariable] = useState('');
  const [expiresAt, setExpiresAt] = useState('');
  const [result, setResult] = useState<Offer | null>(null);
  const [errors, setErrors] = useState<{ file?: string; org?: string; name?: string; domain?: string }>({});
  const [dragging, setDragging] = useState(false);
  const act = useAction();
  const notListed = orgId === NOT_LISTED;

  const reset = () => {
    setFile(null); setOrgId(''); setNewOrgName(''); setNewOrgDomain(''); setRoleTitle('');
    setCtc(''); setFixed(''); setVariable(''); setExpiresAt(''); setErrors({});
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const errs: typeof errors = {};
    if (!file) errs.file = 'Choose the Offer Letter file to upload.';
    if (!orgId) errs.org = 'Select the Organization that issued this letter, or choose “My organization isn’t listed”.';
    if (notListed && !newOrgName.trim()) errs.name = 'Enter the organization name.';
    if (notListed && !newOrgDomain.trim()) errs.domain = 'Enter its website domain, e.g. company.com';
    setErrors(errs);
    if (Object.keys(errs).length) return;

    const r = await act.run(() => api.uploadOffer({
      ...(notListed ? { organizationName: newOrgName, organizationDomain: newOrgDomain } : { organizationId: orgId }),
      roleTitle, ctcAmount: ctc, fixedAmount: fixed, variableAmount: variable, expiresAt,
    }, file!));
    if (r) {
      setResult(r);
      reset();
      if (notListed) orgs.reload();
      const score = r.letter?.fraudScore ?? 0;
      toast(score >= 60 ? 'info' : 'success', 'Offer Letter uploaded ✓',
        `${r.offerCode} · fraud score ${score}/100 · awaiting verification by ${r.organizationName}.`);
    } else {
      toast('error', 'Upload failed', act.lastError());
    }
  };

  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <div className="card">
        <SectionTitle icon={<FileUp className="h-5 w-5" />} title="Upload an Offer Letter"
          subtitle="We fingerprint it (SHA-256), check for duplicates, let Adaption AI read it and score fraud risk. The issuing Organization then verifies it." />
        <form onSubmit={submit} className="space-y-4" noValidate>
          <div>
            <label
              onDragOver={(e) => { e.preventDefault(); setDragging(true); }}
              onDragLeave={() => setDragging(false)}
              onDrop={(e) => { e.preventDefault(); setDragging(false); const f = e.dataTransfer.files?.[0]; if (f) { setFile(f); setErrors({ ...errors, file: undefined }); } }}
              className={`flex cursor-pointer flex-col items-center gap-1 rounded-xl border-2 border-dashed p-6 text-center text-sm transition ${
                errors.file ? 'border-rose-400 bg-rose-50/50' : dragging ? 'border-brand-500 bg-brand-50' : file ? 'border-emerald-400 bg-emerald-50/50' : 'border-slate-300 hover:border-brand-500'
              }`}>
              {file ? <Check className="h-7 w-7 text-emerald-600" /> : <Upload className="h-7 w-7 text-brand-600" />}
              {file ? <span className="font-medium">{file.name}</span> : <span><strong>Drop a file here</strong> or click to browse</span>}
              <span className="text-xs text-slate-500">PDF, PNG or JPEG · max 10 MB</span>
              <input type="file" className="hidden" accept=".pdf,.png,.jpg,.jpeg"
                onChange={(e) => { setFile(e.target.files?.[0] ?? null); setErrors({ ...errors, file: undefined }); e.target.value = ''; }} />
            </label>
            {errors.file && <p className="mt-1 text-xs text-rose-600">{errors.file}</p>}
          </div>

          <div>
            <label className="label">Issuing Organization *</label>
            <select className={`input ${errors.org ? 'input-error' : ''}`} value={orgId}
              onChange={(e) => { setOrgId(e.target.value); setErrors({ ...errors, org: undefined }); }}>
              <option value="">Select…</option>
              {orgs.data?.map((o) => <option key={o.id} value={o.id}>{o.name}{o.verified ? ' ✓' : ' (unverified)'}</option>)}
              <option value={NOT_LISTED}>➕ My organization isn’t listed…</option>
            </select>
            {errors.org && <p className="mt-1 text-xs text-rose-600">{errors.org}</p>}
          </div>

          {notListed && (
            <div className="fade-up space-y-3 rounded-xl border border-amber-200 bg-amber-50/60 p-4">
              <div className="flex items-center gap-2 text-sm font-medium text-amber-900"><PlusCircle className="h-4 w-4" /> Add the issuing organization</div>
              <div className="grid gap-3 sm:grid-cols-2">
                <div>
                  <input className={`input ${errors.name ? 'input-error' : ''}`} placeholder="Organization name" value={newOrgName} onChange={(e) => setNewOrgName(e.target.value)} />
                  {errors.name && <p className="mt-1 text-xs text-rose-600">{errors.name}</p>}
                </div>
                <div>
                  <input className={`input ${errors.domain ? 'input-error' : ''}`} placeholder="Website domain, e.g. company.com" value={newOrgDomain} onChange={(e) => setNewOrgDomain(e.target.value)} />
                  {errors.domain && <p className="mt-1 text-xs text-rose-600">{errors.domain}</p>}
                </div>
              </div>
              <p className="text-xs text-amber-800">It will be added as <strong>unverified</strong> until a Coordinator confirms it, so the letter gets a higher risk score and a warning.</p>
            </div>
          )}

          <details className="rounded-xl border border-slate-200 p-3 text-sm">
            <summary className="cursor-pointer font-medium text-slate-700">Optional details <span className="font-normal text-slate-500">(leave blank to use the AI-extracted values)</span></summary>
            <div className="mt-3 space-y-3">
              <input className="input" placeholder="Role title" value={roleTitle} onChange={(e) => setRoleTitle(e.target.value)} />
              <div className="grid grid-cols-3 gap-2">
                <input className="input" type="number" min="0" placeholder="CTC" value={ctc} onChange={(e) => setCtc(e.target.value)} />
                <input className="input" type="number" min="0" placeholder="Fixed" value={fixed} onChange={(e) => setFixed(e.target.value)} />
                <input className="input" type="number" min="0" placeholder="Variable" value={variable} onChange={(e) => setVariable(e.target.value)} />
              </div>
              <div><label className="label">Offer expires on</label><input className="input" type="date" value={expiresAt} onChange={(e) => setExpiresAt(e.target.value)} /></div>
            </div>
          </details>

          {act.error && <Alert tone="error">{act.error}</Alert>}
          <button className="btn-primary w-full py-2.5" disabled={act.busy}>
            {act.busy ? <><Loader2 className="h-4 w-4 animate-spin" /> Analyzing with AI…</> : <><Upload className="h-4 w-4" /> Upload &amp; analyze</>}
          </button>
        </form>
      </div>
      <div>
        {act.busy && (
          <div className="card space-y-3">
            <Spinner label="Working on it…" />
            <ol className="space-y-1 text-sm text-slate-600">
              <li>1. Computing SHA-256 fingerprint</li>
              <li>2. Checking for duplicate letters</li>
              <li>3. Adaption AI is reading the letter</li>
              <li>4. Scoring fraud risk</li>
            </ol>
          </div>
        )}
        {result && !act.busy && (
          <div className="fade-up space-y-3">
            <div className="rounded-2xl border border-emerald-200 bg-gradient-to-br from-emerald-50 to-white p-5">
              <div className="flex items-center gap-2 text-lg font-semibold text-emerald-800"><Check className="h-5 w-5" /> Uploaded successfully</div>
              <p className="mt-1 text-sm text-emerald-900">
                Saved as <strong className="font-mono">{result.offerCode}</strong> and sent to <strong>{result.organizationName}</strong> for verification.
              </p>
              <div className="mt-3 flex flex-wrap gap-2">
                <button className="btn-success px-3 py-1.5" onClick={onViewOffers}><Inbox className="h-4 w-4" /> View in My Offers</button>
                <button className="btn-secondary px-3 py-1.5" onClick={() => setResult(null)}><RotateCcw className="h-4 w-4" /> Upload another</button>
              </div>
            </div>
            <OfferCard offer={result} defaultOpen />
          </div>
        )}
        {!result && !act.busy && (
          <Empty icon={<FileUp className="h-6 w-6" />}>The AI analysis (extracted fields, fraud score and duplicate check) will appear here after you upload.</Empty>
        )}
      </div>
    </div>
  );
}

function ConsentInbox() {
  const list = useLoad(() => api.consentRequests());
  const act = useAction();
  const toast = useToast();
  const respond = async (id: string, action: 'approve' | 'deny' | 'revoke') => {
    const r = await act.run(() => api.respondConsent(id, action));
    if (r) {
      list.setData((list.data ?? []).map((x) => (x.id === r.id ? r : x)));
      toast('success', `Consent ${action === 'approve' ? 'approved' : action === 'deny' ? 'denied' : 'revoked'}`,
        `${r.recruiterName} (${r.organizationName}) ${action === 'approve' ? 'can now see' : 'can no longer see'} your verified Offers.`);
    } else toast('error', 'Action failed', act.lastError());
  };
  return (
    <div>
      <SectionTitle icon={<Handshake className="h-5 w-5" />} title="Consent Requests"
        subtitle="Recruiters can only see your other verified Offers if you approve. You can revoke at any time." />
      {list.loading && <Spinner />}
      {list.data?.length === 0 && <Empty icon={<Handshake className="h-6 w-6" />}>No Consent Requests.</Empty>}
      <div className="space-y-3">
        {list.data?.map((c) => (
          <div key={c.id} className="card card-hover flex flex-wrap items-center gap-3">
            <div className="flex-1">
              <div className="font-medium">{c.recruiterName} <span className="text-sm text-slate-500">· {c.organizationName}</span></div>
              <div className="text-xs text-slate-500">{c.recruiterEmail} · requested {dateTime(c.requestedAt)}</div>
              <div className="mt-1">
                <Pill tone={c.scope === 'FULL_COMPENSATION' ? 'violet' : 'blue'}>
                  {c.scope === 'FULL_COMPENSATION' ? 'Full compensation (company, role, CTC breakdown)' : 'Existence only (yes/no + count)'}
                </Pill>
              </div>
            </div>
            <StatusPill status={c.status} />
            {c.status === 'PENDING' && (
              <>
                <button className="btn-success px-3 py-1.5" disabled={act.busy} onClick={() => respond(c.id, 'approve')}><Check className="h-4 w-4" /> Approve</button>
                <button className="btn-secondary px-3 py-1.5" disabled={act.busy} onClick={() => respond(c.id, 'deny')}><X className="h-4 w-4" /> Deny</button>
              </>
            )}
            {c.status === 'APPROVED' && (
              <button className="btn-danger px-3 py-1.5" disabled={act.busy} onClick={() => respond(c.id, 'revoke')}>Revoke</button>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}

export function MyFraudReports() {
  const list = useLoad(() => api.fraudReports());
  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <div className="card">
        <SectionTitle icon={<Flag className="h-5 w-5" />} title="File a Fraud Report" />
        <FraudReportForm onFiled={list.reload} />
      </div>
      <div>
        <SectionTitle title="My reports" />
        {list.data?.length === 0 && <Empty icon={<Flag className="h-6 w-6" />}>You haven’t filed any reports.</Empty>}
        <div className="space-y-2">
          {list.data?.map((r) => (
            <div key={r.id} className="card p-4">
              <div className="flex items-center justify-between gap-2">
                <div className="font-medium">{r.targetLabel ?? humanize(r.targetType)}</div>
                <StatusPill status={r.status} />
              </div>
              <div className="text-sm text-slate-600">{r.reason}</div>
              {r.decisionReason && <div className="mt-1 text-xs text-slate-500">Coordinator: {r.decisionReason}</div>}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

type Tab = 'offers' | 'upload' | 'consent' | 'fraud' | 'appeals';

export function CandidatePortal() {
  const { user } = useAuth();
  const [tab, setTab] = useState<Tab>('offers');
  const offers = useLoad(() => api.myOffers(), [tab]);
  const consents = useLoad(() => api.consentRequests(), [tab]);
  const verified = offers.data?.filter((o) => o.letter?.verificationStatus === 'VERIFIED').length ?? '–';
  const pending = offers.data?.filter((o) => o.letter?.verificationStatus === 'PENDING_VERIFICATION').length ?? '–';
  const consentPending = consents.data?.filter((c) => c.status === 'PENDING').length ?? '–';

  return (
    <div>
      <PageHeader icon={<GraduationCap className="h-7 w-7" />} eyebrow="Candidate Portal" title={`Welcome, ${user?.fullName.split(' ')[0]}`}
        subtitle="Upload and track your Offers, and decide who sees them."
        stats={[{ label: 'Verified', value: verified }, { label: 'Pending', value: pending }, { label: 'Consent asks', value: consentPending }]}>
        {user?.blacklisted && <Alert tone="error">Your account has an active Blacklist Entry. Uploads are blocked. You can submit an Appeal.</Alert>}
      </PageHeader>
      <Tabs value={tab} onChange={setTab} tabs={[
        { id: 'offers', label: 'My Offers', icon: <Inbox className="h-4 w-4" /> },
        { id: 'upload', label: 'Upload Offer Letter', icon: <Upload className="h-4 w-4" /> },
        { id: 'consent', label: 'Consent Requests', icon: <Handshake className="h-4 w-4" />, count: typeof consentPending === 'number' && consentPending > 0 ? consentPending : undefined },
        { id: 'fraud', label: 'Fraud Reports', icon: <Flag className="h-4 w-4" /> },
        { id: 'appeals', label: 'Blacklist & Appeals', icon: <Scale className="h-4 w-4" /> },
      ]} />
      {tab === 'offers' && <MyOffers onUpload={() => setTab('upload')} />}
      {tab === 'upload' && <UploadLetter onViewOffers={() => setTab('offers')} />}
      {tab === 'consent' && <ConsentInbox />}
      {tab === 'fraud' && <MyFraudReports />}
      {tab === 'appeals' && <AppealsPanel icon={<Scale className="h-5 w-5" />} />}
    </div>
  );
}
