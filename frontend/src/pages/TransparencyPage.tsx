import { useMemo, useState } from 'react';
import { BarChart3, Building2, Lock } from 'lucide-react';
import { api } from '../lib/api';
import { compactMoney, money } from '../lib/format';
import { Alert, Empty, Spinner, useLoad } from '../components/ui';
import type { TransparencyStat } from '../lib/types';

function RangeBar({ s, scaleMax }: { s: TransparencyStat; scaleMax: number }) {
  const pct = (v: number) => `${(v / scaleMax) * 100}%`;
  return (
    <div className="relative h-3 w-full rounded-full bg-slate-100" aria-label="CTC range">
      <div className="absolute h-3 rounded-full bg-brand-100" style={{ left: pct(s.minCtc), width: `calc(${pct(s.maxCtc - s.minCtc)} + 4px)` }} />
      <div className="absolute top-[-3px] h-[18px] w-1.5 rounded bg-brand-600" style={{ left: pct(s.medianCtc) }} title={`Median ${money(s.medianCtc, s.currency)}`} />
    </div>
  );
}

export function TransparencyPage() {
  const { data, error, loading } = useLoad(() => api.transparency());
  const [filter, setFilter] = useState('');

  const stats = useMemo(() => {
    const f = filter.toLowerCase();
    return (data?.stats ?? []).filter((s) => !f || s.organizationName.toLowerCase().includes(f) || s.roleTitle.toLowerCase().includes(f));
  }, [data, filter]);
  const scaleMax = Math.max(1, ...stats.map((s) => s.maxCtc));

  const byOrg = useMemo(() => {
    const m = new Map<string, TransparencyStat[]>();
    stats.forEach((s) => m.set(s.organizationName, [...(m.get(s.organizationName) ?? []), s]));
    return [...m.entries()];
  }, [stats]);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-bold"><BarChart3 className="h-6 w-6 text-brand-600" /> Transparency Dashboard</h1>
          <p className="flex items-center gap-1 text-sm text-slate-500">
            <Lock className="h-3.5 w-3.5" /> Aggregated from <strong>verified</strong> Offers only. No names, emails or letters are ever exposed.
          </p>
        </div>
        <input className="input max-w-xs" placeholder="Filter by company or role…" value={filter} onChange={(e) => setFilter(e.target.value)} />
      </div>

      {loading && <Spinner />}
      {error && <Alert tone="error">{error}</Alert>}

      {data && (
        <div className="grid gap-4 sm:grid-cols-3">
          <div className="card"><div className="label">Verified offers</div><div className="text-3xl font-bold">{data.totalVerifiedOffers}</div></div>
          <div className="card"><div className="label">Organizations</div><div className="text-3xl font-bold">{data.organizationCount}</div></div>
          <div className="card"><div className="label">Company × role groups</div><div className="text-3xl font-bold">{data.stats.length}</div></div>
        </div>
      )}

      {data && stats.length === 0 && <Empty>No verified compensation data yet.</Empty>}

      {byOrg.map(([org, rows]) => (
        <div key={org} className="card">
          <h2 className="mb-4 flex items-center gap-2 font-semibold"><Building2 className="h-5 w-5 text-slate-400" /> {org}</h2>
          <div className="space-y-5">
            {rows.map((s) => (
              <div key={s.roleTitle + s.currency} className="grid items-center gap-3 md:grid-cols-[220px_1fr_auto]">
                <div>
                  <div className="font-medium">{s.roleTitle}</div>
                  <div className="text-xs text-slate-500">{s.verifiedCount} verified offer{s.verifiedCount === 1 ? '' : 's'}</div>
                </div>
                <div>
                  <RangeBar s={s} scaleMax={scaleMax} />
                  <div className="mt-1 flex justify-between text-[11px] text-slate-500">
                    <span>min {compactMoney(s.minCtc, s.currency)}</span>
                    <span>median <strong className="text-slate-700">{compactMoney(s.medianCtc, s.currency)}</strong></span>
                    <span>max {compactMoney(s.maxCtc, s.currency)}</span>
                  </div>
                </div>
                <div className="text-right text-xs text-slate-600">
                  <div>avg fixed <strong>{compactMoney(s.avgFixed, s.currency)}</strong></div>
                  <div>avg variable <strong>{compactMoney(s.avgVariable, s.currency)}</strong></div>
                </div>
              </div>
            ))}
          </div>
        </div>
      ))}
    </div>
  );
}
