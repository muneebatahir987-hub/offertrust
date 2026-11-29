import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { AlertTriangle, CheckCircle2, Clock, Loader2, XCircle, Info } from 'lucide-react';
import type { CandidateStatus, VerificationStatus } from '../lib/types';
import { humanize } from '../lib/format';

type Tone = 'green' | 'amber' | 'red' | 'slate' | 'blue' | 'violet';

const tones: Record<Tone, string> = {
  green: 'bg-emerald-50 text-emerald-700 ring-emerald-200',
  amber: 'bg-amber-50 text-amber-800 ring-amber-200',
  red: 'bg-rose-50 text-rose-700 ring-rose-200',
  slate: 'bg-slate-100 text-slate-700 ring-slate-200',
  blue: 'bg-brand-50 text-brand-700 ring-brand-100',
  violet: 'bg-violet-50 text-violet-700 ring-violet-200',
};

export function Pill({ tone = 'slate', children }: { tone?: Tone; children: ReactNode }) {
  return (
    <span className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-xs font-medium ring-1 ring-inset ${tones[tone]}`}>
      {children}
    </span>
  );
}

const statusTone: Record<string, Tone> = {
  VERIFIED: 'green', PENDING_VERIFICATION: 'amber', REJECTED: 'red', EXPIRED: 'slate',
  OFFERED: 'blue', ACCEPTED: 'green', DECLINED: 'slate', WITHDRAWN: 'slate', JOINED: 'violet',
  PENDING: 'amber', APPROVED: 'green', DENIED: 'red', REVOKED: 'slate',
  OPEN: 'amber', UNDER_REVIEW: 'blue', CONFIRMED_FRAUD: 'red', DISMISSED: 'slate',
  UPHELD: 'red', OVERTURNED: 'green',
};

export function StatusPill({ status }: { status: string }) {
  return <Pill tone={statusTone[status] ?? 'slate'}>{humanize(status)}</Pill>;
}

export function VerificationBadge({ status, large }: { status?: VerificationStatus; large?: boolean }) {
  if (!status) return null;
  const map = {
    VERIFIED: { icon: CheckCircle2, cls: 'bg-emerald-600 text-white', label: 'Verified' },
    PENDING_VERIFICATION: { icon: Clock, cls: 'bg-amber-500 text-white', label: 'Pending Verification' },
    REJECTED: { icon: XCircle, cls: 'bg-rose-600 text-white', label: 'Rejected' },
    EXPIRED: { icon: Clock, cls: 'bg-slate-500 text-white', label: 'Expired' },
  }[status];
  const Icon = map.icon;
  return (
    <span className={`inline-flex items-center gap-1.5 rounded-full font-semibold ${map.cls} ${large ? 'px-4 py-1.5 text-sm' : 'px-2.5 py-0.5 text-xs'}`}>
      <Icon className={large ? 'h-4 w-4' : 'h-3.5 w-3.5'} /> {map.label}
    </span>
  );
}

export function CandidateStatusPill({ status }: { status: CandidateStatus }) {
  return <StatusPill status={status} />;
}

export function FraudMeter({ score }: { score: number }) {
  const tone = score >= 60 ? 'bg-rose-500' : score >= 30 ? 'bg-amber-500' : 'bg-emerald-500';
  const label = score >= 60 ? 'High risk' : score >= 30 ? 'Medium risk' : 'Low risk';
  return (
    <div>
      <div className="mb-1 flex items-center justify-between text-xs">
        <span className="font-semibold text-slate-600">Fraud score</span>
        <span className="font-mono font-semibold">{score}/100 · {label}</span>
      </div>
      <div className="h-2 w-full overflow-hidden rounded-full bg-slate-100">
        <div className={`h-full ${tone} transition-all`} style={{ width: `${Math.max(2, score)}%` }} />
      </div>
    </div>
  );
}

export function Alert({ tone, children }: { tone: 'error' | 'success' | 'info' | 'warning'; children: ReactNode }) {
  const cfg = {
    error: { cls: 'border-rose-200 bg-rose-50 text-rose-800', icon: XCircle },
    success: { cls: 'border-emerald-200 bg-emerald-50 text-emerald-800', icon: CheckCircle2 },
    info: { cls: 'border-brand-100 bg-brand-50 text-brand-900', icon: Info },
    warning: { cls: 'border-amber-200 bg-amber-50 text-amber-900', icon: AlertTriangle },
  }[tone];
  const Icon = cfg.icon;
  return (
    <div className={`flex items-start gap-2 rounded-lg border px-3 py-2 text-sm ${cfg.cls}`}>
      <Icon className="mt-0.5 h-4 w-4 shrink-0" />
      <div className="min-w-0">{children}</div>
    </div>
  );
}

export function Spinner({ label }: { label?: string }) {
  return (
    <div className="flex items-center gap-2 text-sm text-slate-500">
      <Loader2 className="h-4 w-4 animate-spin" /> {label ?? 'Loading…'}
    </div>
  );
}

export function Empty({ children, icon }: { children: ReactNode; icon?: ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-2 rounded-2xl border border-dashed border-slate-300 bg-white/60 p-8 text-center text-sm text-slate-500">
      {icon && <div className="rounded-full bg-slate-100 p-3 text-slate-400">{icon}</div>}
      {children}
    </div>
  );
}

export function SectionTitle({ icon, title, subtitle, action }: {
  icon?: ReactNode; title: string; subtitle?: string; action?: ReactNode;
}) {
  return (
    <div className="mb-4 flex flex-wrap items-end justify-between gap-2">
      <div>
        <h2 className="flex items-center gap-2 text-lg font-semibold text-slate-900">{icon}{title}</h2>
        {subtitle && <p className="text-sm text-slate-500">{subtitle}</p>}
      </div>
      {action}
    </div>
  );
}

export function Tabs<T extends string>({ tabs, value, onChange }: {
  tabs: { id: T; label: string; count?: number; icon?: ReactNode }[]; value: T; onChange: (t: T) => void;
}) {
  return (
    <div className="mb-6 flex flex-wrap gap-1 rounded-xl border border-slate-200 bg-white p-1 shadow-sm">
      {tabs.map((t) => (
        <button
          key={t.id}
          onClick={() => onChange(t.id)}
          className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-sm font-medium transition ${
            value === t.id ? 'bg-gradient-to-r from-brand-600 to-indigo-600 text-white shadow-sm' : 'text-slate-600 hover:bg-slate-100'
          }`}
        >
          {t.icon}
          {t.label}
          {t.count !== undefined && (
            <span className={`ml-1.5 rounded-full px-1.5 text-xs ${value === t.id ? 'bg-white/20' : 'bg-slate-100'}`}>{t.count}</span>
          )}
        </button>
      ))}
    </div>
  );
}

/** Loads data on mount and exposes reload(). */
export function useLoad<T>(loader: () => Promise<T>, deps: unknown[] = []) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const load = useCallback(loader, deps);
  const reload = useCallback(async () => {
    setLoading(true);
    try {
      setData(await load());
      setError(null);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setLoading(false);
    }
  }, [load]);
  useEffect(() => {
    reload();
  }, [reload]);
  return { data, error, loading, reload, setData };
}

/** Wraps an async action with busy/error/success state. */
export function useAction() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const lastError = useRef<string | null>(null);
  const run = async <T,>(fn: () => Promise<T>, successMsg?: string): Promise<T | undefined> => {
    setBusy(true);
    setError(null);
    setSuccess(null);
    lastError.current = null;
    try {
      const r = await fn();
      if (successMsg) setSuccess(successMsg);
      return r;
    } catch (e) {
      lastError.current = (e as Error).message;
      setError(lastError.current);
      return undefined;
    } finally {
      setBusy(false);
    }
  };
  /** The error from the most recent run(), readable right after awaiting it (state updates are async). */
  const getLastError = () => lastError.current ?? undefined;
  return { busy, error, success, run, setError, setSuccess, lastError: getLastError };
}

export function Feedback({ error, success }: { error: string | null; success?: string | null }) {
  if (error) return <Alert tone="error">{error}</Alert>;
  if (success) return <Alert tone="success">{success}</Alert>;
  return null;
}
