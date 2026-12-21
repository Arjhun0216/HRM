import React, { useEffect, useState } from 'react';
import { Terminal, RefreshCw, Search, Fingerprint, Radio } from 'lucide-react';
import { biometricApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { PageLoader, EmptyState, Badge, StatusBadge, formatDateTime } from '../../components/Ui';

const LOGIN_LOGOUT_EVENTS = {
  ATTENDANCE_LOGIN: { label: 'Login / Break In', tone: 'green' },
  ATTENDANCE_LOGOUT: { label: 'Logout / Break Out', tone: 'blue' },
  ATTENDANCE_PUNCH: { label: 'Attendance Punch', tone: 'green' },
};

export function MachineLogsPage() {
  const [logs, setLogs] = useState([]);
  const [devices, setDevices] = useState([]);
  const [eventType, setEventType] = useState('');
  const [search, setSearch] = useState('');
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [loading, setLoading] = useState(true);
  const [syncing, setSyncing] = useState(false);
  const [handshaking, setHandshaking] = useState(false);
  const { showToast } = useToast();

  async function load(silent = false) {
    if (!silent) setLoading(true);
    try {
      const [l, d] = await Promise.all([
        biometricApi.listMachineLogs(eventType ? { eventType } : {}),
        biometricApi.listDevices(),
      ]);
      setLogs(l);
      setDevices(d);
    } catch (err) {
      if (!silent) showToast(getErrorMessage(err, 'Failed to load machine logs.'), 'error');
    } finally {
      if (!silent) setLoading(false);
    }
  }

  useEffect(() => { load(false); }, [eventType]);

  useEffect(() => {
    if (!autoRefresh) return undefined;
    const timer = window.setInterval(() => load(true), 5000);
    return () => window.clearInterval(timer);
  }, [autoRefresh, eventType]);

  async function handleSyncUsers() {
    setSyncing(true);
    try {
      const res = await biometricApi.syncDeviceUsers();
      showToast(res.message || 'User sync requested.', 'success');
      window.setTimeout(() => load(true), 2500);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setSyncing(false);
    }
  }

  async function handleHandshake() {
    setHandshaking(true);
    try {
      const res = await biometricApi.triggerHandshake();
      showToast(res.message || 'Handshake queued.', 'success');
      window.setTimeout(() => load(true), 2500);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setHandshaking(false);
    }
  }

  // Display ONLY Login and Logout machine events
  const visible = logs.filter((l) => {
    if (!LOGIN_LOGOUT_EVENTS[l.eventType]) return false;
    if (eventType && l.eventType !== eventType) return false;
    const q = search.trim().toLowerCase();
    const label = (LOGIN_LOGOUT_EVENTS[l.eventType]?.label || '').toLowerCase();
    return !q || label.includes(q) || (l.summary || '').toLowerCase().includes(q);
  });

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">Machine Login / Logout Logs</h1>
          <p className="text-sm text-slate-500">Live biometric login and logout activity with employee name and exact time.</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <label className="inline-flex items-center gap-2 rounded-xl border border-sky-200 bg-white/90 px-3 py-2 text-xs font-medium text-cryo-900 cursor-pointer shadow-sm">
            <input type="checkbox" checked={autoRefresh} onChange={(e) => setAutoRefresh(e.target.checked)} className="accent-sky-500" />
            Live (5s)
          </label>
          <button type="button" onClick={handleHandshake} disabled={handshaking} className="btn-secondary">
            <Radio className={`h-4 w-4 text-sky-500 ${handshaking ? 'animate-pulse' : ''}`} />
            {handshaking ? 'Pinging...' : 'Handshake'}
          </button>
          <button type="button" onClick={handleSyncUsers} disabled={syncing} className="btn-primary">
            <Fingerprint className="h-4 w-4" />
            {syncing ? 'Syncing...' : 'Sync Users'}
          </button>
          <button type="button" onClick={() => load(false)} className="btn-secondary">
            <RefreshCw className="h-4 w-4" />
          </button>
        </div>
      </div>

      {devices.length > 0 && (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {devices.map((d) => {
            const online = d.lastHeartbeatAt && (Date.now() - new Date(d.lastHeartbeatAt).getTime() < 5 * 60 * 1000);
            return (
              <div key={d.id} className="card px-4 py-3.5 flex items-center justify-between gap-3 border-l-4 border-l-sky-500">
                <div className="min-w-0">
                  <p className="text-sm font-semibold text-cryo-950 truncate">{d.deviceName}</p>
                  <p className="text-xs text-slate-500">
                    Users on machine: {d.reportedUserCount ?? '—'} · Punches: {d.reportedTransactionCount ?? '—'}
                  </p>
                </div>
                <StatusBadge value={online ? 'ONLINE' : 'OFFLINE'} />
              </div>
            );
          })}
        </div>
      )}

      <div className="flex flex-wrap items-center gap-3">
        <div className="relative flex-1 min-w-[220px] max-w-sm">
          <Search className="h-4 w-4 text-sky-400 absolute left-3 top-2.5" />
          <input className="input pl-9" placeholder="Search employee name, login, or logout..." value={search} onChange={(e) => setSearch(e.target.value)} />
        </div>
        <select className="input w-auto" value={eventType} onChange={(e) => setEventType(e.target.value)}>
          <option value="">All Login & Logout</option>
          <option value="ATTENDANCE_LOGIN">Login / Break In</option>
          <option value="ATTENDANCE_LOGOUT">Logout / Break Out</option>
        </select>
      </div>

      <div className="card overflow-hidden">
        {loading ? <PageLoader /> : visible.length === 0 ? (
          <EmptyState
            icon={Terminal}
            title="No login/logout events yet"
            subtitle="Biometric fingerprint and face logins/logouts will appear here in real time."
          />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="table-head">
                <tr>
                  <th className="px-5 py-3.5">Recorded At</th>
                  <th className="px-5 py-3.5">Type</th>
                  <th className="px-5 py-3.5">Employee & Time Details</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-sky-100/80">
                {visible.map((l) => {
                  const meta = LOGIN_LOGOUT_EVENTS[l.eventType] || { label: l.eventType, tone: 'slate' };
                  return (
                    <tr key={l.id} className="hover:bg-sky-50/50 transition-colors">
                      <td className="px-5 py-3 whitespace-nowrap text-xs text-slate-500">{formatDateTime(l.createdAt)}</td>
                      <td className="px-5 py-3 whitespace-nowrap"><Badge tone={meta.tone}>{meta.label}</Badge></td>
                      <td className="px-5 py-3 text-cryo-950 font-medium">{l.summary}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
