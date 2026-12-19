import React, { useEffect, useState } from 'react';
import { Plus, Trash2, CalendarClock, UserCheck } from 'lucide-react';
import { employeeApi, shiftApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, Badge } from '../../components/Ui';

const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
const EMPTY = { code: '', name: '', startTime: '09:00', endTime: '18:00', gracePeriodMinutes: 15, breakDurationMinutes: 60, workingDays: DAYS.slice(0, 5), active: true };

export function ShiftsPage() {
  const [shifts, setShifts] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [loading, setLoading] = useState(true);
  const [modalOpen, setModalOpen] = useState(false);
  const [form, setForm] = useState(EMPTY);
  const [assignShift, setAssignShift] = useState(null);
  const [selectedEmpIds, setSelectedEmpIds] = useState([]);
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const [s, e] = await Promise.all([shiftApi.list(), employeeApi.list()]);
      setShifts(s);
      setEmployees(e);
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, []);

  function toggleDay(day) {
    setForm((prev) => ({
      ...prev,
      workingDays: prev.workingDays.includes(day)
        ? prev.workingDays.filter((d) => d !== day)
        : [...prev.workingDays, day],
    }));
  }

  async function handleCreate(ev) {
    ev.preventDefault();
    try {
      await shiftApi.create({
        ...form,
        gracePeriodMinutes: Number(form.gracePeriodMinutes),
        breakDurationMinutes: Number(form.breakDurationMinutes),
      });
      showToast('Shift created.', 'success');
      setModalOpen(false);
      setForm(EMPTY);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleAssign(ev) {
    ev.preventDefault();
    if (selectedEmpIds.length === 0) return;
    try {
      const res = await shiftApi.assign(assignShift.id, selectedEmpIds);
      showToast(`Assigned ${res.assignedCount} employee(s).`, 'success');
      setAssignShift(null);
      setSelectedEmpIds([]);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  async function handleDelete(s) {
    if (!window.confirm(`Delete shift "${s.name}"?`)) return;
    try {
      await shiftApi.remove(s.id);
      showToast('Shift deleted.', 'success');
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold text-slate-900">Shifts</h1>
          <p className="text-sm text-slate-500">Configure working hours, grace periods, breaks, and employee assignments.</p>
        </div>
        <button type="button" onClick={() => setModalOpen(true)} className="btn-primary"><Plus className="h-4 w-4" /> New Shift</button>
      </div>

      {loading ? <PageLoader /> : shifts.length === 0 ? (
        <div className="card"><EmptyState icon={CalendarClock} title="No shifts configured" subtitle="Create a shift to enable late-arrival and early-departure calculations." /></div>
      ) : (
        <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
          {shifts.map((s) => {
            const count = employees.filter((e) => e.shiftId === s.id).length;
            return (
              <div key={s.id} className="card p-5 space-y-3">
                <div className="flex items-start justify-between">
                  <div>
                    <p className="text-xs font-mono font-semibold text-cryo-700">{s.code}</p>
                    <h3 className="text-base font-semibold text-slate-900">{s.name}</h3>
                  </div>
                  <Badge tone="blue">{count} assigned</Badge>
                </div>
                <p className="text-sm font-medium text-slate-700">{s.startTime} – {s.endTime}</p>
                <p className="text-xs text-slate-500">Grace: {s.gracePeriodMinutes}m · Break: {s.breakDurationMinutes}m</p>
                <div className="flex flex-wrap gap-1">
                  {s.workingDays?.map((d) => <span key={d} className="rounded bg-slate-100 px-2 py-0.5 text-[10px] font-semibold text-slate-600">{d.slice(0, 3)}</span>)}
                </div>
                <div className="flex gap-2 pt-2 border-t border-slate-100">
                  <button type="button" onClick={() => { setAssignShift(s); setSelectedEmpIds([]); }} className="btn-secondary flex-1 text-xs py-1.5">
                    <UserCheck className="h-3.5 w-3.5" /> Assign Employees
                  </button>
                  <button type="button" onClick={() => handleDelete(s)} className="rounded-lg border border-slate-200 p-2 text-slate-400 hover:bg-rose-50 hover:text-rose-700">
                    <Trash2 className="h-4 w-4" />
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      <Modal open={modalOpen} onClose={() => setModalOpen(false)} title="Create Shift">
        <form onSubmit={handleCreate} className="space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Code</label>
              <input required className="input uppercase" placeholder="GEN" value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Name</label>
              <input required className="input" placeholder="General Shift" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Start Time</label>
              <input type="time" required className="input" value={form.startTime} onChange={(e) => setForm({ ...form, startTime: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">End Time</label>
              <input type="time" required className="input" value={form.endTime} onChange={(e) => setForm({ ...form, endTime: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Grace Period (min)</label>
              <input type="number" min={0} className="input" value={form.gracePeriodMinutes} onChange={(e) => setForm({ ...form, gracePeriodMinutes: e.target.value })} /></div>
            <div><label className="block text-sm font-medium text-slate-700 mb-1">Break Duration (min)</label>
              <input type="number" min={0} className="input" value={form.breakDurationMinutes} onChange={(e) => setForm({ ...form, breakDurationMinutes: e.target.value })} /></div>
          </div>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-2">Working Days</label>
            <div className="flex flex-wrap gap-2">
              {DAYS.map((d) => (
                <button key={d} type="button" onClick={() => toggleDay(d)}
                  className={`rounded-lg border px-2.5 py-1 text-xs font-semibold ${
                    form.workingDays.includes(d) ? 'bg-cryo-600 text-white border-cryo-600' : 'bg-white text-slate-600 border-slate-300'
                  }`}>{d.slice(0, 3)}</button>
              ))}
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setModalOpen(false)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Create Shift</button>
          </div>
        </form>
      </Modal>

      <Modal open={Boolean(assignShift)} onClose={() => setAssignShift(null)} title={`Assign Employees — ${assignShift?.name}`}>
        <form onSubmit={handleAssign} className="space-y-4">
          <div className="max-h-60 overflow-y-auto space-y-2 border border-slate-200 rounded-lg p-3">
            {employees.map((e) => (
              <label key={e.id} className="flex items-center gap-2 text-sm text-slate-700 cursor-pointer">
                <input type="checkbox" checked={selectedEmpIds.includes(e.employeeId)}
                  onChange={(ev) => setSelectedEmpIds((prev) => ev.target.checked ? [...prev, e.employeeId] : prev.filter((x) => x !== e.employeeId))} />
                <span className="font-mono text-xs text-cryo-700">{e.employeeId}</span> {e.fullName}
              </label>
            ))}
          </div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setAssignShift(null)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Assign Selected</button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
