import React, { useEffect, useState } from 'react';
import { Plus, Pencil, Trash2, Building2, Crown, Users } from 'lucide-react';
import { departmentApi, employeeApi } from '../../api/services';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge, Badge } from '../../components/Ui';

export function DepartmentsPage() {
  const { isManager } = useAuth();
  const [items, setItems] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [loading, setLoading] = useState(true);
  const [modalOpen, setModalOpen] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [form, setForm] = useState({ name: '', description: '', headEmployeeId: '' });
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const [depts, emps] = await Promise.all([departmentApi.list(), employeeApi.list()]);
      setItems(depts);
      setEmployees(emps);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, []);

  function openCreate() {
    setEditingId(null);
    setForm({ name: '', description: '', headEmployeeId: '' });
    setModalOpen(true);
  }

  function openEdit(d) {
    setEditingId(d.id);
    setForm({
      name: d.name || '',
      description: d.description || '',
      headEmployeeId: d.headEmployeeId || '',
    });
    setModalOpen(true);
  }

  async function handleSubmit(e) {
    e.preventDefault();
    const payload = {
      name: form.name.trim(),
      description: form.description.trim() || null,
      headEmployeeId: form.headEmployeeId.trim() || '',
    };
    try {
      if (editingId) {
        await departmentApi.update(editingId, payload);
        showToast('Department updated.', 'success');
      } else {
        await departmentApi.create(payload);
        showToast('Department created and lead assigned.', 'success');
      }
      setModalOpen(false);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleDelete(d) {
    if (!window.confirm(`Delete department "${d.name}"?`)) return;
    try {
      await departmentApi.remove(d.id);
      showToast('Department deleted.', 'success');
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">
            {isManager ? 'Departments' : 'My Department'}
          </h1>
          <p className="text-sm text-slate-500">
            {isManager
              ? 'Assign a Department Lead ID to promote them as Department Head for their team.'
              : 'Details of the department assigned under your leadership.'}
          </p>
        </div>
        {isManager && (
          <button type="button" onClick={openCreate} className="btn-primary">
            <Plus className="h-4 w-4" /> Add Department
          </button>
        )}
      </div>

      <div className="card overflow-hidden">
        {loading ? <PageLoader /> : items.length === 0 ? (
          <EmptyState icon={Building2} title="No departments yet" subtitle="Click 'Add Department' to create a department and assign a lead." />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="table-head">
                <tr>
                  <th className="px-5 py-3.5">Department</th>
                  <th className="px-5 py-3.5">Department Head / Lead</th>
                  <th className="px-5 py-3.5">Members</th>
                  <th className="px-5 py-3.5">Status</th>
                  {isManager && <th className="px-5 py-3.5 text-right">Actions</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-sky-100/80">
                {items.map((d) => (
                  <tr key={d.id} className="hover:bg-sky-50/50 transition-colors">
                    <td className="px-5 py-3.5">
                      <p className="font-semibold text-cryo-950">{d.name}</p>
                      <p className="text-xs text-slate-500 font-mono">{d.code}{d.description ? ` · ${d.description}` : ''}</p>
                    </td>
                    <td className="px-5 py-3.5">
                      {d.headEmployeeId ? (
                        <div className="flex items-center gap-2">
                          <Badge tone="cyan">
                            <Crown className="h-3 w-3" /> {d.headEmployeeId}
                          </Badge>
                          <span className="text-sm font-medium text-slate-800">{d.headName || ''}</span>
                        </div>
                      ) : (
                        <span className="text-xs text-amber-700 bg-amber-50 border border-amber-200 rounded-full px-2.5 py-0.5 font-medium">
                          No Lead Assigned
                        </span>
                      )}
                    </td>
                    <td className="px-5 py-3.5">
                      <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-cryo-800">
                        <Users className="h-3.5 w-3.5 text-sky-500" /> {d.employeeCount ?? 0}
                      </span>
                    </td>
                    <td className="px-5 py-3.5"><StatusBadge value={d.active ? 'ACTIVE' : 'INACTIVE'} /></td>
                    {isManager && (
                      <td className="px-5 py-3.5 text-right space-x-2">
                        <button type="button" onClick={() => openEdit(d)} className="rounded-xl p-2 text-slate-500 hover:bg-sky-100 hover:text-cryo-700 transition"><Pencil className="h-4 w-4" /></button>
                        <button type="button" onClick={() => handleDelete(d)} className="rounded-xl p-2 text-slate-500 hover:bg-rose-50 hover:text-rose-700 transition"><Trash2 className="h-4 w-4" /></button>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <Modal open={modalOpen} onClose={() => setModalOpen(false)} title={editingId ? 'Edit Department' : 'Add New Department'}>
        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label htmlFor="deptName" className="block text-sm font-medium text-cryo-900 mb-1">Department Name</label>
            <input
              id="deptName"
              required
              autoFocus
              className="input"
              placeholder="e.g., Cryogenic Engineering"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
            />
          </div>
          <div>
            <label htmlFor="deptLead" className="block text-sm font-medium text-cryo-900 mb-1">
              Department Lead ID <span className="text-xs text-slate-500 font-normal">(auto-promotes to Department Head)</span>
            </label>
            <input
              id="deptLead"
              list="dept-lead-options"
              className="input font-mono uppercase"
              placeholder="Select or enter Employee ID (e.g., CSS-001)"
              value={form.headEmployeeId}
              onChange={(e) => setForm({ ...form, headEmployeeId: e.target.value })}
            />
            <datalist id="dept-lead-options">
              {employees.map((emp) => (
                <option key={emp.id} value={emp.employeeId}>
                  {emp.fullName} ({emp.designation || 'Staff'})
                </option>
              ))}
            </datalist>
            <p className="mt-1 text-xs text-slate-500">
              This employee will automatically get <strong>Department Head</strong> access to view their department's team, attendance, and leave requests.
            </p>
          </div>
          <div>
            <label htmlFor="deptDesc" className="block text-sm font-medium text-cryo-900 mb-1">Description (optional)</label>
            <input
              id="deptDesc"
              className="input"
              placeholder="Brief responsibility summary"
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
            />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setModalOpen(false)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">{editingId ? 'Save Changes' : 'Add Department'}</button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
