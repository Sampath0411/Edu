// Parses student import sheets (CSV or XLSX) into raw rows. Both parsers are
// loaded lazily so the admin page stays light until a file is actually chosen.
// Column headers are matched loosely so "Register No", "reg_no" and "Roll No"
// all work; a sheet without headers falls back to the first three columns.

import { EMAIL_RE, normalizeEmail, normalizeName, normalizeRegNo } from './validation';

export interface RawImportRow {
  /** 1-based row number in the original sheet (for error messages). */
  row: number;
  reg_no: string;
  full_name: string;
  contact_email: string;
}

export type ColumnKey = 'reg_no' | 'full_name' | 'contact_email';

const HEADER_ALIASES: Record<string, ColumnKey> = {
  regno: 'reg_no',
  regnumber: 'reg_no',
  registrationnumber: 'reg_no',
  registrationno: 'reg_no',
  rollno: 'reg_no',
  rollnumber: 'reg_no',
  reg: 'reg_no',
  regid: 'reg_no',
  fullname: 'full_name',
  studentname: 'full_name',
  name: 'full_name',
  student: 'full_name',
  contactemail: 'contact_email',
  email: 'contact_email',
  emailaddress: 'contact_email',
  mail: 'contact_email',
  personalemail: 'contact_email',
};

function normalizeHeader(value: string): string {
  return value.toLowerCase().replace(/[^a-z0-9]/g, '');
}

function headerToKey(value: string): ColumnKey | null {
  const norm = normalizeHeader(value);
  if (!norm) return null;
  return HEADER_ALIASES[norm] ?? null;
}

type Cell = string | number | boolean | null | undefined | { [key: string]: unknown };

function cellText(value: Cell): string {
  if (value === null || value === undefined) return '';
  if (typeof value === 'string') return value.trim();
  if (typeof value === 'number' || typeof value === 'boolean') return String(value).trim();
  if (typeof value === 'object') {
    const obj = value as Record<string, unknown>;
    if (Array.isArray(obj.richText)) {
      return obj.richText
        .map((part) => (part && typeof part === 'object' ? String((part as { text?: unknown }).text ?? '') : String(part)))
        .join('')
        .trim();
    }
    if (typeof obj.text === 'string') return obj.text.trim();
    if (obj.result !== undefined) return cellText(obj.result as Cell);
    if (typeof obj.hyperlink === 'string') return obj.hyperlink.trim();
  }
  return String(value).trim();
}

/** Builds raw rows from a rectangular table of cell values. */
export function rowsFromTable(table: Cell[][], maxRows = 200): { rows: RawImportRow[]; truncated: boolean } {
  const cleaned = table.map((cells) => cells.map(cellText));
  // Drop fully empty leading rows.
  let start = 0;
  while (start < cleaned.length && cleaned[start].every((c) => !c)) start += 1;
  if (start >= cleaned.length) return { rows: [], truncated: false };

  const firstRow = cleaned[start];
  const mapped: Partial<Record<ColumnKey, number>> = {};
  firstRow.forEach((header, index) => {
    const key = headerToKey(header);
    if (key && mapped[key] === undefined) mapped[key] = index;
  });

  const hasHeader = Object.keys(mapped).length > 0;
  const colIndex: Record<ColumnKey, number> = hasHeader
    ? {
        reg_no: mapped.reg_no ?? 0,
        full_name: mapped.full_name ?? 1,
        contact_email: mapped.contact_email ?? 2,
      }
    : { reg_no: 0, full_name: 1, contact_email: 2 };

  // A sheet that only has reg_no + name columns should not treat column 3 as email.
  const width = cleaned.reduce((max, cells) => Math.max(max, cells.length), 0);
  if (hasHeader && mapped.contact_email === undefined) colIndex.contact_email = -1;
  if (!hasHeader && width <= 2) colIndex.contact_email = -1;

  const dataRows = cleaned.slice(hasHeader ? start + 1 : start);
  const rows: RawImportRow[] = [];
  let truncated = false;

  dataRows.forEach((cells, offset) => {
    if (cells.every((c) => !c)) return;
    const sheetRow = start + (hasHeader ? 2 : 1) + offset;
    if (rows.length >= maxRows) {
      truncated = true;
      return;
    }
    rows.push({
      row: sheetRow,
      reg_no: normalizeRegNo(cells[colIndex.reg_no] ?? ''),
      full_name: normalizeName(cells[colIndex.full_name] ?? ''),
      contact_email: colIndex.contact_email >= 0 ? normalizeEmail(cells[colIndex.contact_email] ?? '') : '',
    });
  });

  return { rows, truncated };
}

async function parseCsv(file: File): Promise<string[][]> {
  const Papa = (await import('papaparse')).default;
  const text = (await file.text()).replace(/^\uFEFF/, '');
  const result = Papa.parse<string[]>(text, { skipEmptyLines: 'greedy' });
  return (result.data ?? []).map((row) => (Array.isArray(row) ? row : []));
}

async function parseXlsx(file: File): Promise<string[][]> {
  const mod = await import('exceljs');
  const ExcelJS: typeof mod = (mod as unknown as { default?: typeof mod }).default ?? mod;
  const workbook = new ExcelJS.Workbook();
  const buffer = await file.arrayBuffer();
  await workbook.xlsx.load(buffer);
  const sheet = workbook.worksheets[0];
  if (!sheet) return [];
  const table: string[][] = [];
  sheet.eachRow({ includeEmpty: false }, (row) => {
    const cells: string[] = [];
    // row.values is 1-based; index 0 is always empty.
    const values = row.values as Cell[];
    for (let i = 1; i < values.length; i += 1) cells.push(cellText(values[i]));
    table.push(cells);
  });
  return table;
}

export async function parseStudentSheet(file: File, maxRows = 200): Promise<{ rows: RawImportRow[]; truncated: boolean }> {
  const name = file.name.toLowerCase();
  let table: string[][];
  if (name.endsWith('.xlsx')) {
    table = await parseXlsx(file);
  } else if (name.endsWith('.csv') || name.endsWith('.txt')) {
    table = await parseCsv(file);
  } else {
    throw new Error('Upload a .csv or .xlsx file. In Excel, use “Save As” to create one.');
  }
  return rowsFromTable(table, maxRows);
}

/** A small sample file admins can open in Excel and fill in. */
export const SAMPLE_SHEET: { reg_no: string; full_name: string; contact_email: string }[] = [
  { reg_no: '22CS001', full_name: 'Aarav Mehta', contact_email: 'aarav.mehta@example.com' },
  { reg_no: '22CS002', full_name: 'Diya Sharma', contact_email: 'diya.sharma@example.com' },
];

/** Header row + example rows, ready to be turned into a CSV by `toCsv`. */
export function templateRows(): (string | number | null | undefined)[][] {
  return [
    ['reg_no', 'full_name', 'contact_email'],
    ...SAMPLE_SHEET.map((r) => [r.reg_no, r.full_name, r.contact_email]),
  ];
}

/**
 * Checks a sheet before it reaches the server: missing/invalid fields,
 * duplicate register numbers within the sheet, and the row cap.
 */
export interface PreviewRow extends RawImportRow {
  error: string | null;
}

export function previewImportRows(rows: RawImportRow[]): PreviewRow[] {
  const seen = new Map<string, number>();
  return rows.map((row) => {
    let error: string | null = null;
    if (!row.reg_no) error = 'Register number is missing.';
    else if (!/^[A-Z0-9][A-Z0-9._-]{2,31}$/.test(row.reg_no)) {
      error = 'Register number must be 3–32 characters (A–Z, 0–9, . _ -).';
    } else if (row.full_name.length < 2 || row.full_name.length > 120) {
      error = 'Full name must be 2–120 characters.';
    } else if (row.contact_email && (row.contact_email.length > 254 || !EMAIL_RE.test(row.contact_email))) {
      error = 'That email address does not look right.';
    } else if (seen.has(row.reg_no)) {
      error = `Same register number as row ${seen.get(row.reg_no)}.`;
    }
    if (row.reg_no && !seen.has(row.reg_no)) seen.set(row.reg_no, row.row);
    return { ...row, error };
  });
}
