import React, { useState } from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import {
  LayoutDashboard, Users, Building2, Clock, CalendarDays,
  ShieldCheck, Terminal, UserCircle2, LogOut, KeyRound, Menu, X,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { authApi } from '../api/services';
import { getErrorMessage } from '../api/client';
import { Modal } from '../components/Ui';
import { CryoLogo } from '../components/CryoLogo';

const ADMIN_NAV = [
  { to: '/admin', label: 'Dashboard', icon: LayoutDashboard, end: true },
  { to: '/admin/employees', label: 'Employees', icon: Users },
  { to: '/admin/departments', label: 'Departments', icon: Building2 },
  { to: '/admin/attendance', label: 'Attendance', icon: Clock },
  { to: '/admin/leaves', label: 'Leave Requests', icon: CalendarDays },
  { to: '/admin/audit-logs', label: 'Activity Logs', icon: ShieldCheck },
  { to: '/admin/machine-logs', label: 'Machine Logs', icon: Terminal },
];

const EMP_NAV = [
  { to: '/employee', label: 'My Dashboard', icon: LayoutDashboard, end: true },
  { to: '/employee/profile', label: 'My Profile', icon: UserCircle2 },
  { to: '/employee/attendance', label: 'My Attendance', icon: Clock },
  { to: '/employee/leaves', label: 'My Leaves', icon: CalendarDays },
  { to: '/employee/password', label: 'Change Password', icon: KeyRound },
];

export function AppLayout({ variant }) {
  const isAdmin = variant === 'admin';
  const nav = isAdmin ? ADMIN_NAV : EMP_NAV;
  const { user, logout } = useAuth();
  const { showToast } = useToast();
  const [open, setOpen] = useState(false);
  const [pwOpen, setPwOpen] = useState(false);
  const [pw, setPw] = useState({ currentPassword: '', newPassword: '' });
  const [savingPw, setSavingPw] = useState(false);

  async function handlePwSubmit(e) {
    e.preventDefault();
    setSavingPw(true);
    try {
      await authApi.changePassword(pw.currentPassword, pw.newPassword);
      showToast('Password updated. Please sign in again.', 'success');
      setPw({ currentPassword: '', newPassword: '' });
      setPwOpen(false);
      logout();
    } catch (err) {
      showToast(getErrorMessage(err, 'Could not change password.'), 'error');
    } finally {
      setSavingPw(false);
    }
  }

  const sidebar = (
    <div className={`flex h-full flex-col ${isAdmin ? 'bg-cryo-700 text-white' : 'bg-white border-r border-slate-200 text-slate-900'}`}>
      <div className={`flex h-16 items-center px-5 border-b ${isAdmin ? 'border-cryo-600' : 'border-slate-200'}`}>
        <CryoLogo light={isAdmin} />
      </div>

      <nav className="flex-1 overflow-y-auto px-3 py-4 space-y-1">
        {nav.map(({ to, label, icon: Icon, end }) => (
          <NavLink
            key={to}
            to={to}
            end={end}
            onClick={() => setOpen(false)}
            className={({ isActive }) =>
              `flex items-center gap-3 rounded-md px-3 py-2.5 text-sm font-medium transition-colors ${
                isActive
                  ? isAdmin
                    ? 'bg-white text-cryo-800'
                    : 'bg-cryo-50 text-cryo-700 border border-cryo-200'
                  : isAdmin
                    ? 'text-cryo-50 hover:bg-cryo-600'
                    : 'text-slate-600 hover:bg-cryo-50 hover:text-cryo-800'
              }`
            }
          >
            <Icon className="h-4 w-4 shrink-0" />
            <span className="truncate">{label}</span>
          </NavLink>
        ))}
      </nav>

      <div className={`border-t p-4 space-y-3 ${isAdmin ? 'border-cryo-600' : 'border-slate-200'}`}>
        <div className="px-1">
          <p className="text-sm font-semibold truncate">{user?.username}</p>
          <p className={`text-xs truncate ${isAdmin ? 'text-cryo-100' : 'text-slate-500'}`}>
            {user?.employeeId ? `ID: ${user.employeeId}` : user?.email}
          </p>
        </div>
        <div className="flex gap-2">
          {isAdmin && (
            <button
              type="button"
              onClick={() => setPwOpen(true)}
              className="flex-1 inline-flex items-center justify-center gap-1.5 rounded-md border border-cryo-400 bg-cryo-600 px-2.5 py-2 text-xs font-medium text-white hover:bg-cryo-800"
            >
              <KeyRound className="h-3.5 w-3.5" />
              Password
            </button>
          )}
          <button
            type="button"
            onClick={logout}
            className={`flex-1 inline-flex items-center justify-center gap-1.5 rounded-md border px-2.5 py-2 text-xs font-medium ${
              isAdmin
                ? 'border-cryo-400 bg-cryo-800 text-white hover:bg-cryo-900'
                : 'border-slate-300 text-slate-700 hover:bg-slate-100'
            }`}
          >
            <LogOut className="h-3.5 w-3.5" />
            Logout
          </button>
        </div>
      </div>
    </div>
  );

  return (
    <div className="min-h-screen flex bg-[#f4f8fb]">
      <aside className="hidden lg:fixed lg:inset-y-0 lg:flex lg:w-64 lg:flex-col">{sidebar}</aside>

      {open && (
        <div className="fixed inset-0 z-40 lg:hidden flex">
          <div className="fixed inset-0 bg-slate-900/40" onClick={() => setOpen(false)} />
          <div className="relative flex w-64 max-w-[80vw] flex-col z-50">
            <button type="button" onClick={() => setOpen(false)} className="absolute right-3 top-4 p-1 text-white/80">
              <X className="h-5 w-5" />
            </button>
            {sidebar}
          </div>
        </div>
      )}

      <div className="flex flex-1 flex-col lg:pl-64 min-w-0">
        <header className="sticky top-0 z-20 flex h-16 items-center justify-between border-b border-slate-200 bg-white px-4 sm:px-6">
          <div className="flex items-center gap-3">
            <button type="button" onClick={() => setOpen(true)} className="rounded-md p-2 text-slate-600 hover:bg-cryo-50 lg:hidden">
              <Menu className="h-5 w-5" />
            </button>
            <span className="text-sm font-semibold text-cryo-900">
              CryoScientific Systems Pvt. Ltd.
            </span>
          </div>
          <span className="inline-flex items-center rounded-md bg-cryo-50 px-3 py-1 text-xs font-semibold text-cryo-800 border border-cryo-200">
            {isAdmin ? 'HR Administration' : 'Employee Portal'}
          </span>
        </header>

        <main className="flex-1 p-4 sm:p-6 lg:p-8 max-w-7xl w-full mx-auto">
          <Outlet />
        </main>
      </div>

      <Modal open={pwOpen} onClose={() => setPwOpen(false)} title="Change Password">
        <form onSubmit={handlePwSubmit} className="space-y-4">
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">Current Password</label>
            <input type="password" required className="input" value={pw.currentPassword}
              onChange={(e) => setPw({ ...pw, currentPassword: e.target.value })} />
          </div>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">New Password (min 8 characters)</label>
            <input type="password" required minLength={8} className="input" value={pw.newPassword}
              onChange={(e) => setPw({ ...pw, newPassword: e.target.value })} />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setPwOpen(false)} className="btn-secondary">Cancel</button>
            <button type="submit" disabled={savingPw} className="btn-primary">
              {savingPw ? 'Updating...' : 'Update Password'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
