import React, { useEffect, useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import {
  Users, Building2, UserCheck, UserX, CalendarOff,
  RefreshCw, Fingerprint, Radio, Download, Clock, Crown,
} from 'lucide-react';
import {
  ResponsiveContainer, BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, Legend,
  PieChart, Pie, Cell,
} from 'recharts';
import { biometricApi, dashboardApi } from '../../api/services';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, StatusBadge, EmptyState, Badge, formatDateTime, formatMinutes, formatTime } from '../../components/Ui';

const DISTINCT_COLORS = ['#0284c7', '#10b981', '#f59e0b', '#8b5cf6', '#f43f5e', '#06b6d4', '#ec4899', '#14b8a6'];
const HOURS_COLORS = ['#0ea5e9', '#10b981', '#f59e0b', '#8b5cf6', '#ef4444', '#14b8a6', '#f97316', '#6366f1'];

function decimalHoursToHmm(decimal) {
  const totalMins = Math.max(0, Math.round(Number(decimal || 0) * 60));
  const h = Math.floor(totalMins / 60);
  const m = totalMins % 60;
  return `${h}.${String(m).padStart(2, '0')}`;
}

function IcePieCard({ title, subtitle, data, colors = DISTINCT_COLORS, unit = '', useHmm = false, emptyLabel = 'No data recorded for this date' }) {
  const hasData = Array.isArray(data) && data.some((d) => Number(d.value) > 0);
  return (
    <div className="card-hover p-5 flex flex-col">
      <div className="mb-3">
        <h2 className="text-sm font-bold text-cryo-950">{title}</h2>
        {subtitle && <p className="text-xs text-slate-500 mt-0.5">{subtitle}</p>}
      </div>
      {!hasData ? (
        <div className="flex-1 flex items-center justify-center min-h-[220px] text-xs text-slate-400">
          {emptyLabel}
        </div>
      ) : (
        <div className="h-60">
          <ResponsiveContainer width="100%" height="100%">
            <PieChart>
              <Pie
                data={data}
                dataKey="value"
                nameKey="name"
                cx="50%"
                cy="50%"
                innerRadius={44}
                outerRadius={76}
                paddingAngle={3}
              >
                {data.map((entry, idx) => (
                  <Cell key={`${entry.name}-${idx}`} fill={entry.color || colors[idx % colors.length]} stroke="#ffffff" strokeWidth={2} />
                ))}
              </Pie>
              <Tooltip
                formatter={(val, name, props) => {
                  if (useHmm) {
                    const label = props?.payload?.label || decimalHoursToHmm(val);
                    return [`${label} hrs`, name];
                  }
                  return [`${val}${unit}`, name];
                }}
                contentStyle={{
                  background: 'rgba(255,255,255,0.96)',
                  borderColor: '#bae6fd',
                  borderRadius: '12px',
                  fontSize: '12px',
                }}
              />
              <Legend wrapperStyle={{ fontSize: '11px' }} />
            </PieChart>
          </ResponsiveContainer>
        </div>
      )}
    </div>
  );
}

function downloadSheetCsv(dept, date) {
  const headers = ['Employee ID', 'Name', 'Designation', 'Date', 'Status', 'Login Time', 'Logout Time', 'Active Hours', 'Absent Reason'];
  const rows = (dept.sheet || []).map((r) => [
    r.employeeId,
    r.fullName,
    r.designation,
    r.date || date,
    r.status,
    r.firstCheckIn ? new Date(r.firstCheckIn).toLocaleTimeString() : '',
    r.lastCheckOut ? new Date(r.lastCheckOut).toLocaleTimeString() : '',
    formatMinutes(r.activeMinutes),
    r.absentReason || '',
  ]);
  const csv = [headers, ...rows].map((row) => row.map((v) => `"${String(v ?? '').replace(/"/g, '""')}"`).join(',')).join('\n');
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${dept.department.replace(/\s+/g, '_')}_Attendance_${date}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

export function AdminDashboardPage() {
  const { isManager } = useAuth();
  const navigate = useNavigate();
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [selectedDept, setSelectedDept] = useState(null);
  const [handshaking, setHandshaking] = useState(false);
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const dash = await dashboardApi.hr({ date });
      setData(dash);
    } catch (err) {
      showToast(getErrorMessage(err, 'Failed to load dashboard.'), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    load();
  }, [date]);

  async function handleHandshake() {
    setHandshaking(true);
    try {
      const res = await biometricApi.triggerHandshake();
      showToast(res.message || 'Terminal handshake queued.', 'success');
      window.setTimeout(load, 2500);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setHandshaking(false);
    }
  }

  if (loading || !data) return <PageLoader />;

  const stats = data.stats || {};
  const departments = data.departmentBreakdown || [];
  const employeeSheet = data.employeeSheet || [];

  // Team Leader View: Legend (On Roll / Present) -> Employee List -> Per-Employee Chart Analysis
  if (!isManager) {
    const teamHoursBar = employeeSheet.map((r) => ({
      name: r.fullName,
      hours: Math.round(((r.activeMinutes || 0) / 60) * 100) / 100,
    }));

    return (
      <div className="space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-cryo-950">Team Leader Dashboard</h1>
            <p className="text-sm text-slate-500">
              {departments.map((d) => d.department).join(', ') || 'Your Department'} · Attendance for {data.date}
            </p>
          </div>
          <div className="flex items-center gap-2">
            <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input w-auto" />
            <button type="button" onClick={load} className="btn-secondary">
              <RefreshCw className="h-4 w-4" /> Refresh
            </button>
          </div>
        </div>

        {/* 1. Legend: On Roll vs Present */}
        <div className="card p-5 flex flex-wrap items-center gap-4 border-l-4 border-l-sky-500">
          <div className="flex items-center gap-2 text-sm">
            <span className="h-3 w-3 rounded-full bg-cryo-600" />
            <span className="text-slate-600">On Roll:</span>
            <strong className="text-lg text-cryo-950">{stats.totalEmployees}</strong>
          </div>
          <div className="flex items-center gap-2 text-sm">
            <span className="h-3 w-3 rounded-full bg-emerald-500" />
            <span className="text-slate-600">Present:</span>
            <strong className="text-lg text-emerald-700">{stats.presentToday}</strong>
          </div>
          <div className="flex items-center gap-2 text-sm">
            <span className="h-3 w-3 rounded-full bg-rose-500" />
            <span className="text-slate-600">Absent:</span>
            <strong className="text-lg text-rose-700">{stats.absentToday}</strong>
          </div>
          <div className="flex items-center gap-2 text-sm">
            <span className="h-3 w-3 rounded-full bg-indigo-500" />
            <span className="text-slate-600">On Leave:</span>
            <strong className="text-lg text-indigo-700">{stats.onLeaveToday}</strong>
          </div>
        </div>

        {/* 2. List of employees in department */}
        <div className="card overflow-hidden">
          <div className="px-5 py-4 border-b border-sky-100 flex items-center justify-between">
            <h2 className="text-sm font-bold text-cryo-950 flex items-center gap-2">
              <Users className="h-4 w-4 text-sky-500" />
              Department Employees ({employeeSheet.length})
            </h2>
          </div>
          {employeeSheet.length === 0 ? (
            <EmptyState icon={Users} title="No employees in your department yet" />
          ) : (
            <div className="overflow-x-auto">
              <table className="min-w-full text-sm">
                <thead className="table-head">
                  <tr>
                    <th className="px-5 py-3">Employee ID</th>
                    <th className="px-5 py-3">Employee Name</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3">Login Time</th>
                    <th className="px-5 py-3">Logout Time</th>
                    <th className="px-5 py-3">Active Hours</th>
                    <th className="px-5 py-3">Date / Reason</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-sky-100/70">
                  {employeeSheet.map((r) => (
                    <tr key={r.employeeId} className="hover:bg-sky-50/40">
                      <td className="px-5 py-3 font-mono font-semibold text-cryo-700 whitespace-nowrap">
                        <Link to={`/admin/employees/${encodeURIComponent(r.employeeId)}`} className="hover:underline">{r.employeeId}</Link>
                      </td>
                      <td className="px-5 py-3">
                        <Link to={`/admin/employees/${encodeURIComponent(r.employeeId)}`} className="font-semibold text-cryo-950 hover:text-sky-700 hover:underline">{r.fullName}</Link>
                        <p className="text-xs text-slate-500">{r.designation}</p>
                      </td>
                      <td className="px-5 py-3"><StatusBadge value={r.status} /></td>
                      <td className="px-5 py-3 text-emerald-700 font-medium">{formatTime(r.firstCheckIn)}</td>
                      <td className="px-5 py-3 text-cryo-700 font-medium">{formatTime(r.lastCheckOut)}</td>
                      <td className="px-5 py-3 font-semibold text-cryo-950">{formatMinutes(r.activeMinutes)}</td>
                      <td className="px-5 py-3 text-xs text-slate-600">{r.absentReason || r.date}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        {/* 3. Chart analysis of each employee */}
        <div className="grid gap-6 lg:grid-cols-3">
          <div className="card-hover p-5 lg:col-span-2">
            <h2 className="text-sm font-bold text-cryo-950 mb-4">Working Hours by Employee ({data.date})</h2>
            <div className="h-64">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={teamHoursBar}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e0f2fe" />
                  <XAxis dataKey="name" tick={{ fontSize: 11, fill: '#0c4a6e' }} />
                  <YAxis tick={{ fontSize: 11, fill: '#0c4a6e' }} tickFormatter={(v) => `${decimalHoursToHmm(v)}`} />
                  <Tooltip formatter={(v) => [`${decimalHoursToHmm(v)} hrs`, 'Active Hours']} contentStyle={{ borderRadius: '12px', borderColor: '#bae6fd', fontSize: '12px' }} />
                  <Bar dataKey="hours" name="Active Hours" radius={[6, 6, 0, 0]}>
                    {teamHoursBar.map((entry, idx) => (
                      <Cell key={entry.name} fill={HOURS_COLORS[idx % HOURS_COLORS.length]} />
                    ))}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>
          <IcePieCard
            title="Team Attendance Status"
            subtitle={`For ${data.date}`}
            data={data.statusDistribution}
          />
        </div>

        <div className="grid gap-6 lg:grid-cols-2">
          <IcePieCard
            title="Employee Working Hours Share"
            subtitle="Average hours logged today (H.MM)"
            data={data.workingHoursPie}
            colors={HOURS_COLORS}
            useHmm
          />
          <IcePieCard
            title="Team Login Time Distribution"
            subtitle="First punch after 6:00 AM"
            data={data.loginTimeDistribution}
          />
        </div>
      </div>
    );
  }

  // Manager View (EXACT requested order):
  // 1. Summary text (total employees & total teams)
  // 2. Clickable box for each department (dept name, employee count, present count -> attendance sheet modal)
  // 3. Pie chart analysis (attendance % per dept, working hours pie, login/logout/status pies + 7-day trend)
  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">Manager Dashboard</h1>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input w-auto" />
          <button type="button" onClick={load} className="btn-secondary">
            <RefreshCw className="h-4 w-4" /> Refresh
          </button>
        </div>
      </div>

      {/* 1. Total employees & teams text banner */}
      <div className="card p-5 bg-gradient-to-r from-sky-500 via-cryo-600 to-cyan-600 text-white border-0 shadow-frost">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <p className="text-lg sm:text-xl font-bold tracking-tight">
            Total Employees: <span className="underline decoration-sky-200 underline-offset-4">{stats.totalEmployees ?? 0}</span>
            <span className="mx-3 opacity-60">|</span>
            Total Teams: <span className="underline decoration-sky-200 underline-offset-4">{stats.totalDepartments ?? 0}</span>
          </p>
          <div className="flex flex-wrap gap-2 text-xs font-semibold">
            <span className="rounded-full bg-white/20 px-3 py-1">Present: {stats.presentToday ?? 0}</span>
            <span className="rounded-full bg-white/20 px-3 py-1">Absent: {stats.absentToday ?? 0}</span>
            <span className="rounded-full bg-white/20 px-3 py-1">On Leave: {stats.onLeaveToday ?? 0}</span>
          </div>
        </div>
      </div>

      {/* 2. Clickable Department Boxes */}
      <div>
        <h2 className="text-sm font-bold text-cryo-950 mb-3 flex items-center gap-2">
          <Building2 className="h-4 w-4 text-sky-500" />
          Departments ({departments.length})
        </h2>
        {departments.length === 0 ? (
          <div className="card">
            <EmptyState icon={Building2} title="No departments created yet" subtitle="Create departments and assign leads in the Departments page." />
          </div>
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {departments.map((dept) => (
              <button
                key={dept.id}
                type="button"
                onClick={() => navigate(`/admin/departments/${dept.id}`)}
                className="card-hover p-5 text-left group border-t-4 border-t-sky-500 focus:outline-none focus:ring-2 focus:ring-sky-400"
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <p className="text-base font-bold text-cryo-950 group-hover:text-sky-700 truncate">{dept.department}</p>
                    <p className="text-xs text-slate-500 mt-0.5 flex items-center gap-1">
                      <Crown className="h-3 w-3 text-sky-500" />
                      Lead: {dept.headName || 'Unassigned'}
                    </p>
                  </div>
                  <Badge tone="blue">{dept.attendancePct}%</Badge>
                </div>

                <div className="mt-4 pt-3 border-t border-sky-100 grid grid-cols-3 gap-2 text-center">
                  <div className="rounded-xl bg-sky-50 py-2">
                    <p className="text-lg font-bold text-cryo-950">{dept.total}</p>
                    <p className="text-[10px] font-semibold uppercase text-slate-500">Employees</p>
                  </div>
                  <div className="rounded-xl bg-emerald-50 py-2">
                    <p className="text-lg font-bold text-emerald-700">{dept.present}</p>
                    <p className="text-[10px] font-semibold uppercase text-emerald-700">Present</p>
                  </div>
                  <div className="rounded-xl bg-rose-50 py-2">
                    <p className="text-lg font-bold text-rose-700">{dept.absent}</p>
                    <p className="text-[10px] font-semibold uppercase text-rose-700">Absent</p>
                  </div>
                </div>
                <p className="mt-2.5 text-[11px] font-semibold text-sky-600 group-hover:underline">
                  Open department & report →
                </p>
              </button>
            ))}
          </div>
        )}
      </div>

      {/* 3. Pie Chart Analysis */}
      <div className="grid gap-6 lg:grid-cols-3">
        <IcePieCard
          title="Attendance % by Department"
          subtitle={`Percentage present on ${data.date}`}
          data={data.departmentAttendancePctPie}
          colors={DISTINCT_COLORS}
          unit="%"
        />
        <IcePieCard
          title="Working Hours Distribution"
          subtitle="Avg working hrs per employee (H.MM format)"
          data={data.workingHoursPie}
          colors={HOURS_COLORS}
          useHmm
        />
        <IcePieCard
          title="Attendance Status Breakdown"
          subtitle={`Organization summary (${data.date})`}
          data={data.statusDistribution}
        />
      </div>

      <div className="grid gap-6 lg:grid-cols-3">
        <IcePieCard
          title="Login Time Distribution"
          subtitle="First punch after 6:00 AM"
          data={data.loginTimeDistribution}
        />
        <IcePieCard
          title="Logout Time Distribution"
          subtitle="Last punch before 11:59 PM"
          data={data.logoutTimeDistribution}
          colors={HOURS_COLORS}
        />
        <div className="card-hover p-5">
          <div className="flex items-center justify-between mb-3">
            <h2 className="text-sm font-bold text-cryo-950">Attendance Terminal</h2>
            <button type="button" onClick={handleHandshake} disabled={handshaking} className="btn-secondary text-xs px-3 py-1.5">
              <Radio className={`h-3.5 w-3.5 text-sky-500 ${handshaking ? 'animate-pulse' : ''}`} />
              {handshaking ? 'Sending...' : 'Handshake'}
            </button>
          </div>
          {data.devices.length === 0 ? (
            <EmptyState icon={Fingerprint} title="No devices registered" />
          ) : (
            <div className="space-y-3">
              {data.devices.map((dev) => (
                <div key={dev.id} className="rounded-xl border border-sky-200/80 bg-sky-50/50 p-3.5 flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <p className="text-sm font-semibold text-cryo-950 truncate">{dev.deviceName}</p>
                    <p className="text-xs text-slate-600 font-mono">SN: {dev.serialNumber}</p>
                    <p className="text-xs text-slate-500 mt-1">
                      Users: {dev.reportedUserCount ?? '—'} · Txns: {dev.reportedTransactionCount ?? '—'}
                    </p>
                    <p className="text-[11px] text-slate-400 mt-0.5">Last seen: {formatDateTime(dev.lastHeartbeatAt)}</p>
                  </div>
                  <StatusBadge value={dev.online ? 'ONLINE' : 'OFFLINE'} />
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* 7-Day Trend Bar Chart */}
      <div className="card-hover p-5">
        <h2 className="text-sm font-bold text-cryo-950 mb-4">7-Day Attendance Trend</h2>
        <div className="h-64">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={data.weeklyTrend}>
              <CartesianGrid strokeDasharray="3 3" stroke="#e0f2fe" />
              <XAxis dataKey="date" tick={{ fontSize: 11, fill: '#0c4a6e' }} />
              <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#0c4a6e' }} />
              <Tooltip contentStyle={{ borderRadius: '12px', borderColor: '#bae6fd', fontSize: '12px' }} />
              <Legend wrapperStyle={{ fontSize: '12px' }} />
              <Bar dataKey="present" name="Present" fill="#0284c7" radius={[6, 6, 0, 0]} />
              <Bar dataKey="absent" name="Absent" fill="#f43f5e" radius={[6, 6, 0, 0]} />
              <Bar dataKey="leave" name="Leave" fill="#7dd3fc" radius={[6, 6, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      </div>

      {/* Department Attendance Sheet Modal */}
      <Modal
        open={Boolean(selectedDept)}
        onClose={() => setSelectedDept(null)}
        title={selectedDept ? `${selectedDept.department} — Attendance Sheet (${data.date})` : ''}
        wide
      >
        {selectedDept && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap gap-2 text-xs font-semibold">
                <Badge tone="blue"><Users className="h-3 w-3" /> On Roll: {selectedDept.total}</Badge>
                <Badge tone="green"><UserCheck className="h-3 w-3" /> Present: {selectedDept.present}</Badge>
                <Badge tone="red"><UserX className="h-3 w-3" /> Absent: {selectedDept.absent}</Badge>
                <Badge tone="indigo"><CalendarOff className="h-3 w-3" /> Leave: {selectedDept.onLeave}</Badge>
              </div>
              <button
                type="button"
                onClick={() => downloadSheetCsv(selectedDept, data.date)}
                className="btn-secondary text-xs px-3 py-1.5"
              >
                <Download className="h-3.5 w-3.5" /> Download CSV
              </button>
            </div>

            {(!selectedDept.sheet || selectedDept.sheet.length === 0) ? (
              <EmptyState icon={Clock} title="No employees assigned to this department" />
            ) : (
              <div className="overflow-x-auto rounded-xl border border-sky-100">
                <table className="min-w-full text-sm">
                  <thead className="table-head">
                    <tr>
                      <th className="px-4 py-2.5">Employee</th>
                      <th className="px-4 py-2.5">Status</th>
                      <th className="px-4 py-2.5">Logged In / Active Hours</th>
                      <th className="px-4 py-2.5">Absent Date & Reason</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-sky-100/70">
                    {selectedDept.sheet.map((row) => {
                      const isPresent = row.status === 'PRESENT' || row.status === 'HALF_DAY';
                      return (
                        <tr key={row.employeeId} className="hover:bg-sky-50/40">
                          <td className="px-4 py-2.5">
                            <p className="font-semibold text-cryo-950">{row.fullName}</p>
                            <p className="text-xs text-slate-500 font-mono">{row.employeeId} · {row.designation}</p>
                          </td>
                          <td className="px-4 py-2.5"><StatusBadge value={row.status} /></td>
                          <td className="px-4 py-2.5 text-xs">
                            {isPresent ? (
                              <div className="space-y-0.5">
                                <p className="text-emerald-700 font-semibold">
                                  In: {formatTime(row.firstCheckIn)} {row.lastCheckOut ? `· Out: ${formatTime(row.lastCheckOut)}` : '· Active'}
                                </p>
                                <p className="text-cryo-800 font-medium">
                                  Active Hours: {formatMinutes(row.activeMinutes)}
                                </p>
                              </div>
                            ) : (
                              <span className="text-slate-400">—</span>
                            )}
                          </td>
                          <td className="px-4 py-2.5 text-xs">
                            {!isPresent ? (
                              <div>
                                <p className="font-semibold text-rose-700">{row.date || data.date}</p>
                                <p className="text-slate-600">{row.absentReason || 'No punch recorded'}</p>
                              </div>
                            ) : (
                              <span className="text-slate-400">—</span>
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
        )}
      </Modal>
    </div>
  );
}
