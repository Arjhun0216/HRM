import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { RefreshCw, Clock, Edit3, Coffee, Download, Printer, CalendarDays, X } from 'lucide-react';
import { attendanceApi, employeeApi, reportApi } from '../../api/services';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { getErrorMessage } from '../../api/client';
import { Modal, PageLoader, EmptyState, StatusBadge, Badge, formatMinutes, formatLate, formatTime } from '../../components/Ui';
import { ReportHeader, COMPANY_NAME, COMPANY_ADDRESS } from '../../components/ReportHeader';

function getMondayOfCurrentWeek() {
  const now = new Date();
  const day = now.getDay(); // 0=Sun, 1=Mon, ...
  const diff = day === 0 ? -6 : 1 - day;
  const monday = new Date(now);
  monday.setDate(now.getDate() + diff);
  const y = monday.getFullYear();
  const m = String(monday.getMonth() + 1).padStart(2, '0');
  const d = String(monday.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

function getCurrentMonthStr() {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
}

function computeLiveNetMinutes(record, nowMs, isToday) {
  if (!record) return 0;
  if (record.totalWorkMinutes > 0 && record.lastCheckOut) return record.totalWorkMinutes;
  if (isToday && record.firstCheckIn && !record.lastCheckOut) {
    const startMs = new Date(record.firstCheckIn).getTime();
    const diffMins = Math.floor((nowMs - startMs) / 60000);
    return Math.max(0, diffMins - (record.totalBreakMinutes || 0));
  }
  return record.totalWorkMinutes || 0;
}

const CELL_STYLE = {
  P: 'bg-emerald-50 text-emerald-800 font-bold',
  HD: 'bg-amber-50 text-amber-800 font-bold',
  OD: 'bg-cyan-50 text-cyan-800 font-bold',
  L: 'bg-indigo-50 text-indigo-800 font-bold',
  A: 'bg-rose-50 text-rose-700 font-bold',
  SUN: 'bg-slate-100 text-slate-400 text-[9px]',
  XMAS: 'bg-red-50 text-red-700 font-bold text-[9px]',
  '—': 'text-slate-300',
  '': 'text-slate-200',
};

function downloadCsv(filename, rows) {
  const csv = rows.map((row) => row.map((v) => `"${String(v ?? '').replace(/"/g, '""')}"`).join(',')).join('\n');
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

export function AttendancePage() {
  const { isManager } = useAuth();
  const todayStr = new Date().toISOString().slice(0, 10);
  // Default attendance sheet start date = this week's Monday
  const [date, setDate] = useState(getMondayOfCurrentWeek());
  const [month, setMonth] = useState(getCurrentMonthStr());
  const [rows, setRows] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [loading, setLoading] = useState(true);
  const [processing, setProcessing] = useState(false);
  const [nowMs, setNowMs] = useState(Date.now());
  const [overrideTarget, setOverrideTarget] = useState(null);
  const [overrideForm, setOverrideForm] = useState({ status: 'PRESENT', note: '' });
  const [monthlyOpen, setMonthlyOpen] = useState(false);
  const [monthlyData, setMonthlyData] = useState(null);
  const [loadingMonthly, setLoadingMonthly] = useState(false);
  const [dayPrintOpen, setDayPrintOpen] = useState(false);
  const { showToast } = useToast();

  async function load() {
    setLoading(true);
    try {
      const [att, emps] = await Promise.all([attendanceApi.daily(date), employeeApi.list()]);
      setRows(att);
      setEmployees(emps);
      setNowMs(Date.now());
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, [date]);

  useEffect(() => {
    const timer = window.setInterval(() => setNowMs(Date.now()), 30000);
    return () => window.clearInterval(timer);
  }, []);

  const empNameMap = Object.fromEntries(employees.map((e) => [e.employeeId, e.fullName]));
  const isToday = date === todayStr;

  async function handleProcess() {
    setProcessing(true);
    try {
      const updated = await attendanceApi.process(date);
      setRows(updated);
      setNowMs(Date.now());
      showToast(`Processed attendance for ${updated.length} active employee(s).`, 'success');
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    } finally {
      setProcessing(false);
    }
  }

  async function openMonthlyRegister(targetMonth = month) {
    setMonthlyOpen(true);
    setLoadingMonthly(true);
    try {
      const [y, m] = targetMonth.split('-').map(Number);
      setMonthlyData(await reportApi.monthlyMatrix({ year: y, month: m }));
    } catch (err) {
      showToast(getErrorMessage(err, 'Failed to load monthly attendance register.'), 'error');
    } finally {
      setLoadingMonthly(false);
    }
  }

  function handleDownloadMonthlyCsv() {
    if (!monthlyData) return;
    const header = [
      'S.No',
      'Employee ID',
      'Employee Name',
      'Department',
      ...(monthlyData.days || []).map((d) => (d.isChristmas ? `${d.day} (Christmas)` : d.isSunday ? `${d.day} (Sun)` : String(d.day))),
      'Present (incl. OD)',
      'Half Day',
      'OD',
      'Leave',
      'Absent',
    ];
    const body = (monthlyData.employees || []).map((emp) => [
      emp.sNo,
      emp.employeeId,
      emp.fullName,
      emp.departmentName,
      ...(emp.cells || []).map((c) => (c === 'XMAS' ? 'Christmas' : c === 'SUN' ? 'Sunday' : c)),
      emp.presentCount,
      emp.halfDayCount,
      emp.odCount,
      emp.leaveCount,
      emp.absentCount,
    ]);
    downloadCsv(`Monthly_Attendance_${monthlyData.year}_${String(monthlyData.month).padStart(2, '0')}.csv`, [
      [COMPANY_NAME],
      [COMPANY_ADDRESS],
      [`Monthly Attendance Register: ${monthlyData.monthLabel} (${monthlyData.periodLabel})`],
      [],
      header,
      ...body,
    ]);
  }

  function handleDownloadDayCsv() {
    const header = ['S.No', 'Employee ID', 'Employee Name', 'First Login', 'Last Logout', 'Net Hours', 'Late (from 9:30 AM)', 'Status'];
    const body = rows.map((r, idx) => [
      idx + 1,
      r.internalEmployeeId,
      empNameMap[r.internalEmployeeId] || r.internalEmployeeId,
      formatTime(r.firstCheckIn),
      isToday && r.firstCheckIn && !r.lastCheckOut ? 'Active' : formatTime(r.lastCheckOut),
      formatMinutes(computeLiveNetMinutes(r, nowMs, isToday)),
      formatLate(r.lateMinutes),
      r.status,
    ]);
    downloadCsv(`Day_Attendance_${date}.csv`, [
      [COMPANY_NAME],
      [COMPANY_ADDRESS],
      [`Daily Attendance Sheet: ${date}`],
      [],
      header,
      ...body,
    ]);
  }

  async function handleOverride(e) {
    e.preventDefault();
    try {
      await attendanceApi.override(overrideTarget.id, {
        status: overrideForm.status,
        firstCheckIn: overrideTarget.firstCheckIn,
        lastCheckOut: overrideTarget.lastCheckOut,
        note: overrideForm.note,
      });
      showToast('Attendance override saved & audited.', 'success');
      setOverrideTarget(null);
      load();
    } catch (err) {
      showToast(getErrorMessage(err), 'error');
    }
  }

  const formattedDayPeriod = date.split('-').reverse().join('.');

  return (
    <div className="space-y-6">
      <div className="no-print flex flex-col lg:flex-row lg:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-cryo-950">Daily Attendance</h1>
          <p className="text-sm text-slate-500">Shift: 9:30 AM – 6:00 PM · Late after 9:31 AM = Half Day · OD counts as Present.</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input w-auto" />
          <button type="button" onClick={() => setDayPrintOpen(true)} className="btn-secondary">
            <Download className="h-4 w-4 text-sky-600" /> Day Attendance
          </button>
          <button type="button" onClick={() => openMonthlyRegister(month)} className="btn-secondary">
            <Download className="h-4 w-4 text-emerald-600" /> Monthly Attendance
          </button>
          {isManager && (
            <button type="button" onClick={handleProcess} disabled={processing} className="btn-primary">
              <RefreshCw className={`h-4 w-4 ${processing ? 'animate-spin' : ''}`} />
              {processing ? 'Processing...' : 'Process Date'}
            </button>
          )}
        </div>
      </div>

      {/* Main Daily Table */}
      <div className={`card overflow-hidden ${(monthlyOpen || dayPrintOpen) ? 'no-print' : ''}`}>
        {loading ? <PageLoader /> : rows.length === 0 ? (
          <EmptyState icon={Clock} title="No attendance summaries for this date" subtitle={isManager ? "Click 'Process Date' to calculate summaries from raw ADMS logs." : 'Attendance has not been processed for this date yet.'} />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="table-head">
                <tr>
                  <th className="px-5 py-3.5">Employee ID</th>
                  <th className="px-5 py-3.5">Employee Name</th>
                  <th className="px-5 py-3.5">First Login</th>
                  <th className="px-5 py-3.5">Last Logout</th>
                  <th className="px-5 py-3.5">Break Intervals</th>
                  <th className="px-5 py-3.5">Live Net Hours</th>
                  <th className="px-5 py-3.5">Late (from 9:30 AM)</th>
                  <th className="px-5 py-3.5">Punches</th>
                  <th className="px-5 py-3.5">Status</th>
                  {isManager && <th className="px-5 py-3.5 text-right no-print">Override</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-sky-100/80">
                {rows.map((r) => {
                  const netMins = computeLiveNetMinutes(r, nowMs, isToday);
                  const liveActive = isToday && r.firstCheckIn && !r.lastCheckOut;
                  const hasOpenBreak = isToday && r.breaks?.some((b) => !b.end);
                  const detailUrl = `/admin/employees/${encodeURIComponent(r.internalEmployeeId)}`;
                  return (
                    <tr key={r.id} className="hover:bg-sky-50/40">
                      <td className="px-5 py-3 font-mono font-semibold text-cryo-700 whitespace-nowrap">
                        <Link to={detailUrl} className="hover:underline">{r.internalEmployeeId}</Link>
                      </td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        <Link to={detailUrl} className="font-semibold text-cryo-950 hover:text-sky-700 hover:underline">
                          {empNameMap[r.internalEmployeeId] || r.internalEmployeeId}
                        </Link>
                      </td>
                      <td className="px-5 py-3 text-emerald-700 font-medium whitespace-nowrap">{formatTime(r.firstCheckIn)}</td>
                      <td className="px-5 py-3 text-cryo-700 font-medium whitespace-nowrap">
                        {liveActive ? (
                          <span className="text-sky-600 font-semibold">Active</span>
                        ) : hasOpenBreak ? (
                          <span className="inline-flex items-center gap-1.5">
                            {formatTime(r.lastCheckOut)}
                            <span className="rounded-full bg-amber-100 border border-amber-200 px-1.5 py-0.5 text-[10px] font-semibold text-amber-800">
                              On Break
                            </span>
                          </span>
                        ) : (
                          formatTime(r.lastCheckOut)
                        )}
                      </td>
                      <td className="px-5 py-3 text-xs">
                        {r.breaks && r.breaks.length > 0 ? (
                          <div className="space-y-1">
                            {r.breaks.map((b, idx) => {
                              const isOpen = !b.end;
                              const breakMins = isOpen && isToday && b.start
                                ? Math.max(0, Math.floor((nowMs - new Date(b.start).getTime()) / 60000))
                                : b.durationMinutes;
                              return (
                                <span
                                  key={idx}
                                  className={`inline-flex items-center gap-1 mr-1 rounded-lg border px-2 py-0.5 whitespace-nowrap ${
                                    isOpen && isToday
                                      ? 'bg-amber-50 border-amber-300 text-amber-900'
                                      : 'bg-sky-50 border-sky-200 text-cryo-800'
                                  }`}
                                >
                                  <Coffee className={`h-3 w-3 ${isOpen && isToday ? 'text-amber-500' : 'text-sky-500'}`} />
                                  {formatTime(b.start)}–{isOpen ? 'open' : formatTime(b.end)} ({breakMins}m)
                                  {isOpen && isToday && <span className="h-1.5 w-1.5 rounded-full bg-amber-500 animate-pulse" />}
                                </span>
                              );
                            })}
                          </div>
                        ) : r.totalBreakMinutes > 0 ? (
                          <span className="text-slate-600">{r.totalBreakMinutes}m (shift)</span>
                        ) : (
                          <span className="text-slate-400">—</span>
                        )}
                      </td>
                      <td className="px-5 py-3 font-semibold text-cryo-950 whitespace-nowrap">
                        {formatMinutes(netMins)}
                        {liveActive && <span className="ml-1.5 inline-block h-2 w-2 rounded-full bg-emerald-500 animate-pulse" title="Live active session" />}
                        {hasOpenBreak && <span className="ml-1.5 text-[10px] font-medium text-amber-700">(paused)</span>}
                      </td>
                      <td className="px-5 py-3 text-amber-700 font-medium whitespace-nowrap">{formatLate(r.lateMinutes)}</td>
                      <td className="px-5 py-3">{r.punchCount}</td>
                      <td className="px-5 py-3 whitespace-nowrap">
                        <StatusBadge value={r.status} />
                        {r.manualOverride && <span className="ml-1.5 text-[10px] font-semibold text-slate-500">(edited)</span>}
                      </td>
                      {isManager && (
                        <td className="px-5 py-3 text-right no-print">
                          <button type="button" onClick={() => { setOverrideTarget(r); setOverrideForm({ status: r.status, note: '' }); }}
                            className="btn-secondary text-xs px-2.5 py-1.5"><Edit3 className="h-3.5 w-3.5" /> Fix</button>
                        </td>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* School-Register Monthly Attendance Sheet Panel (View + PDF + CSV) */}
      {monthlyOpen && (
        <div className="fixed inset-0 z-50 flex items-start justify-center bg-cryo-950/45 p-4 backdrop-blur-sm overflow-y-auto print:static print:bg-white print:p-0 print:backdrop-blur-none">
          <div className="w-full max-w-[96vw] rounded-2xl bg-white border border-sky-200 shadow-2xl p-6 print:border-0 print:shadow-none print:p-0">
            <div className="no-print flex flex-wrap items-center justify-between gap-3 mb-4 pb-3 border-b border-sky-100">
              <div className="flex items-center gap-3">
                <CalendarDays className="h-5 w-5 text-sky-600" />
                <h2 className="text-base font-bold text-cryo-950">Monthly Attendance Register</h2>
                <input
                  type="month"
                  value={month}
                  onChange={(e) => {
                    setMonth(e.target.value);
                    openMonthlyRegister(e.target.value);
                  }}
                  className="input w-auto py-1.5 text-xs"
                />
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <button type="button" onClick={handleDownloadMonthlyCsv} className="btn-secondary text-xs">
                  <Download className="h-3.5 w-3.5" /> Download CSV
                </button>
                <button type="button" onClick={() => window.print()} className="btn-primary text-xs">
                  <Printer className="h-3.5 w-3.5" /> Download PDF
                </button>
                <button type="button" onClick={() => setMonthlyOpen(false)} className="rounded-xl p-1.5 text-slate-500 hover:bg-sky-100">
                  <X className="h-5 w-5" />
                </button>
              </div>
            </div>

            {loadingMonthly || !monthlyData ? <PageLoader /> : (
              <div className="print-area">
                <ReportHeader
                  periodLabel={monthlyData.periodLabel}
                  subjectLabel="Monthly Register"
                  subjectValue={monthlyData.monthLabel}
                  metaLine="P = Present · HD = Half Day (after 9:31 AM) · OD = On Duty (Present) · L = Leave · A = Absent · SUN = Sunday · XMAS = Christmas"
                />

                <div className="overflow-x-auto rounded-xl border border-sky-200/80">
                  <table className="min-w-full text-[11px] border-collapse">
                    <thead>
                      <tr className="bg-sky-50 border-b border-sky-200 text-cryo-950">
                        <th className="px-2 py-2 border-r border-sky-100 text-center">#</th>
                        <th className="px-2 py-2 border-r border-sky-100 text-left whitespace-nowrap">Employee ID</th>
                        <th className="px-2 py-2 border-r border-sky-200 text-left whitespace-nowrap min-w-[140px]">Employee Name</th>
                        {(monthlyData.days || []).map((d) => (
                          <th
                            key={d.day}
                            title={d.holidayLabel || d.isoDate}
                            className={`px-1 py-1.5 border-r border-sky-100 text-center min-w-[26px] ${
                              d.isChristmas ? 'bg-red-100 text-red-800' : d.isSunday ? 'bg-slate-200/80 text-slate-600' : ''
                            }`}
                          >
                            <div className="font-bold leading-none">{String(d.day).padStart(2, '0')}</div>
                            <div className="text-[8px] font-medium opacity-80 mt-0.5">
                              {d.isChristmas ? 'Xmas' : d.weekday}
                            </div>
                          </th>
                        ))}
                        <th className="px-2 py-2 border-r border-sky-100 text-center bg-emerald-50 text-emerald-800">P</th>
                        <th className="px-2 py-2 border-r border-sky-100 text-center bg-amber-50 text-amber-800">HD</th>
                        <th className="px-2 py-2 border-r border-sky-100 text-center bg-cyan-50 text-cyan-800">OD</th>
                        <th className="px-2 py-2 border-r border-sky-100 text-center bg-indigo-50 text-indigo-800">L</th>
                        <th className="px-2 py-2 text-center bg-rose-50 text-rose-800">A</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-sky-100">
                      {(monthlyData.employees || []).map((emp) => (
                        <tr key={emp.employeeId} className="hover:bg-sky-50/30">
                          <td className="px-2 py-1.5 border-r border-sky-100 text-center text-slate-500">{emp.sNo}</td>
                          <td className="px-2 py-1.5 border-r border-sky-100 font-mono font-semibold text-cryo-800 whitespace-nowrap">{emp.employeeId}</td>
                          <td className="px-2 py-1.5 border-r border-sky-200 font-semibold text-cryo-950 whitespace-nowrap">{emp.fullName}</td>
                          {(emp.cells || []).map((code, idx) => (
                            <td
                              key={idx}
                              title={code === 'XMAS' ? 'Christmas Holiday' : code === 'SUN' ? 'Sunday' : code}
                              className={`px-0.5 py-1.5 border-r border-sky-100 text-center ${CELL_STYLE[code] || ''}`}
                            >
                              {code === 'XMAS' ? 'X' : code === 'SUN' ? 'S' : code}
                            </td>
                          ))}
                          <td className="px-2 py-1.5 border-r border-sky-100 text-center font-bold text-emerald-700">{emp.presentCount}</td>
                          <td className="px-2 py-1.5 border-r border-sky-100 text-center font-bold text-amber-700">{emp.halfDayCount}</td>
                          <td className="px-2 py-1.5 border-r border-sky-100 text-center font-bold text-cyan-700">{emp.odCount}</td>
                          <td className="px-2 py-1.5 border-r border-sky-100 text-center font-bold text-indigo-700">{emp.leaveCount}</td>
                          <td className="px-2 py-1.5 text-center font-bold text-rose-700">{emp.absentCount}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>

                {/* Holiday Note */}
                <div className="mt-3 flex flex-wrap gap-2 text-[11px]">
                  {(monthlyData.days || []).some((d) => d.isChristmas) && (
                    <Badge tone="red">25 Dec — Christmas Holiday (X)</Badge>
                  )}
                  <Badge tone="slate">Sundays — Weekly Holiday (S)</Badge>
                  <Badge tone="cyan">OD — On Duty (counted as Present)</Badge>
                  <Badge tone="amber">HD — Half Day (Login after 9:31 AM)</Badge>
                </div>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Day Attendance Printable Sheet Modal */}
      {dayPrintOpen && (
        <div className="fixed inset-0 z-50 flex items-start justify-center bg-cryo-950/45 p-4 backdrop-blur-sm overflow-y-auto print:static print:bg-white print:p-0 print:backdrop-blur-none">
          <div className="w-full max-w-4xl rounded-2xl bg-white border border-sky-200 shadow-2xl p-6 print:border-0 print:shadow-none print:p-0">
            <div className="no-print flex flex-wrap items-center justify-between gap-3 mb-4 pb-3 border-b border-sky-100">
              <h2 className="text-base font-bold text-cryo-950">Day Attendance Sheet — {formattedDayPeriod}</h2>
              <div className="flex items-center gap-2">
                <button type="button" onClick={handleDownloadDayCsv} className="btn-secondary text-xs">
                  <Download className="h-3.5 w-3.5" /> Download CSV
                </button>
                <button type="button" onClick={() => window.print()} className="btn-primary text-xs">
                  <Printer className="h-3.5 w-3.5" /> Download PDF
                </button>
                <button type="button" onClick={() => setDayPrintOpen(false)} className="rounded-xl p-1.5 text-slate-500 hover:bg-sky-100">
                  <X className="h-5 w-5" />
                </button>
              </div>
            </div>

            <div className="print-area">
              <ReportHeader
                periodLabel={formattedDayPeriod}
                subjectLabel="Day Attendance"
                subjectValue={date}
                metaLine={`Total Records: ${rows.length}`}
              />
              <div className="overflow-x-auto rounded-xl border border-sky-200/80">
                <table className="min-w-full text-sm">
                  <thead className="table-head">
                    <tr>
                      <th className="px-3 py-2.5 text-center">S.No</th>
                      <th className="px-3 py-2.5">Employee ID</th>
                      <th className="px-3 py-2.5">Employee Name</th>
                      <th className="px-3 py-2.5 text-center">First Login</th>
                      <th className="px-3 py-2.5 text-center">Last Logout</th>
                      <th className="px-3 py-2.5 text-center">Net Hours</th>
                      <th className="px-3 py-2.5 text-center">Late</th>
                      <th className="px-3 py-2.5 text-center">Status</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-sky-100">
                    {rows.map((r, idx) => (
                      <tr key={r.id}>
                        <td className="px-3 py-2 text-center text-slate-600">{idx + 1}</td>
                        <td className="px-3 py-2 font-mono font-semibold text-cryo-700">{r.internalEmployeeId}</td>
                        <td className="px-3 py-2 font-semibold text-cryo-950">{empNameMap[r.internalEmployeeId] || r.internalEmployeeId}</td>
                        <td className="px-3 py-2 text-center text-emerald-700">{formatTime(r.firstCheckIn)}</td>
                        <td className="px-3 py-2 text-center text-cryo-700">{isToday && r.firstCheckIn && !r.lastCheckOut ? 'Active' : formatTime(r.lastCheckOut)}</td>
                        <td className="px-3 py-2 text-center font-semibold">{formatMinutes(computeLiveNetMinutes(r, nowMs, isToday))}</td>
                        <td className="px-3 py-2 text-center text-amber-700">{formatLate(r.lateMinutes)}</td>
                        <td className="px-3 py-2 text-center"><StatusBadge value={r.status} /></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </div>
      )}

      <Modal open={Boolean(overrideTarget)} onClose={() => setOverrideTarget(null)} title={`Manual Override — ${overrideTarget?.internalEmployeeId}`}>
        <form onSubmit={handleOverride} className="space-y-4">
          <p className="text-xs text-slate-500">Manual overrides are recorded permanently in the security audit trail and do not modify raw biometric logs.</p>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">Status</label>
            <select className="input" value={overrideForm.status} onChange={(e) => setOverrideForm({ ...overrideForm, status: e.target.value })}>
              <option value="PRESENT">PRESENT</option><option value="ABSENT">ABSENT</option>
              <option value="HALF_DAY">HALF_DAY</option><option value="ON_LEAVE">ON_LEAVE</option>
              <option value="WEEK_OFF">WEEK_OFF</option><option value="MISSING_PUNCH">MISSING_PUNCH</option>
            </select>
          </div>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">Audit Reason Note</label>
            <textarea required rows={3} className="input" placeholder="e.g., Verified field visit with manager"
              value={overrideForm.note} onChange={(e) => setOverrideForm({ ...overrideForm, note: e.target.value })} />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setOverrideTarget(null)} className="btn-secondary">Cancel</button>
            <button type="submit" className="btn-primary">Save Override</button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
