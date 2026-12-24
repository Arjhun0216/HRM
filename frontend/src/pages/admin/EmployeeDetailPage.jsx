import React, { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ArrowLeft, Printer, Download, Clock, Coffee, UserCheck, Building2, Edit3 } from 'lucide-react';
import {
  ResponsiveContainer, PieChart, Pie, Cell, Tooltip, Legend,
  BarChart, Bar, XAxis, YAxis, CartesianGrid,
} from 'recharts';
import { reportApi, leaveApi } from '../../api/services';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, StatCard, StatusBadge, Badge, EmptyState, formatMinutes } from '../../components/Ui';
import { ReportHeader, COMPANY_NAME, COMPANY_ADDRESS } from '../../components/ReportHeader';

function defaultRange() {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return { from: `${y}-${m}-01`, to: `${y}-${m}-${d}` };
}

function downloadEmpCsv(report) {
  const emp = report.employee;
  const lines = [
    [COMPANY_NAME],
    [COMPANY_ADDRESS],
    [`Attendance Sheet for Time Period ${report.periodLabel} - ${emp.fullName} (${emp.employeeId})`],
    [],
    ['S.No', 'Date', 'Present/Absent', 'Logged In Time', 'Logged Out Time', 'Work Duration', 'Break Duration'],
    ...(report.rows || []).map((r) => [
      r.sNo,
      r.date,
      r.statusLabel,
      r.loginTime,
      r.logoutTime,
      formatMinutes(r.workMinutes),
      `${r.breakMinutes}m`,
    ]),
  ];
  const csv = lines.map((row) => row.map((v) => `"${String(v ?? '').replace(/"/g, '""')}"`).join(',')).join('\n');
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${emp.employeeId}_${emp.fullName.replace(/\s+/g, '_')}_Report_${report.from}_to_${report.to}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

export function EmployeeDetailPage() {
  const { employeeId } = useParams();
  const navigate = useNavigate();
  const initial = defaultRange();
  const [from, setFrom] = useState(initial.from);
  const [to, setTo] = useState(initial.to);
  const [report, setReport] = useState(null);
  const [leaveSummary, setLeaveSummary] = useState(null);
  const [quotaOpen, setQuotaOpen] = useState(false);
  const [quotaForm, setQuotaForm] = useState({ casualMonthlyQuota: '', sickYearlyQuota: '', wfhWeeklyQuota: '' });
  const [savingQuota, setSavingQuota] = useState(false);
  const [loading, setLoading] = useState(true);
  const { user, isManager, isDeptHead } = useAuth();
  const { showToast } = useToast();

  function openQuotaModal() {
    const cq = leaveSummary?.customQuotas || {};
    setQuotaForm({
      casualMonthlyQuota: cq.casualMonthlyQuota ?? '',
      sickYearlyQuota: cq.sickYearlyQuota ?? '',
      wfhWeeklyQuota: cq.wfhWeeklyQuota ?? '',
    });
    setQuotaOpen(true);
  }

  async function handleSaveQuota(e) {
    e.preventDefault();
    setSavingQuota(true);
    try {
      const parseOpt = (v) => (v === '' || v === null || v === undefined ? null : Number(v));
      const updated = await leaveApi.updateEmployeeQuota(employeeId, {
        casualMonthlyQuota: parseOpt(quotaForm.casualMonthlyQuota),
        sickYearlyQuota: parseOpt(quotaForm.sickYearlyQuota),
        wfhWeeklyQuota: parseOpt(quotaForm.wfhWeeklyQuota),
      });
      setLeaveSummary(updated);
      setQuotaOpen(false);
      showToast('Granted leave quota updated.', 'success');
    } catch (err) {
      showToast(getErrorMessage(err, 'Could not update granted leaves.'), 'error');
    } finally {
      setSavingQuota(false);
    }
  }

  const canEditQuota = isManager || (isDeptHead && user?.employeeId?.toUpperCase() !== employeeId?.toUpperCase());

  async function load() {
    setLoading(true);
    try {
      const [rep, lSum] = await Promise.all([
        reportApi.employee(employeeId, { from, to }),
        leaveApi.employeeSummary(employeeId).catch(() => null),
      ]);
      setReport(rep);
      setLeaveSummary(lSum);
    } catch (err) {
      showToast(getErrorMessage(err, 'Failed to load employee report.'), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, [employeeId, from, to]);

  if (loading && !report) return <PageLoader />;
  if (!report) return <EmptyState icon={Clock} title="Employee report unavailable" />;

  const emp = report.employee || {};
  const summary = report.summary || {};
  const pieData = (report.attendancePie || []).filter((p) => p.value > 0);
  const chartData = report.dailyChartData || [];

  const InfoItem = ({ label, value }) => (
    <div>
      <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">{label}</p>
      <p className="mt-0.5 text-sm font-medium text-cryo-950">{value || '—'}</p>
    </div>
  );

  return (
    <div className="space-y-6">
      {/* Toolbar (hidden in PDF print) */}
      <div className="no-print flex flex-col lg:flex-row lg:items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <button type="button" onClick={() => navigate(-1)} className="btn-secondary px-3 py-2">
            <ArrowLeft className="h-4 w-4" />
          </button>
          <div>
            <h1 className="text-2xl font-bold text-cryo-950">{emp.fullName}</h1>
            <p className="text-xs text-slate-500">
              <span className="font-mono font-semibold text-cryo-700">{emp.employeeId}</span> · {emp.designation}
              {emp.departmentId && (
                <>
                  {' '}·{' '}
                  <Link to={`/admin/departments/${emp.departmentId}`} className="text-sky-700 hover:underline inline-flex items-center gap-1">
                    <Building2 className="h-3 w-3" /> {emp.departmentName}
                  </Link>
                </>
              )}
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} className="input w-auto" />
          <span className="text-xs text-slate-500 font-medium">to</span>
          <input type="date" value={to} onChange={(e) => setTo(e.target.value)} className="input w-auto" />
          <button type="button" onClick={() => downloadEmpCsv(report)} className="btn-secondary">
            <Download className="h-4 w-4" /> CSV
          </button>
          <button type="button" onClick={() => window.print()} className="btn-primary">
            <Printer className="h-4 w-4" /> Download PDF
          </button>
        </div>
      </div>

      {/* Employee Details Card */}
      <div className="no-print card p-6 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
        <InfoItem label="Employee ID" value={emp.employeeId} />
        <InfoItem label="Machine ID" value={emp.machineUserId ? `#${emp.machineUserId}` : 'Not linked'} />
        <InfoItem label="Email" value={emp.email} />
        <InfoItem label="Phone" value={emp.phone} />
        <InfoItem label="Department" value={emp.departmentName} />
        <InfoItem label="Designation" value={emp.designation} />
        <InfoItem label="Employment Type" value={emp.employmentType === 'INTERN' ? 'Intern / Trainee' : 'Employee (Full Time)'} />
        <InfoItem label="Joining Date" value={emp.joiningDate} />
        <InfoItem label="Address" value={[emp.address?.street, emp.address?.city, emp.address?.state, emp.address?.postalCode].filter(Boolean).join(', ')} />
        <InfoItem
          label="Bank Details"
          value={emp.bankDetails?.accountNumber
            ? `${emp.bankDetails.bankName || ''} (${emp.bankDetails.branchName || ''}) · A/C ${emp.bankDetails.accountNumber} · ${emp.bankDetails.ifscCode || ''}`
            : null}
        />
      </div>

      {/* Available Leave Slots (hidden when downloading/printing PDF report) */}
      {leaveSummary?.balances?.length > 0 && (
        <div className="no-print space-y-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-sm font-bold text-cryo-950">
              Available Leave Slots ({leaveSummary.leaveYearLabel})
            </h2>
            <div className="flex flex-wrap items-center gap-3">
              <span className="text-xs text-slate-500">
                {leaveSummary.leaveYearStart} to {leaveSummary.leaveYearEnd} · {leaveSummary.employeeCategory === 'TRAINEE_INTERN' ? 'Trainee / Intern' : 'Full-Time'}
              </span>
              {canEditQuota && (
                <button type="button" onClick={openQuotaModal} className="btn-secondary text-xs px-3 py-1.5">
                  <Edit3 className="h-3.5 w-3.5" /> Edit Granted Leaves
                </button>
              )}
            </div>
          </div>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {leaveSummary.balances.map((b) => (
              <div key={b.leaveType} className={`card p-4 border-t-4 ${b.eligible ? 'border-t-sky-500' : 'border-t-slate-300'}`}>
                <div className="flex items-center justify-between gap-2">
                  <p className="text-xs font-bold uppercase tracking-wider text-cryo-900">{b.label}</p>
                  <div className="flex items-center gap-1">
                    {b.custom && <Badge tone="amber">Custom</Badge>}
                    <Badge tone={b.eligible ? 'blue' : 'slate'}>{b.leaveType}</Badge>
                  </div>
                </div>
                {b.leaveType === 'OD' ? (
                  <p className="mt-2 text-sm font-semibold text-cyan-800">Counted as Present</p>
                ) : b.eligible ? (
                  <>
                    <p className="mt-1.5 text-xl font-bold text-cryo-950">
                      {b.available} <span className="text-xs font-normal text-slate-500">/ {b.allocated} left</span>
                    </p>
                    <p className="text-[11px] text-slate-500 mt-0.5">
                      {b.cycle} · Used: {b.used} · Pending: {b.pending}
                    </p>
                  </>
                ) : (
                  <p className="mt-2 text-xs font-semibold text-slate-500">{b.cycle}</p>
                )}
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Formal Printable Employee Attendance Report */}
      <div className="card print-area p-6">
        <ReportHeader
          periodLabel={report.periodLabel}
          subjectLabel="Employee"
          subjectValue={`${emp.fullName} (${emp.employeeId})`}
          metaLine={`${emp.designation} · ${emp.departmentName} · Working Days: ${report.totalWorkingDays}`}
        />

        {(!report.rows || report.rows.length === 0) ? (
          <EmptyState icon={Clock} title="No days in selected period" />
        ) : (
          <div className="overflow-x-auto rounded-xl border border-sky-200/80">
            <table className="min-w-full text-sm">
              <thead className="table-head">
                <tr>
                  <th className="px-4 py-3 text-center w-16">S.No</th>
                  <th className="px-4 py-3">Date</th>
                  <th className="px-4 py-3 text-center">Present / Absent</th>
                  <th className="px-4 py-3 text-center">Logged In Time</th>
                  <th className="px-4 py-3 text-center">Logged Out Time</th>
                  <th className="px-4 py-3 text-center">Work Duration</th>
                  <th className="px-4 py-3 text-center">Break Duration</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-sky-100/80">
                {report.rows.map((row) => (
                  <tr key={row.isoDate} className="hover:bg-sky-50/40">
                    <td className="px-4 py-2.5 text-center text-slate-600">{row.sNo}</td>
                    <td className="px-4 py-2.5 font-mono font-medium text-cryo-950">{row.date}</td>
                    <td className="px-4 py-2.5 text-center"><StatusBadge value={row.status} /></td>
                    <td className="px-4 py-2.5 text-center text-emerald-700 font-medium">{row.loginTime}</td>
                    <td className="px-4 py-2.5 text-center text-cryo-700 font-medium">{row.logoutTime}</td>
                    <td className="px-4 py-2.5 text-center font-semibold text-cryo-950">{formatMinutes(row.workMinutes)}</td>
                    <td className="px-4 py-2.5 text-center text-amber-700">{row.breakMinutes > 0 ? `${row.breakMinutes}m` : '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Analytics KPIs (hidden when downloading/printing PDF report) */}
      <div className="no-print grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard icon={UserCheck} label="Attendance %" value={`${summary.attendancePct ?? 0}%`} sub={`${summary.presentDays ?? 0}P · ${summary.absentDays ?? 0}A · ${summary.leaveDays ?? 0}L`} tone="blue" />
        <StatCard icon={Clock} label="Total Work Hours" value={formatMinutes(summary.totalWorkMinutes)} sub={`${summary.totalDays ?? 0} working days`} tone="green" />
        <StatCard icon={Clock} label="Avg Logged-In Time" value={summary.avgLoginTime || '—'} tone="slate" />
        <StatCard icon={Coffee} label="Avg Break Duration" value={`${summary.avgBreakMinutes ?? 0} min`} tone="amber" />
      </div>

      {/* Charts: Attendance % Pie + Avg Login Time & Break Duration (hidden when downloading PDF) */}
      <div className="no-print grid gap-6 lg:grid-cols-3">
        <div className="card-hover p-5 flex flex-col">
          <h2 className="text-sm font-bold text-cryo-950">Attendance Percentage</h2>
          <p className="text-xs text-slate-500 mb-3">Present vs Absent ({report.periodLabel})</p>
          {pieData.length === 0 ? (
            <div className="flex-1 flex items-center justify-center min-h-[220px] text-xs text-slate-400">No attendance data yet</div>
          ) : (
            <div className="h-60">
              <ResponsiveContainer width="100%" height="100%">
                <PieChart>
                  <Pie data={pieData} dataKey="value" nameKey="name" cx="50%" cy="50%" innerRadius={46} outerRadius={78} paddingAngle={3}>
                    {pieData.map((entry) => (
                      <Cell key={entry.name} fill={entry.color} stroke="#ffffff" strokeWidth={2} />
                    ))}
                  </Pie>
                  <Tooltip contentStyle={{ borderRadius: '12px', borderColor: '#bae6fd', fontSize: '12px' }} />
                  <Legend wrapperStyle={{ fontSize: '12px' }} />
                </PieChart>
              </ResponsiveContainer>
            </div>
          )}
        </div>

        <div className="card-hover p-5 lg:col-span-2">
          <h2 className="text-sm font-bold text-cryo-950">Daily Login Time & Break Duration</h2>
          <p className="text-xs text-slate-500 mb-4">Login hour (24h scale) vs break minutes across {report.periodLabel}</p>
          <div className="h-60">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={chartData}>
                <CartesianGrid strokeDasharray="3 3" stroke="#e0f2fe" />
                <XAxis dataKey="date" tick={{ fontSize: 10, fill: '#0c4a6e' }} />
                <YAxis yAxisId="left" tick={{ fontSize: 11, fill: '#0284c7' }} unit="h" />
                <YAxis yAxisId="right" orientation="right" tick={{ fontSize: 11, fill: '#f59e0b' }} unit="m" />
                <Tooltip contentStyle={{ borderRadius: '12px', borderColor: '#bae6fd', fontSize: '12px' }} />
                <Legend wrapperStyle={{ fontSize: '12px' }} />
                <Bar yAxisId="left" dataKey="loginHour" name="Login Hour" fill="#0ea5e9" radius={[5, 5, 0, 0]} />
                <Bar yAxisId="right" dataKey="breakMinutes" name="Break (min)" fill="#f59e0b" radius={[5, 5, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>

      {/* Edit Granted Leaves Modal (Admin & Team Lead) */}
      <Modal open={quotaOpen} onClose={() => setQuotaOpen(false)} title={`Edit Granted Leaves — ${emp.fullName}`}>
        <form onSubmit={handleSaveQuota} className="space-y-4">
          <p className="text-xs text-slate-500">
            Customize the granted leave quota for <strong>{emp.fullName}</strong> ({emp.employeeId}). Leave a field blank to use the company default policy.
          </p>
          <div>
            <label className="block text-sm font-medium text-cryo-900 mb-1">Casual Leave (per month)</label>
            <input
              type="number"
              min="0"
              step="0.5"
              className="input"
              placeholder="Default: 2"
              value={quotaForm.casualMonthlyQuota}
              onChange={(e) => setQuotaForm({ ...quotaForm, casualMonthlyQuota: e.target.value })}
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-cryo-900 mb-1">Sick Leave (per year, Mar–Feb)</label>
            <input
              type="number"
              min="0"
              step="0.5"
              className="input"
              placeholder="Default: 10"
              value={quotaForm.sickYearlyQuota}
              onChange={(e) => setQuotaForm({ ...quotaForm, sickYearlyQuota: e.target.value })}
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-cryo-900 mb-1">Work From Home (per week, Mon–Sun)</label>
            <input
              type="number"
              min="0"
              step="0.5"
              className="input"
              placeholder={leaveSummary?.employeeCategory === 'TRAINEE_INTERN' ? 'Default: 0 (Trainee / Intern)' : 'Default: 2'}
              value={quotaForm.wfhWeeklyQuota}
              onChange={(e) => setQuotaForm({ ...quotaForm, wfhWeeklyQuota: e.target.value })}
            />
          </div>
          <div className="flex flex-wrap items-center justify-between gap-2 pt-2">
            <button
              type="button"
              onClick={() => setQuotaForm({ casualMonthlyQuota: '', sickYearlyQuota: '', wfhWeeklyQuota: '' })}
              className="text-xs font-medium text-sky-700 hover:underline"
            >
              Reset all to defaults
            </button>
            <div className="flex gap-2">
              <button type="button" onClick={() => setQuotaOpen(false)} className="btn-secondary">Cancel</button>
              <button type="submit" disabled={savingQuota} className="btn-primary">
                {savingQuota ? 'Saving...' : 'Save Granted Leaves'}
              </button>
            </div>
          </div>
        </form>
      </Modal>
    </div>
  );
}
