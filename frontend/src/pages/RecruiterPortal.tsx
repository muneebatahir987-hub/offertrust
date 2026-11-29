import { useState } from 'react';
import {
  Briefcase, CheckCircle2, ClipboardCheck, Eye, FilePlus2, Flag, Handshake, Layers, Loader2, Scale, Send, Sparkles, Wand2, XCircle,
} from 'lucide-react';
import { api } from '../lib/api';
import { useAuth } from '../lib/auth';
import type { CandidateCheck, ConsentScope, Offer } from '../lib/types';
import { dateTime, money } from '../lib/format';
import { OfferCard } from '../components/OfferCard';
import { PageHeader } from '../components/PageHeader';
import { useToast } from '../components/toast';
import { Alert, Empty, Feedback, Pill, SectionTitle, Spinner, StatusPill, Tabs, useAction, useLoad } from '../components/ui';
import { MyFraudReports } from './CandidatePortal';
import { AppealsPanel } from './shared/AppealsPanel';

const providerName: Record<string, string> = { 'adaption-ai': 'Adaption AI', gemini: 'Gemini', template: 'Standard template' };

function IssueOffer() {
  const toast = useToast();
  const [candidateEmail, setCandidateEmail] = useState('');
  const [roleTitle, setRoleTitle] = useState('');
  const [fixed, setFixed] = useState('');
  const [variable, setVariable] = useState('');
  const [currency, setCurrency] = useState('INR');
  const [expiresAt, setExpiresAt] = useState('');
  const [joiningDate, setJoiningDate] = useState('');
  const [location, setLocation] = useState('');
  const [notes, setNotes] = useState('');
  const [letterBody, setLetterBody] = useState('');
  const [draftedBy, setDraftedBy] = useState<string | null>(null);
  const [file, setFile] = useState<File | null>(null);
  const [issued, setIssued] = useState<Offer | null>(null);
  const act = useAction();
  const draft = useAction();
  const ctc = (Number(fixed) || 0) + (Number(variable) || 0);
  const canDraft = candidateEmail.trim() && roleTitle.trim() && fixed !== '' && variable !== '';

  const generate = async () => {
    const r = await draft.run(() => api.draftLetter({
      candidateEmail, roleTitle, ctcAmount: ctc, fixedAmount: Number(fixed) || 0, variableAmount: Number(variable) || 0,
      currency, joiningDate: joiningDate || undefined, expiresAt: expiresAt || undefined,
      location: location || undefined, notes: notes || undefined,
    }));
    if (r) {
      setLetterBody(r.text);
      setDraftedBy(r.provider);
      toast(r.provider === 'template' ? 'info' : 'success', `Draft ready: ${providerName[r.provider] ?? r.provider}`,
        r.provider === 'template' ? 'AI was unavailable, so a standard template was used. Review and edit before issuing.' : 'Review and edit the letter before issuing.');
    } else toast('error', 'Could not draft the letter', draft.lastError());
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const r = await act.run(() => api.issueOffer({
      candidateEmail, roleTitle, ctcAmount: ctc, fixedAmount: Number(fixed) || 0, variableAmount: Number(variable) || 0,
      currency, expiresAt: expiresAt || undefined, letterBody: file ? undefined : letterBody || undefined,
    }, file));
    if (r) {
      setIssued(r);
      toast('success', 'Offer issued & verified', `${r.offerCode} for ${r.candidateName}. Recorded on the ledger.`);
      setRoleTitle(''); setFixed(''); setVariable(''); setFile(null); setLetterBody(''); setDraftedBy(null); setNotes('');
    } else toast('error', 'Could not issue Offer', act.lastError());
  };

  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <div className="card">
        <SectionTitle icon={<FilePlus2 className="h-5 w-5" />} title="Issue an official Offer"
          subtitle="Issued Offers are immediately Verified, fingerprinted and recorded on the ledger." />
        <form onSubmit={submit} className="space-y-3">
          <div className="grid gap-3 sm:grid-cols-2">
            <div><label className="label">Candidate email *</label><input className="input" type="email" required value={candidateEmail} onChange={(e) => setCandidateEmail(e.target.value)} placeholder="alice@student.demo" /></div>
            <div><label className="label">Role title *</label><input className="input" required value={roleTitle} onChange={(e) => setRoleTitle(e.target.value)} placeholder="Software Engineer" /></div>
          </div>
          <div className="grid grid-cols-3 gap-2">
            <div><label className="label">Fixed *</label><input className="input" type="number" min="0" required value={fixed} onChange={(e) => setFixed(e.target.value)} /></div>
            <div><label className="label">Variable *</label><input className="input" type="number" min="0" required value={variable} onChange={(e) => setVariable(e.target.value)} /></div>
            <div><label className="label">Currency</label>
              <select className="input" value={currency} onChange={(e) => setCurrency(e.target.value)}>
                {['INR', 'USD', 'EUR', 'GBP'].map((c) => <option key={c}>{c}</option>)}
              </select>
            </div>
          </div>
          <div className="flex items-center justify-between rounded-lg bg-slate-50 px-3 py-2 text-sm">
            <span className="text-slate-500">CTC (fixed + variable)</span><strong>{money(ctc, currency)}</strong>
          </div>
          <div className="grid gap-3 sm:grid-cols-3">
            <div><label className="label">Joining date</label><input className="input" type="date" value={joiningDate} onChange={(e) => setJoiningDate(e.target.value)} /></div>
            <div><label className="label">Offer valid until</label><input className="input" type="date" value={expiresAt} onChange={(e) => setExpiresAt(e.target.value)} /></div>
            <div><label className="label">Location</label><input className="input" value={location} onChange={(e) => setLocation(e.target.value)} placeholder="Bengaluru" /></div>
          </div>

          <div className="space-y-2 rounded-xl border border-violet-200 bg-gradient-to-br from-violet-50 to-fuchsia-50/40 p-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2 font-semibold text-violet-900"><Sparkles className="h-4 w-4" /> Offer Letter text</div>
              <button type="button" className="btn-ai px-3 py-1.5" disabled={!canDraft || draft.busy || !!file} onClick={generate}
                title={canDraft ? '' : 'Fill candidate, role, fixed and variable first'}>
                {draft.busy ? <Loader2 className="h-4 w-4 animate-spin" /> : <Wand2 className="h-4 w-4" />}
                {draft.busy ? 'Drafting…' : letterBody ? 'Regenerate with Adaption AI' : 'Draft with Adaption AI'}
              </button>
            </div>
            <input className="input" value={notes} onChange={(e) => setNotes(e.target.value)} disabled={!!file}
              placeholder="Optional notes for the AI, e.g. hybrid work, 6-month probation, mention onboarding buddy" />
            <textarea className="input min-h-[220px] font-serif text-[13px] leading-relaxed" value={letterBody} disabled={!!file}
              onChange={(e) => setLetterBody(e.target.value)}
              placeholder="Click “Draft with Adaption AI” to generate a professional letter, or write your own. Leave empty for a summary-only letter." />
            <div className="flex flex-wrap items-center gap-2 text-xs text-violet-900/80">
              {draftedBy && <Pill tone="violet">Drafted by {providerName[draftedBy] ?? draftedBy}</Pill>}
              <span>The PDF will contain the Offer ID, a compensation summary and this text.</span>
            </div>
          </div>

          <details className="rounded-xl border border-slate-200 p-3 text-sm">
            <summary className="cursor-pointer font-medium text-slate-700">Or attach your own Offer Letter file</summary>
            <input type="file" accept=".pdf,.png,.jpg,.jpeg" className="mt-2 text-sm" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            {file && <p className="mt-1 text-xs text-slate-500">The attached file is used instead of the generated letter.</p>}
          </details>

          <button className="btn-primary w-full py-2.5" disabled={act.busy}>
            {act.busy ? <Loader2 className="h-4 w-4 animate-spin" /> : <Send className="h-4 w-4" />} {act.busy ? 'Issuing…' : 'Issue verified Offer'}
          </button>
        </form>
      </div>
      <div>
        {issued ? (
          <div className="fade-up space-y-3">
            <div className="rounded-2xl border border-emerald-200 bg-gradient-to-br from-emerald-50 to-white p-5">
              <div className="flex items-center gap-2 text-lg font-semibold text-emerald-800"><CheckCircle2 className="h-5 w-5" /> Offer issued</div>
              <p className="mt-1 text-sm text-emerald-900">
                Share Offer ID <strong className="font-mono">{issued.offerCode}</strong> with {issued.candidateName}. Anyone can verify it on the Verify page.
              </p>
            </div>
            <OfferCard offer={issued} showCandidate defaultOpen />
          </div>
        ) : <Empty icon={<FilePlus2 className="h-6 w-6" />}>The issued Offer and its Offer ID will appear here. Use “Open letter” to see the generated PDF.</Empty>}
      </div>
    </div>
  );
}

function PendingVerification() {
  const list = useLoad(() => api.pendingOffers());
  const act = useAction();
  const toast = useToast();
  const [rejecting, setRejecting] = useState<string | null>(null);
  const [reason, setReason] = useState('');

  const verify = async (o: Offer) => {
    if (await act.run(() => api.verifyLetter(o.letter!.id))) {
      toast('success', 'Offer Letter verified', `${o.offerCode} for ${o.candidateName} is now Verified.`);
      list.reload();
    } else toast('error', 'Could not verify', act.lastError());
  };
  const reject = async (o: Offer) => {
    if (await act.run(() => api.rejectLetter(o.letter!.id, reason))) {
      toast('info', 'Offer Letter rejected', `${o.offerCode} marked Rejected.`);
      setRejecting(null);
      setReason('');
      list.reload();
    } else toast('error', 'Could not reject', act.lastError());
  };

  return (
    <div>
      <SectionTitle icon={<ClipboardCheck className="h-5 w-5" />} title="Pending verification"
        subtitle="Candidate-uploaded Offer Letters claiming to be from your Organization. Review the AI analysis, then verify or reject." />
      {list.loading && <Spinner />}
      {list.error && <Alert tone="error">{list.error}</Alert>}
      {list.data?.length === 0 && <Empty icon={<ClipboardCheck className="h-6 w-6" />}>Nothing waiting for verification. 🎉</Empty>}
      <div className="space-y-4">
        {list.data?.map((o) => (
          <OfferCard key={o.id} offer={o} showCandidate defaultOpen actions={
            rejecting === o.id ? (
              <div className="flex w-full flex-wrap gap-2">
                <input className="input flex-1" placeholder="Reason for rejection" value={reason} onChange={(e) => setReason(e.target.value)} />
                <button className="btn-danger px-3 py-1.5" disabled={act.busy || !reason.trim()} onClick={() => reject(o)}>Confirm reject</button>
                <button className="btn-secondary px-3 py-1.5" onClick={() => setRejecting(null)}>Cancel</button>
              </div>
            ) : (
              <>
                <button className="btn-success px-3 py-1.5" disabled={act.busy} onClick={() => verify(o)}><CheckCircle2 className="h-4 w-4" /> Verify</button>
                <button className="btn-danger px-3 py-1.5" disabled={act.busy} onClick={() => setRejecting(o.id)}><XCircle className="h-4 w-4" /> Reject</button>
              </>
            )
          } />
        ))}
      </div>
    </div>
  );
}

function OrganizationOffers() {
  const list = useLoad(() => api.organizationOffers());
  return (
    <div>
      <SectionTitle icon={<Layers className="h-5 w-5" />} title="All Offers for your Organization" />
      {list.loading && <Spinner />}
      {list.data?.length === 0 && <Empty icon={<Layers className="h-6 w-6" />}>No Offers yet.</Empty>}
      <div className="space-y-4">{list.data?.map((o) => <OfferCard key={o.id} offer={o} showCandidate />)}</div>
    </div>
  );
}

function CheckResult({ r }: { r: CandidateCheck }) {
  if (!r.hasConsent) return <Alert tone="warning">No active consent from this Candidate. Send a Consent Request first.</Alert>;
  if (r.scope === 'EXISTENCE_ONLY') {
    return (
      <Alert tone="info">
        Existence-only consent: Candidate <strong>{r.holdsVerifiedOffer ? 'holds' : 'does not hold'}</strong> verified Offers
        ({r.verifiedOfferCount}). Compensation details are not shared at this scope.
      </Alert>
    );
  }
  return (
    <div className="space-y-2">
      <Alert tone="success">Full-compensation consent: {r.verifiedOfferCount} verified Offer(s).</Alert>
      {r.offers?.map((o) => (
        <div key={o.offerCode} className="rounded-xl border border-slate-200 p-3 text-sm">
          <div className="flex items-center justify-between">
            <strong>{o.organizationName} · {o.roleTitle}</strong><StatusPill status={o.candidateStatus} />
          </div>
          <div className="mt-1 text-slate-600">
            CTC {money(o.ctcAmount, o.currency)} · fixed {money(o.fixedAmount, o.currency)} · variable {money(o.variableAmount, o.currency)}
          </div>
          <div className="font-mono text-xs text-slate-400">{o.offerCode}</div>
        </div>
      ))}
    </div>
  );
}

function ConsentPanel() {
  const list = useLoad(() => api.consentRequests());
  const toast = useToast();
  const [email, setEmail] = useState('');
  const [scope, setScope] = useState<ConsentScope>('EXISTENCE_ONLY');
  const [checkEmail, setCheckEmail] = useState('');
  const [check, setCheck] = useState<CandidateCheck | null>(null);
  const req = useAction();
  const chk = useAction();

  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <div className="space-y-6">
        <div className="card">
          <SectionTitle icon={<Handshake className="h-5 w-5" />} title="Request consent" subtitle="Ask a Candidate to share their verified Offers with you." />
          <form className="space-y-3" onSubmit={async (e) => {
            e.preventDefault();
            if (await req.run(() => api.requestConsent(email, scope))) {
              toast('success', 'Consent Request sent', `${email} will see it in their portal.`);
              list.reload();
            } else toast('error', 'Could not send request', req.lastError());
          }}>
            <input className="input" type="email" required placeholder="Candidate email" value={email} onChange={(e) => setEmail(e.target.value)} />
            <select className="input" value={scope} onChange={(e) => setScope(e.target.value as ConsentScope)}>
              <option value="EXISTENCE_ONLY">Existence only: do they hold verified Offers?</option>
              <option value="FULL_COMPENSATION">Full compensation: company, role & CTC breakdown</option>
            </select>
            <button className="btn-primary" disabled={req.busy}><Send className="h-4 w-4" /> Send request</button>
          </form>
        </div>
        <div className="card">
          <SectionTitle icon={<Eye className="h-5 w-5" />} title="View Candidate compensation" subtitle="Shows only what the Candidate approved." />
          <form className="flex gap-2" onSubmit={async (e) => {
            e.preventDefault();
            const r = await chk.run(() => api.candidateCheck(checkEmail));
            if (r) setCheck(r);
          }}>
            <input className="input" type="email" required placeholder="Candidate email" value={checkEmail} onChange={(e) => setCheckEmail(e.target.value)} />
            <button className="btn-secondary" disabled={chk.busy}>Check</button>
          </form>
          <div className="mt-3 space-y-2">
            <Feedback error={chk.error} />
            {check && <CheckResult r={check} />}
          </div>
        </div>
      </div>
      <div>
        <SectionTitle title="Sent Consent Requests" />
        {list.data?.length === 0 && <Empty icon={<Handshake className="h-6 w-6" />}>No requests sent yet.</Empty>}
        <div className="space-y-2">
          {list.data?.map((c) => (
            <div key={c.id} className="card flex items-center gap-3 p-4">
              <div className="flex-1">
                <div className="font-medium">{c.candidateName} <span className="text-xs text-slate-500">{c.candidateEmail}</span></div>
                <div className="text-xs text-slate-500">{dateTime(c.requestedAt)}</div>
              </div>
              <Pill tone={c.scope === 'FULL_COMPENSATION' ? 'violet' : 'blue'}>{c.scope === 'FULL_COMPENSATION' ? 'Full' : 'Existence'}</Pill>
              <StatusPill status={c.status} />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

type Tab = 'issue' | 'pending' | 'all' | 'consent' | 'fraud' | 'appeals';

export function RecruiterPortal() {
  const { user } = useAuth();
  const [tab, setTab] = useState<Tab>('pending');
  const pending = useLoad(() => api.pendingOffers(), [tab]);
  const all = useLoad(() => api.organizationOffers(), [tab]);
  const pendingCount = pending.data?.length;
  return (
    <div>
      <PageHeader icon={<Briefcase className="h-7 w-7" />} eyebrow="Recruiter Portal" title={user?.organizationName ?? 'Recruiter'}
        subtitle={<>{user?.fullName} · {user?.organizationVerified ? 'Verified Organization ✓' : 'Organization awaiting verification'}</>}
        stats={[{ label: 'To verify', value: pendingCount ?? '–' }, { label: 'Total offers', value: all.data?.length ?? '–' }]}>
        <div className="space-y-2">
          {!user?.organizationVerified && <Alert tone="warning">Your Organization is awaiting Coordinator verification. Issuing and verifying Offers is disabled until then.</Alert>}
          {user?.blacklisted && <Alert tone="error">Your account has an active Blacklist Entry. Issuing and verifying are blocked. You can submit an Appeal.</Alert>}
        </div>
      </PageHeader>
      <Tabs value={tab} onChange={setTab} tabs={[
        { id: 'pending', label: 'Pending verification', icon: <ClipboardCheck className="h-4 w-4" />, count: pendingCount || undefined },
        { id: 'issue', label: 'Issue Offer', icon: <FilePlus2 className="h-4 w-4" /> },
        { id: 'all', label: 'Organization Offers', icon: <Layers className="h-4 w-4" /> },
        { id: 'consent', label: 'Consent & compensation', icon: <Handshake className="h-4 w-4" /> },
        { id: 'fraud', label: 'Fraud Reports', icon: <Flag className="h-4 w-4" /> },
        { id: 'appeals', label: 'Blacklist & Appeals', icon: <Scale className="h-4 w-4" /> },
      ]} />
      {tab === 'issue' && <IssueOffer />}
      {tab === 'pending' && <PendingVerification />}
      {tab === 'all' && <OrganizationOffers />}
      {tab === 'consent' && <ConsentPanel />}
      {tab === 'fraud' && <MyFraudReports />}
      {tab === 'appeals' && <AppealsPanel icon={<Scale className="h-5 w-5" />} />}
    </div>
  );
}
