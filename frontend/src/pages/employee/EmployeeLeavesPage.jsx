import React, { useEffect, useState } from 'react';
import { CalendarDays, Plus } from 'lucide-react';
import { leaveApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge } from '../../components/Ui';

export function EmployeeLeavesPage() {
  const [leaves, setLeaves] = useState([]);
  const [balances, setBalances] = useState([]);
  const [loading, setLoading] = useState(true);
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState({ leaveType: 'CASUAL', startDate: '', endDate: '', reason: '' });
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const [l, b] = await Promise.all([leaveApi.myList(), leaveApi.myBalances()]);
      setLeaves(l);
      setBalances(b);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, []);

  async function handleApply(e) {
    e.preventDefault();
    try {
      await leaveApi.apply(form);
      showToast('Leave application submitted.', 'success');
      setOpen(false);
      setForm({ leaveType: 'CASUAL', startDate: '', endDate: '', reason: '' });
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold text-slate-900">My Leaves</h1>
          <p className="text-sm text-slate-500">Check your balance, apply for leave, and track approval status.</p>
        </div>
        <button type="button" onClick={() => setOpen(true)} className="btn-primary"><Plus className="h-4 w-4" /> Apply Leave</button>
      </div>

      {loading ? <PageLoader /> : (
        <>
          {balances.length > 0 && (
            <div className="grid gap-4 sm:grid-cols-3">
              {balances.map((b) => {
                const avail = b.allocatedDays - b.usedDays - b.pendingDays;
                return (
                  <div key={b.id} className="card p-5">
                    <p className="text-xs font-semibold uppercase text-slate-500">{b.leaveType} ({b.year})</p>
                    <p className="mt-2 text-2xl font-bold text-slate-900">{avail} <span className="text-sm font-normal text-slate-500">left</span></p>
                    <p className="text-xs text-slate-500 mt-1">Allocated: {b.allocatedDays} · Used: {b.usedDays} · Pending: {b.pendingDays}</p>
                  </div>
                );
              })}
            </div>
          )}

          <div className="card overflow-hidden">
            {leaves.length === 0 ? <EmptyState icon={CalendarDays} title="No leave applications yet" /> : (
              <div className="overflow-x-auto">
                <table className="min-w-full text-sm">
                  <thead className="bg-slate-50 border-b border-slate-200 text-left text-xs uppercase text-slate-500">
                    <tr>
                      <th className="px-5 py-3">Type</th>
                      <th className="px-5 py-3">Dates</th>
                      <th className="px-5 py-3">Days</th>
                      <th className="px-5 py-3">Reason</th>
                      <th className="px-5 py-3">Status</th>
                      <th className="px-5 py-3">Note</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {leaves.map((l) => (
                      <tr key={l.id}>
                        <td className="px-5 py-3 font-medium">{l.leaveType}</td>
                        <td className="px-5 py-3 whitespace-nowrap">{l.startDate} → {l.endDate}</td>
                        <td className="px-5 py-3">{l.totalDays}</td>
                        <td className="px-5 py-3 text-slate-600">{l.reason}</td>
                        <td className="px-5 py-3"><StatusBadge value={l.status} /></td>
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

      <Modal open={open} onClose={() => setOpen(false)} title="Apply for Leave">
        <form onSubmit={handleApply} className="space-y-4">
          <div><label className="block text-sm font-medium text-slate-700 mb-1">Leave Type</label>
            <select className="input" value={form.leaveType} onChange={(e) => setForm({ ...form, leaveType: e.target.value })}>
              <option value="CASUAL">CASUAL</option><option value="SICK">SICK</option>
              <option value="EARNED">EARNED</option><option value="UNPAID">UNPAID</option>
            </select></div>
          <div className="grid grid-cols-2 gap-3">
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Start Date</label>
              <input type="date" required className="input" value={form.startDate} onChange={(e) => setForm({ ...form, startDate: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">End Date</label>
              <input type="date" required className="input" value={form.endDate} onChange={(e) => setForm({ ...form, endDate: e.target.value })} /></div>
          </div>
          <div><label className="block text-sm font-medium text-slate-700 mb-1">Reason</label>
            <textarea required rows={3} className="input" value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} /></div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setOpen(false)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Submit Request</button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
