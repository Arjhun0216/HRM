import { api } from './client';

export const authApi = {
  login: (identifier, password) => api.post('/auth/login', { identifier, password }).then((r) => r.data),
  logout: () => api.post('/auth/logout').then((r) => r.data),
  me: () => api.get('/auth/me').then((r) => r.data),
  changePassword: (currentPassword, newPassword) =>
    api.post('/auth/change-password', { currentPassword, newPassword }).then((r) => r.data),
  listUsers: () => api.get('/auth/users').then((r) => r.data),
  createUser: (payload) => api.post('/auth/users', payload).then((r) => r.data),
  health: () => api.get('/health').then((r) => r.data),
};

export const dashboardApi = {
  hr: (params) => api.get('/dashboard/hr', { params }).then((r) => r.data),
  me: () => api.get('/dashboard/me').then((r) => r.data),
};

export const departmentApi = {
  list: () => api.get('/departments').then((r) => r.data),
  create: (payload) => api.post('/departments', payload).then((r) => r.data),
  update: (id, payload) => api.put(`/departments/${id}`, payload).then((r) => r.data),
  remove: (id) => api.delete(`/departments/${id}`),
};

export const employeeApi = {
  list: (departmentId) => api.get('/employees', { params: departmentId ? { departmentId } : {} }).then((r) => r.data),
  create: (payload) => api.post('/employees', payload).then((r) => r.data),
  update: (id, payload) => api.put(`/employees/${id}`, payload).then((r) => r.data),
  assignDepartment: (id, departmentId) => api.patch(`/employees/${id}/department`, { departmentId }).then((r) => r.data),
  remove: (id) => api.delete(`/employees/${id}`),
  myProfile: () => api.get('/me/profile').then((r) => r.data),
};

export const biometricApi = {
  listDevices: () => api.get('/biometric/devices').then((r) => r.data),
  registerDevice: (payload) => api.post('/biometric/devices', payload).then((r) => r.data),
  setDeviceStatus: (id, active) => api.put(`/biometric/devices/${id}/status`, { active }).then((r) => r.data),
  listDeviceUsers: (status) => api.get('/biometric/device-users', { params: status ? { status } : {} }).then((r) => r.data),
  syncDeviceUsers: (serialNumber) =>
    api.post('/biometric/sync-users', null, { params: serialNumber ? { serialNumber } : {} }).then((r) => r.data),
  triggerHandshake: (serialNumber) =>
    api.post('/biometric/handshake', null, { params: serialNumber ? { serialNumber } : {} }).then((r) => r.data),
  mapDeviceUser: (id, internalEmployeeId) =>
    api.post(`/biometric/device-users/${id}/map`, { internalEmployeeId }).then((r) => r.data),
  unlinkDeviceUser: (id) =>
    api.post(`/biometric/device-users/${id}/unlink`).then((r) => r.data),
  deleteDeviceUser: (id) =>
    api.delete(`/biometric/device-users/${id}`),
  resetTestData: (confirm) =>
    api.post('/biometric/reset-test-data', { confirm }).then((r) => r.data),
  listRawLogs: () => api.get('/biometric/attendance-logs').then((r) => r.data),
  listMachineLogs: (params) => api.get('/biometric/machine-logs', { params }).then((r) => r.data),
};

export const attendanceApi = {
  daily: (date) => api.get('/attendance/daily', { params: date ? { date } : {} }).then((r) => r.data),
  process: (date) => api.post('/attendance/process', null, { params: date ? { date } : {} }).then((r) => r.data),
  override: (id, payload) => api.post(`/attendance/daily/${id}/override`, payload).then((r) => r.data),
  myDaily: (date) => api.get('/me/attendance/daily', { params: date ? { date } : {} }).then((r) => r.data),
  myMonthly: (year, month) => api.get('/me/attendance/monthly', { params: { year, month } }).then((r) => r.data),
};

export const shiftApi = {
  list: () => api.get('/shifts').then((r) => r.data),
  create: (payload) => api.post('/shifts', payload).then((r) => r.data),
  update: (id, payload) => api.put(`/shifts/${id}`, payload).then((r) => r.data),
  remove: (id) => api.delete(`/shifts/${id}`),
  assign: (id, employeeIds) => api.post(`/shifts/${id}/assign`, { employeeIds }).then((r) => r.data),
};

export const leaveApi = {
  myList: () => api.get('/me/leaves').then((r) => r.data),
  mySummary: (date) => api.get('/me/leave-summary', { params: date ? { date } : {} }).then((r) => r.data),
  myBalances: (year) => api.get('/me/leave-balances', { params: year ? { year } : {} }).then((r) => r.data),
  apply: (payload) => api.post('/me/leaves', payload).then((r) => r.data),
  listAll: (status) => api.get('/leaves', { params: status ? { status } : {} }).then((r) => r.data),
  employeeSummary: (employeeId, date, excludeRequestId) =>
    api.get(`/leaves/employee-summary/${encodeURIComponent(employeeId)}`, {
      params: {
        ...(date ? { date } : {}),
        ...(excludeRequestId ? { excludeRequestId } : {}),
      },
    }).then((r) => r.data),
  approve: (id, reviewNote) => api.post(`/leaves/${id}/approve`, { reviewNote }).then((r) => r.data),
  reject: (id, reviewNote) => api.post(`/leaves/${id}/reject`, { reviewNote }).then((r) => r.data),
  updateEmployeeQuota: (employeeId, payload) =>
    api.put(`/leaves/employee-quota/${encodeURIComponent(employeeId)}`, payload).then((r) => r.data),
  allocateBalance: (payload) => api.post('/leaves/balances', payload).then((r) => r.data),
};

export const auditApi = {
  list: () => api.get('/audit-logs').then((r) => r.data),
};

export const reportApi = {
  department: (departmentId, params) =>
    api.get(`/reports/department/${departmentId}`, { params }).then((r) => r.data),
  employee: (employeeId, params) =>
    api.get(`/reports/employee/${encodeURIComponent(employeeId)}`, { params }).then((r) => r.data),
  monthlyMatrix: (params) =>
    api.get('/reports/monthly-matrix', { params }).then((r) => r.data),
};

export const notificationApi = {
  registerToken: (token, platform = 'android') =>
    api.post('/me/push-token', { token, platform }).then((r) => r.data),
  unregisterToken: (token) =>
    api.delete('/me/push-token', { data: token ? { token } : undefined }),
  status: () => api.get('/notifications/status').then((r) => r.data),
  sendTest: (payload) => api.post('/notifications/test', payload).then((r) => r.data),
};
