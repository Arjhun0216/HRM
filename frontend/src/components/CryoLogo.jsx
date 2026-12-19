import React from 'react';

/**
 * Clean corporate geometric logo for CryoScientific Systems Pvt. Ltd.
 */
export function CryoLogo({ compact = false, light = false }) {
  return (
    <div className="inline-flex items-center gap-2.5 select-none">
      <svg
        width={compact ? 30 : 36}
        height={compact ? 30 : 36}
        viewBox="0 0 40 40"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        aria-label="CryoScientific Systems logo"
        className="shrink-0"
      >
        <rect width="40" height="40" rx="8" fill={light ? '#e0f2fe' : '#0284c7'} />
        <polygon
          points="20,6 32,13 32,27 20,34 8,27 8,13"
          stroke={light ? '#0284c7' : '#ffffff'}
          strokeWidth="2.2"
          fill="none"
        />
        <line x1="20" y1="10" x2="20" y2="30" stroke={light ? '#0284c7' : '#bae6fd'} strokeWidth="1.8" />
        <line x1="11.5" y1="15" x2="28.5" y2="25" stroke={light ? '#0284c7' : '#bae6fd'} strokeWidth="1.8" />
        <line x1="28.5" y1="15" x2="11.5" y2="25" stroke={light ? '#0284c7' : '#bae6fd'} strokeWidth="1.8" />
        <circle cx="20" cy="20" r="3.4" fill={light ? '#0284c7' : '#ffffff'} />
      </svg>

      {!compact && (
        <div className="leading-tight">
          <p className={`text-sm font-bold tracking-tight ${light ? 'text-white' : 'text-cryo-900'}`}>
            CryoScientific
          </p>
          <p className={`text-[11px] font-medium ${light ? 'text-cryo-100' : 'text-slate-500'}`}>
            CryoHRM Portal
          </p>
        </div>
      )}
    </div>
  );
}
