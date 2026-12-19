import React, { useEffect, useState } from 'react';
import { Plus, Pencil, Trash2, Building2 } from 'lucide-react';
import { departmentApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge } from '../../components/Ui';

export function DepartmentsPage() {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(true);
  const [modalOpen, setModalOpen] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [name, setName] = useState('');
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      setItems(await departmentApi.list());
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, []);

  function openCreate() {
    setEditingId(null);
    setName('');
    setModalOpen(true);
  }

  function openEdit(d) {
    setEditingId(d.id);
    setName(d.name || '');
    setModalOpen(true);
  }

  async function handleSubmit(e) {
    e.preventDefault();
    try {
      if (editingId) {
        await departmentApi.update(editingId, { name: name.trim() });
        showToast('Department updated.', 'success');
      } else {
        await departmentApi.create({ name: name.trim() });
        showToast('Department created.', 'success');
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
      <div className="flex items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-slate-900">Departments</h1>
          <p className="text-sm text-slate-500">Organize CryoScientific teams and reporting units.</p>
        </div>
        <button type="button" onClick={openCreate} className="btn-primary">
          <Plus className="h-4 w-4" /> Add Department
        </button>
      </div>

      <div className="card overflow-hidden">
        {loading ? <PageLoader /> : items.length === 0 ? (
          <EmptyState icon={Building2} title="No departments yet" subtitle="Click 'Add Department' and enter a department name." />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="bg-cryo-50 border-b border-slate-200 text-left text-xs uppercase text-cryo-900">
                <tr>
                  <th className="px-5 py-3">Department Name</th>
                  <th className="px-5 py-3">Status</th>
                  <th className="px-5 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {items.map((d) => (
                  <tr key={d.id} className="hover:bg-cryo-50/40">
                    <td className="px-5 py-3 font-medium text-slate-900">{d.name}</td>
                    <td className="px-5 py-3"><StatusBadge value={d.active ? 'ACTIVE' : 'INACTIVE'} /></td>
                    <td className="px-5 py-3 text-right space-x-2">
                      <button type="button" onClick={() => openEdit(d)} className="rounded p-1.5 text-slate-500 hover:bg-cryo-50 hover:text-cryo-700"><Pencil className="h-4 w-4" /></button>
                      <button type="button" onClick={() => handleDelete(d)} className="rounded p-1.5 text-slate-500 hover:bg-rose-50 hover:text-rose-700"><Trash2 className="h-4 w-4" /></button>
                    </td>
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
            <label htmlFor="deptName" className="block text-sm font-medium text-slate-700 mb-1">Department Name</label>
            <input
              id="deptName"
              required
              autoFocus
              className="input"
              placeholder="e.g., Cryogenic Engineering"
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setModalOpen(false)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">{editingId ? 'Save' : 'Add Department'}</button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
