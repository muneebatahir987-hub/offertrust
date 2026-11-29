import { Link } from 'react-router-dom';
import { BarChart3, Fingerprint, Flag, Lock, ShieldCheck, Sparkles } from 'lucide-react';
import { OfferLookup } from './VerifyPage';
import { LedgerBadge } from '../components/LedgerBadge';
import { useAuth, homeFor } from '../lib/auth';

const features = [
  { icon: ShieldCheck, title: 'Verified Offers', text: 'Recruiters from verified Organizations issue Offers that anyone can check by Offer ID.' },
  { icon: Sparkles, title: 'AI fraud screening', text: 'Uploaded Offer Letters are analyzed by Adaption AI (Gemini or deterministic rules as fallback) for tampering and duplicates.' },
  { icon: Lock, title: 'Consent first', text: 'Recruiters only see a Candidate’s other offers through an explicit, revocable Consent Request.' },
  { icon: Fingerprint, title: 'Tamper-evident ledger', text: 'Every verification and blacklist decision is chained with SHA-256 so any edit is detectable.' },
  { icon: BarChart3, title: 'Transparency', text: 'Compensation ranges per company and role, aggregated from verified Offers only, with no identities.' },
  { icon: Flag, title: 'Fraud reporting', text: 'Coordinators investigate Fraud Reports, manage Blacklist Entries and resolve Appeals fairly.' },
];

export function HomePage() {
  const { user } = useAuth();
  return (
    <div className="space-y-12">
      <section className="grid items-center gap-8 md:grid-cols-2">
        <div>
          <LedgerBadge />
          <h1 className="mt-4 text-4xl font-extrabold tracking-tight text-slate-900 md:text-5xl">
            Trust every <span className="text-brand-600">offer letter</span>.
          </h1>
          <p className="mt-4 text-lg text-slate-600">
            OfferTrust verifies recruitment Offers, flags forged or duplicate Offer Letters, and lets Candidates share
            compensation only with consent.
          </p>
          <div className="mt-6 flex flex-wrap gap-3">
            {user ? (
              <Link to={homeFor(user.role)} className="btn-primary">Go to my portal</Link>
            ) : (
              <>
                <Link to="/login" className="btn-primary">Try a demo account</Link>
                <Link to="/register" className="btn-secondary">Create account</Link>
              </>
            )}
            <Link to="/transparency" className="btn-secondary">View compensation data</Link>
          </div>
        </div>
        <div className="card">
          <h2 className="mb-1 font-semibold">Instant Offer ID lookup</h2>
          <p className="mb-4 text-sm text-slate-500">Paste the Offer ID printed on the letter (e.g. OT-2026-…).</p>
          <OfferLookup />
        </div>
      </section>

      <section className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {features.map((f) => (
          <div key={f.title} className="card">
            <f.icon className="h-6 w-6 text-brand-600" />
            <h3 className="mt-3 font-semibold">{f.title}</h3>
            <p className="mt-1 text-sm text-slate-600">{f.text}</p>
          </div>
        ))}
      </section>
    </div>
  );
}
