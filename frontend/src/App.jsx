import React, { useEffect, useRef, useState } from 'react';
import { BrowserRouter, Routes, Route, Navigate, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { App as CapApp } from '@capacitor/app';
import { WifiOff } from 'lucide-react';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ToastProvider, useToast } from './context/ToastContext';
import { isNativeAndroid } from './native/capacitorInit';
import { setupPushNotifications } from './native/pushNotifications';
import { FullLoader } from './components/Ui';
import { AppLayout } from './layouts/AppLayout';
import { LoginPage } from './pages/LoginPage';
import { AdminDashboardPage } from './pages/admin/AdminDashboardPage';
import { DepartmentsPage } from './pages/admin/DepartmentsPage';
import { DepartmentDetailPage } from './pages/admin/DepartmentDetailPage';
import { EmployeesPage } from './pages/admin/EmployeesPage';
import { EmployeeDetailPage } from './pages/admin/EmployeeDetailPage';
import { AttendancePage } from './pages/admin/AttendancePage';
import { LeavesAdminPage } from './pages/admin/LeavesAdminPage';
import { MachineLogsPage } from './pages/admin/MachineLogsPage';
import { BiometricPage } from './pages/admin/BiometricPage';
import { EmployeeDashboardPage } from './pages/employee/EmployeeDashboardPage';
import { EmployeeProfilePage } from './pages/employee/EmployeeProfilePage';
import { EmployeeAttendancePage } from './pages/employee/EmployeeAttendancePage';
import { EmployeeLeavesPage } from './pages/employee/EmployeeLeavesPage';
import { ChangePasswordPage } from './pages/employee/ChangePasswordPage';

function isAdminPortalRole(role) {
  return role === 'HR_ADMIN' || role === 'MANAGER' || role === 'DEPARTMENT_HEAD';
}

function RequireRoles({ roles }) {
  const { user, loading, isAuthenticated } = useAuth();
  if (loading) return <FullLoader />;
  if (!isAuthenticated) return <Navigate to="/login" replace />;
  if (!roles.includes(user.role)) {
    return <Navigate to={isAdminPortalRole(user.role) ? '/admin' : '/employee'} replace />;
  }
  return <Outlet />;
}

function HomeRedirect() {
  const { user, loading, isAuthenticated } = useAuth();
  if (loading) return <FullLoader />;
  if (!isAuthenticated) return <Navigate to="/login" replace />;
  return <Navigate to={isAdminPortalRole(user.role) ? '/admin' : '/employee'} replace />;
}

function OfflineBanner() {
  const [online, setOnline] = useState(typeof navigator === 'undefined' ? true : navigator.onLine);

  useEffect(() => {
    const onOnline = () => setOnline(true);
    const onOffline = () => setOnline(false);
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
    };
  }, []);

  if (online) return null;
  return (
    <div className="no-print fixed top-0 inset-x-0 z-50 flex items-center justify-center gap-2 bg-rose-600 px-4 py-2 text-xs font-semibold text-white shadow-md">
      <WifiOff className="h-3.5 w-3.5 shrink-0" />
      <span>No internet connection. Waiting to reconnect...</span>
    </div>
  );
}

const ROOT_PATHS = new Set(['/', '/login', '/admin', '/employee']);

function AndroidBackHandler() {
  const location = useLocation();
  const navigate = useNavigate();
  const { showToast } = useToast();
  const locationRef = useRef(location);
  const lastBackPressRef = useRef(0);

  useEffect(() => {
    locationRef.current = location;
  }, [location]);

  useEffect(() => {
    if (!isNativeAndroid()) return undefined;

    let handlePromise = CapApp.addListener('backButton', () => {
      // 1. Close open modal first (if any)
      const modalClose = document.querySelector('[data-modal-close="true"]');
      if (modalClose) {
        modalClose.click();
        return;
      }

      // 2. Close open mobile navigation drawer (if any)
      const drawerClose = document.querySelector('button[aria-label="Close menu"]');
      if (drawerClose) {
        drawerClose.click();
        return;
      }

      const rawPath = locationRef.current.pathname || '/';
      const path = rawPath.replace(/\/+$/, '') || '/';

      // 3. Navigate back cleanly inside React Router for non-root screens
      if (!ROOT_PATHS.has(path)) {
        const histIdx = window.history.state?.idx ?? 0;
        if (histIdx > 0) {
          navigate(-1);
        } else {
          navigate(path.startsWith('/admin') ? '/admin' : '/employee', { replace: true });
        }
        return;
      }

      // 4. On root screens, require double-press within 2 seconds to exit app cleanly
      const now = Date.now();
      if (now - lastBackPressRef.current < 2000) {
        CapApp.exitApp();
      } else {
        lastBackPressRef.current = now;
        showToast('Press back again to exit CryoHRM.', 'info');
      }
    });

    return () => {
      handlePromise.then((h) => h.remove()).catch(() => {});
    };
  }, [navigate, showToast]);

  return null;
}

function PushNotificationHandler() {
  const { user, isAuthenticated } = useAuth();
  const { showToast } = useToast();
  const navigate = useNavigate();

  useEffect(() => {
    if (!isNativeAndroid() || !isAuthenticated || !user) return undefined;

    let cleanup = () => {};
    let cancelled = false;

    setupPushNotifications({
      onForegroundNotification: (notification) => {
        const msg = [notification?.title, notification?.body].filter(Boolean).join(': ');
        if (msg) showToast(msg, 'info');
      },
      onNotificationTap: (route) => {
        navigate(route);
      },
    }).then((fn) => {
      if (cancelled) fn();
      else cleanup = fn;
    });

    return () => {
      cancelled = true;
      cleanup();
    };
  }, [isAuthenticated, user?.id, navigate, showToast]);

  return null;
}

export default function App() {
  return (
    <ToastProvider>
      <AuthProvider>
        <OfflineBanner />
        <BrowserRouter>
          <AndroidBackHandler />
          <PushNotificationHandler />
          <Routes>
            <Route path="/" element={<HomeRedirect />} />
            <Route path="/login" element={<LoginPage />} />

            {/* HR Admin, Manager & Department Head portal */}
            <Route element={<RequireRoles roles={['HR_ADMIN', 'MANAGER', 'DEPARTMENT_HEAD']} />}>
              <Route path="/admin" element={<AppLayout variant="admin" />}>
                <Route index element={<AdminDashboardPage />} />
                <Route path="employees" element={<EmployeesPage />} />
                <Route path="employees/:employeeId" element={<EmployeeDetailPage />} />
                <Route path="departments" element={<DepartmentsPage />} />
                <Route path="departments/:id" element={<DepartmentDetailPage />} />
                <Route path="attendance" element={<AttendancePage />} />
                <Route path="leaves" element={<LeavesAdminPage />} />
                {/* Team Leader & Manager self-service leave application */}
                <Route element={<RequireRoles roles={['DEPARTMENT_HEAD', 'MANAGER']} />}>
                  <Route path="my-leaves" element={<EmployeeLeavesPage />} />
                </Route>
                {/* HR Admin-only system pages (hidden from Manager & Team Leaders) */}
                <Route element={<RequireRoles roles={['HR_ADMIN']} />}>
                  <Route path="biometric" element={<BiometricPage />} />
                  <Route path="machine-logs" element={<MachineLogsPage />} />
                </Route>
              </Route>
            </Route>

            {/* Employee self-service portal */}
            <Route element={<RequireRoles roles={['EMPLOYEE']} />}>
              <Route path="/employee" element={<AppLayout variant="employee" />}>
                <Route index element={<EmployeeDashboardPage />} />
                <Route path="profile" element={<EmployeeProfilePage />} />
                <Route path="attendance" element={<EmployeeAttendancePage />} />
                <Route path="leaves" element={<EmployeeLeavesPage />} />
                <Route path="password" element={<ChangePasswordPage />} />
              </Route>
            </Route>

            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </BrowserRouter>
      </AuthProvider>
    </ToastProvider>
  );
}
