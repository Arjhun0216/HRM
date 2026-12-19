import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Clock, CalendarCheck, CalendarX, CalendarDays, ClockAlert, KeyRound, AlertCircle } from 'lucide-react';
import { dashboardApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { StatCard, PageLoader, StatusBadge, EmptyState, formatMinutes } from '../../components/Ui';

export function EmployeeDashboardPage() {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const { showToast } = useToast();

  useEffect(() => {
    dashboardApi.me()
      .then(setData)
      .catch((err) => showToast(getErrorMessage(err), 'error'))
      .finally(() => setLoading(false));
  }, []);

  if (loading || !data) return <PageLoader />;
  const today = data.todayAttendance;
  const ms = data.monthlySummary || {};

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-slate-900">
            Welcome, {data.profile?.fullName || data.username}
          </h1>
          <p className="text-sm text-slate-500">
            {data.employeeId || 'Employee'} · {data.profile?.designation || 'Staff'}
          </p>
        </div>

        <Link to="/employee/password" className="btn-secondary">
          <KeyRound className="h-4 w-4 text-cryo-700" />
          Change Password
        </Link>
      </div>

      {data.mustChangePassword && (
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          <div className="flex items-start gap-2.5">
            <AlertCircle className="h-5 w-5 text-amber-600 shrink-0 mt-0.5" />
            <span>You are using the default password. Please change your password for account security.</span>
          </div>
          <Link to="/employee/password" className="text-xs font-semibold text-amber-900 underline shrink-0">
            Update now
          </Link>
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
        <StatCard
          icon={Clock}
          label="Today's Hours"
          value={formatMinutes(today?.totalWorkMinutes)}
          sub={today?.status ? `Status: ${today.status}` : 'Recorded via office terminal'}
          tone="blue"
        />
        <StatCard icon={CalendarCheck} label="Present Days" value={ms.presentDays ?? 0} tone="green" />
        <StatCard icon={CalendarX} label="Absent Days" value={ms.absentDays ?? 0} tone="red" />
        <StatCard icon={CalendarDays} label="Approved Leave" value={ms.leaveDays ?? 0} tone="blue" />
        <StatCard icon={ClockAlert} label="Late Arrivals" value={ms.lateArrivals ?? 0} tone="amber" />
      </div>

      <div className="rounded-md border border-cryo-200 bg-cryo-50 px-4 py-2.5 text-xs text-cryo-900">
        Attendance is recorded automatically by the office biometric terminal. Self check-in / check-out is disabled.
      </div>

      <div className="card p-5">
        <h2 className="text-sm font-bold text-slate-900 mb-4">Recent Attendance History</h2>
        {!data.recentHistory?.length ? (
          <EmptyState icon={Clock} title="No attendance records yet" subtitle="Processed attendance entries will appear here." />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="border-b border-slate-200 text-left text-xs uppercase text-slate-500">
                <tr>
                  <th className="py-2 pr-4">Date</th>
                  <th className="py-2 pr-4">Working Hours</th>
                  <th className="py-2 pr-4">Late</th>
                  <th className="py-2">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {data.recentHistory.map((r) => (
                  <tr key={r.id}>
                    <td className="py-2.5 pr-4 font-medium">{r.date}</td>
                    <td className="py-2.5 pr-4">{formatMinutes(r.totalWorkMinutes)}</td>
                    <td className="py-2.5 pr-4 text-amber-700">{r.lateMinutes > 0 ? `${r.lateMinutes}m` : '—'}</td>
                    <td className="py-2.5"><StatusBadge value={r.status} /></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
