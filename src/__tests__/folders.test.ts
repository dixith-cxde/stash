import { SQLiteSyncDialect } from 'drizzle-orm/sqlite-core';

import { whereForFilter } from '@/db/filters';
import { batchFolderName } from '@/features/folders/model';

jest.mock('@/db/hooks', () => ({ useDbQuery: jest.fn() }));
jest.mock('@/db/repo', () => ({}));

const dialect = new SQLiteSyncDialect();
const render = (f: Parameters<typeof whereForFilter>[0]) => dialect.sqlToQuery(whereForFilter(f, 1_000_000)!);

describe('whereForFilter dirId', () => {
  it('matches one folder', () => {
    const q = render({ dirId: 'd1' });
    expect(q.sql).toContain('"dir_id" = ?');
    expect(q.params).toContain('d1');
  });
  it('null means items in no folder', () => {
    expect(render({ dirId: null }).sql).toContain('"dir_id" is null');
  });
  it('is independent of the collection filter', () => {
    const q = render({ dirId: 'd1', folderId: 'c1' });
    expect(q.sql).toContain('"dir_id" = ?');
    expect(q.sql).toContain('"folder_id" = ?');
  });
});

describe('batchFolderName', () => {
  const now = new Date(2026, 11, 5);
  it('uses the shared start of the file names', () => {
    expect(batchFolderName(['Invoice 01.pdf', 'Invoice 02.pdf', 'Invoice 03.pdf'], now)).toBe('Invoice');
  });
  it('trims separators after the shared start', () => {
    expect(batchFolderName(['trip-photo_1.jpg', 'trip-photo_2.jpg'], now)).toBe('trip-photo');
  });
  it('falls back to a dated name when names share nothing useful', () => {
    expect(batchFolderName(['a.pdf', 'notes.md'], now)).toMatch(/^Files · /);
  });
});
