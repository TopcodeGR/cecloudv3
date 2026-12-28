import { describe, expect, it } from 'vitest';
import { formatDate, formatSize, todayIso } from './format';

describe('format', () => {
  it('formats ISO dates as dd/mm/yyyy', () => {
    expect(formatDate('2026-12-18')).toBe('18/12/2026');
    expect(formatDate('2026-12-18T10:00:00Z')).toBe('18/12/2026');
    expect(formatDate(null)).toBe('');
    expect(formatDate('not a date')).toBe('not a date');
  });

  it('formats file sizes with the language decimal separator', () => {
    expect(formatSize(512, 'el')).toBe('512 B');
    expect(formatSize(1536, 'el')).toBe('1,5 KB');
    expect(formatSize(1536, 'en')).toBe('1.5 KB');
    expect(formatSize(5 * 1024 * 1024, 'en')).toBe('5.0 MB');
  });

  it('gives today as yyyy-mm-dd in local time', () => {
    expect(todayIso(new Date(2027, 0, 20, 23, 59))).toBe('2027-01-20');
  });
});
