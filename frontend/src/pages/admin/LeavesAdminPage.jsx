import React, { useEffect, useState } from 'react';
import { CalendarDays, Check, X, Plus } from 'lucide-react';
import { employeeApi, leaveApi } from '../../api/services';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge } from '../../components/Ui';

export function LeavesAdminPage() {
  const { isManager } = useAuth();
  const [statusFilter, setStatusFilter] = useState('');
  const [items, setItems] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [loading, setLoading] = useState(true);
  const [balModal, setBalModal] = useState(false);
  const [balForm, setBalForm] = useState({ internalEmployeeId: '', year: new Date().getFullYear(), leaveType: 'CASUAL', allocatedDays: 12 });
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const [leaves, emps] = await Promise.all([
        leaveApi.listAll(statusFilter || undefined),
        employeeApi.list(),
      ]);
      setItems(leaves);
      setEmployees(emps);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, [statusFilter]);

  async function decide(id, approve) {
    const note = window.prompt(approve ? 'Optional approval note:' : 'Reason for rejection:') ?? '';
    try {
      if (approve) await leaveApi.approve(id, note);
      else await leaveApi.reject(id, note);
      showToast(`Leave ${approve ? 'approved' : 'rejected'}.`, 'success');
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleAllocate(e) {
    e.preventDefault();
    try {
      await leaveApi.allocateBalance({
        ...balForm,
        year: Number(balForm.year),
        allocatedDays: Number(balForm.allocatedDays),
      });
      showToast('Leave balance allocated.', 'success');
      setBalModal(false);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">{isManager ? 'Leave Administration' : 'Team Leave Requests'}</h1>
          <p className="text-sm text-slate-500">Review employee applications and manage leave approvals.</p>
        </div>
        <div className="flex gap-2">
          <select className="input w-auto" value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            <option value="">All Statuses</option>
            <option value="PENDING">Pending</option>
            <option value="APPROVED">Approved</option>
            <option value="REJECTED">Rejected</option>
          </select>
          {isManager && (
            <button type="button" onClick={() => { setBalForm({ ...balForm, internalEmployeeId: employees[0]?.employeeId || '' }); setBalModal(true); }} className="btn-primary">
              <Plus className="h-4 w-4" /> Allocate Balance
            </button>
          )}
        </div>
      </div>

      <div className="card overflow-hidden">
        {loading ? <PageLoader /> : items.length === 0 ? (
          <EmptyState icon={CalendarDays} title="No leave requests found" />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="table-head">
                <tr>
                  <th className="px-5 py-3">Employee ID</th>
                  <th className="px-5 py-3">Type</th>
                  <th className="px-5 py-3">Dates</th>
                  <th className="px-5 py-3">Days</th>
                  <th className="px-5 py-3">Reason</th>
                  <th className="px-5 py-3">Status</th>
                  <th className="px-5 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {items.map((l) => (
                  <tr key={l.id}>
                    <td className="px-5 py-3 font-mono font-semibold text-cryo-700">{l.internalEmployeeId}</td>
                    <td className="px-5 py-3">{l.leaveType}</td>
                    <td className="px-5 py-3 whitespace-nowrap">{l.startDate} → {l.endDate}</td>
                    <td className="px-5 py-3">{l.totalDays}</td>
                    <td className="px-5 py-3 text-slate-600 max-w-xs truncate">{l.reason}</td>
                    <td className="px-5 py-3"><StatusBadge value={l.status} /></td>
                    <td className="px-5 py-3 text-right space-x-1.5 whitespace-nowrap">
                      {l.status === 'PENDING' && (
                        <>
                          <button type="button" onClick={() => decide(l.id, true)} className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 px-2.5 py-1 text-xs font-semibold text-white hover:bg-emerald-700"><Check className="h-3.5 w-3.5" /> Approve</button>
                          <button type="button" onClick={() => decide(l.id, false)} className="inline-flex items-center gap-1 rounded-lg bg-rose-600 px-2.5 py-1 text-xs font-semibold text-white hover:bg-rose-700"><X className="h-3.5 w-3.5" /> Reject</button>
                        </>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <Modal open={balModal} onClose={() => setBalModal(false)} title="Allocate Leave Balance">
        <form onSubmit={handleAllocate} className="space-y-4">
          <div><label className="block text-sm font-medium text-slate-700 mb-1">Employee</label>
            <select required className="input" value={balForm.internalEmployeeId} onChange={(e) => setBalForm({ ...balForm, internalEmployeeId: e.target.value })}>
              {employees.map((e) => <option key={e.id} value={e.employeeId}>{e.employeeId} — {e.fullName}</option>)}
            </select></div>
          <div className="grid grid-cols-3 gap-3">
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Year</label>
              <input type="number" required className="input" value={balForm.year} onChange={(e) => setBalForm({ ...balForm, year: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Type</label>
              <select className="input" value={balForm.leaveType} onChange={(e) => setBalForm({ ...balForm, leaveType: e.target.value })}>
                <option value="CASUAL">CASUAL</option><option value="SICK">SICK</option><option value="EARNED">EARNED</option>
              </select></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Days</label>
              <input type="number" min={0} step="0.5" required className="input" value={balForm.allocatedDays} onChange={(e) => setBalForm({ ...balForm, allocatedDays: e.target.value })} /></div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setBalModal(false)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Save Balance</button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
