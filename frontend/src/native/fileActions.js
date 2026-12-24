/**
 * Cross-platform CSV download & PDF/Print helpers.
 * - On web browsers: uses standard Blob download & window.print().
 * - Inside Capacitor Android APK: uses MainActivity's CryoNative bridge
 *   so CSV saves directly to the phone's Downloads folder and PDF opens
 *   Android's native Save-as-PDF / Print dialog.
 */
export function downloadCsvFile(filename, rows) {
  const csv = rows
    .map((row) => row.map((v) => `"${String(v ?? '').replace(/"/g, '""')}"`).join(','))
    .join('\n');

  if (typeof window !== 'undefined' && window.CryoNative?.saveCsv) {
    const result = window.CryoNative.saveCsv(filename, csv);
    return result === 'OK';
  }

  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
  return true;
}

export function printReportPage(jobName = 'CryoHRM_Attendance_Report') {
  if (typeof window !== 'undefined' && window.CryoNative?.printPage) {
    window.CryoNative.printPage(jobName);
    return;
  }
  window.print();
}
