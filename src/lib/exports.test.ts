import { describe, expect, it } from 'vitest';
import { neutralizeCsvFormula, toCsv } from './exports';

describe('CSV export hardening', () => {
  it('neutralizes spreadsheet formula prefixes', () => {
    expect(neutralizeCsvFormula('=SUM(A1:A2)')).toBe("'=SUM(A1:A2)");
    expect(neutralizeCsvFormula('+1')).toBe("'+1");
    expect(neutralizeCsvFormula('-1')).toBe("'-1");
    expect(neutralizeCsvFormula('@cmd')).toBe("'@cmd");
    expect(neutralizeCsvFormula('\t=1')).toBe("'\t=1");
    expect(neutralizeCsvFormula('\r=1')).toBe("'\r=1");
    expect(neutralizeCsvFormula('  =1')).toBe("'  =1");
    expect(neutralizeCsvFormula('23CS001')).toBe('23CS001');
    expect(neutralizeCsvFormula('Safe Name')).toBe('Safe Name');
  });

  it('quotes and neutralizes dangerous cells in generated CSV', () => {
    const csv = toCsv([
      ['Register Number', 'Full Name'],
      ['23CS001', '=HYPERLINK("https://evil.example","click")'],
      ['23CS002', '+SUM(1,2)'],
      ['23CS003', 'Normal, "Name"'],
    ]);
    expect(csv.startsWith('\uFEFF')).toBe(true);
    expect(csv).toContain('23CS001,"\'=HYPERLINK(""https://evil.example"",""click"")"');
    expect(csv).toContain('23CS002,"\'+SUM(1,2)"');
    expect(csv).toContain('23CS003,"Normal, ""Name"""');
    expect(csv).not.toMatch(/(^|,)"?=HYPERLINK/);
  });
});
