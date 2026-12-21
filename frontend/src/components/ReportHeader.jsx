import React from 'react';

export const COMPANY_NAME = 'CryoScientific Systems Pvt. Ltd.';
export const COMPANY_ADDRESS = '2/628, Rapid Nagar, Kunrathur High Road, Gerugambakkam, Chennai – 602 128, Tamil Nadu, India';

/**
 * Formal printable company letterhead using the official CryoScientific logo.
 */
export function ReportHeader({ periodLabel, subjectLabel, subjectValue, metaLine }) {
  return (
    <div className="border-b-2 border-cryo-700 pb-4 mb-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="space-y-1.5">
          <img
            src="/cryo-logo.png"
            alt={COMPANY_NAME}
            className="h-14 w-auto object-contain"
          />
          <p className="text-xs text-slate-600 leading-relaxed">{COMPANY_ADDRESS}</p>
        </div>
        <div className="sm:text-right">
          <p className="text-[11px] font-semibold uppercase tracking-wider text-sky-700">Official Attendance Report</p>
          <p className="text-xs text-slate-500 mt-0.5">Generated: {new Date().toLocaleDateString('en-GB')}</p>
        </div>
      </div>

      <div className="mt-4 rounded-xl bg-sky-50/80 border border-sky-200 px-4 py-3">
        <p className="text-sm font-bold text-cryo-950">
          Attendance Sheet for Time Period: <span className="text-sky-700">{periodLabel}</span>
        </p>
        <p className="text-xs text-slate-600 mt-0.5">
          {subjectLabel}: <strong className="text-cryo-950">{subjectValue}</strong>
          {metaLine ? <span className="ml-2 text-slate-500">· {metaLine}</span> : null}
        </p>
      </div>
    </div>
  );
}
