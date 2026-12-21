import React, { useEffect, useState } from 'react';
import {
  Users, UserCheck, UserX, CalendarOff, ClockAlert, Coffee,
  RefreshCw, ShieldCheck, Fingerprint, Building2, Crown, Radio,
} from 'lucide-react';
import {
  ResponsiveContainer, BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, Legend,
  PieChart, Pie, Cell,
} from 'recharts';
import { biometricApi, dashboardApi, departmentApi } from '../../api/services';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { StatCard, PageLoader, StatusBadge, EmptyState, Badge, formatDateTime, formatMinutes } from '../../components/Ui';

const ICE_PIE_COLORS = ['#0284c7', '#0ea5e9', '#38bdf8', '#22d3ee', '#7dd3fc', '#6366f1'];
const LOGOUT_COLORS = ['#0369a1', '#0ea5e9', '#06b6d4', '#38bdf8', '#818cf8', '#f59e0b'];

const ACTION_LABEL = {
  AUTH_LOGIN: { text: 'Login', tone: 'green' },
  AUTH_LOGOUT: { text: 'Logout', tone: 'slate' },
  PASSWORD_CHANGED: { text: 'Password', tone: 'blue' },
  EMPLOYEE_CREATED: { text: 'New Employee', tone: 'blue' },
  EMPLOYEE_DELETED: { text: 'Employee Removed', tone: 'red' },
  USER_CREATED: { text: 'New Account', tone: 'blue' },
  DEVICE_REGISTERED: { text: 'Device Added', tone: 'amber' },
  DEVICE_STATUS_CHANGED: { text: 'Device Status', tone: 'amber' },
  DEVICE_UPDATED: { text: 'Device Sync', tone: 'blue' },
  DEVICE_SYNC_REQUESTED: { text: 'User Sync', tone: 'cyan' },
  DEVICE_USER_SYNCED: { text: 'Machine User', tone: 'green' },
  DEVICE_USER_MAPPED: { text: 'Device Mapping', tone: 'blue' },
  ATTENDANCE_OVERRIDDEN: { text: 'Attendance Fix', tone: 'amber' },
  LEAVE_APPROVED: { text: 'Leave Approved', tone: 'green' },
  LEAVE_REJECTED: { text: 'Leave Rejected', tone: 'red' },
  LEAVE_APPLIED: { text: 'Leave Request', tone: 'blue' },
};

function IcePieCard({ title, subtitle, data, colors = ICE_PIE_COLORS, emptyLabel = 'No data recorded for this date' }) {
  const hasData = Array.isArray(data) && data.some((d) => d.value > 0);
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
                innerRadius={48}
                outerRadius={78}
                paddingAngle={3}
              >
                {data.map((entry, idx) => (
                  <Cell key={entry.name} fill={entry.color || colors[idx % colors.length]} stroke="#ffffff" strokeWidth={2} />
                ))}
              </Pie>
              <Tooltip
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

export function AdminDashboardPage() {
  const { isManager } = useAuth();
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));
  const [departmentId, setDepartmentId] = useState('');
  const [departments, setDepartments] = useState([]);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [handshaking, setHandshaking] = useState(false);
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const [dash, depts] = await Promise.all([
        dashboardApi.hr({ date, departmentId: departmentId || undefined }),
        departmentApi.list(),
      ]);
      setData(dash);
      setDepartments(depts);
    } catch (err) {
      showToast(getErrorMessage(err, 'Failed to load dashboard.'), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    load();
  }, [date, departmentId]);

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

  const stats = data?.stats || {};
  const activities = data?.recentActivities || [];
  const hierarchy = data?.hierarchy || [];

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">
            {isManager ? 'Manager Dashboard' : 'Department Dashboard'}
          </h1>
          <p className="text-sm text-slate-500">
            {isManager
              ? 'Full visibility across all departments, attendance analytics, and terminal health.'
              : 'Real-time overview scoped to your department team.'}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input w-auto" />
          {isManager && (
            <select value={departmentId} onChange={(e) => setDepartmentId(e.target.value)} className="input w-auto">
              <option value="">All Departments</option>
              {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
            </select>
          )}
          <button type="button" onClick={load} className="btn-secondary">
            <RefreshCw className="h-4 w-4" /> Refresh
          </button>
        </div>
      </div>

      {loading || !data ? <PageLoader /> : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
            <StatCard icon={Users} label="Employees" value={stats.totalEmployees} sub={`${stats.activeEmployees} active`} tone="blue" />
            <StatCard icon={UserCheck} label="Present Today" value={stats.presentToday} sub={`${stats.attendancePercentage}% rate`} tone="green" />
            <StatCard icon={UserX} label="Absent Today" value={stats.absentToday} tone="red" />
            <StatCard icon={CalendarOff} label="On Leave" value={stats.onLeaveToday} tone="blue" />
            <StatCard icon={ClockAlert} label="Late Arrivals" value={stats.lateArrivals} tone="amber" />
            <StatCard icon={Coffee} label="Avg Break" value={formatMinutes(stats.avgBreakMinutes)} sub={`Total: ${formatMinutes(stats.totalBreakMinutes)}`} tone="slate" />
          </div>

          {/* 3 Pie Charts Row */}
          <div className="grid gap-6 lg:grid-cols-3">
            <IcePieCard
              title="Login Time Distribution"
              subtitle="First punch after 6:00 AM"
              data={data.loginTimeDistribution}
              colors={ICE_PIE_COLORS}
            />
            <IcePieCard
              title="Logout Time Distribution"
              subtitle="Last punch before 11:59 PM"
              data={data.logoutTimeDistribution}
              colors={LOGOUT_COLORS}
            />
            <IcePieCard
              title="Attendance Status Breakdown"
              subtitle={`Summary for ${data.date}`}
              data={data.statusDistribution}
            />
          </div>

          {/* Trend + Department Comparison */}
          <div className="grid gap-6 lg:grid-cols-2">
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

            <div className="card-hover p-5">
              <h2 className="text-sm font-bold text-cryo-950 mb-4">Department-wise Attendance ({data.date})</h2>
              <div className="h-64">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={data.departmentBreakdown}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e0f2fe" />
                    <XAxis dataKey="department" tick={{ fontSize: 11, fill: '#0c4a6e' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#0c4a6e' }} />
                    <Tooltip contentStyle={{ borderRadius: '12px', borderColor: '#bae6fd', fontSize: '12px' }} />
                    <Legend wrapperStyle={{ fontSize: '12px' }} />
                    <Bar dataKey="present" name="Present" fill="#0ea5e9" radius={[6, 6, 0, 0]} />
                    <Bar dataKey="absent" name="Absent" fill="#fb7185" radius={[6, 6, 0, 0]} />
                    <Bar dataKey="onLeave" name="On Leave" fill="#818cf8" radius={[6, 6, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </div>
          </div>

          {/* Organization Hierarchy */}
          <div className="card p-5">
            <div className="flex items-center justify-between mb-4">
              <div>
                <h2 className="text-sm font-bold text-cryo-950 flex items-center gap-2">
                  <Building2 className="h-4 w-4 text-sky-500" />
                  Organization Hierarchy
                </h2>
                <p className="text-xs text-slate-500">Manager → Department Heads → Team Members</p>
              </div>
              <Badge tone="indigo"><Crown className="h-3 w-3" /> Manager View: {isManager ? 'All Departments' : 'Scoped'}</Badge>
            </div>
            {hierarchy.length === 0 ? (
              <EmptyState icon={Building2} title="No departments configured yet" />
            ) : (
              <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
                {hierarchy.map((dept) => (
                  <div key={dept.departmentId} className="rounded-xl border border-sky-200/80 bg-gradient-to-br from-white to-sky-50/70 p-4 space-y-3">
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <p className="text-sm font-bold text-cryo-950">{dept.departmentName}</p>
                        <p className="text-xs text-sky-700 font-medium mt-0.5">
                          Lead: {dept.headName} {dept.headEmployeeId ? `(${dept.headEmployeeId})` : ''}
                        </p>
                      </div>
                      <Badge tone="blue">{dept.memberCount} staff</Badge>
                    </div>
                    {dept.members?.length > 0 && (
                      <div className="flex flex-wrap gap-1.5 pt-2 border-t border-sky-100">
                        {dept.members.slice(0, 8).map((m) => (
                          <span
                            key={m.employeeId}
                            className={`inline-flex items-center gap-1 rounded-lg px-2 py-0.5 text-[11px] font-medium border ${
                              m.isHead
                                ? 'bg-cyan-50 text-cyan-800 border-cyan-200'
                                : 'bg-white text-slate-700 border-sky-100'
                            }`}
                          >
                            {m.isHead && <Crown className="h-2.5 w-2.5" />}
                            {m.fullName}
                          </span>
                        ))}
                        {dept.members.length > 8 && (
                          <span className="text-[11px] text-slate-400 self-center">+{dept.members.length - 8} more</span>
                        )}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}
          </div>

          {isManager && (
            <div className="grid gap-6 lg:grid-cols-3">
              <div className="card p-5">
                <div className="flex items-center justify-between mb-4">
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
                            Users: {dev.reportedUserCount ?? '—'} · Punches: {dev.reportedTransactionCount ?? '—'}
                          </p>
                          <p className="text-[11px] text-slate-400 mt-0.5">Last seen: {formatDateTime(dev.lastHeartbeatAt)}</p>
                        </div>
                        <StatusBadge value={dev.online ? 'ONLINE' : 'OFFLINE'} />
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <div className="card p-5 lg:col-span-2">
                <h2 className="text-sm font-bold text-cryo-950 mb-4">Important Activities</h2>
                {activities.length === 0 ? (
                  <EmptyState icon={ShieldCheck} title="No activities recorded yet" subtitle="Logins, logouts, employee changes, and device updates will appear here." />
                ) : (
                  <div className="overflow-x-auto">
                    <table className="min-w-full text-sm">
                      <thead className="table-head">
                        <tr>
                          <th className="px-4 py-2.5">Activity</th>
                          <th className="px-4 py-2.5">User / Source</th>
                          <th className="px-4 py-2.5">Details</th>
                          <th className="px-4 py-2.5">Time</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-sky-100/70">
                        {activities.map((a) => {
                          const meta = ACTION_LABEL[a.action] || { text: a.action, tone: 'slate' };
                          const summary = a.details?.summary || `${a.action} on ${a.targetCollection}`;
                          return (
                            <tr key={a.id} className="hover:bg-sky-50/40">
                              <td className="px-4 py-2.5 whitespace-nowrap"><Badge tone={meta.tone}>{meta.text}</Badge></td>
                              <td className="px-4 py-2.5 text-slate-700 whitespace-nowrap">{a.actorEmail}</td>
                              <td className="px-4 py-2.5 text-slate-600">{summary}</td>
                              <td className="px-4 py-2.5 text-xs text-slate-500 whitespace-nowrap">{formatDateTime(a.createdAt)}</td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          )}
        </>
      )}
    </div>
  );
}
