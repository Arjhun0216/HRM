import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { CalendarDays, Check, X } from 'lucide-react';
import { employeeApi, leaveApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { PageLoader, EmptyState, StatusBadge } from '../../components/Ui';

export function LeavesAdminPage() {
  const [statusFilter, setStatusFilter] = useState('');
  const [items, setItems] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [loading, setLoading] = useState(true);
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

  const empMap = Object.fromEntries(employees.map((e) => [e.employeeId, e]));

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

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">Leave Requests</h1>
          <p className="text-sm text-slate-500">Requests are sent to both Team Leader and Manager — either one can approve or reject.</p>
        </div>
        <select className="input w-auto" value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All Statuses</option>
          <option value="PENDING">Pending</option>
          <option value="APPROVED">Approved</option>
          <option value="REJECTED">Rejected</option>
        </select>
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
                  <th className="px-5 py-3">Employee Name</th>
                  <th className="px-5 py-3">Type</th>
                  <th className="px-5 py-3">Dates</th>
                  <th className="px-5 py-3">Days</th>
                  <th className="px-5 py-3">Reason</th>
                  <th className="px-5 py-3">Status</th>
                  <th className="px-5 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-sky-100/70">
                {items.map((l) => {
                  const emp = empMap[l.internalEmployeeId];
                  const detailUrl = `/admin/employees/${encodeURIComponent(l.internalEmployeeId)}`;
                  return (
                    <tr key={l.id} className="hover:bg-sky-50/40">
                      <td className="px-5 py-3 font-mono font-semibold text-cryo-700 whitespace-nowrap">
                        <Link to={detailUrl} className="hover:underline">{l.internalEmployeeId}</Link>
                      </td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        <Link to={detailUrl} className="font-semibold text-cryo-950 hover:text-sky-700 hover:underline">
                          {emp?.fullName || l.internalEmployeeId}
                        </Link>
                      </td>
                      <td className="px-5 py-3">{l.leaveType}</td>
                      <td className="px-5 py-3 whitespace-nowrap">{l.startDate} → {l.endDate}</td>
                      <td className="px-5 py-3">{l.totalDays}</td>
                      <td className="px-5 py-3 text-slate-600 max-w-xs truncate" title={l.reason}>{l.reason}</td>
                      <td className="px-5 py-3"><StatusBadge value={l.status} /></td>
                      <td className="px-5 py-3 text-right space-x-1.5 whitespace-nowrap">
                        {l.status === 'PENDING' && (
                          <>
                            <button type="button" onClick={() => decide(l.id, true)} className="inline-flex items-center gap-1 rounded-xl bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-emerald-700 transition"><Check className="h-3.5 w-3.5" /> Approve</button>
                            <button type="button" onClick={() => decide(l.id, false)} className="inline-flex items-center gap-1 rounded-xl bg-rose-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-rose-700 transition"><X className="h-3.5 w-3.5" /> Reject</button>
                          </>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
