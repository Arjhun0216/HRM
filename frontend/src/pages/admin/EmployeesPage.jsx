import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Plus, Pencil, Trash2, UserPlus, Search, Users,
  Fingerprint, RefreshCw, Link2, CheckCircle2, Clock,
} from 'lucide-react';
import { authApi, biometricApi, departmentApi, employeeApi } from '../../api/services';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge, Badge, formatDateTime } from '../../components/Ui';

const EMPTY_EMP = {
  employeeId: '', fullName: '', email: '', phone: '', departmentId: '', designation: '',
  reportingManagerId: '',
  employmentType: 'FULL_TIME',
  joiningDate: new Date().toISOString().slice(0, 10),
  machineUserRecordId: '',
  street: '', city: '', state: '', postalCode: '', country: 'India',
  bankAccountNumber: '', bankName: '', bankBranchName: '', bankIfscCode: '',
};

function initials(name, fallbackId) {
  if (!name || !name.trim()) return (fallbackId || 'U').slice(0, 2).toUpperCase();
  const parts = name.trim().split(/\s+/);
  return (parts[0][0] + (parts[1]?.[0] || '')).toUpperCase();
}

export function EmployeesPage() {
  const { isHrAdmin, isManager } = useAuth();
  const [tab, setTab] = useState('directory');
  const [employees, setEmployees] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [users, setUsers] = useState([]);
  const [deviceUsers, setDeviceUsers] = useState([]);
  const [devices, setDevices] = useState([]);
  const [loading, setLoading] = useState(true);
  const [syncing, setSyncing] = useState(false);
  const [search, setSearch] = useState('');
  const [deptFilter, setDeptFilter] = useState('');
  const [modalOpen, setModalOpen] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [importDeviceUser, setImportDeviceUser] = useState(null);
  const [form, setForm] = useState(EMPTY_EMP);
  const [acctTarget, setAcctTarget] = useState(null);
  const [acctForm, setAcctForm] = useState({ username: '', password: '', role: 'EMPLOYEE' });
  const [linkTarget, setLinkTarget] = useState(null);
  const [linkEmpId, setLinkEmpId] = useState('');
  const [deleteTarget, setDeleteTarget] = useState(null);
  const [deleting, setDeleting] = useState(false);
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const [emps, depts] = await Promise.all([
        employeeApi.list(deptFilter || undefined),
        departmentApi.list(),
      ]);
      setEmployees(emps);
      setDepartments(depts);
      if (isHrAdmin) {
        const [accts, devUsers, devs] = await Promise.all([
          authApi.listUsers(),
          biometricApi.listDeviceUsers(),
          biometricApi.listDevices(),
        ]);
        setUsers(accts);
        setDeviceUsers(devUsers);
        setDevices(devs);
      }
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, [deptFilter]);

  const deptMap = Object.fromEntries(departments.map((d) => [d.id, d.name]));
  const empNameMap = Object.fromEntries(employees.map((e) => [e.employeeId, e.fullName]));
  const userByEmpId = Object.fromEntries(users.filter((u) => u.employeeId).map((u) => [u.employeeId, u]));
  const machineUserByEmpId = Object.fromEntries(
    deviceUsers.filter((du) => du.internalEmployeeId).map((du) => [du.internalEmployeeId, du])
  );
  const unlinkedCount = deviceUsers.filter((u) => u.linkStatus === 'UNLINKED').length;

  const visible = employees.filter((e) => {
    const q = search.trim().toLowerCase();
    return !q || e.fullName.toLowerCase().includes(q) || e.employeeId.toLowerCase().includes(q) || e.email.toLowerCase().includes(q);
  });

  function openCreate() {
    setEditingId(null);
    setImportDeviceUser(null);
    setForm({ ...EMPTY_EMP, departmentId: departments[0]?.id || '', machineUserRecordId: '' });
    if (isHrAdmin) {
      biometricApi.listDeviceUsers().then(setDeviceUsers).catch(() => {});
    }
    setModalOpen(true);
  }

  function openImportFromDevice(du) {
    setEditingId(null);
    setImportDeviceUser(du);
    const cleanPin = String(du.deviceUserId || '').padStart(3, '0');
    const cleanName = (du.deviceUserName || '').trim();
    setForm({
      ...EMPTY_EMP,
      employeeId: `CSS-${cleanPin}`,
      fullName: cleanName,
      departmentId: departments[0]?.id || '',
      machineUserRecordId: du.id || '',
    });
    setModalOpen(true);
  }

  function openEdit(e) {
    setEditingId(e.id);
    setImportDeviceUser(null);
    setForm({
      employeeId: e.employeeId || '', fullName: e.fullName || '', email: e.email || '',
      phone: e.phone || '', departmentId: e.departmentId || '', designation: e.designation || '',
      reportingManagerId: e.reportingManagerId || '',
      employmentType: e.employmentType === 'INTERN' ? 'INTERN' : 'FULL_TIME',
      joiningDate: e.joiningDate || new Date().toISOString().slice(0, 10),
      machineUserRecordId: '',
      street: e.address?.street || '', city: e.address?.city || '', state: e.address?.state || '',
      postalCode: e.address?.postalCode || '', country: e.address?.country || 'India',
      bankAccountNumber: e.bankDetails?.accountNumber || '',
      bankName: e.bankDetails?.bankName || '',
      bankBranchName: e.bankDetails?.branchName || '',
      bankIfscCode: e.bankDetails?.ifscCode || '',
    });
    setModalOpen(true);
  }

  function handleSelectMachineId(recordId) {
    const found = deviceUsers.find((u) => u.id === recordId);
    setForm((prev) => {
      if (!found) return { ...prev, machineUserRecordId: '' };
      const cleanPin = String(found.deviceUserId || '').padStart(3, '0');
      return {
        ...prev,
        machineUserRecordId: recordId,
        employeeId: prev.employeeId || `CSS-${cleanPin}`,
        fullName: prev.fullName || (found.deviceUserName || '').trim(),
      };
    });
  }

  async function handleSubmit(ev) {
    ev.preventDefault();
    const hasBank = form.bankAccountNumber || form.bankName || form.bankBranchName || form.bankIfscCode;
    const payload = {
      employeeId: form.employeeId, fullName: form.fullName, email: form.email, phone: form.phone,
      departmentId: form.departmentId, designation: form.designation,
      reportingManagerId: form.reportingManagerId || '',
      employmentType: form.employmentType || 'FULL_TIME',
      joiningDate: form.joiningDate || null,
      machineUserRecordId: form.machineUserRecordId || null,
      address: (form.street || form.city || form.state || form.postalCode)
        ? { street: form.street, city: form.city, state: form.state, postalCode: form.postalCode, country: form.country }
        : null,
      bankDetails: hasBank
        ? {
            accountNumber: form.bankAccountNumber,
            bankName: form.bankName,
            branchName: form.bankBranchName,
            ifscCode: form.bankIfscCode,
          }
        : null,
    };
    try {
      if (editingId) {
        await employeeApi.update(editingId, payload);
        showToast('Employee updated.', 'success');
      } else {
        const created = await employeeApi.create(payload);
        showToast(
          form.machineUserRecordId
            ? `Employee ${created.employeeId} created, linked to Machine ID, and past punches reconciled.`
            : `Employee ${created.employeeId} added with default login account.`,
          'success'
        );
      }
      setModalOpen(false);
      setImportDeviceUser(null);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleInlineDept(emp, departmentId) {
    try {
      await employeeApi.assignDepartment(emp.id, departmentId || null);
      showToast(`Department updated for ${emp.fullName}.`, 'success');
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function confirmDelete() {
    if (!deleteTarget) return;
    setDeleting(true);
    try {
      await employeeApi.remove(deleteTarget.id);
      showToast(`Deleted ${deleteTarget.fullName} (${deleteTarget.employeeId}).`, 'success');
      setDeleteTarget(null);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setDeleting(false);
    }
  }

  async function handleCreateAccount(ev) {
    ev.preventDefault();
    try {
      await authApi.createUser({
        username: acctForm.username,
        email: acctTarget.email,
        password: acctForm.password,
        role: acctForm.role,
        employeeId: acctTarget.employeeId,
      });
      showToast(`Login account created for ${acctTarget.employeeId}.`, 'success');
      setAcctTarget(null);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleLinkExisting(ev) {
    ev.preventDefault();
    try {
      const res = await biometricApi.mapDeviceUser(linkTarget.id, linkEmpId);
      showToast(`Linked to ${linkEmpId}. Reconciled ${res.reconciledLogs} log(s).`, 'success');
      setLinkTarget(null);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleUnlink(du) {
    if (!window.confirm(`Unlink Machine ID ${du.deviceUserId} from ${du.internalEmployeeId}? It will become available in the Add Employee dropdown.`)) return;
    try {
      await biometricApi.unlinkDeviceUser(du.id);
      showToast(`Machine ID ${du.deviceUserId} unlinked and now available.`, 'success');
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleDeleteDeviceUser(du) {
    if (!window.confirm(`Remove Machine ID ${du.deviceUserId} (${du.deviceUserName || 'Unnamed'}) from the website list?`)) return;
    try {
      await biometricApi.deleteDeviceUser(du.id);
      showToast(`Removed Machine ID ${du.deviceUserId}.`, 'success');
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleSyncMachine() {
    setSyncing(true);
    try {
      const res = await biometricApi.syncDeviceUsers();
      showToast(res.message || 'Sync requested from terminal.', 'success');
      // Refresh early AND again after the 4s server prune window removes deleted device users
      window.setTimeout(() => {
        load();
      }, 3500);
      window.setTimeout(() => {
        load();
        setSyncing(false);
      }, 9000);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
      setSyncing(false);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">{isManager ? 'Employees' : 'My Team'}</h1>
          <p className="text-sm text-slate-500">
            {isHrAdmin
              ? 'Manage staff profiles, login roles, deletions, and all users registered on the office terminal.'
              : isManager
                ? 'View all employees and departments across the organization.'
                : 'View employees belonging to your assigned department.'}
          </p>
        </div>
        {isHrAdmin && (
          <button type="button" onClick={openCreate} className="btn-primary">
            <Plus className="h-4 w-4" /> Add Employee
          </button>
        )}
      </div>

      {/* Tabs */}
      <div className="flex items-center gap-2 border-b border-sky-200/80">
        <button
          type="button"
          onClick={() => setTab('directory')}
          className={`inline-flex items-center gap-2 border-b-2 px-4 py-2.5 text-sm font-semibold transition-colors ${
            tab === 'directory' ? 'border-sky-600 text-cryo-800' : 'border-transparent text-slate-500 hover:text-cryo-800'
          }`}
        >
          <Users className="h-4 w-4" />
          Directory ({employees.length})
        </button>
        {isHrAdmin && (
          <button
            type="button"
            onClick={() => setTab('machine')}
            className={`inline-flex items-center gap-2 border-b-2 px-4 py-2.5 text-sm font-semibold transition-colors ${
              tab === 'machine' ? 'border-sky-600 text-cryo-800' : 'border-transparent text-slate-500 hover:text-cryo-800'
            }`}
          >
            <Fingerprint className="h-4 w-4" />
            Registered on Machine
            {unlinkedCount > 0 ? (
              <span className="rounded-full bg-amber-100 px-2 py-0.5 text-xs font-bold text-amber-800">{unlinkedCount}</span>
            ) : (
              <span className="rounded-full bg-sky-100 px-2 py-0.5 text-xs font-semibold text-cryo-800">{deviceUsers.length}</span>
            )}
          </button>
        )}
      </div>

      {loading ? <PageLoader /> : tab === 'directory' ? (
        <>
          <div className="flex flex-wrap items-center gap-3">
            <div className="relative flex-1 min-w-[220px] max-w-sm">
              <Search className="h-4 w-4 text-slate-400 absolute left-3 top-2.5" />
              <input className="input pl-9" placeholder="Search name, ID, or email..." value={search} onChange={(e) => setSearch(e.target.value)} />
            </div>
            <select className="input w-auto" value={deptFilter} onChange={(e) => setDeptFilter(e.target.value)}>
              <option value="">All Departments</option>
              {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
            </select>
          </div>

          <div className="card overflow-hidden">
            {visible.length === 0 ? (
              <EmptyState icon={Users} title="No employees found" subtitle="Add a department first, then create employee records or import from the terminal tab." />
            ) : (
              <div className="overflow-x-auto">
                <table className="min-w-full text-sm">
                  <thead className="table-head">
                    <tr>
                      <th className="px-5 py-3">Employee ID</th>
                      <th className="px-5 py-3">Name & Email</th>
                      <th className="px-5 py-3">Department</th>
                      <th className="px-5 py-3">Designation</th>
                      <th className="px-5 py-3">Type</th>
                      <th className="px-5 py-3">Status</th>
                      {isHrAdmin && <th className="px-5 py-3">Login Account</th>}
                      {isHrAdmin && <th className="px-5 py-3 text-right">Actions</th>}
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-sky-100/70">
                    {visible.map((e) => {
                      const acct = userByEmpId[e.employeeId];
                      return (
                        <tr key={e.id} className="hover:bg-sky-50/40">
                          <td className="px-5 py-3">
                        <Link to={`/admin/employees/${encodeURIComponent(e.employeeId)}`} className="font-mono font-semibold text-cryo-700 hover:underline">{e.employeeId}</Link>
                        {machineUserByEmpId[e.employeeId] && (
                          <span className="mt-0.5 block w-fit rounded bg-sky-50 border border-sky-200 px-1.5 py-0.5 text-[10px] font-semibold text-cryo-800 font-mono">
                            Machine ID: {machineUserByEmpId[e.employeeId].deviceUserId}
                          </span>
                        )}
                      </td>
                          <td className="px-5 py-3">
                            <Link to={`/admin/employees/${encodeURIComponent(e.employeeId)}`} className="font-medium text-cryo-950 hover:text-sky-700 hover:underline">{e.fullName}</Link>
                            <p className="text-xs text-slate-500">{e.email}</p>
                          </td>
                          <td className="px-5 py-3">
                        {isHrAdmin ? (
                          <select
                            className={`rounded-xl border px-2.5 py-1 text-xs focus:border-sky-500 focus:outline-none ${
                              e.departmentId ? 'border-sky-200 bg-white text-slate-800' : 'border-amber-300 bg-amber-50 text-amber-900 font-medium'
                            }`}
                            value={e.departmentId || ''}
                            onChange={(ev) => handleInlineDept(e, ev.target.value)}
                          >
                            <option value="">Assign dept...</option>
                            {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
                          </select>
                        ) : (
                          <span className="text-xs font-medium text-cryo-800">{deptMap[e.departmentId] || '—'}</span>
                        )}
                      </td>
                          <td className="px-5 py-3 text-slate-600">
                            <span>{e.designation}</span>
                            {e.reportingManagerId && (
                              <span className="block text-[11px] text-sky-700">
                                Mgr: {empNameMap[e.reportingManagerId] || e.reportingManagerId}
                              </span>
                            )}
                          </td>
                          <td className="px-5 py-3">
                            <Badge tone={e.employmentType === 'INTERN' ? 'amber' : 'blue'}>
                              {e.employmentType === 'INTERN' ? 'Intern' : 'Employee'}
                            </Badge>
                          </td>
                          <td className="px-5 py-3"><StatusBadge value={e.employmentStatus} /></td>
                          {isHrAdmin && (
                            <td className="px-5 py-3">
                              {acct ? (
                                <div className="space-y-0.5">
                                  <span className="text-xs text-emerald-700 font-semibold block">{acct.username}</span>
                                  <StatusBadge value={acct.role} />
                                </div>
                              ) : (
                                <button type="button" onClick={() => { setAcctTarget(e); setAcctForm({ username: e.fullName.toLowerCase(), password: '', role: 'EMPLOYEE' }); }}
                                  className="inline-flex items-center gap-1 text-xs font-semibold text-cryo-700 hover:underline">
                                  <UserPlus className="h-3.5 w-3.5" /> Create Login
                                </button>
                              )}
                            </td>
                          )}
                          {isHrAdmin && (
                            <td className="px-5 py-3 text-right space-x-1 whitespace-nowrap">
                              <button type="button" title="Edit employee" onClick={() => openEdit(e)} className="rounded-xl p-2 text-slate-500 hover:bg-sky-100 hover:text-cryo-700 transition"><Pencil className="h-4 w-4" /></button>
                              <button type="button" title="Delete employee" onClick={() => setDeleteTarget(e)} className="rounded-xl p-2 text-slate-500 hover:bg-rose-50 hover:text-rose-700 transition"><Trash2 className="h-4 w-4" /></button>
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
        </>
      ) : (
        <div className="space-y-4">
          {/* Terminal Sync Strip */}
          <div className="card p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-l-4 border-l-cryo-600">
            <div className="flex items-start gap-3">
              <div className="rounded-md bg-cryo-50 border border-cryo-200 p-2.5 text-cryo-700">
                <Fingerprint className="h-5 w-5" />
              </div>
              <div>
                <p className="text-sm font-semibold text-cryo-950">Office Attendance Terminal Sync</p>
                <p className="text-xs text-slate-500">
                  {devices.length === 0
                    ? 'No terminal registered yet.'
                    : devices.map((d) => `${d.deviceName} (${d.serialNumber})${d.reportedUserCount != null ? ` · ${d.reportedUserCount} user(s) on machine` : ''}`).join('  |  ')}
                </p>
                {devices.some((d) => d.reportedUserCount != null && d.reportedUserCount > deviceUsers.filter((u) => u.deviceSerialNumber === d.serialNumber).length) && (
                  <p className="mt-1 text-xs font-semibold text-amber-700">
                    Some users on the terminal are not synced yet ({deviceUsers.length} synced). Click "Sync from Machine" to pull all enrolled users.
                  </p>
                )}
              </div>
            </div>
            <button type="button" onClick={handleSyncMachine} disabled={syncing} className="btn-primary shrink-0">
              <RefreshCw className={`h-4 w-4 ${syncing ? 'animate-spin' : ''}`} />
              {syncing ? 'Syncing...' : 'Sync from Machine'}
            </button>
          </div>

          {deviceUsers.length === 0 ? (
            <div className="card">
              <EmptyState
                icon={Fingerprint}
                title="No terminal users synced yet"
                subtitle="Click 'Sync from Machine' above to pull enrolled users from your ZKTeco ProBio Plus terminal."
              />
            </div>
          ) : (
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {[...deviceUsers]
                .sort((a, b) => Number(a.deviceUserId) - Number(b.deviceUserId) || String(a.deviceUserId).localeCompare(String(b.deviceUserId)))
                .map((du) => {
                const isLinked = du.linkStatus === 'LINKED';
                const linkedLogin = du.internalEmployeeId ? userByEmpId[du.internalEmployeeId] : null;
                return (
                  <div key={du.id} className="card p-5 flex flex-col justify-between gap-4">
                    <div className="flex items-start gap-3.5">
                      <div className={`h-11 w-11 rounded-full flex items-center justify-center font-bold text-sm shrink-0 border ${
                        isLinked ? 'bg-emerald-50 text-emerald-700 border-emerald-200' : 'bg-cryo-50 text-cryo-700 border-cryo-200'
                      }`}>
                        {initials(du.deviceUserName, du.deviceUserId)}
                      </div>
                      <div className="min-w-0 flex-1">
                        <p className="text-sm font-bold text-slate-900 truncate">
                          {du.deviceUserName || `Terminal User #${du.deviceUserId}`}
                        </p>
                        <div className="mt-1 flex flex-wrap items-center gap-1.5">
                          <Badge tone="blue">Machine ID: {du.deviceUserId}</Badge>
                          <Badge tone={du.lastPunchAt ? 'green' : 'cyan'}>
                            {du.lastPunchAt ? <CheckCircle2 className="h-3 w-3" /> : <Clock className="h-3 w-3" />}
                            {du.lastPunchAt ? 'Has Logged In' : 'Registered on Machine'}
                          </Badge>
                          <StatusBadge value={du.linkStatus} />
                        </div>
                        {linkedLogin && (
                          <p className="mt-2 text-xs text-slate-700">
                            Login username: <span className="font-semibold text-cryo-800">{linkedLogin.username}</span>
                          </p>
                        )}
                        <p className="mt-0.5 text-xs text-slate-400">
                          Last seen: {formatDateTime(du.lastSeenOnDeviceAt)}
                        </p>
                      </div>
                    </div>

                    {isLinked ? (
                      <div className="flex items-center justify-between gap-2 rounded-xl bg-emerald-50 border border-emerald-200 px-3 py-2 text-xs text-emerald-800">
                        <span className="inline-flex items-center gap-1.5 font-semibold truncate">
                          <CheckCircle2 className="h-3.5 w-3.5 shrink-0" /> Linked to {du.internalEmployeeId}
                        </span>
                        <div className="flex items-center gap-2 shrink-0">
                          <button
                            type="button"
                            onClick={() => { setLinkTarget(du); setLinkEmpId(du.internalEmployeeId || ''); }}
                            className="font-semibold underline hover:text-emerald-950"
                          >
                            Change
                          </button>
                          <button
                            type="button"
                            onClick={() => handleUnlink(du)}
                            className="font-semibold text-amber-800 underline hover:text-amber-950"
                          >
                            Unlink
                          </button>
                          <button
                            type="button"
                            title="Remove from website list"
                            onClick={() => handleDeleteDeviceUser(du)}
                            className="text-rose-700 hover:text-rose-900"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        </div>
                      </div>
                    ) : (
                      <div className="flex gap-2">
                        <button type="button" onClick={() => openImportFromDevice(du)} className="btn-primary flex-1 text-xs py-2">
                          <UserPlus className="h-3.5 w-3.5" /> Add to Employees
                        </button>
                        <button
                          type="button"
                          onClick={() => { setLinkTarget(du); setLinkEmpId(employees[0]?.employeeId || ''); }}
                          className="btn-secondary text-xs px-3 py-2"
                        >
                          <Link2 className="h-3.5 w-3.5" /> Link
                        </button>
                        <button
                          type="button"
                          title="Remove from website list"
                          onClick={() => handleDeleteDeviceUser(du)}
                          className="rounded-xl border border-rose-200 bg-rose-50 px-2.5 py-2 text-rose-700 hover:bg-rose-100"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* Add / Edit / Import Employee Modal */}
      <Modal open={modalOpen} onClose={() => { setModalOpen(false); setImportDeviceUser(null); }}
        title={editingId ? 'Edit Employee' : importDeviceUser ? `Import Terminal User (PIN ${importDeviceUser.deviceUserId})` : 'Add Employee'} wide>
        <form onSubmit={handleSubmit} className="space-y-4">
          {!editingId && (
            <div className="rounded-md border border-cryo-200 bg-cryo-50 px-3.5 py-2 text-xs text-cryo-900">
              {importDeviceUser
                ? `This will register the employee, link terminal PIN ${importDeviceUser.deviceUserId}, reconcile past punches, and auto-create a login account (username = employee name, default password = 1234567890).`
                : "A login account will be created automatically with username set to the employee's name and the default password (1234567890). Employees are prompted to change it on first login."}
            </div>
          )}
          <div className="grid sm:grid-cols-2 gap-4">
            {isHrAdmin && !editingId && (
              <div className="sm:col-span-2">
                <div className="flex items-center justify-between mb-1">
                  <label className="block text-sm font-medium text-cryo-900">
                    Available Machine ID <span className="text-xs text-slate-500 font-normal">(unlinked users on terminal)</span>
                  </label>
                  <button
                    type="button"
                    onClick={handleSyncMachine}
                    disabled={syncing}
                    className="inline-flex items-center gap-1 text-xs font-semibold text-sky-700 hover:underline"
                  >
                    <RefreshCw className={`h-3 w-3 ${syncing ? 'animate-spin' : ''}`} />
                    {syncing ? 'Syncing...' : 'Refresh from Machine'}
                  </button>
                </div>
                <select
                  className="input"
                  value={form.machineUserRecordId}
                  onChange={(e) => handleSelectMachineId(e.target.value)}
                >
                  <option value="">— Select unlinked Machine ID (optional) —</option>
                  {deviceUsers
                    .filter((u) => u.linkStatus !== 'LINKED')
                    .sort((a, b) => Number(a.deviceUserId) - Number(b.deviceUserId))
                    .map((u) => (
                      <option key={u.id} value={u.id}>
                        Machine ID #{u.deviceUserId} — {u.deviceUserName || 'Unnamed'} ({u.deviceSerialNumber})
                      </option>
                    ))}
                </select>
                {deviceUsers.filter((u) => u.linkStatus !== 'LINKED').length === 0 && (
                  <p className="mt-1 text-xs text-amber-700">
                    No unlinked Machine IDs right now. Click "Refresh from Machine" or unlink an existing user in the "Registered on Machine" tab.
                  </p>
                )}
              </div>
            )}
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Employee ID</label>
              <input required className="input uppercase" placeholder="CSS-001" value={form.employeeId} onChange={(e) => setForm({ ...form, employeeId: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Full Name</label>
              <input required className="input" value={form.fullName} onChange={(e) => setForm({ ...form, fullName: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Email</label>
              <input type="email" required className="input" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Phone</label>
              <input className="input" value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Department</label>
              <select className="input" value={form.departmentId} onChange={(e) => setForm({ ...form, departmentId: e.target.value })}>
                <option value="">Assign later</option>
                {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
              </select></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Designation</label>
              <input className="input" placeholder="Staff" value={form.designation} onChange={(e) => setForm({ ...form, designation: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Manager <span className="text-xs text-slate-400 font-normal">(auto-granted view-all Manager access)</span></label>
              <select className="input" value={form.reportingManagerId} onChange={(e) => setForm({ ...form, reportingManagerId: e.target.value })}>
                <option value="">— Select Manager (optional) —</option>
                {employees
                  .filter((emp) => !editingId || emp.id !== editingId)
                  .map((emp) => (
                    <option key={emp.employeeId} value={emp.employeeId}>
                      {emp.fullName} ({emp.employeeId})
                    </option>
                  ))}
              </select></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Employment Type</label>
              <select className="input" value={form.employmentType} onChange={(e) => setForm({ ...form, employmentType: e.target.value })}>
                <option value="FULL_TIME">Employee (Full Time)</option>
                <option value="INTERN">Intern / Trainee</option>
              </select></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Joining Date</label>
              <input type="date" required className="input" value={form.joiningDate} onChange={(e) => setForm({ ...form, joiningDate: e.target.value })} /></div>
          </div>

          <p className="text-xs font-semibold uppercase tracking-wider text-cryo-800 pt-2">Address</p>
          <div className="grid sm:grid-cols-2 gap-3">
            <input className="input sm:col-span-2" placeholder="Street" value={form.street} onChange={(e) => setForm({ ...form, street: e.target.value })} />
            <input className="input" placeholder="City" value={form.city} onChange={(e) => setForm({ ...form, city: e.target.value })} />
            <input className="input" placeholder="State" value={form.state} onChange={(e) => setForm({ ...form, state: e.target.value })} />
            <input className="input" placeholder="Postal Code" value={form.postalCode} onChange={(e) => setForm({ ...form, postalCode: e.target.value })} />
            <input className="input" placeholder="Country" value={form.country} onChange={(e) => setForm({ ...form, country: e.target.value })} />
          </div>

          <p className="text-xs font-semibold uppercase tracking-wider text-cryo-800 pt-2">Bank Details</p>
          <div className="grid sm:grid-cols-2 gap-3">
            <input className="input" placeholder="Bank Account Number" value={form.bankAccountNumber} onChange={(e) => setForm({ ...form, bankAccountNumber: e.target.value })} />
            <input className="input" placeholder="Bank Name" value={form.bankName} onChange={(e) => setForm({ ...form, bankName: e.target.value })} />
            <input className="input" placeholder="Branch Name" value={form.bankBranchName} onChange={(e) => setForm({ ...form, bankBranchName: e.target.value })} />
            <input className="input uppercase font-mono" placeholder="IFSC Code (e.g., SBIN0001234)" value={form.bankIfscCode} onChange={(e) => setForm({ ...form, bankIfscCode: e.target.value })} />
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => { setModalOpen(false); setImportDeviceUser(null); }} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">{importDeviceUser ? 'Import & Link Employee' : 'Save Employee'}</button>
          </div>
        </form>
      </Modal>

      <Modal open={Boolean(acctTarget)} onClose={() => setAcctTarget(null)} title={`Create Login — ${acctTarget?.employeeId}`}>
        <form onSubmit={handleCreateAccount} className="space-y-4">
          <p className="text-sm text-slate-600">Linked email: <strong>{acctTarget?.email}</strong></p>
          <div><label className="block text-sm font-medium text-slate-700 mb-1">Username</label>
            <input required minLength={3} className="input" value={acctForm.username} onChange={(e) => setAcctForm({ ...acctForm, username: e.target.value })} /></div>
          <div><label className="block text-sm font-medium text-slate-700 mb-1">Temporary Password (min 8 chars)</label>
            <input type="password" required minLength={8} className="input" value={acctForm.password} onChange={(e) => setAcctForm({ ...acctForm, password: e.target.value })} /></div>
          <div><label className="block text-sm font-medium text-slate-700 mb-1">Role</label>
            <select className="input" value={acctForm.role} onChange={(e) => setAcctForm({ ...acctForm, role: e.target.value })}>
              <option value="EMPLOYEE">Employee</option>
              <option value="DEPARTMENT_HEAD">Team Leader (Department Head)</option>
              <option value="MANAGER">Manager (View All & Final Leave Approval)</option>
              <option value="HR_ADMIN">HR Admin (Full Access)</option>
            </select></div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setAcctTarget(null)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Create Account</button>
          </div>
        </form>
      </Modal>

      <Modal open={Boolean(linkTarget)} onClose={() => setLinkTarget(null)} title={`Link Terminal PIN ${linkTarget?.deviceUserId}`}>
        <form onSubmit={handleLinkExisting} className="space-y-4">
          <p className="text-sm text-slate-600">Select an existing employee for <strong>{linkTarget?.deviceUserName || `PIN ${linkTarget?.deviceUserId}`}</strong> on terminal <span className="font-mono">{linkTarget?.deviceSerialNumber}</span>.</p>
          <select required className="input" value={linkEmpId} onChange={(e) => setLinkEmpId(e.target.value)}>
            <option value="">Select Employee</option>
            {employees.map((e) => <option key={e.id} value={e.employeeId}>{e.employeeId} — {e.fullName}</option>)}
          </select>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setLinkTarget(null)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Link Employee</button>
          </div>
        </form>
      </Modal>

      <Modal open={Boolean(deleteTarget)} onClose={() => setDeleteTarget(null)} title="Delete Employee">
        <div className="space-y-4">
          <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800">
            Are you sure you want to delete <strong>{deleteTarget?.fullName}</strong> (<span className="font-mono">{deleteTarget?.employeeId}</span>)?
          </div>
          <p className="text-xs text-slate-600">
            This will remove their employee profile and linked login account, unlink their biometric machine user ID so it can be remapped later, and clear any department head assignment. Historical raw attendance logs remain preserved.
          </p>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setDeleteTarget(null)} className="btn-secondary" disabled={deleting}>Cancel</button>
            <button type="button" onClick={confirmDelete} className="btn-danger" disabled={deleting}>
              <Trash2 className="h-4 w-4" />
              {deleting ? 'Deleting...' : 'Delete Employee'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
