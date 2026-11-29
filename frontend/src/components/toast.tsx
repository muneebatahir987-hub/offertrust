import { createContext, useCallback, useContext, useState, type ReactNode } from 'react';
import { CheckCircle2, Info, X, XCircle } from 'lucide-react';

type Kind = 'success' | 'error' | 'info';
interface Toast { id: number; kind: Kind; title: string; text?: string }

const ToastContext = createContext<(kind: Kind, title: string, text?: string) => void>(() => {});

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<Toast[]>([]);
  const dismiss = (id: number) => setToasts((t) => t.filter((x) => x.id !== id));
  const push = useCallback((kind: Kind, title: string, text?: string) => {
    const id = Date.now() + Math.random();
    setToasts((t) => [...t, { id, kind, title, text }]);
    setTimeout(() => dismiss(id), kind === 'error' ? 7000 : 5000);
  }, []);

  const style = {
    success: { icon: CheckCircle2, ring: 'border-emerald-200', ic: 'text-emerald-600' },
    error: { icon: XCircle, ring: 'border-rose-200', ic: 'text-rose-600' },
    info: { icon: Info, ring: 'border-brand-100', ic: 'text-brand-600' },
  };

  return (
    <ToastContext.Provider value={push}>
      {children}
      <div className="pointer-events-none fixed right-4 top-20 z-50 flex w-full max-w-sm flex-col gap-2">
        {toasts.map((t) => {
          const s = style[t.kind];
          return (
            <div key={t.id} className={`toast-in pointer-events-auto flex items-start gap-3 rounded-xl border ${s.ring} bg-white p-4 shadow-lg`}>
              <s.icon className={`mt-0.5 h-5 w-5 shrink-0 ${s.ic}`} />
              <div className="min-w-0 flex-1">
                <div className="text-sm font-semibold text-slate-900">{t.title}</div>
                {t.text && <div className="mt-0.5 text-sm text-slate-600">{t.text}</div>}
              </div>
              <button onClick={() => dismiss(t.id)} className="text-slate-400 hover:text-slate-600" aria-label="Dismiss">
                <X className="h-4 w-4" />
              </button>
            </div>
          );
        })}
      </div>
    </ToastContext.Provider>
  );
}

export const useToast = () => useContext(ToastContext);
