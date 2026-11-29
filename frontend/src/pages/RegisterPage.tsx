import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { UserPlus } from 'lucide-react';
import { api } from '../lib/api';
import { useAuth, homeFor } from '../lib/auth';
import { Alert, useLoad } from '../components/ui';
import { useToast } from '../components/toast';
import { RolePicker } from './LoginPage';
import type { Role } from '../lib/types';

export function RegisterPage() {
  const { setSession } = useAuth();
  const toast = useToast();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const orgs = useLoad(() => api.organizations());
  const [role, setRole] = useState<Role>(params.get('role') === 'RECRUITER' ? 'RECRUITER' : 'CANDIDATE');
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [orgMode, setOrgMode] = useState<'existing' | 'new'>('existing');
  const [orgId, setOrgId] = useState('');
  const [orgName, setOrgName] = useState('');
  const [orgDomain, setOrgDomain] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const res = await api.register({
        email, password, fullName, role,
        ...(role === 'RECRUITER'
          ? orgMode === 'existing' ? { organizationId: orgId } : { organizationName: orgName, organizationDomain: orgDomain }
          : {}),
      });
      setSession(res.token, res.user);
      toast('success', 'Account created', `Welcome to OfferTrust, ${res.user.fullName.split(' ')[0]}!`);
      navigate(homeFor(res.user.role));
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="mx-auto max-w-2xl space-y-6">
      <div className="text-center">
        <h1 className="text-3xl font-bold tracking-tight">Create your account</h1>
        <p className="mt-1 text-slate-500">Choose your role to get started.</p>
      </div>
      <RolePicker value={role} onChange={setRole} only={['CANDIDATE', 'RECRUITER']} />
      <div className="card">
        <form onSubmit={submit} className="space-y-3">
          <div className="grid gap-3 sm:grid-cols-2">
            <div><label className="label">Full name</label><input className="input" required value={fullName} onChange={(e) => setFullName(e.target.value)} /></div>
            <div><label className="label">Email</label><input className="input" type="email" required value={email} onChange={(e) => setEmail(e.target.value)}
              placeholder={role === 'RECRUITER' ? 'you@company.com' : 'you@college.edu'} /></div>
          </div>
          <div><label className="label">Password (min 8 characters)</label><input className="input" type="password" minLength={8} required value={password} onChange={(e) => setPassword(e.target.value)} /></div>

          {role === 'RECRUITER' && (
            <div className="space-y-3 rounded-xl border border-slate-200 bg-slate-50/60 p-4">
              <div className="label">Your Organization</div>
              <div className="flex gap-1 rounded-lg bg-white p-1 text-sm ring-1 ring-slate-200">
                <button type="button" className={`flex-1 rounded-md py-1.5 ${orgMode === 'existing' ? 'bg-brand-600 text-white' : ''}`} onClick={() => setOrgMode('existing')}>Join existing</button>
                <button type="button" className={`flex-1 rounded-md py-1.5 ${orgMode === 'new' ? 'bg-brand-600 text-white' : ''}`} onClick={() => setOrgMode('new')}>Register new</button>
              </div>
              {orgMode === 'existing' ? (
                <select className="input" required value={orgId} onChange={(e) => setOrgId(e.target.value)}>
                  <option value="">Select Organization…</option>
                  {orgs.data?.filter((o) => !o.blacklisted).map((o) => (
                    <option key={o.id} value={o.id}>{o.name} (@{o.domain}){o.verified ? '' : ' (unverified)'}</option>
                  ))}
                </select>
              ) : (
                <div className="grid gap-3 sm:grid-cols-2">
                  <input className="input" required placeholder="Organization name" value={orgName} onChange={(e) => setOrgName(e.target.value)} />
                  <input className="input" required placeholder="company.com" value={orgDomain} onChange={(e) => setOrgDomain(e.target.value)} />
                </div>
              )}
              <p className="text-xs text-slate-500">
                Your email must belong to the Organization’s domain. New Organizations must be verified by a Coordinator before you can issue Offers.
              </p>
            </div>
          )}
          {error && <Alert tone="error">{error}</Alert>}
          <button className="btn-primary w-full" disabled={busy}><UserPlus className="h-4 w-4" /> {busy ? 'Creating…' : `Create ${role === 'RECRUITER' ? 'Recruiter' : 'Candidate'} account`}</button>
          <p className="text-center text-sm text-slate-500">Already have an account? <Link to="/login" className="font-medium text-brand-700 hover:underline">Sign in</Link></p>
        </form>
      </div>
    </div>
  );
}
