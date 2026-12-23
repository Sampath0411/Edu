// Report exports. exceljs and jspdf are large, so they are imported lazily the
// first time someone exports — they never load on a normal page visit.

import type { SectionReport } from '../types';
import { attendancePercentRounded, formatPercent, riskState, type RiskState } from './attendance';
import { formatDate } from './dates';

export interface ReportExportMeta {
  sectionName: string;
  from: string;
  to: string;
  threshold: number;
  warningThreshold: number;
  generatedBy?: string;
}

export function safeFilename(input: string): string {
  return input
    .trim()
    .replace(/[^a-zA-Z0-9._-]+/g, '-')
    .replace(/-+/g, '-')
    .replace(/^-|-$/g, '')
    .toLowerCase();
}

export function downloadBlob(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.rel = 'noopener';
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 30_000);
}

/** Neutralize spreadsheet formula injection (cells starting with = + - @ or control chars). */
export function neutralizeCsvFormula(text: string): string {
  return /^[\t\r\n ]*[=+\-@]/.test(text) || /^[\t\r]/.test(text) ? `'${text}` : text;
}

/** CSV with a UTF-8 BOM (Excel-friendly) and RFC-4180 quoting. */
export function toCsv(rows: (string | number | null | undefined)[][]): string {
  const escape = (value: string | number | null | undefined) => {
    const raw = value === null || value === undefined ? '' : String(value);
    const text = typeof value === 'string' ? neutralizeCsvFormula(raw) : raw;
    return /[",\r\n]/.test(text) || /^\s|\s$/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
  };
  return '\uFEFF' + rows.map((row) => row.map(escape).join(',')).join('\r\n') + '\r\n';
}

export function exportCredentialsCsv(rows: { reg_no: string; full_name: string; temp_password: string }[], filename: string): void {
  const csv = toCsv([
    ['Register number', 'Full name', 'Temporary password', 'Sign-in email'],
    ...rows.map((r) => [r.reg_no, r.full_name, r.temp_password, `${r.reg_no.toLowerCase()}@students.student-attendance.local`]),
  ]);
  downloadBlob(new Blob([csv], { type: 'text/csv;charset=utf-8' }), filename.endsWith('.csv') ? filename : `${filename}.csv`);
}

function reportMatrix(report: SectionReport, meta: ReportExportMeta) {
  const threshold = { danger: meta.threshold, warning: meta.warningThreshold };
  const subjectById = new Map(report.subjects.map((s) => [s.subject_id, s]));
  const cellByKey = new Map(report.matrix.map((c) => [`${c.student_id}:${c.subject_id}`, c]));
  const subjects = report.subjects;

  const rows = report.students.map((student) => {
    const overallPct = attendancePercentRounded(student.attended, student.total);
    const cells = subjects.map((subject) => {
      const cell = cellByKey.get(`${student.student_id}:${subject.subject_id}`);
      const attended = cell?.attended ?? 0;
      const total = cell?.total ?? 0;
      return {
        subjectId: subject.subject_id,
        attended,
        total,
        percent: attendancePercentRounded(attended, total),
        state: riskState(attended, total, threshold),
      };
    });
    return {
      student,
      overall: {
        attended: student.attended,
        total: student.total,
        percent: overallPct,
        state: riskState(student.attended, student.total, threshold),
      },
      cells,
    };
  });

  return { subjects, rows, subjectById };
}

const STATE_FILL: Record<RiskState, string> = {
  neutral: 'FFFDF8',
  safe: 'D5EEDE',
  warning: 'F8E5BF',
  danger: 'F8D9D4',
};

const STATE_TEXT: Record<RiskState, string> = {
  neutral: '5A6663',
  safe: '1A7448',
  warning: '8F5205',
  danger: 'A8241A',
};

export async function exportReportExcel(report: SectionReport, meta: ReportExportMeta): Promise<void> {
  const mod = await import('exceljs');
  const ExcelJS: typeof mod = (mod as unknown as { default?: typeof mod }).default ?? mod;
  const { subjects, rows } = reportMatrix(report, meta);

  const workbook = new ExcelJS.Workbook();
  workbook.creator = 'Student Attendance';
  workbook.created = new Date();

  const sheet = workbook.addWorksheet('Attendance', { views: [{ state: 'frozen', ySplit: 4 }] });
  const lastCol = 3 + subjects.length + 2;

  sheet.mergeCells(1, 1, 1, lastCol);
  const title = sheet.getCell(1, 1);
  title.value = `Attendance report — ${meta.sectionName}`;
  title.font = { bold: true, size: 16, color: { argb: 'FF17211F' } };

  sheet.mergeCells(2, 1, 2, lastCol);
  const subtitle = sheet.getCell(2, 1);
  subtitle.value = `${formatDate(meta.from, 'medium')} to ${formatDate(meta.to, 'medium')} · Minimum ${meta.threshold}% · Warning below ${meta.warningThreshold}% · OD/medical counted as present`;
  subtitle.font = { size: 10, color: { argb: 'FF5A6663' } };

  const headerRow = sheet.getRow(4);
  headerRow.values = ['Reg no', 'Name', ...subjects.map((s) => s.code), 'Attended / held', 'Overall'];
  headerRow.font = { bold: true, color: { argb: 'FFFFFFFF' } };
  headerRow.alignment = { vertical: 'middle', horizontal: 'center', wrapText: true };
  headerRow.height = 24;
  headerRow.eachCell((cell) => {
    cell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: 'FF0E7268' } };
  });

  let rowNumber = 5;
  for (const row of rows) {
    const excelRow = sheet.getRow(rowNumber);
    excelRow.getCell(1).value = row.student.reg_no;
    excelRow.getCell(2).value = row.student.full_name;
    row.cells.forEach((cell, index) => {
      const target = excelRow.getCell(3 + index);
      target.value = cell.total > 0 ? `${cell.attended}/${cell.total} (${formatPercent(cell.percent)})` : '—';
      target.alignment = { horizontal: 'center' };
      target.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: `FF${STATE_FILL[cell.state]}` } };
      target.font = { color: { argb: `FF${STATE_TEXT[cell.state]}` }, bold: cell.state === 'danger' };
    });
    const totalsCell = excelRow.getCell(3 + subjects.length);
    totalsCell.value = `${row.overall.attended}/${row.overall.total}`;
    totalsCell.alignment = { horizontal: 'center' };

    const overallCell = excelRow.getCell(4 + subjects.length);
    overallCell.value = row.overall.total > 0 ? formatPercent(row.overall.percent) : '—';
    overallCell.alignment = { horizontal: 'center' };
    overallCell.font = { bold: true, color: { argb: `FF${STATE_TEXT[row.overall.state]}` } };
    overallCell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: `FF${STATE_FILL[row.overall.state]}` } };
    rowNumber += 1;
  }

  sheet.getColumn(1).width = 14;
  sheet.getColumn(2).width = 28;
  for (let i = 0; i < subjects.length; i += 1) sheet.getColumn(3 + i).width = 16;
  sheet.getColumn(3 + subjects.length).width = 14;
  sheet.getColumn(4 + subjects.length).width = 12;
  sheet.autoFilter = { from: { row: 4, column: 1 }, to: { row: 4, column: lastCol } };

  // A second sheet with per-subject totals and class averages.
  const summary = workbook.addWorksheet('Subjects');
  summary.addRow(['Subject', 'Code', 'Held classes', 'Marks counted', 'Attended marks', 'Average %']).font = { bold: true };
  for (const subject of subjects) {
    summary.addRow([
      subject.name,
      subject.code,
      subject.held_classes,
      subject.total_marks,
      subject.attended_marks,
      subject.average_percentage,
    ]);
  }
  summary.columns.forEach((column, index) => {
    column.width = index === 0 ? 34 : index === 1 ? 10 : 16;
  });

  const buffer = await workbook.xlsx.writeBuffer();
  const blob = new Blob([buffer], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
  downloadBlob(blob, `attendance-${safeFilename(meta.sectionName)}-${meta.from}-to-${meta.to}.xlsx`);
}

export async function exportReportPdf(report: SectionReport, meta: ReportExportMeta): Promise<void> {
  const [{ jsPDF }, autoTableModule] = await Promise.all([import('jspdf'), import('jspdf-autotable')]);
  const autoTable = autoTableModule.default;
  const { subjects, rows } = reportMatrix(report, meta);

  const doc = new jsPDF({ orientation: 'landscape', unit: 'pt', format: 'a4' });
  const pageWidth = doc.internal.pageSize.getWidth();

  doc.setFont('helvetica', 'bold');
  doc.setFontSize(16);
  doc.setTextColor(23, 33, 31);
  doc.text(`Attendance report — ${meta.sectionName}`, 36, 40);

  doc.setFont('helvetica', 'normal');
  doc.setFontSize(9.5);
  doc.setTextColor(90, 102, 99);
  doc.text(
    `${formatDate(meta.from, 'medium')} to ${formatDate(meta.to, 'medium')}  ·  Minimum ${meta.threshold}%  ·  Warning below ${meta.warningThreshold}%  ·  OD and medical leave count as present`,
    36,
    56,
  );
  doc.text(`Generated ${new Date().toLocaleString()}${meta.generatedBy ? ` by ${meta.generatedBy}` : ''}`, 36, 70);

  const head = [['Reg no', 'Name', ...subjects.map((s) => s.code), 'Overall']];
  const body = rows.map((row) => [
    row.student.reg_no,
    row.student.full_name,
    ...row.cells.map((cell) => (cell.total > 0 ? `${cell.attended}/${cell.total} (${formatPercent(cell.percent)})` : '—')),
    row.overall.total > 0 ? `${formatPercent(row.overall.percent)} (${row.overall.attended}/${row.overall.total})` : '—',
  ]);

  const stateByCell = new Map<string, RiskState>();
  rows.forEach((row, r) => {
    row.cells.forEach((cell, c) => stateByCell.set(`${r}:${c}`, cell.state));
    stateByCell.set(`${r}:${subjects.length}`, row.overall.state);
  });

  autoTable(doc, {
    head,
    body,
    startY: 84,
    margin: { left: 36, right: 36, bottom: 40 },
    styles: { font: 'helvetica', fontSize: 8.5, cellPadding: 5, textColor: [23, 33, 31], lineColor: [216, 208, 191], lineWidth: 0.5 },
    headStyles: { fillColor: [14, 114, 104], textColor: [255, 255, 255], fontStyle: 'bold', halign: 'center' },
    columnStyles: {
      0: { cellWidth: 62, fontStyle: 'bold' },
      1: { cellWidth: 132 },
    },
    didParseCell: (data) => {
      if (data.section !== 'body') return;
      if (data.column.index < 2) return;
      data.cell.styles.halign = 'center';
      const subjectColumn = data.column.index - 2;
      if (subjectColumn > subjects.length) return;
      const state = stateByCell.get(`${data.row.index}:${subjectColumn}`);
      if (!state) return;
      if (state === 'danger') {
        data.cell.styles.textColor = [168, 36, 26];
        data.cell.styles.fontStyle = 'bold';
      } else if (state === 'warning') {
        data.cell.styles.textColor = [143, 82, 5];
      } else if (state === 'neutral') {
        data.cell.styles.textColor = [120, 128, 125];
      }
    },
  });

  const pageCount = doc.getNumberOfPages();
  for (let i = 1; i <= pageCount; i += 1) {
    doc.setPage(i);
    doc.setFontSize(8);
    doc.setTextColor(120, 128, 125);
    doc.text('Student Attendance', 36, doc.internal.pageSize.getHeight() - 18);
    doc.text(`Page ${i} of ${pageCount}`, pageWidth - 36, doc.internal.pageSize.getHeight() - 18, { align: 'right' });
  }

  doc.save(`attendance-${safeFilename(meta.sectionName)}-${meta.from}-to-${meta.to}.pdf`);
}
