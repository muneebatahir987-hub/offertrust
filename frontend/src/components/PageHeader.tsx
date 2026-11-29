import type { ReactNode } from 'react';

/** Gradient banner at the top of each portal. */
export function PageHeader({ icon, eyebrow, title, subtitle, stats, children }: {
  icon: ReactNode;
  eyebrow?: string;
  title: string;
  subtitle?: ReactNode;
  stats?: { label: string; value: ReactNode }[];
  children?: ReactNode;
}) {
  return (
    <div className="relative mb-6 overflow-hidden rounded-2xl bg-gradient-to-br from-brand-700 via-brand-600 to-indigo-600 p-6 text-white shadow-md">
      <div className="pointer-events-none absolute -right-16 -top-16 h-56 w-56 rounded-full bg-white/10 blur-2xl" />
      <div className="pointer-events-none absolute -bottom-20 left-1/3 h-48 w-48 rounded-full bg-fuchsia-400/20 blur-2xl" />
      <div className="relative flex flex-wrap items-start justify-between gap-4">
        <div className="flex items-start gap-4">
          <div className="rounded-xl bg-white/15 p-3 ring-1 ring-white/20">{icon}</div>
          <div>
            {eyebrow && <div className="text-xs font-semibold uppercase tracking-widest text-white/70">{eyebrow}</div>}
            <h1 className="text-2xl font-bold">{title}</h1>
            {subtitle && <div className="mt-1 text-sm text-white/80">{subtitle}</div>}
          </div>
        </div>
        {stats && stats.length > 0 && (
          <div className="flex flex-wrap gap-2">
            {stats.map((s) => (
              <div key={s.label} className="min-w-[96px] rounded-xl bg-white/15 px-4 py-2 ring-1 ring-white/20">
                <div className="text-xl font-bold leading-tight">{s.value}</div>
                <div className="text-[11px] uppercase tracking-wide text-white/75">{s.label}</div>
              </div>
            ))}
          </div>
        )}
      </div>
      {children && <div className="relative mt-4">{children}</div>}
    </div>
  );
}
