import React from 'react';
import { BrowserRouter, Routes, Route, Navigate, Outlet } from 'react-router-dom';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ToastProvider } from './context/ToastContext';
import { FullLoader } from './components/Ui';
import { AppLayout } from './layouts/AppLayout';
import { LoginPage } from './pages/LoginPage';
import { AdminDashboardPage } from './pages/admin/AdminDashboardPage';
import { DepartmentsPage } from './pages/admin/DepartmentsPage';
import { EmployeesPage } from './pages/admin/EmployeesPage';
import { AttendancePage } from './pages/admin/AttendancePage';
import { LeavesAdminPage } from './pages/admin/LeavesAdminPage';
import { AuditLogsPage } from './pages/admin/AuditLogsPage';
import { MachineLogsPage } from './pages/admin/MachineLogsPage';
import { EmployeeDashboardPage } from './pages/employee/EmployeeDashboardPage';
import { EmployeeProfilePage } from './pages/employee/EmployeeProfilePage';
import { EmployeeAttendancePage } from './pages/employee/EmployeeAttendancePage';
import { EmployeeLeavesPage } from './pages/employee/EmployeeLeavesPage';
import { ChangePasswordPage } from './pages/employee/ChangePasswordPage';

function RequireRole({ role }) {
  const { user, loading, isAuthenticated } = useAuth();
  if (loading) return <FullLoader />;
  if (!isAuthenticated) return <Navigate to="/login" replace />;
  if (user.role !== role) return <Navigate to={user.role === 'HR_ADMIN' ? '/admin' : '/employee'} replace />;
  return <Outlet />;
}

function HomeRedirect() {
  const { user, loading, isAuthenticated } = useAuth();
  if (loading) return <FullLoader />;
  if (!isAuthenticated) return <Navigate to="/login" replace />;
  return <Navigate to={user.role === 'HR_ADMIN' ? '/admin' : '/employee'} replace />;
}

export default function App() {
  return (
    <ToastProvider>
      <AuthProvider>
        <BrowserRouter>
          <Routes>
            <Route path="/" element={<HomeRedirect />} />
            <Route path="/login" element={<LoginPage />} />

            <Route element={<RequireRole role="HR_ADMIN" />}>
              <Route path="/admin" element={<AppLayout variant="admin" />}>
                <Route index element={<AdminDashboardPage />} />
                <Route path="employees" element={<EmployeesPage />} />
                <Route path="departments" element={<DepartmentsPage />} />
                <Route path="attendance" element={<AttendancePage />} />
                <Route path="leaves" element={<LeavesAdminPage />} />
                <Route path="audit-logs" element={<AuditLogsPage />} />
                <Route path="machine-logs" element={<MachineLogsPage />} />
              </Route>
            </Route>

            <Route element={<RequireRole role="EMPLOYEE" />}>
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
