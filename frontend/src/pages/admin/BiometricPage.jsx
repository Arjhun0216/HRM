import React, { useEffect, useState } from 'react';
import { Fingerprint, Plus, Link2, RefreshCw, Radio, Trash2 } from 'lucide-react';
import { biometricApi, employeeApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge, formatDateTime } from '../../components/Ui';

export function BiometricPage() {
  const [tab, setTab] = useState('devices');
  const [devices, setDevices] = useState([]);
  const [deviceUsers, setDeviceUsers] = useState([]);
  const [logs, setLogs] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [loading, setLoading] = useState(true);
  const [devModal, setDevModal] = useState(false);
  const [devForm, setDevForm] = useState({ serialNumber: '', deviceName: '', model: 'ProBio Plus', location: '' });
  const [mapTarget, setMapTarget] = useState(null);
  const [selectedEmpId, setSelectedEmpId] = useState('');
  const [resetModal, setResetModal] = useState(false);
  const [resetText, setResetText] = useState('');
  const [resetting, setResetting] = useState(false);
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const [d, du, l, e] = await Promise.all([
        biometricApi.listDevices(),
        biometricApi.listDeviceUsers(),
        biometricApi.listRawLogs(),
        employeeApi.list(),
      ]);
      setDevices(d);
      setDeviceUsers(du);
      setLogs(l);
      setEmployees(e);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, []);

  async function handleRegister(ev) {
    ev.preventDefault();
    try {
      await biometricApi.registerDevice(devForm);
      showToast('Device registered.', 'success');
      setDevModal(false);
      setDevForm({ serialNumber: '', deviceName: '', model: 'ProBio Plus', location: '' });
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function toggleStatus(dev) {
    try {
      await biometricApi.setDeviceStatus(dev.id, !dev.active);
      showToast(`Device ${!dev.active ? 'enabled' : 'disabled'}.`, 'success');
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleMap(ev) {
    ev.preventDefault();
    try {
      const res = await biometricApi.mapDeviceUser(mapTarget.id, selectedEmpId);
      showToast(`Mapped to ${selectedEmpId}. Reconciled ${res.reconciledLogs} historical log(s).`, 'success');
      setMapTarget(null);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleSyncUsers() {
    try {
      const res = await biometricApi.syncDeviceUsers();
      showToast(res.message || 'User sync queued.', 'success');
      window.setTimeout(load, 3500);
      window.setTimeout(load, 9000);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleHandshake() {
    try {
      const res = await biometricApi.triggerHandshake();
      showToast(res.message || 'Handshake queued.', 'success');
      window.setTimeout(load, 2500);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleResetData(ev) {
    ev.preventDefault();
    setResetting(true);
    try {
      const res = await biometricApi.resetTestData(resetText.trim());
      showToast(res.message || 'All test data cleared.', 'success');
      setResetModal(false);
      setResetText('');
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setResetting(false);
    }
  }

  const empNameMap = Object.fromEntries(employees.map((e) => [e.employeeId, e.fullName]));

  const tabs = [
    { id: 'devices', label: `Terminals (${devices.length})` },
    { id: 'users', label: `Device User Mapping (${deviceUsers.filter((u) => u.linkStatus === 'UNLINKED').length} unlinked)` },
    { id: 'logs', label: `Raw ADMS Logs (${logs.length})` },
  ];

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">Biometric Terminals & Machine Users</h1>
          <p className="text-sm text-slate-500">Manage ZKTeco ProBio Plus terminals, sync enrolled users, and inspect raw ADMS logs.</p>
        </div>
        <div className="flex flex-wrap gap-2">
          <button type="button" onClick={handleHandshake} className="btn-secondary"><Radio className="h-4 w-4 text-sky-500" /> Handshake</button>
          <button type="button" onClick={handleSyncUsers} className="btn-secondary"><Fingerprint className="h-4 w-4 text-sky-500" /> Sync Users</button>
          <button type="button" onClick={load} className="btn-secondary"><RefreshCw className="h-4 w-4" /> Refresh</button>
          <button type="button" onClick={() => setResetModal(true)} className="rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-2 text-sm font-semibold text-rose-700 hover:bg-rose-100 inline-flex items-center gap-2 transition">
            <Trash2 className="h-4 w-4" /> Reset Test Data
          </button>
          <button type="button" onClick={() => setDevModal(true)} className="btn-primary"><Plus className="h-4 w-4" /> Register Device</button>
        </div>
      </div>

      <div className="flex gap-2 border-b border-sky-200/80 overflow-x-auto">
        {tabs.map((t) => (
          <button key={t.id} type="button" onClick={() => setTab(t.id)}
            className={`px-4 py-2.5 text-sm font-semibold border-b-2 whitespace-nowrap transition-colors ${
              tab === t.id ? 'border-sky-600 text-cryo-800' : 'border-transparent text-slate-500 hover:text-cryo-800'
            }`}>{t.label}</button>
        ))}
      </div>

      {loading ? <PageLoader /> : tab === 'devices' ? (
        <div className="card overflow-hidden">
          {devices.length === 0 ? <EmptyState icon={Fingerprint} title="No devices registered" /> : (
            <div className="overflow-x-auto">
              <table className="min-w-full text-sm">
                <thead className="table-head">
                  <tr>
                    <th className="px-5 py-3">Device / Location</th>
                    <th className="px-5 py-3">Serial Number</th>
                    <th className="px-5 py-3">Firmware / Push</th>
                    <th className="px-5 py-3">Reported Counts</th>
                    <th className="px-5 py-3">Last Heartbeat</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3 text-right">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-sky-100/70">
                  {devices.map((d) => {
                    const online = d.lastHeartbeatAt && (Date.now() - new Date(d.lastHeartbeatAt).getTime() < 5 * 60 * 1000);
                    return (
                      <tr key={d.id} className="hover:bg-sky-50/40">
                        <td className="px-5 py-3"><p className="font-medium text-slate-900">{d.deviceName}</p><p className="text-xs text-slate-500">{d.location || d.model}</p></td>
                        <td className="px-5 py-3 font-mono text-xs">{d.serialNumber}</td>
                        <td className="px-5 py-3 text-xs"><p>{d.firmwareVersion || '—'}</p><p className="text-slate-500">{d.pushProtocolVersion || '—'}</p></td>
                        <td className="px-5 py-3 text-xs text-slate-600">Users: {d.reportedUserCount ?? '—'} · Txns: {d.reportedTransactionCount ?? '—'}</td>
                        <td className="px-5 py-3 text-xs text-slate-500">{formatDateTime(d.lastHeartbeatAt)}</td>
                        <td className="px-5 py-3"><StatusBadge value={!d.active ? 'INACTIVE' : online ? 'ONLINE' : 'OFFLINE'} /></td>
                        <td className="px-5 py-3 text-right">
                          <button type="button" onClick={() => toggleStatus(d)} className="btn-secondary text-xs px-3 py-1.5">
                            {d.active ? 'Disable' : 'Enable'}
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </div>
      ) : tab === 'users' ? (
        <div className="card overflow-hidden">
          {deviceUsers.length === 0 ? (
            <EmptyState icon={Link2} title="No device users synced yet" subtitle="Unmapped user IDs automatically appear here when the terminal pushes punches or USER records." />
          ) : (
            <div className="overflow-x-auto">
              <table className="min-w-full text-sm">
                <thead className="table-head">
                  <tr>
                    <th className="px-5 py-3">Device SN</th>
                    <th className="px-5 py-3">Device User ID</th>
                    <th className="px-5 py-3">Device Name</th>
                    <th className="px-5 py-3">Activity</th>
                    <th className="px-5 py-3">Linked Employee ID</th>
                    <th className="px-5 py-3">Employee Name</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-sky-100/70">
                  {deviceUsers.map((u) => (
                    <tr key={u.id} className="hover:bg-sky-50/40">
                      <td className="px-5 py-3 font-mono text-xs">{u.deviceSerialNumber}</td>
                      <td className="px-5 py-3 font-semibold">{u.deviceUserId}</td>
                      <td className="px-5 py-3 text-slate-600">{u.deviceUserName || '—'}</td>
                      <td className="px-5 py-3 text-xs">{u.lastPunchAt ? <span className="text-emerald-700 font-semibold">Has Logged In</span> : <span className="text-sky-700 font-medium">Registered on Machine</span>}</td>
                      <td className="px-5 py-3 font-mono text-cryo-700">{u.internalEmployeeId || '—'}</td>
                      <td className="px-5 py-3 font-medium text-cryo-950">{u.internalEmployeeId ? (empNameMap[u.internalEmployeeId] || '—') : '—'}</td>
                      <td className="px-5 py-3"><StatusBadge value={u.linkStatus} /></td>
                      <td className="px-5 py-3 text-right space-x-2 whitespace-nowrap">
                        <button type="button" onClick={() => { setMapTarget(u); setSelectedEmpId(u.internalEmployeeId || employees[0]?.employeeId || ''); }}
                          className="btn-secondary text-xs px-3 py-1.5"><Link2 className="h-3.5 w-3.5" /> {u.linkStatus === 'LINKED' ? 'Remap' : 'Link'}</button>
                        {u.linkStatus === 'LINKED' && (
                          <button type="button" onClick={async () => {
                            if (!window.confirm(`Unlink Machine ID ${u.deviceUserId}?`)) return;
                            try {
                              await biometricApi.unlinkDeviceUser(u.id);
                              showToast(`Machine ID ${u.deviceUserId} unlinked.`, 'success');
                              load();
                            } catch (err) {
                              showToast(getErrorMessage(err), 'error');
                            }
                          }} className="rounded-xl border border-amber-200 bg-amber-50 px-2.5 py-1.5 text-xs font-semibold text-amber-800 hover:bg-amber-100">
                            Unlink
                          </button>
                        )}
                        <button type="button" title="Remove from website list" onClick={async () => {
                          if (!window.confirm(`Remove Machine ID ${u.deviceUserId} from the website?`)) return;
                          try {
                            await biometricApi.deleteDeviceUser(u.id);
                            showToast(`Removed Machine ID ${u.deviceUserId}.`, 'success');
                            load();
                          } catch (err) {
                            showToast(getErrorMessage(err), 'error');
                          }
                        }} className="rounded-xl border border-rose-200 bg-rose-50 px-2.5 py-1.5 text-xs font-semibold text-rose-700 hover:bg-rose-100">
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      ) : (
        <div className="card overflow-hidden">
          {logs.length === 0 ? <EmptyState icon={Fingerprint} title="No raw attendance logs captured" /> : (
            <div className="overflow-x-auto">
              <table className="min-w-full text-xs">
                <thead className="table-head">
                  <tr>
                    <th className="px-4 py-3">SN</th>
                    <th className="px-4 py-3">UID</th>
                    <th className="px-4 py-3">Employee ID</th>
                    <th className="px-4 py-3">Employee Name</th>
                    <th className="px-4 py-3">Device Time (Raw)</th>
                    <th className="px-4 py-3">Status/Verify</th>
                    <th className="px-4 py-3">Raw Payload</th>
                    <th className="px-4 py-3">Received</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-sky-100/70">
                  {logs.map((l) => (
                    <tr key={l.id} className="hover:bg-sky-50/40">
                      <td className="px-4 py-2.5 font-mono">{l.deviceSerialNumber}</td>
                      <td className="px-4 py-2.5">{l.deviceUserId || '—'}</td>
                      <td className="px-4 py-2.5 font-mono">{l.internalEmployeeId || <StatusBadge value="UNLINKED" />}</td>
                      <td className="px-4 py-2.5 font-medium text-cryo-950">{l.internalEmployeeId ? (empNameMap[l.internalEmployeeId] || '—') : '—'}</td>
                      <td className="px-4 py-2.5 font-mono">{l.deviceLocalTimeRaw || '—'}</td>
                      <td className="px-4 py-2.5">{l.punchStatusRaw ?? '—'} / {l.verifyTypeRaw ?? '—'}</td>
                      <td className="px-4 py-2.5 font-mono max-w-xs truncate text-slate-500" title={l.rawPayload}>{l.rawPayload}</td>
                      <td className="px-4 py-2.5 text-slate-500 whitespace-nowrap">{formatDateTime(l.serverReceivedAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      <Modal open={devModal} onClose={() => setDevModal(false)} title="Register ZKTeco Terminal">
        <form onSubmit={handleRegister} className="space-y-4">
          <div><label className="block text-sm font-medium text-slate-700 mb-1">Serial Number (SN)</label>
            <input required className="input font-mono" placeholder="QJT3252100022" value={devForm.serialNumber} onChange={(e) => setDevForm({ ...devForm, serialNumber: e.target.value })} /></div>
          <div><label className="block text-sm font-medium text-slate-700 mb-1">Device Name</label>
            <input required className="input" placeholder="Main Entrance" value={devForm.deviceName} onChange={(e) => setDevForm({ ...devForm, deviceName: e.target.value })} /></div>
          <div className="grid grid-cols-2 gap-3">
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Model</label>
              <input className="input" value={devForm.model} onChange={(e) => setDevForm({ ...devForm, model: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Location</label>
              <input className="input" value={devForm.location} onChange={(e) => setDevForm({ ...devForm, location: e.target.value })} /></div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setDevModal(false)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Register</button>
          </div>
        </form>
      </Modal>

      <Modal open={Boolean(mapTarget)} onClose={() => setMapTarget(null)} title={`Map Device User ID: ${mapTarget?.deviceUserId}`}>
        <form onSubmit={handleMap} className="space-y-4">
          <p className="text-sm text-slate-600">Select the internal CryoHRM employee for terminal <strong>{mapTarget?.deviceSerialNumber}</strong>. Existing unlinked logs for this user ID will be reconciled automatically.</p>
          <select required className="input" value={selectedEmpId} onChange={(e) => setSelectedEmpId(e.target.value)}>
            <option value="">Select Employee</option>
            {employees.map((e) => <option key={e.id} value={e.employeeId}>{e.employeeId} — {e.fullName}</option>)}
          </select>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setMapTarget(null)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Save Mapping</button>
          </div>
        </form>
      </Modal>

      <Modal open={resetModal} onClose={() => { setResetModal(false); setResetText(''); }} title="Reset All Users & Logs for Fresh Testing">
        <form onSubmit={handleResetData} className="space-y-4">
          <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800 space-y-1">
            <p className="font-semibold">This will permanently remove:</p>
            <ul className="list-disc list-inside text-xs space-y-0.5">
              <li>All employees and non-admin login accounts</li>
              <li>All synced Machine Users (<code>device_users</code>)</li>
              <li>All attendance logs, daily summaries, machine logs, and leave records</li>
            </ul>
          </div>
          <p className="text-xs text-slate-600">
            Your <strong>HR_ADMIN login</strong>, <strong>registered terminal</strong> (stamps reset to <code>0</code>), and <strong>departments</strong> will be kept.
            A fresh user sync will be queued immediately.
          </p>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">Type <strong>RESET</strong> to confirm</label>
            <input required className="input font-mono uppercase" placeholder="RESET" value={resetText} onChange={(e) => setResetText(e.target.value)} />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => { setResetModal(false); setResetText(''); }} className="btn-secondary">Cancel</button>
            <button type="submit" disabled={resetText.trim() !== 'RESET' || resetting} className="btn-danger">
              <Trash2 className="h-4 w-4" />
              {resetting ? 'Resetting...' : 'Reset Everything'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
