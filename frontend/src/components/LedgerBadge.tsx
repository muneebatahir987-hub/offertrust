import { useEffect, useState } from 'react';
import { Link2, ShieldAlert, ShieldCheck } from 'lucide-react';
import { api } from '../lib/api';
import type { LedgerVerification } from '../lib/types';
import { shortHash } from '../lib/format';

/** Live Ledger Integrity badge: recomputes the whole hash chain server-side. */
export function LedgerBadge({ compact }: { compact?: boolean }) {
  const [v, setV] = useState<LedgerVerification | null>(null);
  const [err, setErr] = useState(false);

  useEffect(() => {
    let alive = true;
    const load = () => api.ledgerVerify().then((r) => alive && (setV(r), setErr(false))).catch(() => alive && setErr(true));
    load();
    const t = setInterval(load, 30_000);
    return () => {
      alive = false;
      clearInterval(t);
    };
  }, []);

  if (err) {
    return (
      <span className="inline-flex items-center gap-1.5 rounded-full bg-slate-100 px-3 py-1 text-xs font-medium text-slate-600">
        <Link2 className="h-3.5 w-3.5" /> Ledger unreachable
      </span>
    );
  }
  if (!v) {
    return <span className="inline-flex items-center gap-1.5 rounded-full bg-slate-100 px-3 py-1 text-xs text-slate-500">Checking ledger…</span>;
  }
  const Icon = v.valid ? ShieldCheck : ShieldAlert;
  const cls = v.valid ? 'bg-emerald-50 text-emerald-700 ring-emerald-200' : 'bg-rose-50 text-rose-700 ring-rose-200';
  return (
    <span
      title={v.message ?? ''}
      className={`inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-xs font-medium ring-1 ring-inset ${cls}`}
    >
      <Icon className="h-3.5 w-3.5" />
      {v.valid ? 'Ledger intact' : `Ledger tampered at #${v.firstInvalidSequence}`}
      {!compact && v.valid && (
        <span className="hidden font-mono text-[10px] opacity-70 sm:inline">
          · {v.totalEntries} entries · {shortHash(v.latestHash, 6)}
        </span>
      )}
    </span>
  );
}
