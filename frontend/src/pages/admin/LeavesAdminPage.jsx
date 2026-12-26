import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { CalendarDays, Check, X, Info, Plus, ShieldCheck, Clock } from 'lucide-react';
import { departmentApi, employeeApi, leaveApi } from '../../api/services';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge, Badge } from '../../components/Ui';

export function LeavesAdminPage() {
  const [statusFilter, setStatusFilter] = useState('');
  const [items, setItems] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [balanceView, setBalanceView] = useState(null);
  const [loadingBalance, setLoadingBalance] = useState(false);
  const { showToast } = useToast();
  const { user, isManager, isDeptHead } = useAuth();

  async function load() {
    setLoading(true);
    try {
      const [leaves, emps, depts] = await Promise.all([
        leaveApi.listAll(statusFilter || undefined),
        employeeApi.list(),
        departmentApi.list(),
      ]);
      setItems(leaves);
      setEmployees(emps);
      setDepartments(depts);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, [statusFilter]);

  const empMap = Object.fromEntries(employees.map((e) => [e.employeeId, e]));
  const teamLeadIds = new Set(
    departments.map((d) => d.headEmployeeId?.trim().toUpperCase()).filter(Boolean),
  );
  const isTeamLeadRequest = (employeeId) => {
    const id = employeeId?.trim().toUpperCase();
    if (!id) return false;
    return teamLeadIds.has(id) || (isDeptHead && user?.employeeId?.trim().toUpperCase() === id);
  };

  async function openLeaveBalance(req) {
    setLoadingBalance(true);
    setBalanceView({ request: req, data: null });
    try {
      const data = await leaveApi.employeeSummary(req.internalEmployeeId, req.startDate, req.id);
      setBalanceView({ request: req, data });
    } catch (err) {
      showToast(getErrorMessage(err, 'Could not fetch leave balance.'), 'error');
      setBalanceView(null);
    } finally {
      setLoadingBalance(false);
    }
  }

  async function decide(id, approve, isStep1) {
    const note = window.prompt(approve ? 'Optional approval note:' : 'Reason for rejection:') ?? '';
    try {
      if (approve) await leaveApi.approve(id, note);
      else await leaveApi.reject(id, note);
      showToast(
        approve
          ? (isStep1 ? 'Step 1 approved — sent to Manager for final approval.' : 'Leave finally approved.')
          : 'Leave rejected.',
        'success',
      );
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
          <p className="text-sm text-slate-500">
            2-step approval: Team Leader (Step 1) → Manager / HR Admin (Final). Click any type badge for balance.
          </p>
        </div>
        <div className="flex items-center gap-2.5 flex-wrap">
          {(isDeptHead || (user?.role === 'MANAGER' && user?.employeeId)) && (
            <Link to="/admin/my-leaves" className="btn-primary">
              <Plus className="h-4 w-4" /> Apply My Leave
            </Link>
          )}
          <select className="input w-auto" value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            <option value="">All Statuses</option>
            <option value="PENDING">Pending (Step 1 · TL)</option>
            <option value="PENDING_MANAGER">Awaiting Manager (Step 2)</option>
            <option value="APPROVED">Approved</option>
            <option value="REJECTED">Rejected</option>
          </select>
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
                  <th className="px-5 py-3">Employee Name</th>
                  <th className="px-5 py-3">Type (click for balance)</th>
                  <th className="px-5 py-3">Duration & Dates</th>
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
                  const isTlReq = isTeamLeadRequest(l.internalEmployeeId);
                  const canTlAct = !isManager && l.status === 'PENDING' && !isTlReq;
                  const canMgrAct = isManager && (l.status === 'PENDING' || l.status === 'PENDING_MANAGER');
                  const waitingMgrOnly = !isManager && (l.status === 'PENDING_MANAGER' || (l.status === 'PENDING' && isTlReq));
                  return (
                    <tr key={l.id} className="hover:bg-sky-50/40">
                      <td className="px-5 py-3 font-mono font-semibold text-cryo-700 whitespace-nowrap">
                        <Link to={detailUrl} className="hover:underline">{l.internalEmployeeId}</Link>
                      </td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        <div className="flex items-center gap-2">
                          <Link to={detailUrl} className="font-semibold text-cryo-950 hover:text-sky-700 hover:underline">
                            {emp?.fullName || l.internalEmployeeId}
                          </Link>
                          {isTlReq && <Badge tone="cyan">Team Lead</Badge>}
                        </div>
                      </td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        <button
                          type="button"
                          onClick={() => openLeaveBalance(l)}
                          title="Click to check available leave balance"
                          className="inline-flex items-center gap-1 hover:scale-105 transition-transform cursor-pointer"
                        >
                          <Badge tone={l.leaveType === 'WFH' || l.leaveType === 'OD' ? 'cyan' : 'blue'}>
                            {l.leaveType} <Info className="h-3 w-3 opacity-75" />
                          </Badge>
                        </button>
                      </td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        {l.durationType === 'HALF_DAY' ? (
                          <div>
                            <span className="font-medium text-cryo-950">{l.startDate}</span>
                            <span className="mt-0.5 flex items-center gap-1 text-[11px] font-semibold text-amber-800">
                              <Clock className="h-3 w-3" /> Half Day ({l.halfDayStartTime || '—'}–{l.halfDayEndTime || '—'})
                            </span>
                          </div>
                        ) : (
                          <div>
                            <span>{l.startDate} → {l.endDate}</span>
                            <span className="block text-[11px] text-slate-400">Full Day</span>
                          </div>
                        )}
                      </td>
                      <td className="px-5 py-3">{l.totalDays}</td>
                      <td className="px-5 py-3 text-slate-600 max-w-xs truncate" title={l.reason}>{l.reason}</td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        <StatusBadge value={l.status} />
                        {l.teamLeadApprovedByEmail && (l.status === 'PENDING_MANAGER' || l.status === 'APPROVED') && (
                          <span className="block text-[10px] text-emerald-700 font-medium mt-0.5">
                            TL ✓ {l.managerApprovedByEmail ? '· Mgr ✓' : ''}
                          </span>
                        )}
                      </td>
                      <td className="px-5 py-3 text-right space-x-1.5 whitespace-nowrap">
                        {waitingMgrOnly ? (
                          <span className="inline-flex items-center gap-1 rounded-full border border-sky-200 bg-sky-50 px-2.5 py-1 text-xs font-medium text-cryo-800">
                            <ShieldCheck className="h-3.5 w-3.5 text-sky-600" />
                            Manager approval required
                          </span>
                        ) : canTlAct ? (
                          <>
                            <button type="button" onClick={() => decide(l.id, true, true)} className="inline-flex items-center gap-1 rounded-xl bg-sky-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-sky-700 transition">
                              <Check className="h-3.5 w-3.5" /> Approve (Step 1)
                            </button>
                            <button type="button" onClick={() => decide(l.id, false, true)} className="inline-flex items-center gap-1 rounded-xl bg-rose-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-rose-700 transition">
                              <X className="h-3.5 w-3.5" /> Reject
                            </button>
                          </>
                        ) : canMgrAct ? (
                          <>
                            <button type="button" onClick={() => decide(l.id, true, false)} className="inline-flex items-center gap-1 rounded-xl bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-emerald-700 transition">
                              <Check className="h-3.5 w-3.5" /> {l.status === 'PENDING_MANAGER' ? 'Final Approve' : 'Approve'}
                            </button>
                            <button type="button" onClick={() => decide(l.id, false, false)} className="inline-flex items-center gap-1 rounded-xl bg-rose-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-rose-700 transition">
                              <X className="h-3.5 w-3.5" /> Reject
                            </button>
                          </>
                        ) : null}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Approver Available Leave Balance Modal */}
      <Modal
        open={Boolean(balanceView)}
        onClose={() => setBalanceView(null)}
        title={balanceView ? `Available Leave Balance — ${balanceView.data?.fullName || balanceView.request.internalEmployeeId}` : ''}
      >
        {loadingBalance || !balanceView?.data ? (
          <PageLoader />
        ) : (
          <div className="space-y-4">
            <div className="rounded-xl bg-sky-50 border border-sky-200 px-4 py-3 text-xs text-cryo-900">
              <p className="font-semibold">
                {balanceView.data.fullName} ({balanceView.data.employeeId}) · {balanceView.data.employeeCategory === 'TRAINEE_INTERN' ? 'Trainee / Intern' : 'Full-Time'}
              </p>
              <p className="mt-0.5 text-slate-600">
                Leave Year: <strong>{balanceView.data.leaveYearLabel}</strong> ({balanceView.data.leaveYearStart} to {balanceView.data.leaveYearEnd}) · Requesting <strong>{balanceView.request.totalDays} day(s)</strong> of <strong>{balanceView.request.leaveType}</strong>
              </p>
            </div>

            <div className="space-y-2.5">
              {(balanceView.data.balances || []).map((b) => {
                const isSelected = b.leaveType === balanceView.request.leaveType;
                return (
                  <div
                    key={b.leaveType}
                    className={`rounded-xl border p-4 flex items-center justify-between gap-3 ${
                      isSelected ? 'border-sky-400 bg-sky-50/70 ring-1 ring-sky-300' : 'border-sky-100 bg-white'
                    }`}
                  >
                    <div>
                      <p className="text-sm font-bold text-cryo-950 flex items-center gap-2">
                        {b.label}
                        {isSelected && <Badge tone="blue">Requested</Badge>}
                      </p>
                      <p className="text-xs text-slate-500 mt-0.5">
                        {b.eligible ? `${b.cycle} · Used: ${b.used} · Pending: ${b.pending}` : b.cycle}
                      </p>
                    </div>
                    <div className="text-right shrink-0">
                      {b.leaveType === 'OD' ? (
                        <Badge tone="cyan">Present</Badge>
                      ) : b.eligible ? (
                        <p className="text-lg font-bold text-cryo-950">
                          {b.available} <span className="text-xs font-normal text-slate-500">/ {b.allocated}</span>
                        </p>
                      ) : (
                        <Badge tone="slate">Not Eligible</Badge>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
}
