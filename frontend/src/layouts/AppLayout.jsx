import React, { useState } from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import {
  LayoutDashboard, Users, Building2, Clock, CalendarDays, CalendarPlus,
  Terminal, Fingerprint, UserCircle2, LogOut, KeyRound, Menu, X, Snowflake,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { authApi } from '../api/services';
import { getErrorMessage } from '../api/client';
import { Modal } from '../components/Ui';
import { CryoLogo } from '../components/CryoLogo';
import { isNativeAndroid } from '../native/capacitorInit';

const HR_ADMIN_NAV = [
  { to: '/admin', label: 'Dashboard', icon: LayoutDashboard, end: true },
  { to: '/admin/employees', label: 'Employees', icon: Users },
  { to: '/admin/departments', label: 'Departments', icon: Building2 },
  { to: '/admin/attendance', label: 'Attendance', icon: Clock },
  { to: '/admin/leaves', label: 'Leave Requests', icon: CalendarDays },
  { to: '/admin/biometric', label: 'Terminals & Users', icon: Fingerprint },
  { to: '/admin/machine-logs', label: 'Machine Logs', icon: Terminal },
];

const MANAGER_VIEW_NAV = [
  { to: '/admin', label: 'Dashboard', icon: LayoutDashboard, end: true },
  { to: '/admin/employees', label: 'All Employees', icon: Users },
  { to: '/admin/departments', label: 'Departments', icon: Building2 },
  { to: '/admin/attendance', label: 'Attendance', icon: Clock },
  { to: '/admin/leaves', label: 'Leave Requests', icon: CalendarDays },
];

const DEPT_HEAD_NAV = [
  { to: '/admin', label: 'Team Dashboard', icon: LayoutDashboard, end: true },
  { to: '/admin/employees', label: 'My Team', icon: Users },
  { to: '/admin/departments', label: 'My Department', icon: Building2 },
  { to: '/admin/attendance', label: 'Team Attendance', icon: Clock },
  { to: '/admin/leaves', label: 'Team Leaves', icon: CalendarDays },
  { to: '/admin/my-leaves', label: 'My Leaves', icon: CalendarPlus },
];

const EMP_NAV = [
  { to: '/employee', label: 'My Dashboard', icon: LayoutDashboard, end: true },
  { to: '/employee/profile', label: 'My Profile', icon: UserCircle2 },
  { to: '/employee/attendance', label: 'My Attendance', icon: Clock },
  { to: '/employee/leaves', label: 'My Leaves', icon: CalendarDays },
  { to: '/employee/password', label: 'Change Password', icon: KeyRound },
];

const MANAGER_BOTTOM_NAV = [
  { to: '/admin', label: 'Home', icon: LayoutDashboard, end: true },
  { to: '/admin/departments', label: 'Depts', icon: Building2 },
  { to: '/admin/employees', label: 'Staff', icon: Users },
  { to: '/admin/attendance', label: 'Attend.', icon: Clock },
  { to: '/admin/leaves', label: 'Leaves', icon: CalendarDays },
];

const DEPT_HEAD_BOTTOM_NAV = [
  { to: '/admin', label: 'Team', icon: LayoutDashboard, end: true },
  { to: '/admin/departments', label: 'Dept', icon: Building2 },
  { to: '/admin/attendance', label: 'Attend.', icon: Clock },
  { to: '/admin/leaves', label: 'Leaves', icon: CalendarDays },
  { to: '/admin/my-leaves', label: 'My Leave', icon: CalendarPlus },
];

const EMP_BOTTOM_NAV = [
  { to: '/employee', label: 'Home', icon: LayoutDashboard, end: true },
  { to: '/employee/attendance', label: 'Attend.', icon: Clock },
  { to: '/employee/leaves', label: 'Leaves', icon: CalendarDays },
  { to: '/employee/profile', label: 'Profile', icon: UserCircle2 },
];

export function AppLayout({ variant }) {
  const { user, logout, isHrAdmin, isManager, isDeptHead } = useAuth();
  const isAdmin = variant === 'admin';
  const isAndroidApp = isNativeAndroid();
  const nav = !isAdmin ? EMP_NAV : isHrAdmin ? HR_ADMIN_NAV : isDeptHead ? DEPT_HEAD_NAV : MANAGER_VIEW_NAV;
  const bottomNav = !isAdmin ? EMP_BOTTOM_NAV : isManager ? MANAGER_BOTTOM_NAV : DEPT_HEAD_BOTTOM_NAV;
  const { showToast } = useToast();
  const [open, setOpen] = useState(false);
  const [pwOpen, setPwOpen] = useState(false);
  const [pw, setPw] = useState({ currentPassword: '', newPassword: '' });
  const [savingPw, setSavingPw] = useState(false);

  const portalLabel = user?.role === 'HR_ADMIN'
    ? (isAndroidApp ? 'HR Admin' : 'HR Admin · All Departments')
    : user?.role === 'MANAGER'
      ? (isAndroidApp ? 'Manager' : 'Manager · All Departments')
      : isDeptHead
        ? 'Team Leader'
        : (isAndroidApp ? 'Employee' : 'Employee Portal');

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
    <div
      className={`flex h-full flex-col ${
        isAdmin
          ? 'bg-gradient-to-b from-sky-700 via-cryo-700 to-cryo-900 text-white'
          : 'bg-white/95 border-r border-sky-200/80 text-slate-900'
      }`}
    >
      <div className={`flex h-16 items-center px-5 border-b ${isAdmin ? 'border-sky-400/25' : 'border-sky-100'}`}>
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
              `flex items-center gap-3 rounded-xl px-3 py-2.5 text-sm font-medium transition-all ${
                isActive
                  ? isAdmin
                    ? 'bg-white text-cryo-800 shadow-sm'
                    : 'bg-gradient-to-r from-sky-50 to-cyan-50 text-cryo-800 border border-sky-200 shadow-sm'
                  : isAdmin
                    ? 'text-sky-50/90 hover:bg-white/15 hover:text-white'
                    : 'text-slate-600 hover:bg-sky-50 hover:text-cryo-800'
              }`
            }
          >
            <Icon className="h-4 w-4 shrink-0" />
            <span className="truncate">{label}</span>
          </NavLink>
        ))}
      </nav>

      <div className={`border-t p-4 space-y-3 ${isAdmin ? 'border-sky-400/25 bg-cryo-950/15' : 'border-sky-100 bg-sky-50/40'}`}>
        <div className="px-1">
          <p className="text-sm font-semibold truncate">{user?.username}</p>
          <p className={`text-xs truncate ${isAdmin ? 'text-sky-200' : 'text-slate-500'}`}>
            {user?.employeeId ? `ID: ${user.employeeId}` : user?.email}
          </p>
        </div>
        <div className="flex gap-2">
          {isAdmin && (
            <button
              type="button"
              onClick={() => setPwOpen(true)}
              className="flex-1 inline-flex items-center justify-center gap-1.5 rounded-xl border border-sky-300/40 bg-white/10 px-2.5 py-2 text-xs font-medium text-white hover:bg-white/20 transition"
            >
              <KeyRound className="h-3.5 w-3.5" />
              Password
            </button>
          )}
          <button
            type="button"
            onClick={logout}
            className={`flex-1 inline-flex items-center justify-center gap-1.5 rounded-xl border px-2.5 py-2 text-xs font-medium transition ${
              isAdmin
                ? 'border-sky-300/30 bg-cryo-950/35 text-white hover:bg-cryo-950/55'
                : 'border-sky-200 text-cryo-800 hover:bg-sky-100/70'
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
    <div className="min-h-screen flex">
      <aside className="hidden lg:fixed lg:inset-y-0 lg:flex lg:w-64 lg:flex-col shadow-frost">{sidebar}</aside>

      {open && (
        <div className="fixed inset-0 z-40 lg:hidden flex">
          <div className="fixed inset-0 bg-cryo-950/40 backdrop-blur-sm" onClick={() => setOpen(false)} />
          <div className="relative flex w-64 max-w-[80vw] flex-col z-50">
            <button
              type="button"
              onClick={() => setOpen(false)}
              className={`absolute right-3 top-4 p-1.5 rounded-lg ${isAdmin ? 'text-white/85 hover:bg-white/15' : 'text-cryo-700 hover:bg-sky-100'}`}
              aria-label="Close menu"
            >
              <X className="h-5 w-5" />
            </button>
            {sidebar}
          </div>
        </div>
      )}

      <div className="flex flex-1 flex-col lg:pl-64 min-w-0">
        <header className={`sticky top-0 z-20 flex ${isAndroidApp ? 'h-14' : 'h-16'} items-center justify-between border-b border-sky-200/75 bg-white/90 backdrop-blur-md px-3 sm:px-6 shadow-sm shadow-sky-100/40`}>
          <div className="flex items-center gap-2.5 min-w-0">
            <button
              type="button"
              onClick={() => setOpen(true)}
              className="rounded-xl p-2 text-cryo-700 hover:bg-sky-100 lg:hidden shrink-0"
              aria-label="Open menu"
            >
              <Menu className="h-5 w-5" />
            </button>
            <span className="text-sm font-bold text-cryo-950 truncate">
              {isAndroidApp ? 'CryoHRM' : 'CryoScientific Systems Pvt. Ltd.'}
            </span>
          </div>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-gradient-to-r from-sky-50 to-cyan-50 px-3 py-1 text-[11px] sm:text-xs font-semibold text-cryo-800 border border-sky-200 shadow-sm shadow-sky-100/50 shrink-0">
            <Snowflake className="h-3 w-3 sm:h-3.5 sm:w-3.5 text-sky-500" />
            {portalLabel}
          </span>
        </header>

        <main className={`flex-1 max-w-7xl w-full mx-auto ${isAndroidApp ? 'android-main' : 'p-4 sm:p-6 lg:p-8'}`}>
          <Outlet />
        </main>

        {/* Android-only bottom navigation bar for comfortable one-hand phone use */}
        {isAndroidApp && (
          <nav className="no-print android-bottom-nav fixed bottom-0 inset-x-0 z-30 border-t border-sky-200/90 bg-white/95 backdrop-blur-md">
            <div className="flex items-stretch justify-around px-1 py-1">
              {bottomNav.map(({ to, label, icon: Icon, end }) => (
                <NavLink
                  key={to}
                  to={to}
                  end={end}
                  className={({ isActive }) =>
                    `flex flex-1 flex-col items-center justify-center gap-0.5 rounded-xl py-1.5 text-[10px] font-semibold transition-all ${
                      isActive
                        ? 'text-cryo-700 bg-sky-50'
                        : 'text-slate-500 active:bg-sky-50/70'
                    }`
                  }
                >
                  <Icon className="h-5 w-5" />
                  <span className="truncate max-w-[64px]">{label}</span>
                </NavLink>
              ))}
            </div>
          </nav>
        )}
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
