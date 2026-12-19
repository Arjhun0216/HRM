import React, { useEffect, useState } from 'react';
import { Terminal, RefreshCw, Search, Fingerprint } from 'lucide-react';
import { biometricApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { PageLoader, EmptyState, Badge, StatusBadge, formatDateTime } from '../../components/Ui';

const EVENT_TONE = {
  ATTENDANCE_PUNCH: { label: 'Attendance Punch', tone: 'green' },
  USER_SYNCED: { label: 'User Registered / Synced', tone: 'green' },
  OPERLOG: { label: 'Operation Log', tone: 'blue' },
  HANDSHAKE: { label: 'Terminal Handshake', tone: 'blue' },
  OPTIONS_SYNC: { label: 'Settings Synced', tone: 'blue' },
  DATA_RECEIVED: { label: 'Data Received', tone: 'green' },
  COMMAND_SENT: { label: 'Sync Requested', tone: 'amber' },
  COMMAND_ACK: { label: 'Command Confirmed', tone: 'green' },
  TEMPLATE_SKIPPED: { label: 'Biometric Template Skipped', tone: 'slate' },
  REJECTED: { label: 'Blocked Device', tone: 'red' },
  ENDPOINT_OTHER: { label: 'Other Event', tone: 'amber' },
  HEARTBEAT: { label: 'Online Check-In', tone: 'slate' },
};

export function MachineLogsPage() {
  const [logs, setLogs] = useState([]);
  const [devices, setDevices] = useState([]);
  const [eventType, setEventType] = useState('');
  const [search, setSearch] = useState('');
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [loading, setLoading] = useState(true);
  const [syncing, setSyncing] = useState(false);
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

  const visible = logs.filter((l) => {
    const q = search.trim().toLowerCase();
    const label = (EVENT_TONE[l.eventType]?.label || l.eventType || '').toLowerCase();
    return !q
      || label.includes(q)
      || (l.summary || '').toLowerCase().includes(q)
      || (l.serialNumber || '').toLowerCase().includes(q)
      || (l.sourceIp || '').toLowerCase().includes(q);
  });

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-slate-900">Machine Activity Logs</h1>
          <p className="text-sm text-slate-500">Readable event history from your ZKTeco ProBio Plus attendance terminal.</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <label className="inline-flex items-center gap-2 rounded-md border border-slate-300 bg-white px-3 py-2 text-xs font-medium text-slate-700 cursor-pointer">
            <input type="checkbox" checked={autoRefresh} onChange={(e) => setAutoRefresh(e.target.checked)} />
            Live (5s)
          </label>
          <button type="button" onClick={handleSyncUsers} disabled={syncing} className="btn-primary">
            <Fingerprint className="h-4 w-4" />
            {syncing ? 'Queuing...' : 'Sync Users'}
          </button>
          <button type="button" onClick={() => load(false)} className="btn-secondary">
            <RefreshCw className="h-4 w-4" /> Refresh
          </button>
        </div>
      </div>

      {devices.length > 0 && (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {devices.map((d) => {
            const online = d.lastHeartbeatAt && (Date.now() - new Date(d.lastHeartbeatAt).getTime() < 5 * 60 * 1000);
            return (
              <div key={d.id} className="card px-4 py-3 flex items-center justify-between gap-3 border-l-4 border-l-cryo-600">
                <div className="min-w-0">
                  <p className="text-sm font-semibold text-slate-900 truncate">{d.deviceName}</p>
                  <p className="text-xs text-slate-500 font-mono">{d.serialNumber} · {d.reportedDeviceIp || 'IP pending'}</p>
                  <p className="text-[11px] text-slate-400">
                    FW: {d.firmwareVersion || '—'} · Users: {d.reportedUserCount ?? '—'} · Txns: {d.reportedTransactionCount ?? '—'}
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
          <Search className="h-4 w-4 text-slate-400 absolute left-3 top-2.5" />
          <input className="input pl-9" placeholder="Search event type, description, terminal..." value={search} onChange={(e) => setSearch(e.target.value)} />
        </div>
        <select className="input w-auto" value={eventType} onChange={(e) => setEventType(e.target.value)}>
          <option value="">All Event Types</option>
          {Object.entries(EVENT_TONE).map(([k, v]) => (
            <option key={k} value={k}>{v.label}</option>
          ))}
        </select>
      </div>

      <div className="card overflow-hidden">
        {loading ? <PageLoader /> : visible.length === 0 ? (
          <EmptyState
            icon={Terminal}
            title="No machine events recorded yet"
            subtitle="Once the attendance terminal connects, events like handshakes, user registrations, and punches will appear here."
          />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="bg-cryo-50 border-b border-slate-200 text-left text-xs uppercase text-cryo-900">
                <tr>
                  <th className="px-5 py-3">Time</th>
                  <th className="px-5 py-3">Event Type</th>
                  <th className="px-5 py-3">Terminal</th>
                  <th className="px-5 py-3">Description</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {visible.map((l) => {
                  const meta = EVENT_TONE[l.eventType] || { label: l.eventType, tone: 'slate' };
                  return (
                    <tr key={l.id} className="hover:bg-cryo-50/40">
                      <td className="px-5 py-3 whitespace-nowrap text-xs text-slate-500">{formatDateTime(l.createdAt)}</td>
                      <td className="px-5 py-3 whitespace-nowrap"><Badge tone={meta.tone}>{meta.label}</Badge></td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        <p className="font-mono text-xs font-semibold text-slate-800">{l.serialNumber}</p>
                        <p className="text-[11px] text-slate-400">{l.sourceIp || '—'}</p>
                      </td>
                      <td className="px-5 py-3 text-slate-700">{l.summary}</td>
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
