import React, { useEffect, useState } from 'react';
import { Clock, Coffee } from 'lucide-react';
import { attendanceApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { PageLoader, EmptyState, StatusBadge, StatCard, formatMinutes, formatLate, formatTime } from '../../components/Ui';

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
          <h1 className="text-2xl font-bold text-cryo-950">My Attendance</h1>
          <p className="text-sm text-slate-500">First login after 6:00 AM, last logout before 11:59 PM, and tracked break intervals.</p>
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
                  <thead className="table-head">
                    <tr>
                      <th className="px-5 py-3.5">Date</th>
                      <th className="px-5 py-3.5">First Login</th>
                      <th className="px-5 py-3.5">Last Logout</th>
                      <th className="px-5 py-3.5">Breaks</th>
                      <th className="px-5 py-3.5">Working Hours</th>
                      <th className="px-5 py-3.5">Late</th>
                      <th className="px-5 py-3.5">Status</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-sky-100/80">
                    {data.history.map((r) => (
                      <tr key={r.id} className="hover:bg-sky-50/40">
                        <td className="px-5 py-3 font-medium text-cryo-950">{r.date}</td>
                        <td className="px-5 py-3 text-emerald-700 font-medium">{formatTime(r.firstCheckIn)}</td>
                        <td className="px-5 py-3 text-cryo-700 font-medium">{formatTime(r.lastCheckOut)}</td>
                        <td className="px-5 py-3 text-xs">
                          {r.breaks && r.breaks.length > 0 ? (
                            <div className="flex flex-wrap gap-1">
                              {r.breaks.map((b, idx) => (
                                <span key={idx} className="inline-flex items-center gap-1 rounded-lg bg-sky-50 border border-sky-200 px-2 py-0.5 text-cryo-800">
                                  <Coffee className="h-3 w-3 text-sky-500" />
                                  {formatTime(b.start)}–{b.end ? formatTime(b.end) : 'open'} ({b.durationMinutes}m)
                                </span>
                              ))}
                            </div>
                          ) : r.totalBreakMinutes > 0 ? `${r.totalBreakMinutes}m` : '—'}
                        </td>
                        <td className="px-5 py-3 font-semibold">{formatMinutes(r.totalWorkMinutes)}</td>
                        <td className="px-5 py-3 text-amber-700 whitespace-nowrap">{formatLate(r.lateMinutes)}</td>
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
