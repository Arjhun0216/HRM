import React, { useEffect, useState } from 'react';
import { employeeApi } from '../../api/services';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { PageLoader, StatusBadge } from '../../components/Ui';

export function EmployeeProfilePage() {
  const [profile, setProfile] = useState(null);
  const [loading, setLoading] = useState(true);
  const { showToast } = useToast();

  useEffect(() => {
    employeeApi.myProfile()
      .then(setProfile)
      .catch((err) => showToast(getErrorMessage(err), 'error'))
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <PageLoader />;
  if (!profile) return <div className="card p-6 text-sm text-slate-500">No employee profile linked to your login.</div>;

  const Field = ({ label, value }) => (
    <div>
      <p className="text-xs font-medium uppercase tracking-wider text-slate-400">{label}</p>
      <p className="mt-1 text-sm font-medium text-slate-900">{value || '—'}</p>
    </div>
  );

  return (
    <div className="space-y-6 max-w-4xl">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-semibold text-slate-900">My Profile</h1>
          <p className="text-sm text-slate-500">Contact HR Administration to request changes to your official record.</p>
        </div>
        <StatusBadge value={profile.employmentStatus} />
      </div>

      <div className="card p-6 grid sm:grid-cols-2 lg:grid-cols-3 gap-6">
        <Field label="Employee ID" value={profile.employeeId} />
        <Field label="Full Name" value={profile.fullName} />
        <Field label="Email" value={profile.email} />
        <Field label="Phone" value={profile.phone} />
        <Field label="Designation" value={profile.designation} />
        <Field label="Joining Date" value={profile.joiningDate} />
        <Field label="Employment Type" value={profile.employmentType} />
        <Field label="Reporting Manager" value={profile.reportingManagerId} />
      </div>

      <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-6">
        <div className="card p-6 space-y-3">
          <h2 className="text-sm font-semibold text-cryo-950">Emergency Contact</h2>
          <Field label="Name" value={profile.emergencyContact?.name} />
          <Field label="Relationship" value={profile.emergencyContact?.relationship} />
          <Field label="Phone" value={profile.emergencyContact?.phone} />
        </div>
        <div className="card p-6 space-y-3">
          <h2 className="text-sm font-semibold text-cryo-950">Address</h2>
          <Field label="Street" value={profile.address?.street} />
          <Field label="City / State" value={[profile.address?.city, profile.address?.state].filter(Boolean).join(', ')} />
          <Field label="Postal Code / Country" value={[profile.address?.postalCode, profile.address?.country].filter(Boolean).join(', ')} />
        </div>
        <div className="card p-6 space-y-3">
          <h2 className="text-sm font-semibold text-cryo-950">Bank Details</h2>
          <Field label="Account Number" value={profile.bankDetails?.accountNumber} />
          <Field label="Bank Name" value={profile.bankDetails?.bankName} />
          <Field label="Branch Name" value={profile.bankDetails?.branchName} />
          <Field label="IFSC Code" value={profile.bankDetails?.ifscCode} />
        </div>
      </div>
    </div>
  );
}
