import { useState } from 'react';
import { Ban, Building2, CheckCircle2, ClipboardCheck, Gavel, Link2, Plus, RefreshCw, Scale, ShieldAlert } from 'lucide-react';
import { PageHeader } from '../components/PageHeader';
import { LedgerBadge } from '../components/LedgerBadge';
import { api } from '../lib/api';
import type { BlacklistTargetType, FraudReport, FraudReportStatus, LedgerVerification } from '../lib/types';
import { dateTime, humanize, shortHash } from '../lib/format';
import { OfferCard } from '../components/OfferCard';
import { Alert, Empty, Feedback, Pill, SectionTitle, Spinner, StatusPill, Tabs, useAction, useLoad } from '../components/ui';

function Organizations() {
  const list = useLoad(() => api.organizations());
  const act = useAction();
  const [name, setName] = useState('');
  const [domain, setDomain] = useState('');
  const [type, setType] = useState<'EMPLOYER' | 'UNIVERSITY'>('EMPLOYER');

  const toggle = async (id: string, verified: boolean) => {
    if (await act.run(() => api.setOrganizationVerified(id, verified), verified ? 'Organization verified' : 'Verification revoked')) list.reload();
  };

  return (
    <div className="grid gap-6 lg:grid-cols-3">
      <div className="lg:col-span-2">
        <SectionTitle icon={<Building2 className="h-5 w-5" />} title="Organizations" subtitle="Only verified Organizations can issue or verify Offers." />
        <div className="mb-3"><Feedback error={act.error} success={act.success} /></div>
        {list.loading && <Spinner />}
        <div className="space-y-2">
          {list.data?.map((o) => (
            <div key={o.id} className="card flex flex-wrap items-center gap-3 p-4">
              <div className="flex-1">
                <div className="font-medium">{o.name}</div>
                <div className="text-xs text-slate-500">@{o.domain} · {humanize(o.type)} · since {dateTime(o.createdAt)}</div>
              </div>
              {o.blacklisted && <Pill tone="red">Blacklisted</Pill>}
              {o.verified ? <Pill tone="green">Verified</Pill> : <Pill tone="amber">Unverified</Pill>}
              {o.verified
                ? <button className="btn-secondary px-3 py-1.5" disabled={act.busy} onClick={() => toggle(o.id, false)}>Revoke</button>
                : <button className="btn-success px-3 py-1.5" disabled={act.busy} onClick={() => toggle(o.id, true)}><CheckCircle2 className="h-4 w-4" /> Verify</button>}
            </div>
          ))}
        </div>
      </div>
      <div className="card h-fit">
        <SectionTitle icon={<Plus className="h-5 w-5" />} title="Add verified Organization" />
        <form className="space-y-3" onSubmit={async (e) => {
          e.preventDefault();
          if (await act.run(() => api.createOrganization(name, domain, type), 'Organization added')) {
            setName(''); setDomain(''); list.reload();
          }
        }}>
          <input className="input" required placeholder="Name" value={name} onChange={(e) => setName(e.target.value)} />
          <input className="input" required placeholder="domain.com" value={domain} onChange={(e) => setDomain(e.target.value)} />
          <select className="input" value={type} onChange={(e) => setType(e.target.value as 'EMPLOYER' | 'UNIVERSITY')}>
            <option value="EMPLOYER">Employer</option>
            <option value="UNIVERSITY">University</option>
          </select>
          <button className="btn-primary w-full" disabled={act.busy}>Add</button>
        </form>
      </div>
    </div>
  );
}

function ReportCard({ r, onChange }: { r: FraudReport; onChange: () => void }) {
  const [decision, setDecision] = useState('');
  const [blReason, setBlReason] = useState('');
  const [blTarget, setBlTarget] = useState<BlacklistTargetType>('ORGANIZATION');
  const act = useAction();
  const offerTarget = r.targetType === 'OFFER' || r.targetType === 'OFFER_LETTER';

  const review = async (status: FraudReportStatus) => {
    if (await act.run(() => api.reviewFraudReport(r.id, status, decision), `Report marked ${humanize(status)}`)) onChange();
  };
  const blacklist = async () => {
    if (await act.run(() => api.createBlacklist(r.id, blReason, offerTarget ? blTarget : undefined), 'Blacklist Entry created')) onChange();
  };

  return (
    <div className="card">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <div className="flex items-center gap-2"><Pill>{humanize(r.targetType)}</Pill><span className="font-medium">{r.targetLabel}</span></div>
          <div className="mt-1 text-sm">{r.reason}</div>
          {r.evidenceText && <div className="mt-1 whitespace-pre-wrap rounded bg-slate-50 p-2 text-xs text-slate-600">{r.evidenceText}</div>}
          <div className="mt-1 text-xs text-slate-500">Filed by {r.reporterName} · {dateTime(r.createdAt)}</div>
          {r.decisionReason && <div className="mt-1 text-xs text-slate-600"><strong>Decision:</strong> {r.decisionReason}</div>}
        </div>
        <StatusPill status={r.status} />
      </div>
      {(r.status === 'OPEN' || r.status === 'UNDER_REVIEW') && (
        <div className="mt-3 space-y-2 border-t border-slate-100 pt-3">
          <input className="input" placeholder="Decision reason (required)" value={decision} onChange={(e) => setDecision(e.target.value)} />
          <div className="flex flex-wrap gap-2">
            {r.status === 'OPEN' && <button className="btn-secondary px-3 py-1.5" disabled={act.busy || !decision.trim()} onClick={() => review('UNDER_REVIEW')}>Start review</button>}
            <button className="btn-danger px-3 py-1.5" disabled={act.busy || !decision.trim()} onClick={() => review('CONFIRMED_FRAUD')}>Confirm fraud</button>
            <button className="btn-secondary px-3 py-1.5" disabled={act.busy || !decision.trim()} onClick={() => review('DISMISSED')}>Dismiss</button>
          </div>
        </div>
      )}
      {r.status === 'CONFIRMED_FRAUD' && (
        <div className="mt-3 space-y-2 border-t border-slate-100 pt-3">
          <div className="text-xs font-semibold uppercase text-slate-500">Create Blacklist Entry</div>
          <div className="flex flex-wrap gap-2">
            {offerTarget && (
              <select className="input w-auto" value={blTarget} onChange={(e) => setBlTarget(e.target.value as BlacklistTargetType)}>
                <option value="ORGANIZATION">Issuing Organization</option>
                <option value="RECRUITER">Issuing Recruiter</option>
                <option value="CANDIDATE">Candidate</option>
              </select>
            )}
            <input className="input flex-1" placeholder="Blacklist reason" value={blReason} onChange={(e) => setBlReason(e.target.value)} />
            <button className="btn-danger px-3 py-1.5" disabled={act.busy || !blReason.trim()} onClick={blacklist}><Ban className="h-4 w-4" /> Blacklist</button>
          </div>
        </div>
      )}
      <div className="mt-2"><Feedback error={act.error} success={act.success} /></div>
    </div>
  );
}

function FraudReports() {
  const list = useLoad(() => api.fraudReports());
  const [filter, setFilter] = useState<'active' | 'all'>('active');
  const shown = (list.data ?? []).filter((r) => filter === 'all' || r.status === 'OPEN' || r.status === 'UNDER_REVIEW' || r.status === 'CONFIRMED_FRAUD');
  return (
    <div>
      <SectionTitle icon={<ShieldAlert className="h-5 w-5" />} title="Fraud Reports" action={
        <select className="input w-auto" value={filter} onChange={(e) => setFilter(e.target.value as 'active' | 'all')}>
          <option value="active">Open, under review & confirmed</option>
          <option value="all">All</option>
        </select>
      } />
      {list.loading && <Spinner />}
      {shown.length === 0 && !list.loading && <Empty>No Fraud Reports.</Empty>}
      <div className="space-y-3">{shown.map((r) => <ReportCard key={r.id} r={r} onChange={list.reload} />)}</div>
    </div>
  );
}

function BlacklistAndAppeals() {
  const entries = useLoad(() => api.blacklist());
  const appeals = useLoad(() => api.appeals());
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const act = useAction();

  const resolve = async (id: string, status: 'UPHELD' | 'OVERTURNED') => {
    if (await act.run(() => api.resolveAppeal(id, status, reasons[id] ?? ''), `Appeal ${humanize(status)}`)) {
      appeals.reload();
      entries.reload();
    }
  };

  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <div>
        <SectionTitle icon={<Scale className="h-5 w-5" />} title="Appeals" />
        <div className="mb-3"><Feedback error={act.error} success={act.success} /></div>
        {appeals.data?.length === 0 && <Empty>No Appeals.</Empty>}
        <div className="space-y-3">
          {appeals.data?.map((a) => (
            <div key={a.id} className="card">
              <div className="flex items-center justify-between"><span className="font-medium">{a.targetLabel}</span><StatusPill status={a.status} /></div>
              <p className="mt-1 text-sm text-slate-700">{a.explanation}</p>
              <p className="text-xs text-slate-500">By {a.appellantName} · {dateTime(a.createdAt)}</p>
              {a.decisionReason && <p className="mt-1 text-xs"><strong>Decision:</strong> {a.decisionReason}</p>}
              {a.status === 'PENDING' && (
                <div className="mt-3 space-y-2">
                  <input className="input" placeholder="Decision reason (required)" value={reasons[a.id] ?? ''}
                    onChange={(e) => setReasons({ ...reasons, [a.id]: e.target.value })} />
                  <div className="flex gap-2">
                    <button className="btn-success px-3 py-1.5" disabled={act.busy || !(reasons[a.id] ?? '').trim()} onClick={() => resolve(a.id, 'OVERTURNED')}>Overturn (lift blacklist)</button>
                    <button className="btn-danger px-3 py-1.5" disabled={act.busy || !(reasons[a.id] ?? '').trim()} onClick={() => resolve(a.id, 'UPHELD')}>Uphold</button>
                  </div>
                </div>
              )}
            </div>
          ))}
        </div>
      </div>
      <div>
        <SectionTitle icon={<Ban className="h-5 w-5" />} title="Blacklist Entries" />
        {entries.data?.length === 0 && <Empty>No Blacklist Entries.</Empty>}
        <div className="space-y-2">
          {entries.data?.map((b) => (
            <div key={b.id} className="card p-4">
              <div className="flex items-center justify-between gap-2">
                <div><Pill>{humanize(b.targetType)}</Pill> <span className="font-medium">{b.targetLabel}</span></div>
                {b.active ? <Pill tone="red">Active</Pill> : <Pill>Lifted</Pill>}
              </div>
              <p className="mt-1 text-sm text-slate-600">{b.reason}</p>
              <p className="text-xs text-slate-500">{dateTime(b.createdAt)}</p>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

function PendingLetters() {
  const list = useLoad(() => api.pendingOffers());
  const act = useAction();
  return (
    <div>
      <SectionTitle title="All pending Offer Letters" subtitle="Coordinators can verify or reject on behalf of any Organization." />
      <div className="mb-3"><Feedback error={act.error} success={act.success} /></div>
      {list.data?.length === 0 && <Empty>Nothing pending.</Empty>}
      <div className="space-y-4">
        {list.data?.map((o) => (
          <OfferCard key={o.id} offer={o} showCandidate actions={<>
            <button className="btn-success px-3 py-1.5" disabled={act.busy}
              onClick={async () => { if (await act.run(() => api.verifyLetter(o.letter!.id), 'Verified')) list.reload(); }}>Verify</button>
            <button className="btn-danger px-3 py-1.5" disabled={act.busy}
              onClick={async () => {
                const reason = prompt('Rejection reason');
                if (reason && (await act.run(() => api.rejectLetter(o.letter!.id, reason), 'Rejected'))) list.reload();
              }}>Reject</button>
          </>} />
        ))}
      </div>
    </div>
  );
}

function Ledger() {
  const entries = useLoad(() => api.ledgerEntries(300));
  const [check, setCheck] = useState<LedgerVerification | null>(null);
  const act = useAction();
  return (
    <div>
      <SectionTitle icon={<Link2 className="h-5 w-5" />} title="Audit Ledger" subtitle="SHA-256 hash chain: entryHash = H(seq | event | entity | actor | payloadHash | time | previousHash)."
        action={<button className="btn-secondary" disabled={act.busy} onClick={async () => { const r = await act.run(() => api.ledgerVerify()); if (r) setCheck(r); entries.reload(); }}>
          <RefreshCw className="h-4 w-4" /> Re-verify chain</button>} />
      {check && <div className="mb-3"><Alert tone={check.valid ? 'success' : 'error'}>{check.message} {check.latestHash && <span className="mono">· head {shortHash(check.latestHash)}</span>}</Alert></div>}
      <Feedback error={act.error ?? entries.error} />
      {entries.loading && <Spinner />}
      <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
        <table className="min-w-full text-left text-xs">
          <thead className="bg-slate-50 text-slate-500">
            <tr><th className="px-3 py-2">#</th><th className="px-3 py-2">Event</th><th className="px-3 py-2">Entity</th><th className="px-3 py-2">Time</th><th className="px-3 py-2">Previous hash</th><th className="px-3 py-2">Entry hash</th></tr>
          </thead>
          <tbody>
            {entries.data?.map((e) => (
              <tr key={e.sequenceNumber} className="border-t border-slate-100">
                <td className="px-3 py-2 font-mono font-semibold">{e.sequenceNumber}</td>
                <td className="px-3 py-2"><Pill tone="blue">{humanize(e.eventType)}</Pill></td>
                <td className="px-3 py-2">{e.entityType}<div className="font-mono text-[10px] text-slate-400">{shortHash(e.entityId, 6)}</div></td>
                <td className="px-3 py-2 whitespace-nowrap">{dateTime(e.createdAt)}</td>
                <td className="px-3 py-2 font-mono text-slate-400" title={e.previousHash}>{shortHash(e.previousHash, 6)}</td>
                <td className="px-3 py-2 font-mono" title={e.entryHash}>{shortHash(e.entryHash, 6)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}

export function CoordinatorPortal() {
  const [tab, setTab] = useState<'orgs' | 'fraud' | 'blacklist' | 'pending' | 'ledger'>('fraud');
  const reports = useLoad(() => api.fraudReports(), [tab]);
  const orgs = useLoad(() => api.organizations(), [tab]);
  const appeals = useLoad(() => api.appeals(), [tab]);
  const openReports = reports.data?.filter((r) => r.status === 'OPEN' || r.status === 'UNDER_REVIEW').length;
  const unverified = orgs.data?.filter((o) => !o.verified).length;
  const pendingAppeals = appeals.data?.filter((a) => a.status === 'PENDING').length;
  return (
    <div>
      <PageHeader icon={<Gavel className="h-7 w-7" />} eyebrow="Coordinator Portal" title="Trust & Safety"
        subtitle="Verify Organizations, investigate fraud, manage Blacklist Entries & Appeals, and inspect the ledger."
        stats={[
          { label: 'Open reports', value: openReports ?? '–' },
          { label: 'Unverified orgs', value: unverified ?? '–' },
          { label: 'Appeals', value: pendingAppeals ?? '–' },
        ]}>
        <LedgerBadge />
      </PageHeader>
      <Tabs value={tab} onChange={setTab} tabs={[
        { id: 'fraud', label: 'Fraud Reports', icon: <ShieldAlert className="h-4 w-4" />, count: openReports || undefined },
        { id: 'orgs', label: 'Organizations', icon: <Building2 className="h-4 w-4" />, count: unverified || undefined },
        { id: 'blacklist', label: 'Blacklist & Appeals', icon: <Scale className="h-4 w-4" />, count: pendingAppeals || undefined },
        { id: 'pending', label: 'Pending letters', icon: <ClipboardCheck className="h-4 w-4" /> },
        { id: 'ledger', label: 'Audit Ledger', icon: <Link2 className="h-4 w-4" /> },
      ]} />
      {tab === 'orgs' && <Organizations />}
      {tab === 'fraud' && <FraudReports />}
      {tab === 'blacklist' && <BlacklistAndAppeals />}
      {tab === 'pending' && <PendingLetters />}
      {tab === 'ledger' && <Ledger />}
    </div>
  );
}
