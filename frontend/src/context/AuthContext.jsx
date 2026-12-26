import React, { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { authApi } from '../api/services';
import { getToken, setToken, setUnauthorizedHandler } from '../api/client';
import { unregisterPushToken } from '../native/pushNotifications';

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);

  const logout = useCallback(async () => {
    try {
      if (getToken()) {
        await unregisterPushToken();
        await authApi.logout();
      }
    } catch {
      // Clear local session regardless of network failure
    } finally {
      setToken(null);
      setUser(null);
    }
  }, []);

  useEffect(() => {
    setUnauthorizedHandler(logout);
    const existing = getToken();
    if (!existing) {
      setLoading(false);
      return;
    }
    authApi
      .me()
      .then((me) => setUser(me))
      .catch(() => logout())
      .finally(() => setLoading(false));
  }, [logout]);

  const login = useCallback(async (identifier, password) => {
    const data = await authApi.login(identifier, password);
    setToken(data.accessToken);
    setUser(data.user);
    return data.user;
  }, []);

  return (
    <AuthContext.Provider
      value={{
        user,
        loading,
        isAuthenticated: Boolean(user),
        isHrAdmin: user?.role === 'HR_ADMIN',
        isManager: user?.role === 'HR_ADMIN' || user?.role === 'MANAGER',
        isDeptHead: user?.role === 'DEPARTMENT_HEAD',
        isAdmin: user?.role === 'HR_ADMIN' || user?.role === 'MANAGER' || user?.role === 'DEPARTMENT_HEAD',
        login,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  return useContext(AuthContext);
}
