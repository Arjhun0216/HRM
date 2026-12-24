import React from 'react';
import { BrowserRouter, Routes, Route, Navigate, Outlet } from 'react-router-dom';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ToastProvider } from './context/ToastContext';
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
  return role === 'HR_ADMIN' || role === 'DEPARTMENT_HEAD';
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

export default function App() {
  return (
    <ToastProvider>
      <AuthProvider>
        <BrowserRouter>
          <Routes>
            <Route path="/" element={<HomeRedirect />} />
            <Route path="/login" element={<LoginPage />} />

            {/* Manager (HR_ADMIN) & Department Head portal */}
            <Route element={<RequireRoles roles={['HR_ADMIN', 'DEPARTMENT_HEAD']} />}>
              <Route path="/admin" element={<AppLayout variant="admin" />}>
                <Route index element={<AdminDashboardPage />} />
                <Route path="employees" element={<EmployeesPage />} />
                <Route path="employees/:employeeId" element={<EmployeeDetailPage />} />
                <Route path="departments" element={<DepartmentsPage />} />
                <Route path="departments/:id" element={<DepartmentDetailPage />} />
                <Route path="attendance" element={<AttendancePage />} />
                <Route path="leaves" element={<LeavesAdminPage />} />
                {/* Team Leader self-service leave application (Admin approval only) */}
                <Route element={<RequireRoles roles={['DEPARTMENT_HEAD']} />}>
                  <Route path="my-leaves" element={<EmployeeLeavesPage />} />
                </Route>
                {/* Manager-only system pages */}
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
