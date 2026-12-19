import React, { useEffect, useState } from 'react';
import { RefreshCw, Clock, Edit3 } from 'lucide-react';
import { attendanceApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge, formatMinutes, formatTime } from '../../components/Ui';

export function AttendancePage() {
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));
  const [rows, setRows] = useState([]);
  const [loading, setLoading] = useState(true);
  const [processing, setProcessing] = useState(false);
  const [overrideTarget, setOverrideTarget] = useState(null);
  const [overrideForm, setOverrideForm] = useState({ status: 'PRESENT', note: '' });
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      setRows(await attendanceApi.daily(date));
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, [date]);

  async function handleProcess() {
    setProcessing(true);
    try {
      const updated = await attendanceApi.process(date);
      setRows(updated);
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
          <h1 className="text-2xl font-semibold text-slate-900">Daily Attendance</h1>
          <p className="text-sm text-slate-500">Calculated summaries from raw biometric logs, shifts, and approved leaves.</p>
        </div>
        <div className="flex items-center gap-2">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input w-auto" />
          <button type="button" onClick={handleProcess} disabled={processing} className="btn-primary">
            <RefreshCw className={`h-4 w-4 ${processing ? 'animate-spin' : ''}`} />
            {processing ? 'Processing...' : 'Process Date'}
          </button>
        </div>
      </div>

      <div className="card overflow-hidden">
        {loading ? <PageLoader /> : rows.length === 0 ? (
          <EmptyState icon={Clock} title="No attendance summaries for this date" subtitle="Click 'Process Date' to calculate summaries from raw ADMS logs." />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="bg-slate-50 border-b border-slate-200 text-left text-xs uppercase text-slate-500">
                <tr>
                  <th className="px-5 py-3">Employee ID</th>
                  <th className="px-5 py-3">Check-In</th>
                  <th className="px-5 py-3">Check-Out</th>
                  <th className="px-5 py-3">Work Hours</th>
                  <th className="px-5 py-3">Late</th>
                  <th className="px-5 py-3">Early Out</th>
                  <th className="px-5 py-3">Punches</th>
                  <th className="px-5 py-3">Status</th>
                  <th className="px-5 py-3 text-right">Override</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {rows.map((r) => (
                  <tr key={r.id}>
                    <td className="px-5 py-3 font-mono font-semibold text-cryo-700">{r.internalEmployeeId}</td>
                    <td className="px-5 py-3">{formatTime(r.firstCheckIn)}</td>
                    <td className="px-5 py-3">{formatTime(r.lastCheckOut)}</td>
                    <td className="px-5 py-3 font-medium">{formatMinutes(r.totalWorkMinutes)}</td>
                    <td className="px-5 py-3 text-amber-700">{r.lateMinutes > 0 ? `${r.lateMinutes}m` : '—'}</td>
                    <td className="px-5 py-3 text-rose-700">{r.earlyDepartureMinutes > 0 ? `${r.earlyDepartureMinutes}m` : '—'}</td>
                    <td className="px-5 py-3">{r.punchCount}</td>
                    <td className="px-5 py-3">
                      <StatusBadge value={r.status} />
                      {r.manualOverride && <span className="ml-1.5 text-[10px] font-semibold text-slate-500">(edited)</span>}
                    </td>
                    <td className="px-5 py-3 text-right">
                      <button type="button" onClick={() => { setOverrideTarget(r); setOverrideForm({ status: r.status, note: '' }); }}
                        className="btn-secondary text-xs px-2.5 py-1.5"><Edit3 className="h-3.5 w-3.5" /> Fix</button>
                    </td>
                  </tr>
                ))}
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
