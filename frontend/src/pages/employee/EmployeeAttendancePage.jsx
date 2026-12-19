import React, { useEffect, useState } from 'react';
import { Clock } from 'lucide-react';
import { attendanceApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { PageLoader, EmptyState, StatusBadge, StatCard, formatMinutes, formatTime } from '../../components/Ui';

export function EmployeeAttendancePage() {
  const now = new Date();
  const [month, setMonth] = useState(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const { showToast } = useToast();

  useEffect(() => {
    const [y, m] = month.split('-').map(Number);
    setLoading(true);
    attendanceApi.myMonthly(y, m)
      .then(setData)
      .catch((err) => showToast(getErrorMessage(err), 'error'))
      .finally(() => setLoading(false));
  }, [month]);

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold text-slate-900">My Attendance</h1>
          <p className="text-sm text-slate-500">Read-only view of your monthly attendance summary and daily punches.</p>
        </div>
        <input type="month" value={month} onChange={(e) => setMonth(e.target.value)} className="input w-auto" />
      </div>

      {loading || !data ? <PageLoader /> : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <StatCard label="Present Days" value={data.presentDays} tone="green" />
            <StatCard label="Absent Days" value={data.absentDays} tone="red" />
            <StatCard label="Leave Days" value={data.leaveDays} tone="blue" />
            <StatCard label="Total Hours" value={formatMinutes(data.totalWorkMinutes)} sub={`${data.lateArrivals} late arrival(s)`} tone="amber" />
          </div>

          <div className="card overflow-hidden">
            {!data.history?.length ? (
              <EmptyState icon={Clock} title="No attendance records for this month" />
            ) : (
              <div className="overflow-x-auto">
                <table className="min-w-full text-sm">
                  <thead className="bg-slate-50 border-b border-slate-200 text-left text-xs uppercase text-slate-500">
                    <tr>
                      <th className="px-5 py-3">Date</th>
                      <th className="px-5 py-3">Check-In</th>
                      <th className="px-5 py-3">Check-Out</th>
                      <th className="px-5 py-3">Working Hours</th>
                      <th className="px-5 py-3">Late</th>
                      <th className="px-5 py-3">Status</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {data.history.map((r) => (
                      <tr key={r.id}>
                        <td className="px-5 py-3 font-medium">{r.date}</td>
                        <td className="px-5 py-3">{formatTime(r.firstCheckIn)}</td>
                        <td className="px-5 py-3">{formatTime(r.lastCheckOut)}</td>
                        <td className="px-5 py-3">{formatMinutes(r.totalWorkMinutes)}</td>
                        <td className="px-5 py-3 text-amber-700">{r.lateMinutes > 0 ? `${r.lateMinutes}m` : '—'}</td>
                        <td className="px-5 py-3"><StatusBadge value={r.status} /></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </div>
  );
}
