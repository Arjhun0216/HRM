import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Loader2, Eye, EyeOff, Snowflake } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { getErrorMessage } from '../api/client';
import { CryoLogo } from '../components/CryoLogo';

export function LoginPage() {
  const [identifier, setIdentifier] = useState('');
  const [password, setPassword] = useState('');
  const [showPw, setShowPw] = useState(false);
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const { login } = useAuth();
  const { showToast } = useToast();
  const navigate = useNavigate();

  async function handleSubmit(e) {
    e.preventDefault();
    setError('');
    setSubmitting(true);
    try {
      const user = await login(identifier.trim(), password);
      showToast(`Signed in as ${user.username}.`, 'success');
      const target = (user.role === 'HR_ADMIN' || user.role === 'MANAGER' || user.role === 'DEPARTMENT_HEAD') ? '/admin' : '/employee';
      navigate(target, { replace: true });
    } catch (err) {
      setError(getErrorMessage(err, 'Invalid username/email or password.'));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="min-h-screen flex flex-col relative overflow-hidden">
      {/* Ambient sky-blue ice glow */}
      <div className="pointer-events-none fixed inset-0 overflow-hidden">
        <div className="absolute -top-24 -left-24 h-96 w-96 rounded-full bg-sky-300/30 blur-3xl" />
        <div className="absolute top-1/3 -right-24 h-80 w-80 rounded-full bg-cyan-300/25 blur-3xl" />
        <div className="absolute -bottom-24 left-1/3 h-80 w-80 rounded-full bg-sky-200/40 blur-3xl" />
      </div>

      <header className="relative z-10 border-b border-sky-200/70 bg-white/80 backdrop-blur-md px-4 sm:px-6 py-3 sm:py-4">
        <div className="max-w-6xl mx-auto flex items-center justify-between gap-2">
          <CryoLogo />
          <span className="hidden sm:inline-flex items-center gap-1.5 rounded-full border border-sky-200 bg-sky-50/90 px-3 py-1 text-xs font-semibold text-cryo-800">
            <Snowflake className="h-3.5 w-3.5 text-sky-500" />
            Internal HR & Attendance Portal
          </span>
        </div>
      </header>

      <main className="relative z-10 flex-1 flex items-center justify-center p-4 sm:p-6">
        <div className="w-full max-w-md card p-6 sm:p-8 border-t-4 border-t-sky-500 shadow-frost">
          <div className="mb-6 text-center">
            <div className="mx-auto mb-3 flex h-12 w-12 items-center justify-center rounded-2xl bg-gradient-to-br from-sky-400 to-cryo-600 text-white shadow-frost-sm">
              <Snowflake className="h-6 w-6" />
            </div>
            <h1 className="text-xl font-bold text-cryo-950">Sign in to CryoHRM</h1>
            <p className="mt-1 text-sm text-slate-500">
              CryoScientific Systems Pvt. Ltd.
            </p>
          </div>

          {error && (
            <div className="mb-4 rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-2.5 text-sm text-rose-700">
              {error}
            </div>
          )}

          <form onSubmit={handleSubmit} className="space-y-4">
            <div>
              <label htmlFor="identifier" className="block text-sm font-medium text-cryo-900 mb-1">
                Username or Email
              </label>
              <input
                id="identifier"
                type="text"
                required
                autoComplete="username"
                className="input"
                placeholder="Enter username or email"
                value={identifier}
                onChange={(e) => setIdentifier(e.target.value)}
              />
            </div>

            <div>
              <label htmlFor="password" className="block text-sm font-medium text-cryo-900 mb-1">
                Password
              </label>
              <div className="relative">
                <input
                  id="password"
                  type={showPw ? 'text' : 'password'}
                  required
                  autoComplete="current-password"
                  className="input pr-10"
                  placeholder="Enter password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                />
                <button
                  type="button"
                  onClick={() => setShowPw((v) => !v)}
                  className="absolute inset-y-0 right-0 px-3 text-slate-400 hover:text-sky-600"
                  aria-label="Toggle password visibility"
                >
                  {showPw ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
            </div>

            <button type="submit" disabled={submitting} className="btn-primary w-full py-2.5">
              {submitting && <Loader2 className="h-4 w-4 animate-spin" />}
              {submitting ? 'Signing in...' : 'Sign in'}
            </button>
          </form>

          <p className="mt-6 pt-4 border-t border-sky-100 text-center text-xs text-slate-500">
            Manager · Department Head · Employee Access
          </p>
        </div>
      </main>

      <footer className="relative z-10 py-4 text-center text-xs text-cryo-800/60">
        © {new Date().getFullYear()} CryoScientific Systems Pvt. Ltd.
      </footer>
    </div>
  );
}
