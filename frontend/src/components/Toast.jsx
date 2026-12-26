import React, { useEffect } from 'react';
import { CheckCircle2, AlertCircle, Info, X } from 'lucide-react';

export function Toast({ toast, onDismiss }) {
  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => onDismiss(), toast.duration || 4000);
    return () => clearTimeout(timer);
  }, [toast, onDismiss]);

  if (!toast) return null;

  const styles = {
    success: 'border-live/40 bg-navy-900/95 text-live shadow-live/10',
    error: 'border-red-500/45 bg-navy-900/95 text-red-300 shadow-red-500/10',
    info: 'border-cyan-400/40 bg-navy-900/95 text-cyan-300 shadow-cyan-500/10',
  };

  const Icon =
    toast.type === 'success'
      ? CheckCircle2
      : toast.type === 'error'
      ? AlertCircle
      : Info;

  return (
    <div
      role="status"
      aria-live="polite"
      className="fixed bottom-4 right-4 z-50 max-w-sm animate-ball-in"
    >
      <div
        className={`flex items-start gap-2.5 rounded-xl border px-4 py-3 text-xs font-medium shadow-2xl backdrop-blur-md ${
          styles[toast.type] || styles.info
        }`}
      >
        <Icon className="h-4 w-4 shrink-0 mt-0.5" aria-hidden="true" />
        <span className="flex-1 text-slate-100 leading-relaxed">{toast.message}</span>
        <button
          onClick={onDismiss}
          aria-label="Dismiss notification"
          className="rounded p-0.5 text-slate-400 hover:text-white transition"
        >
          <X className="h-3.5 w-3.5" />
        </button>
      </div>
    </div>
  );
}
