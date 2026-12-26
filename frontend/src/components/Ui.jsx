import React from 'react';
import { Loader2, X } from 'lucide-react';

export function FullLoader({ label = 'Loading CryoHRM...' }) {
  return (
    <div className="min-h-screen flex flex-col items-center justify-center gap-3 text-cryo-800">
      <div className="rounded-2xl bg-white/90 border border-sky-200 p-4 shadow-frost">
        <Loader2 className="h-8 w-8 animate-spin text-sky-500" />
      </div>
      <p className="text-sm font-medium">{label}</p>
    </div>
  );
}

export function PageLoader() {
  return (
    <div className="flex items-center justify-center py-20 text-cryo-700 gap-2.5 text-sm font-medium">
      <Loader2 className="h-5 w-5 animate-spin text-sky-500" />
      Loading...
    </div>
  );
}

export function EmptyState({ icon: Icon, title, subtitle }) {
  return (
    <div className="flex flex-col items-center justify-center py-12 px-4 text-center text-slate-500">
      {Icon && (
        <div className="mb-3 rounded-2xl bg-sky-50 border border-sky-200/80 p-3 text-sky-400">
          <Icon className="h-7 w-7" />
        </div>
      )}
      <p className="text-sm font-semibold text-cryo-900">{title}</p>
      {subtitle && <p className="mt-1 text-xs text-slate-500 max-w-sm">{subtitle}</p>}
    </div>
  );
}

export function Badge({ tone = 'slate', children }) {
  const tones = {
    green: 'bg-emerald-50 text-emerald-700 border-emerald-200/90',
    red: 'bg-rose-50 text-rose-700 border-rose-200/90',
    amber: 'bg-amber-50 text-amber-800 border-amber-200/90',
    blue: 'bg-sky-50 text-cryo-800 border-sky-200',
    cyan: 'bg-cyan-50 text-cyan-800 border-cyan-200',
    indigo: 'bg-indigo-50 text-indigo-700 border-indigo-200',
    slate: 'bg-slate-100/90 text-slate-700 border-slate-200',
  };
  return (
    <span className={`inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-xs font-semibold ${tones[tone] || tones.slate}`}>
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
    LOGIN: 'green',
    PENDING: 'amber',
    PENDING_MANAGER: 'cyan',
    HALF_DAY: 'amber',
    MISSING_PUNCH: 'amber',
    ON_NOTICE: 'amber',
    UNLINKED: 'amber',
    ON_LEAVE: 'blue',
    DEPARTMENT_HEAD: 'cyan',
    MANAGER: 'indigo',
    HR_ADMIN: 'indigo',
    WEEK_OFF: 'slate',
    INACTIVE: 'slate',
    ABSENT: 'red',
    REJECTED: 'red',
    TERMINATED: 'red',
    OFFLINE: 'red',
    LOGOUT: 'blue',
  };
  const labelMap = {
    HR_ADMIN: 'HR ADMIN',
    MANAGER: 'MANAGER',
    DEPARTMENT_HEAD: 'TEAM LEAD',
    PENDING: 'PENDING TL',
    PENDING_MANAGER: 'AWAITING MANAGER',
  };
  const label = labelMap[value] || value || '-';
  return <Badge tone={map[value] || 'slate'}>{label}</Badge>;
}

export function StatCard({ icon: Icon, label, value, sub, tone = 'blue' }) {
  const iconCls = {
    blue: 'bg-gradient-to-br from-sky-100 to-cyan-100 text-cryo-700 border-sky-200',
    green: 'bg-gradient-to-br from-emerald-50 to-teal-100 text-emerald-700 border-emerald-200',
    amber: 'bg-gradient-to-br from-amber-50 to-yellow-100 text-amber-700 border-amber-200',
    red: 'bg-gradient-to-br from-rose-50 to-pink-100 text-rose-700 border-rose-200',
    slate: 'bg-gradient-to-br from-slate-100 to-sky-50 text-slate-700 border-slate-200',
  };
  const barCls = {
    blue: 'from-sky-400 to-cyan-500',
    green: 'from-emerald-400 to-teal-500',
    amber: 'from-amber-400 to-orange-400',
    red: 'from-rose-400 to-pink-500',
    slate: 'from-slate-300 to-sky-300',
  };
  return (
    <div className="card-hover relative overflow-hidden p-5">
      <div className={`absolute inset-x-0 top-0 h-1 bg-gradient-to-r ${barCls[tone] || barCls.blue}`} />
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-500">{label}</p>
          <p className="mt-2 text-2xl font-bold text-cryo-950">{value}</p>
          {sub && <p className="mt-1 text-xs text-slate-500 truncate">{sub}</p>}
        </div>
        {Icon && (
          <div className={`rounded-xl border p-2.5 shrink-0 ${iconCls[tone] || iconCls.blue}`}>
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
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-cryo-950/35 p-4 backdrop-blur-sm">
      <div className={`w-full ${wide ? 'max-w-2xl' : 'max-w-lg'} max-h-[90vh] overflow-y-auto rounded-2xl bg-white/95 border border-sky-200 shadow-2xl shadow-sky-900/15`}>
        <div className="sticky top-0 flex items-center justify-between border-b border-sky-100 bg-gradient-to-r from-sky-50 via-white to-cyan-50 px-6 py-4 rounded-t-2xl">
          <h3 className="text-base font-semibold text-cryo-950">{title}</h3>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            data-modal-close="true"
            className="rounded-xl p-1.5 text-slate-400 hover:bg-sky-100 hover:text-cryo-700 transition"
          >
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

export function formatLate(mins) {
  if (!mins || mins <= 0) return '—';
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return `${h}hr ${m} min`;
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
