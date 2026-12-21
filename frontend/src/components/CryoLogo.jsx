import React from 'react';

/**
 * Official CryoScientific Systems Pvt. Ltd. logo banner.
 */
export function CryoLogo({ compact = false, light = false }) {
  if (compact) {
    return (
      <div className={`inline-flex items-center rounded-lg px-2 py-1 ${light ? 'bg-white' : ''}`}>
        <img src="/cryo-logo.png" alt="CryoScientific Systems Pvt. Ltd." className="h-8 w-auto object-contain" />
      </div>
    );
  }

  return (
    <div className={`inline-flex items-center rounded-xl px-2.5 py-1.5 ${light ? 'bg-white shadow-sm' : ''}`}>
      <img
        src="/cryo-logo.png"
        alt="CryoScientific Systems Pvt. Ltd."
        className="h-9 w-auto object-contain"
      />
    </div>
  );
}
