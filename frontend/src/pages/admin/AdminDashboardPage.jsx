import React, { useEffect, useState } from 'react';
import {
  Users, UserCheck, UserX, CalendarOff, ClockAlert, Percent,
  RefreshCw, ShieldCheck, Fingerprint,
} from 'lucide-react';
import {
  ResponsiveContainer, BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, Legend,
} from 'recharts';
import { dashboardApi, departmentApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { StatCard, PageLoader, StatusBadge, EmptyState, Badge, formatDateTime } from '../../components/Ui';

const ACTION_LABEL = {
  AUTH_LOGIN: { text: 'Login', tone: 'green' },
  AUTH_LOGOUT: { text: 'Logout', tone: 'slate' },
  PASSWORD_CHANGED: { text: 'Password', tone: 'blue' },
  EMPLOYEE_CREATED: { text: 'New Employee', tone: 'blue' },
  USER_CREATED: { text: 'New Account', tone: 'blue' },
  DEVICE_REGISTERED: { text: 'Device Added', tone: 'amber' },
  DEVICE_STATUS_CHANGED: { text: 'Device Status', tone: 'amber' },
  DEVICE_UPDATED: { text: 'Device Sync', tone: 'blue' },
  DEVICE_SYNC_REQUESTED: { text: 'User Sync', tone: 'blue' },
  DEVICE_USER_SYNCED: { text: 'Machine User', tone: 'green' },
  DEVICE_USER_MAPPED: { text: 'Device Mapping', tone: 'blue' },
  ATTENDANCE_OVERRIDDEN: { text: 'Attendance Fix', tone: 'amber' },
  LEAVE_APPROVED: { text: 'Leave Approved', tone: 'green' },
  LEAVE_REJECTED: { text: 'Leave Rejected', tone: 'red' },
  LEAVE_APPLIED: { text: 'Leave Request', tone: 'blue' },
};

export function AdminDashboardPage() {
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));
  const [departmentId, setDepartmentId] = useState('');
  const [departments, setDepartments] = useState([]);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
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

  const stats = data?.stats || {};
  const activities = data?.recentActivities || [];

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-slate-900">HR Dashboard</h1>
          <p className="text-sm text-slate-500">Attendance summary, terminal health, and important system activity.</p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input w-auto" />
          <select value={departmentId} onChange={(e) => setDepartmentId(e.target.value)} className="input w-auto">
            <option value="">All Departments</option>
            {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
          </select>
          <button type="button" onClick={load} className="btn-secondary">
            <RefreshCw className="h-4 w-4" /> Refresh
          </button>
        </div>
      </div>

      {loading || !data ? <PageLoader /> : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
            <StatCard icon={Users} label="Total Employees" value={stats.totalEmployees} sub={`${stats.activeEmployees} active`} tone="blue" />
            <StatCard icon={UserCheck} label="Present Today" value={stats.presentToday} tone="green" />
            <StatCard icon={UserX} label="Absent Today" value={stats.absentToday} tone="red" />
            <StatCard icon={CalendarOff} label="On Leave" value={stats.onLeaveToday} tone="blue" />
            <StatCard icon={ClockAlert} label="Late Arrivals" value={stats.lateArrivals} tone="amber" />
            <StatCard icon={Percent} label="Attendance %" value={`${stats.attendancePercentage}%`} tone="green" />
          </div>

          <div className="grid gap-6 lg:grid-cols-2">
            <div className="card p-5">
              <h2 className="text-sm font-bold text-slate-900 mb-4">7-Day Attendance Trend</h2>
              <div className="h-64">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={data.weeklyTrend}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                    <XAxis dataKey="date" tick={{ fontSize: 11 }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11 }} />
                    <Tooltip />
                    <Legend />
                    <Bar dataKey="present" name="Present" fill="#0284c7" radius={[3, 3, 0, 0]} />
                    <Bar dataKey="absent" name="Absent" fill="#e11d48" radius={[3, 3, 0, 0]} />
                    <Bar dataKey="leave" name="Leave" fill="#38bdf8" radius={[3, 3, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </div>

            <div className="card p-5">
              <h2 className="text-sm font-bold text-slate-900 mb-4">Department-wise Present ({data.date})</h2>
              <div className="h-64">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={data.departmentBreakdown}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                    <XAxis dataKey="department" tick={{ fontSize: 11 }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11 }} />
                    <Tooltip />
                    <Bar dataKey="present" name="Present" fill="#0369a1" radius={[3, 3, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </div>
          </div>

          <div className="grid gap-6 lg:grid-cols-3">
            <div className="card p-5">
              <h2 className="text-sm font-bold text-slate-900 mb-4">Attendance Terminal Status</h2>
              {data.devices.length === 0 ? (
                <EmptyState icon={Fingerprint} title="No devices registered" />
              ) : (
                <div className="space-y-3">
                  {data.devices.map((dev) => (
                    <div key={dev.id} className="rounded-md border border-slate-200 bg-cryo-50/40 p-3 flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <p className="text-sm font-semibold text-slate-900 truncate">{dev.deviceName}</p>
                        <p className="text-xs text-slate-600">SN: {dev.serialNumber}</p>
                        <p className="text-xs text-slate-500 mt-1">Last seen: {formatDateTime(dev.lastHeartbeatAt)}</p>
                      </div>
                      <StatusBadge value={dev.online ? 'ONLINE' : 'OFFLINE'} />
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div className="card p-5 lg:col-span-2">
              <h2 className="text-sm font-bold text-slate-900 mb-4">Important Activities</h2>
              {activities.length === 0 ? (
                <EmptyState icon={ShieldCheck} title="No activities recorded yet" subtitle="Logins, logouts, employee changes, and device updates will appear here." />
              ) : (
                <div className="overflow-x-auto">
                  <table className="min-w-full text-sm">
                    <thead className="border-b border-slate-200 text-left text-xs uppercase text-slate-500">
                      <tr>
                        <th className="py-2 pr-4">Activity</th>
                        <th className="py-2 pr-4">User / Source</th>
                        <th className="py-2 pr-4">Details</th>
                        <th className="py-2">Time</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {activities.map((a) => {
                        const meta = ACTION_LABEL[a.action] || { text: a.action, tone: 'slate' };
                        const summary = a.details?.summary || `${a.action} on ${a.targetCollection}`;
                        return (
                          <tr key={a.id}>
                            <td className="py-2.5 pr-4 whitespace-nowrap"><Badge tone={meta.tone}>{meta.text}</Badge></td>
                            <td className="py-2.5 pr-4 text-slate-700 whitespace-nowrap">{a.actorEmail}</td>
                            <td className="py-2.5 pr-4 text-slate-600">{summary}</td>
                            <td className="py-2.5 text-xs text-slate-500 whitespace-nowrap">{formatDateTime(a.createdAt)}</td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </div>
        </>
      )}
    </div>
  );
}
