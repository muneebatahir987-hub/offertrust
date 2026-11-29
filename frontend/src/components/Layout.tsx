import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { BarChart3, LayoutDashboard, LogOut, SearchCheck, ShieldCheck } from 'lucide-react';
import { useAuth, homeFor } from '../lib/auth';
import { LedgerBadge } from './LedgerBadge';
import { humanize } from '../lib/format';

const linkCls = ({ isActive }: { isActive: boolean }) =>
  `inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-sm font-medium transition ${
    isActive ? 'bg-brand-50 text-brand-700' : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
  }`;

const roleColor: Record<string, string> = {
  CANDIDATE: 'from-sky-500 to-brand-600',
  RECRUITER: 'from-emerald-500 to-teal-600',
  COORDINATOR: 'from-violet-500 to-fuchsia-600',
};

export function Layout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const initials = user?.fullName.split(/\s+/).map((p) => p[0]).slice(0, 2).join('').toUpperCase();

  return (
    <div className="flex min-h-screen flex-col">
      <header className="sticky top-0 z-20 border-b border-slate-200/80 bg-white/80 backdrop-blur-md">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-3 px-4 py-3">
          <Link to="/" className="flex items-center gap-2 text-lg font-bold text-slate-900">
            <span className="rounded-lg bg-gradient-to-br from-brand-600 to-indigo-600 p-1.5 shadow-sm">
              <ShieldCheck className="h-5 w-5 text-white" />
            </span>
            Offer<span className="-ml-2 text-brand-600">Trust</span>
          </Link>
          <nav className="flex flex-wrap items-center gap-1">
            <NavLink to="/verify" className={linkCls}><SearchCheck className="h-4 w-4" /> Verify</NavLink>
            <NavLink to="/transparency" className={linkCls}><BarChart3 className="h-4 w-4" /> Transparency</NavLink>
            {user && <NavLink to={homeFor(user.role)} className={linkCls}><LayoutDashboard className="h-4 w-4" /> My Portal</NavLink>}
          </nav>
          <div className="ml-auto flex items-center gap-3">
            <LedgerBadge compact />
            {user ? (
              <>
                <div className="hidden items-center gap-2 md:flex">
                  <span className={`flex h-8 w-8 items-center justify-center rounded-full bg-gradient-to-br ${roleColor[user.role]} text-xs font-bold text-white`}>
                    {initials}
                  </span>
                  <div className="leading-tight">
                    <div className="text-sm font-medium text-slate-800">{user.fullName}</div>
                    <div className="text-[11px] text-slate-500">{humanize(user.role)}{user.organizationName ? ` · ${user.organizationName}` : ''}</div>
                  </div>
                </div>
                <button
                  className="btn-secondary px-3 py-1.5"
                  onClick={() => {
                    logout();
                    navigate('/');
                  }}
                >
                  <LogOut className="h-4 w-4" /> Sign out
                </button>
              </>
            ) : (
              <>
                <Link to="/register" className="hidden text-sm font-medium text-slate-600 hover:text-slate-900 sm:block">Create account</Link>
                <Link to="/login" className="btn-primary px-3 py-1.5">Sign in</Link>
              </>
            )}
          </div>
        </div>
      </header>
      <main className="fade-up mx-auto w-full max-w-6xl flex-1 px-4 py-8">
        <Outlet />
      </main>
      <footer className="border-t border-slate-200 bg-white/70 py-6 text-center text-xs text-slate-500">
        <span className="font-semibold text-slate-700">OfferTrust</span>: consent-based offer verification ·
        AI screening by Adaption AI · every decision sealed on a SHA-256 hash-chained ledger
      </footer>
    </div>
  );
}
