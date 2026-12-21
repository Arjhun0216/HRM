import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { RefreshCw, Clock, Edit3, Coffee } from 'lucide-react';
import { attendanceApi, employeeApi } from '../../api/services';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge, formatMinutes, formatTime } from '../../components/Ui';

function computeLiveNetMinutes(record, nowMs, isToday) {
  if (!record) return 0;
  if (record.totalWorkMinutes > 0 && record.lastCheckOut) return record.totalWorkMinutes;
  if (isToday && record.firstCheckIn && !record.lastCheckOut) {
    const startMs = new Date(record.firstCheckIn).getTime();
    const diffMins = Math.floor((nowMs - startMs) / 60000);
    return Math.max(0, diffMins - (record.totalBreakMinutes || 0));
  }
  return record.totalWorkMinutes || 0;
}

export function AttendancePage() {
  const { isManager } = useAuth();
  const todayStr = new Date().toISOString().slice(0, 10);
  const [date, setDate] = useState(todayStr);
  const [rows, setRows] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [loading, setLoading] = useState(true);
  const [processing, setProcessing] = useState(false);
  const [nowMs, setNowMs] = useState(Date.now());
  const [overrideTarget, setOverrideTarget] = useState(null);
  const [overrideForm, setOverrideForm] = useState({ status: 'PRESENT', note: '' });
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const [att, emps] = await Promise.all([attendanceApi.daily(date), employeeApi.list()]);
      setRows(att);
      setEmployees(emps);
      setNowMs(Date.now());
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, [date]);

  // Tick live net hours every 30 seconds for employees currently logged in today
  useEffect(() => {
    const timer = window.setInterval(() => setNowMs(Date.now()), 30000);
    return () => window.clearInterval(timer);
  }, []);

  const empNameMap = Object.fromEntries(employees.map((e) => [e.employeeId, e.fullName]));
  const isToday = date === todayStr;

  async function handleProcess() {
    setProcessing(true);
    try {
      const updated = await attendanceApi.process(date);
      setRows(updated);
      setNowMs(Date.now());
      showToast(`Processed attendance for ${updated.length} active employee(s).`, 'success');
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setProcessing(false);
    }
  }

  async function handleOverride(e) {
    e.preventDefault();
    try {
      await attendanceApi.override(overrideTarget.id, {
        status: overrideForm.status,
        firstCheckIn: overrideTarget.firstCheckIn,
        lastCheckOut: overrideTarget.lastCheckOut,
        note: overrideForm.note,
      });
      showToast('Attendance override saved & audited.', 'success');
      setOverrideTarget(null);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">Daily Attendance</h1>
          <p className="text-sm text-slate-500">Shift: 9:30 AM – 6:00 PM · Late calculated from 9:30 AM · Live net hours tracked automatically.</p>
        </div>
        <div className="flex items-center gap-2">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input w-auto" />
          {isManager && (
            <button type="button" onClick={handleProcess} disabled={processing} className="btn-primary">
              <RefreshCw className={`h-4 w-4 ${processing ? 'animate-spin' : ''}`} />
              {processing ? 'Processing...' : 'Process Date'}
            </button>
          )}
        </div>
      </div>

      <div className="card overflow-hidden">
        {loading ? <PageLoader /> : rows.length === 0 ? (
          <EmptyState icon={Clock} title="No attendance summaries for this date" subtitle={isManager ? "Click 'Process Date' to calculate summaries from raw ADMS logs." : 'Attendance has not been processed for this date yet.'} />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="table-head">
                <tr>
                  <th className="px-5 py-3.5">Employee ID</th>
                  <th className="px-5 py-3.5">Employee Name</th>
                  <th className="px-5 py-3.5">First Login</th>
                  <th className="px-5 py-3.5">Last Logout</th>
                  <th className="px-5 py-3.5">Break Intervals</th>
                  <th className="px-5 py-3.5">Live Net Hours</th>
                  <th className="px-5 py-3.5">Late (from 9:30 AM)</th>
                  <th className="px-5 py-3.5">Punches</th>
                  <th className="px-5 py-3.5">Status</th>
                  {isManager && <th className="px-5 py-3.5 text-right">Override</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-sky-100/80">
                {rows.map((r) => {
                  const netMins = computeLiveNetMinutes(r, nowMs, isToday);
                  const liveActive = isToday && r.firstCheckIn && !r.lastCheckOut;
                  const detailUrl = `/admin/employees/${encodeURIComponent(r.internalEmployeeId)}`;
                  return (
                    <tr key={r.id} className="hover:bg-sky-50/40">
                      <td className="px-5 py-3 font-mono font-semibold text-cryo-700 whitespace-nowrap">
                        <Link to={detailUrl} className="hover:underline">{r.internalEmployeeId}</Link>
                      </td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        <Link to={detailUrl} className="font-semibold text-cryo-950 hover:text-sky-700 hover:underline">
                          {empNameMap[r.internalEmployeeId] || r.internalEmployeeId}
                        </Link>
                      </td>
                      <td className="px-5 py-3 text-emerald-700 font-medium whitespace-nowrap">{formatTime(r.firstCheckIn)}</td>
                      <td className="px-5 py-3 text-cryo-700 font-medium whitespace-nowrap">
                        {liveActive ? <span className="text-sky-600 font-semibold">Active</span> : formatTime(r.lastCheckOut)}
                      </td>
                      <td className="px-5 py-3 text-xs">
                        {r.breaks && r.breaks.length > 0 ? (
                          <div className="space-y-1">
                            {r.breaks.map((b, idx) => (
                              <span key={idx} className="inline-flex items-center gap-1 mr-1 rounded-lg bg-sky-50 border border-sky-200 px-2 py-0.5 text-cryo-800 whitespace-nowrap">
                                <Coffee className="h-3 w-3 text-sky-500" />
                                {formatTime(b.start)}–{b.end ? formatTime(b.end) : 'open'} ({b.durationMinutes}m)
                              </span>
                            ))}
                          </div>
                        ) : r.totalBreakMinutes > 0 ? (
                          <span className="text-slate-600">{r.totalBreakMinutes}m (shift)</span>
                        ) : (
                          <span className="text-slate-400">—</span>
                        )}
                      </td>
                      <td className="px-5 py-3 font-semibold text-cryo-950 whitespace-nowrap">
                        {formatMinutes(netMins)}
                        {liveActive && <span className="ml-1.5 inline-block h-2 w-2 rounded-full bg-emerald-500 animate-pulse" title="Live active session" />}
                      </td>
                      <td className="px-5 py-3 text-amber-700 font-medium whitespace-nowrap">{r.lateMinutes > 0 ? `${r.lateMinutes}m` : '—'}</td>
                      <td className="px-5 py-3">{r.punchCount}</td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        <StatusBadge value={r.status} />
                        {r.manualOverride && <span className="ml-1.5 text-[10px] font-semibold text-slate-500">(edited)</span>}
                      </td>
                      {isManager && (
                        <td className="px-5 py-3 text-right">
                          <button type="button" onClick={() => { setOverrideTarget(r); setOverrideForm({ status: r.status, note: '' }); }}
                            className="btn-secondary text-xs px-2.5 py-1.5"><Edit3 className="h-3.5 w-3.5" /> Fix</button>
                        </td>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <Modal open={Boolean(overrideTarget)} onClose={() => setOverrideTarget(null)} title={`Manual Override — ${overrideTarget?.internalEmployeeId}`}>
        <form onSubmit={handleOverride} className="space-y-4">
          <p className="text-xs text-slate-500">Manual overrides are recorded permanently in the security audit trail and do not modify raw biometric logs.</p>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">Status</label>
            <select className="input" value={overrideForm.status} onChange={(e) => setOverrideForm({ ...overrideForm, status: e.target.value })}>
              <option value="PRESENT">PRESENT</option><option value="ABSENT">ABSENT</option>
              <option value="HALF_DAY">HALF_DAY</option><option value="ON_LEAVE">ON_LEAVE</option>
              <option value="WEEK_OFF">WEEK_OFF</option><option value="MISSING_PUNCH">MISSING_PUNCH</option>
            </select>
          </div>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">Audit Reason Note</label>
            <textarea required rows={3} className="input" placeholder="e.g., Verified field visit with manager"
              value={overrideForm.note} onChange={(e) => setOverrideForm({ ...overrideForm, note: e.target.value })} />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setOverrideTarget(null)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Save Override</button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
