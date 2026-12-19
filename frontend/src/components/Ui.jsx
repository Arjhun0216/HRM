import React from 'react';
import { Loader2, X } from 'lucide-react';

export function FullLoader({ label = 'Loading CryoHRM...' }) {
  return (
    <div className="min-h-screen flex flex-col items-center justify-center gap-3 text-slate-600">
      <Loader2 className="h-8 w-8 animate-spin text-cryo-600" />
      <p className="text-sm font-medium">{label}</p>
    </div>
  );
}

export function PageLoader() {
  return (
    <div className="flex items-center justify-center py-20 text-slate-500 gap-2 text-sm">
      <Loader2 className="h-5 w-5 animate-spin text-cryo-600" />
      Loading...
    </div>
  );
}

export function EmptyState({ icon: Icon, title, subtitle }) {
  return (
    <div className="flex flex-col items-center justify-center py-12 px-4 text-center text-slate-500">
      {Icon && <Icon className="h-10 w-10 text-slate-300 mb-3" />}
      <p className="text-sm font-semibold text-slate-700">{title}</p>
      {subtitle && <p className="mt-1 text-xs text-slate-500 max-w-sm">{subtitle}</p>}
    </div>
  );
}

export function Badge({ tone = 'slate', children }) {
  const tones = {
    green: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    red: 'bg-rose-50 text-rose-700 border-rose-200',
    amber: 'bg-amber-50 text-amber-700 border-amber-200',
    blue: 'bg-cryo-50 text-cryo-700 border-cryo-200',
    slate: 'bg-slate-100 text-slate-700 border-slate-200',
  };
  return (
    <span className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold ${tones[tone] || tones.slate}`}>
      {children}
    </span>
  );
}

export function StatusBadge({ value }) {
  const map = {
    ACTIVE: 'green',
    PRESENT: 'green',
    APPROVED: 'green',
    LINKED: 'green',
    ONLINE: 'green',
    PENDING: 'amber',
    HALF_DAY: 'amber',
    MISSING_PUNCH: 'amber',
    ON_NOTICE: 'amber',
    UNLINKED: 'amber',
    ON_LEAVE: 'blue',
    WEEK_OFF: 'slate',
    INACTIVE: 'slate',
    ABSENT: 'red',
    REJECTED: 'red',
    TERMINATED: 'red',
    OFFLINE: 'red',
  };
  return <Badge tone={map[value] || 'slate'}>{value || '-'}</Badge>;
}

export function StatCard({ icon: Icon, label, value, sub, tone = 'blue' }) {
  const iconCls = {
    blue: 'bg-cryo-50 text-cryo-700 border-cryo-200',
    green: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    amber: 'bg-amber-50 text-amber-700 border-amber-200',
    red: 'bg-rose-50 text-rose-700 border-rose-200',
    slate: 'bg-slate-100 text-slate-700 border-slate-200',
  };
  return (
    <div className="card p-5">
      <div className="flex items-start justify-between">
        <div>
          <p className="text-xs font-medium uppercase tracking-wider text-slate-500">{label}</p>
          <p className="mt-2 text-2xl font-bold text-slate-900">{value}</p>
          {sub && <p className="mt-1 text-xs text-slate-500">{sub}</p>}
        </div>
        {Icon && (
          <div className={`rounded-lg border p-2.5 ${iconCls[tone] || iconCls.blue}`}>
            <Icon className="h-4 w-4" />
          </div>
        )}
      </div>
    </div>
  );
}

export function Modal({ open, onClose, title, children, wide = false }) {
  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4 backdrop-blur-sm">
      <div className={`w-full ${wide ? 'max-w-2xl' : 'max-w-lg'} max-h-[90vh] overflow-y-auto rounded-xl bg-white border border-slate-200 shadow-xl`}>
        <div className="sticky top-0 flex items-center justify-between border-b border-slate-200 bg-white px-6 py-4">
          <h3 className="text-base font-semibold text-slate-900">{title}</h3>
          <button type="button" onClick={onClose} className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-100 hover:text-slate-600">
            <X className="h-5 w-5" />
          </button>
        </div>
        <div className="p-6">{children}</div>
      </div>
    </div>
  );
}

export function formatMinutes(mins) {
  if (!mins || mins <= 0) return '0h 0m';
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return `${h}h ${m}m`;
}

export function formatTime(iso) {
  if (!iso) return '—';
  try {
    return new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  } catch {
    return iso;
  }
}

export function formatDateTime(iso) {
  if (!iso) return '—';
  try {
    return new Date(iso).toLocaleString();
  } catch {
    return iso;
  }
}
