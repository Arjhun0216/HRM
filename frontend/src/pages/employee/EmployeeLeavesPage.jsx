import React, { useEffect, useState } from 'react';
import { CalendarDays, Plus, Info, Clock } from 'lucide-react';
import { leaveApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { useAuth } from '../../context/AuthContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge, Badge } from '../../components/Ui';

const EMPTY_FORM = {
  leaveType: 'CASUAL',
  durationType: 'FULL_DAY',
  startDate: '',
  endDate: '',
  halfDayStartTime: '09:30',
  halfDayEndTime: '13:30',
  reason: '',
};

export function EmployeeLeavesPage() {
  const [leaves, setLeaves] = useState([]);
  const [summary, setSummary] = useState(null);
  const [modalSummary, setModalSummary] = useState(null);
  const [loading, setLoading] = useState(true);
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState(EMPTY_FORM);
  const { showToast } = useToast();
  const { isDeptHead } = useAuth();

  async function load() {
    setLoading(true);
    try {
      const [l, s] = await Promise.all([leaveApi.myList(), leaveApi.mySummary()]);
      setLeaves(l);
      setSummary(s);
      setModalSummary(s);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, []);

  // Refresh available balance dynamically when user picks a start date (handles monthly/yearly/weekly cycles)
  useEffect(() => {
    if (!open || !form.startDate) return;
    leaveApi.mySummary(form.startDate).then(setModalSummary).catch(() => {});
  }, [open, form.startDate]);

  async function handleApply(e) {
    e.preventDefault();
    const isHalf = form.durationType === 'HALF_DAY';
    try {
      await leaveApi.apply({
        leaveType: form.leaveType,
        durationType: form.durationType,
        startDate: form.startDate,
        endDate: isHalf ? form.startDate : form.endDate,
        halfDayStartTime: isHalf ? form.halfDayStartTime : null,
        halfDayEndTime: isHalf ? form.halfDayEndTime : null,
        reason: form.reason,
      });
      showToast(
        isDeptHead
          ? 'Leave request submitted to Manager & Admin for approval.'
          : 'Leave request submitted (Step 1: Team Leader → Step 2: Manager).',
        'success',
      );
      setOpen(false);
      setForm(EMPTY_FORM);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  const balances = summary?.balances || [];
  const activeBalances = modalSummary?.balances || balances;
  const selectedBal = activeBalances.find((b) => b.leaveType === form.leaveType);
  const isHalfDay = form.durationType === 'HALF_DAY';

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">My Leaves & WFH</h1>
          <p className="text-sm text-slate-500">
            Leave Year: <strong>{summary?.leaveYearLabel || 'Mar–Feb'}</strong> ({summary?.leaveYearStart} to {summary?.leaveYearEnd})
            {summary?.employeeCategory === 'TRAINEE_INTERN' ? ' · Trainee / Intern Policy' : ' · Full-Time Policy'}
            {isDeptHead ? ' · Approved by Manager / Admin' : ' · 2-step approval (Team Leader → Manager)'}
          </p>
        </div>
        <button type="button" onClick={() => { setModalSummary(summary); setOpen(true); }} className="btn-primary">
          <Plus className="h-4 w-4" /> Apply Leave / WFH
        </button>
      </div>

      {loading ? <PageLoader /> : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {balances.map((b) => (
              <div key={b.leaveType} className={`card-hover p-5 border-t-4 ${b.eligible ? 'border-t-sky-500' : 'border-t-slate-300'}`}>
                <div className="flex items-center justify-between gap-2">
                  <p className="text-xs font-bold uppercase tracking-wider text-cryo-900">{b.label}</p>
                  <div className="flex items-center gap-1.5">
                    {b.custom && <Badge tone="amber">Custom</Badge>}
                    <Badge tone={b.eligible ? 'blue' : 'slate'}>{b.leaveType}</Badge>
                  </div>
                </div>
                {b.leaveType === 'OD' ? (
                  <p className="mt-2 text-sm font-semibold text-cyan-800">Counted as Present</p>
                ) : b.eligible ? (
                  <>
                    <p className="mt-2 text-2xl font-bold text-cryo-950">
                      {b.available} <span className="text-sm font-normal text-slate-500">/ {b.allocated} left</span>
                    </p>
                    <p className="text-xs text-slate-500 mt-1">
                      {b.cycle} · Used: {b.used} · Pending: {b.pending}
                    </p>
                  </>
                ) : (
                  <p className="mt-3 text-sm font-semibold text-slate-500">{b.cycle}</p>
                )}
              </div>
            ))}
          </div>

          <div className="card overflow-hidden">
            {leaves.length === 0 ? <EmptyState icon={CalendarDays} title="No leave applications yet" /> : (
              <div className="overflow-x-auto">
                <table className="min-w-full text-sm">
                  <thead className="table-head">
                    <tr>
                      <th className="px-5 py-3">Type</th>
                      <th className="px-5 py-3">Duration</th>
                      <th className="px-5 py-3">Dates</th>
                      <th className="px-5 py-3">Days</th>
                      <th className="px-5 py-3">Reason</th>
                      <th className="px-5 py-3">Status</th>
                      <th className="px-5 py-3">Note</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-sky-100/70">
                    {leaves.map((l) => (
                      <tr key={l.id} className="hover:bg-sky-50/40">
                        <td className="px-5 py-3"><Badge tone={l.leaveType === 'WFH' || l.leaveType === 'OD' ? 'cyan' : 'blue'}>{l.leaveType}</Badge></td>
                        <td className="px-5 py-3 whitespace-nowrap text-xs font-medium text-cryo-900">
                          {l.durationType === 'HALF_DAY' ? (
                            <span className="inline-flex items-center gap-1 rounded-lg bg-amber-50 border border-amber-200 px-2 py-0.5 text-amber-900">
                              <Clock className="h-3 w-3" /> Half Day ({l.halfDayStartTime || '—'}–{l.halfDayEndTime || '—'})
                            </span>
                          ) : (
                            'Full Day'
                          )}
                        </td>
                        <td className="px-5 py-3 whitespace-nowrap">
                          {l.durationType === 'HALF_DAY' ? l.startDate : `${l.startDate} → ${l.endDate}`}
                        </td>
                        <td className="px-5 py-3">{l.totalDays}</td>
                        <td className="px-5 py-3 text-slate-600">{l.reason}</td>
                        <td className="px-5 py-3 whitespace-nowrap">
                          <StatusBadge value={l.status} />
                          {l.teamLeadApprovedByEmail && l.status === 'PENDING_MANAGER' && (
                            <span className="block text-[10px] text-emerald-700 font-medium mt-0.5">TL Approved ✓</span>
                          )}
                        </td>
                        <td className="px-5 py-3 text-xs text-slate-500">{l.reviewNote || '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}

      <Modal open={open} onClose={() => setOpen(false)} title="Apply for Leave / WFH / OD">
        <form onSubmit={handleApply} className="space-y-4">
          <div>
            <label className="block text-sm font-medium text-cryo-900 mb-1">Leave Type</label>
            <select className="input" value={form.leaveType} onChange={(e) => setForm({ ...form, leaveType: e.target.value })}>
              <option value="CASUAL">Casual Leave (2 / month)</option>
              <option value="SICK">Sick Leave (10 / year, Mar–Feb)</option>
              <option value="WFH" disabled={summary?.wfhEligible === false}>
                Work From Home {summary?.wfhEligible === false ? '(Not eligible for Trainee/Intern)' : '(2 / week)'}
              </option>
              <option value="OD">On Duty — OD (counted as Present)</option>
            </select>
          </div>

          {/* Full Day / Half Day Duration Selector */}
          <div>
            <label className="block text-sm font-medium text-cryo-900 mb-1.5">Leave Duration</label>
            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => setForm({ ...form, durationType: 'FULL_DAY' })}
                className={`rounded-xl border px-3 py-2 text-sm font-semibold transition ${
                  !isHalfDay
                    ? 'border-sky-500 bg-sky-50 text-cryo-900 ring-1 ring-sky-400'
                    : 'border-sky-200 bg-white text-slate-600 hover:bg-sky-50/50'
                }`}
              >
                Full Day
              </button>
              <button
                type="button"
                onClick={() => setForm({ ...form, durationType: 'HALF_DAY', endDate: form.startDate })}
                className={`rounded-xl border px-3 py-2 text-sm font-semibold transition ${
                  isHalfDay
                    ? 'border-sky-500 bg-sky-50 text-cryo-900 ring-1 ring-sky-400'
                    : 'border-sky-200 bg-white text-slate-600 hover:bg-sky-50/50'
                }`}
              >
                Half Day (0.5 day)
              </button>
            </div>
          </div>

          {/* Half-Day Timing Inputs + Quick Presets */}
          {isHalfDay && (
            <div className="rounded-xl border border-sky-200 bg-sky-50/60 p-3.5 space-y-3">
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-xs font-semibold text-cryo-900">Quick session:</span>
                <button
                  type="button"
                  onClick={() => setForm({ ...form, halfDayStartTime: '09:30', halfDayEndTime: '13:30' })}
                  className="rounded-full border border-sky-200 bg-white px-2.5 py-1 text-xs font-medium text-cryo-800 hover:bg-sky-100"
                >
                  Morning (09:30 – 13:30)
                </button>
                <button
                  type="button"
                  onClick={() => setForm({ ...form, halfDayStartTime: '14:00', halfDayEndTime: '18:00' })}
                  className="rounded-full border border-sky-200 bg-white px-2.5 py-1 text-xs font-medium text-cryo-800 hover:bg-sky-100"
                >
                  Afternoon (14:00 – 18:00)
                </button>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-medium text-slate-700 mb-1">From Time</label>
                  <input
                    type="time"
                    required
                    className="input"
                    value={form.halfDayStartTime}
                    onChange={(e) => setForm({ ...form, halfDayStartTime: e.target.value })}
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-slate-700 mb-1">To Time</label>
                  <input
                    type="time"
                    required
                    className="input"
                    value={form.halfDayEndTime}
                    onChange={(e) => setForm({ ...form, halfDayEndTime: e.target.value })}
                  />
                </div>
              </div>
            </div>
          )}

          {/* Live Available Leave Banner for selected leave type */}
          {selectedBal && (
            <div className={`rounded-xl border px-4 py-3 text-xs flex items-start gap-2.5 ${
              selectedBal.leaveType === 'OD'
                ? 'border-cyan-200 bg-cyan-50 text-cyan-900'
                : selectedBal.eligible && selectedBal.available > 0
                  ? 'border-sky-200 bg-sky-50 text-cryo-900'
                  : 'border-rose-200 bg-rose-50 text-rose-800'
            }`}>
              <Info className="h-4 w-4 shrink-0 mt-0.5" />
              <div>
                <p className="font-semibold">
                  {selectedBal.leaveType === 'OD'
                    ? 'On Duty (OD) is counted as PRESENT once approved (no quota limit).'
                    : selectedBal.eligible
                      ? `Available ${selectedBal.label}: ${selectedBal.available} day(s) left out of ${selectedBal.allocated}`
                      : `${selectedBal.label} is not eligible for Trainee / Intern accounts.`}
                </p>
                {selectedBal.eligible && selectedBal.leaveType !== 'OD' && (
                  <p className="mt-0.5 opacity-80">
                    Cycle: {selectedBal.cycle} · Used: {selectedBal.used} · Pending: {selectedBal.pending}
                  </p>
                )}
              </div>
            </div>
          )}

          <div className={`grid gap-3 ${isHalfDay ? 'grid-cols-1' : 'grid-cols-2'}`}>
            <div>
              <label className="block text-sm font-medium text-slate-700 mb-1">{isHalfDay ? 'Date' : 'Start Date'}</label>
              <input
                type="date"
                required
                className="input"
                value={form.startDate}
                onChange={(e) => setForm({ ...form, startDate: e.target.value, endDate: isHalfDay ? e.target.value : form.endDate })}
              />
            </div>
            {!isHalfDay && (
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">End Date</label>
                <input
                  type="date"
                  required
                  className="input"
                  value={form.endDate}
                  onChange={(e) => setForm({ ...form, endDate: e.target.value })}
                />
              </div>
            )}
          </div>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">Reason</label>
            <textarea required rows={3} className="input" value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setOpen(false)} className="btn-secondary">Cancel</button>
            <button type="submit" disabled={selectedBal && !selectedBal.eligible} className="btn-primary">Submit Request</button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
