import React, { useEffect, useState } from 'react';
import { ShieldCheck } from 'lucide-react';
import { auditApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { PageLoader, EmptyState, Badge, formatDateTime } from '../../components/Ui';

export function AuditLogsPage() {
  const [logs, setLogs] = useState([]);
  const [loading, setLoading] = useState(true);
  const { showToast } = useToast();

  useEffect(() => {
    auditApi.list()
      .then(setLogs)
      .catch((err) => showToast(getErrorMessage(err), 'error'))
      .finally(() => setLoading(false));
  }, []);

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold text-slate-900">Security Audit Logs</h1>
        <p className="text-sm text-slate-500">Immutable record of administrative actions, overrides, and approvals.</p>
      </div>
      <div className="card overflow-hidden">
        {loading ? <PageLoader /> : logs.length === 0 ? (
          <EmptyState icon={ShieldCheck} title="No audit events yet" />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-xs">
              <thead className="bg-slate-50 border-b border-slate-200 text-left uppercase text-slate-500">
                <tr>
                  <th className="px-4 py-3">Time</th>
                  <th className="px-4 py-3">Action</th>
                  <th className="px-4 py-3">Actor</th>
                  <th className="px-4 py-3">Target</th>
                  <th className="px-4 py-3">Details</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {logs.map((l) => (
                  <tr key={l.id}>
                    <td className="px-4 py-2.5 whitespace-nowrap text-slate-500">{formatDateTime(l.createdAt)}</td>
                    <td className="px-4 py-2.5"><Badge tone="blue">{l.action}</Badge></td>
                    <td className="px-4 py-2.5">{l.actorEmail} <span className="text-slate-400">({l.actorRole})</span></td>
                    <td className="px-4 py-2.5 font-mono">{l.targetCollection}/{l.targetId}</td>
                    <td className="px-4 py-2.5 font-mono text-slate-500 max-w-sm truncate">{JSON.stringify(l.details)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
