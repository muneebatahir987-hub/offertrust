import { useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Briefcase, GraduationCap, LogIn, ShieldCheck, Zap } from 'lucide-react';
import { useAuth, homeFor } from '../lib/auth';
import type { Role } from '../lib/types';
import { Alert } from '../components/ui';
import { useToast } from '../components/toast';

const DEMO_PASSWORD = 'Demo@1234';

export const roles: { id: Role; label: string; icon: typeof ShieldCheck; blurb: string; color: string }[] = [
  { id: 'CANDIDATE', label: 'Candidate', icon: GraduationCap, blurb: 'Students & job seekers: manage and verify your offers', color: 'from-sky-500 to-brand-600' },
  { id: 'RECRUITER', label: 'Recruiter', icon: Briefcase, blurb: 'Company HR: issue and verify offers for your Organization', color: 'from-emerald-500 to-teal-600' },
  { id: 'COORDINATOR', label: 'Coordinator', icon: ShieldCheck, blurb: 'Placement cell / admin: verify orgs, review fraud', color: 'from-violet-500 to-fuchsia-600' },
];

const demos: Record<Role, { label: string; email: string; note: string }[]> = {
  CANDIDATE: [
    { label: 'Alice Fernandes', email: 'alice@student.demo', note: 'Offers, pending upload, consent request' },
    { label: 'Bob Mehta', email: 'bob@student.demo', note: 'Offers, approved consent, filed a fraud report' },
  ],
  RECRUITER: [
    { label: 'Riya Sharma · Acme Corp', email: 'recruiter@acme.demo', note: 'Issue offers, check consent' },
    { label: 'Daniel Okafor · Nimbus Labs', email: 'recruiter@nimbus.demo', note: 'Has a pending letter to verify' },
  ],
  COORDINATOR: [
    { label: 'Priya Natarajan', email: 'coordinator@offertrust.demo', note: 'Fraud reports, blacklist, ledger' },
  ],
};

export function RolePicker({ value, onChange, only }: { value: Role; onChange: (r: Role) => void; only?: Role[] }) {
  return (
    <div className={`grid gap-2 ${only && only.length === 2 ? 'sm:grid-cols-2' : 'sm:grid-cols-3'}`}>
      {roles.filter((r) => !only || only.includes(r.id)).map((r) => {
        const active = value === r.id;
        return (
          <button key={r.id} type="button" onClick={() => onChange(r.id)}
            className={`group relative rounded-xl border-2 p-3 text-left transition ${
              active ? 'border-brand-500 bg-brand-50/60 shadow-sm' : 'border-slate-200 bg-white hover:border-slate-300'
            }`}>
            <span className={`mb-2 inline-flex rounded-lg bg-gradient-to-br ${r.color} p-2 text-white shadow-sm`}>
              <r.icon className="h-5 w-5" />
            </span>
            <div className="font-semibold text-slate-900">{r.label}</div>
            <div className="text-xs text-slate-500">{r.blurb}</div>
            {active && <span className="absolute right-3 top-3 h-2.5 w-2.5 rounded-full bg-brand-500" />}
          </button>
        );
      })}
    </div>
  );
}

export function LoginPage() {
  const { login } = useAuth();
  const toast = useToast();
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from;
  const [role, setRole] = useState<Role>('CANDIDATE');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);

  const doLogin = async (e: string, p: string) => {
    setBusy(e);
    setError(null);
    try {
      const u = await login(e, p, role);
      toast('success', `Welcome, ${u.fullName.split(' ')[0]}!`, `Signed in as ${roles.find((r) => r.id === u.role)?.label}.`);
      navigate(from ?? homeFor(u.role), { replace: true });
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setBusy(null);
    }
  };

  const current = roles.find((r) => r.id === role)!;

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div className="text-center">
        <h1 className="text-3xl font-bold tracking-tight">Sign in to OfferTrust</h1>
        <p className="mt-1 text-slate-500">First, choose who you are.</p>
      </div>

      <RolePicker value={role} onChange={(r) => { setRole(r); setError(null); }} />

      <div className="grid gap-6 md:grid-cols-5">
        <div className="card md:col-span-3">
          <h2 className="mb-4 flex items-center gap-2 text-lg font-semibold">
            <current.icon className="h-5 w-5 text-brand-600" /> {current.label} sign in
          </h2>
          <form onSubmit={(e) => { e.preventDefault(); doLogin(email, password); }} className="space-y-3">
            <div>
              <label className="label">Email</label>
              <input className="input" type="email" required value={email} onChange={(e) => setEmail(e.target.value)}
                placeholder={role === 'RECRUITER' ? 'you@company.com' : role === 'CANDIDATE' ? 'you@college.edu' : 'admin@offertrust.demo'} />
            </div>
            <div>
              <label className="label">Password</label>
              <input className="input" type="password" required value={password} onChange={(e) => setPassword(e.target.value)} />
            </div>
            {error && <Alert tone="error">{error}</Alert>}
            <button className="btn-primary w-full" disabled={!!busy}><LogIn className="h-4 w-4" /> Sign in as {current.label}</button>
          </form>
          {role !== 'COORDINATOR' ? (
            <p className="mt-4 text-sm text-slate-500">
              New {current.label.toLowerCase()}?{' '}
              <Link to={`/register?role=${role}`} className="font-medium text-brand-700 hover:underline">Create an account</Link>
            </p>
          ) : (
            <p className="mt-4 text-xs text-slate-500">Coordinator accounts are created by the platform administrators.</p>
          )}
        </div>

        <div className="card md:col-span-2">
          <h2 className="mb-1 flex items-center gap-2 font-semibold"><Zap className="h-4 w-4 text-amber-500" /> 1-click demo</h2>
          <p className="mb-3 text-xs text-slate-500">Password for all: <code className="font-mono">{DEMO_PASSWORD}</code></p>
          <div className="space-y-2">
            {demos[role].map((d) => (
              <button key={d.email} onClick={() => doLogin(d.email, DEMO_PASSWORD)} disabled={!!busy}
                className="card-hover w-full rounded-xl border border-slate-200 px-3 py-2.5 text-left transition disabled:opacity-60">
                <div className="text-sm font-medium">{d.label}</div>
                <div className="text-xs text-slate-500">{d.email}</div>
                <div className="text-[11px] text-slate-400">{busy === d.email ? 'Signing in…' : d.note}</div>
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
