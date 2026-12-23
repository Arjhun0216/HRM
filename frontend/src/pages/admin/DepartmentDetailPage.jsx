import React, { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, Printer, Download, Crown, Users, Clock, Coffee } from 'lucide-react';
import {
  ResponsiveContainer, PieChart, Pie, Cell, Tooltip, Legend,
  BarChart, Bar, XAxis, YAxis, CartesianGrid,
} from 'recharts';
import { reportApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { PageLoader, Badge, StatCard, EmptyState } from '../../components/Ui';
import { ReportHeader, COMPANY_NAME, COMPANY_ADDRESS } from '../../components/ReportHeader';

function defaultRange() {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return { from: `${y}-${m}-01`, to: `${y}-${m}-${d}` };
}

function downloadDeptCsv(report) {
  const lines = [
    [COMPANY_NAME],
    [COMPANY_ADDRESS],
    [`Attendance Sheet for Time Period ${report.periodLabel} - ${report.departmentName}`],
    [],
    ['S.No', 'Employee ID', 'Name', 'Total No. of Days', 'No. of Days Present', 'No. of Days Absent'],
    ...(report.employees || []).map((r) => [
      r.sNo,
      r.employeeId,
      r.isTeamLeader ? `${r.fullName} (Team Leader)` : r.fullName,
      r.totalDays,
      r.presentDays,
      r.absentDays,
    ]),
  ];
  const csv = lines.map((row) => row.map((v) => `"${String(v ?? '').replace(/"/g, '""')}"`).join(',')).join('\n');
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${report.departmentName.replace(/\s+/g, '_')}_Report_${report.from}_to_${report.to}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

function decimalHoursToHmm(decimal) {
  const totalMins = Math.max(0, Math.round(Number(decimal || 0) * 60));
  const h = Math.floor(totalMins / 60);
  const m = totalMins % 60;
  return `${h}.${String(m).padStart(2, '0')}`;
}

export function DepartmentDetailPage() {
  const { id } = useParams();
  const initial = defaultRange();
  const [from, setFrom] = useState(initial.from);
  const [to, setTo] = useState(initial.to);
  const [report, setReport] = useState(null);
  const [loading, setLoading] = useState(true);
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      setReport(await reportApi.department(id, { from, to }));
    } catch (err) {
      showToast(getErrorMessage(err, 'Failed to load department report.'), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, [id, from, to]);

  if (loading && !report) return <PageLoader />;
  if (!report) return <EmptyState icon={Users} title="Department report unavailable" />;

  const summary = report.summary || {};
  const pieData = (report.attendancePie || []).filter((p) => p.value > 0);
  const chartData = report.memberChartData || [];

  return (
    <div className="space-y-6">
      {/* Top Toolbar (hidden in PDF print) */}
      <div className="no-print flex flex-col lg:flex-row lg:items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <Link to="/admin" className="btn-secondary px-3 py-2">
            <ArrowLeft className="h-4 w-4" />
          </Link>
          <div>
            <h1 className="text-2xl font-bold text-cryo-950">{report.departmentName}</h1>
            <p className="text-xs text-slate-500">
              Team Leader: <strong>{report.headName}</strong> · Click any employee row to view their full profile & attendance report.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} className="input w-auto" />
          <span className="text-xs text-slate-500 font-medium">to</span>
          <input type="date" value={to} onChange={(e) => setTo(e.target.value)} className="input w-auto" />
          <button type="button" onClick={() => downloadDeptCsv(report)} className="btn-secondary">
            <Download className="h-4 w-4" /> CSV
          </button>
          <button type="button" onClick={() => window.print()} className="btn-primary">
            <Printer className="h-4 w-4" /> Download PDF
          </button>
        </div>
      </div>

      {/* Printable Formal Report */}
      <div className="card print-area p-6">
        <ReportHeader
          periodLabel={report.periodLabel}
          subjectLabel="Department"
          subjectValue={report.departmentName}
          metaLine={`Team Leader: ${report.headName} · Total Days: ${report.totalWorkingDays}`}
        />

        {(!report.employees || report.employees.length === 0) ? (
          <EmptyState icon={Users} title="No employees assigned to this department" />
        ) : (
          <div className="overflow-x-auto rounded-xl border border-sky-200/80">
            <table className="min-w-full text-sm">
              <thead className="table-head">
                <tr>
                  <th className="px-4 py-3 text-center w-16">S.No</th>
                  <th className="px-4 py-3">Employee ID</th>
                  <th className="px-4 py-3">Name</th>
                  <th className="px-4 py-3 text-center">Total No. of Days</th>
                  <th className="px-4 py-3 text-center">No. of Days Present</th>
                  <th className="px-4 py-3 text-center">No. of Days Absent</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-sky-100/80">
                {report.employees.map((emp) => (
                  <tr
                    key={emp.employeeId}
                    className={`transition-colors ${
                      emp.isTeamLeader ? 'bg-cyan-50/60 hover:bg-cyan-50' : 'hover:bg-sky-50/50'
                    }`}
                  >
                    <td className="px-4 py-3 text-center font-medium text-slate-600">{emp.sNo}</td>
                    <td className="px-4 py-3 font-mono font-semibold text-cryo-700">
                      <Link to={`/admin/employees/${encodeURIComponent(emp.employeeId)}`} className="hover:underline">
                        {emp.employeeId}
                      </Link>
                    </td>
                    <td className="px-4 py-3">
                      <Link
                        to={`/admin/employees/${encodeURIComponent(emp.employeeId)}`}
                        className="inline-flex items-center gap-2 font-semibold text-cryo-950 hover:text-sky-700 hover:underline"
                      >
                        {emp.fullName}
                        {emp.isTeamLeader && (
                          <Badge tone="cyan"><Crown className="h-3 w-3" /> Team Leader</Badge>
                        )}
                      </Link>
                      <p className="text-[11px] text-slate-500">
                        {emp.designation}{emp.joiningDate ? ` · Joined ${emp.joiningDate}` : ''}
                      </p>
                    </td>
                    <td className="px-4 py-3 text-center font-semibold text-slate-800">{emp.totalDays}</td>
                    <td className="px-4 py-3 text-center font-bold text-emerald-700">{emp.presentDays}</td>
                    <td className="px-4 py-3 text-center font-bold text-rose-700">{emp.absentDays}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Analytics KPIs (hidden when downloading/printing PDF report) */}
      <div className="no-print grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard icon={Users} label="Department Attendance %" value={`${summary.attendancePct ?? 0}%`} sub={`${summary.totalPresentDays ?? 0} present / ${summary.totalAbsentDays ?? 0} absent`} tone="blue" />
        <StatCard icon={Clock} label="Avg Working Hours" value={summary.avgWorkingHrsLabel || '0.00 hrs'} sub={`${report.totalWorkingDays} days in range`} tone="green" />
        <StatCard icon={Clock} label="Avg Logged-In Time" value={summary.avgLoginTime || '—'} tone="slate" />
        <StatCard icon={Coffee} label="Avg Break Duration" value={`${summary.avgBreakHrsLabel || '0.00'} hrs`} tone="amber" />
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
          <h2 className="text-sm font-bold text-cryo-950">Average Logged-In Time & Break Duration</h2>
          <p className="text-xs text-slate-500 mb-4">Both shown in hours (H.MM format, e.g. 8.00 – 8.59 hrs)</p>
          <div className="h-60">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={chartData}>
                <CartesianGrid strokeDasharray="3 3" stroke="#e0f2fe" />
                <XAxis dataKey="name" tick={{ fontSize: 11, fill: '#0c4a6e' }} />
                <YAxis tick={{ fontSize: 11, fill: '#0c4a6e' }} tickFormatter={(v) => `${decimalHoursToHmm(v)}`} />
                <Tooltip
                  formatter={(value, name, props) => {
                    if (name === 'Avg Login Time (hrs)') {
                      return [`${props?.payload?.avgLoginLabel || decimalHoursToHmm(value)} hrs`, name];
                    }
                    return [`${props?.payload?.avgBreakLabel || decimalHoursToHmm(value)} hrs`, name];
                  }}
                  contentStyle={{ borderRadius: '12px', borderColor: '#bae6fd', fontSize: '12px' }}
                />
                <Legend wrapperStyle={{ fontSize: '12px' }} />
                <Bar dataKey="avgLoginHour" name="Avg Login Time (hrs)" fill="#0284c7" radius={[6, 6, 0, 0]} />
                <Bar dataKey="avgBreakHour" name="Avg Break (hrs)" fill="#f59e0b" radius={[6, 6, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>
    </div>
  );
}
