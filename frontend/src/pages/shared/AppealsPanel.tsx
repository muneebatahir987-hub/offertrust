import { useState, type ReactNode } from 'react';
import { api } from '../../lib/api';
import { dateTime } from '../../lib/format';
import { Empty, Feedback, SectionTitle, StatusPill, useAction, useLoad } from '../../components/ui';

/** For Candidates / Recruiters: Blacklist Entries affecting me (or my Organization) and my Appeals. */
export function AppealsPanel({ icon }: { icon?: ReactNode }) {
  const entries = useLoad(() => api.blacklist());
  const appeals = useLoad(() => api.appeals());
  const [explanations, setExplanations] = useState<Record<string, string>>({});
  const act = useAction();

  const submit = async (entryId: string) => {
    const r = await act.run(() => api.submitAppeal(entryId, explanations[entryId] ?? ''), 'Appeal submitted for Coordinator review');
    if (r) {
      setExplanations({ ...explanations, [entryId]: '' });
      appeals.reload();
    }
  };

  const pendingFor = (id: string) => appeals.data?.some((a) => a.blacklistEntryId === id && a.status === 'PENDING');

  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <div>
        <SectionTitle icon={icon} title="Blacklist Entries" subtitle="Restrictions on you or your Organization." />
        <div className="mb-3"><Feedback error={act.error} success={act.success} /></div>
        {entries.data?.length === 0 && <Empty>No Blacklist Entries. You’re in good standing.</Empty>}
        <div className="space-y-3">
          {entries.data?.map((b) => (
            <div key={b.id} className="card">
              <div className="flex items-center justify-between">
                <div className="font-medium">{b.targetLabel}</div>
                {b.active ? <StatusPill status="CONFIRMED_FRAUD" /> : <StatusPill status="OVERTURNED" />}
              </div>
              <p className="mt-1 text-sm text-slate-600">{b.reason}</p>
              <p className="text-xs text-slate-500">{dateTime(b.createdAt)}</p>
              {b.active && !pendingFor(b.id) && (
                <div className="mt-3 space-y-2">
                  <textarea className="input min-h-[70px]" placeholder="Explain why this decision should be overturned…"
                    value={explanations[b.id] ?? ''} onChange={(e) => setExplanations({ ...explanations, [b.id]: e.target.value })} />
                  <button className="btn-primary px-3 py-1.5" disabled={act.busy || !(explanations[b.id] ?? '').trim()} onClick={() => submit(b.id)}>
                    Submit Appeal
                  </button>
                </div>
              )}
              {pendingFor(b.id) && <p className="mt-2 text-sm text-amber-700">Appeal pending Coordinator review.</p>}
            </div>
          ))}
        </div>
      </div>
      <div>
        <SectionTitle title="My Appeals" />
        {appeals.data?.length === 0 && <Empty>No Appeals.</Empty>}
        <div className="space-y-2">
          {appeals.data?.map((a) => (
            <div key={a.id} className="card p-4">
              <div className="flex items-center justify-between"><span className="font-medium">{a.targetLabel}</span><StatusPill status={a.status} /></div>
              <p className="text-sm text-slate-600">{a.explanation}</p>
              {a.decisionReason && <p className="mt-1 text-xs text-slate-500">Decision: {a.decisionReason}</p>}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
