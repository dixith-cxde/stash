import {
  backupSize,
  describeCounts,
  diffFiles,
  folderLabel,
  isSafeEntryKey,
  nextBackupDelay,
  parseManifest,
  pickSettings,
  rebasePath,
  restoreList,
} from '@/features/vault/manifest';

const manifest = (over: Record<string, unknown> = {}) =>
  JSON.stringify({
    app: 'stash',
    format: 1,
    savedAt: '2026-12-05T10:00:00.000Z',
    appVersion: '1.4.0',
    schema: 6,
    counts: { items: 3, highlights: 1, feeds: 0 },
    db: { name: 'stash-data.json', size: 1000 },
    files: { 'files/a.pdf': { size: 10, mtime: 5 } },
    ...over,
  });

describe('parseManifest', () => {
  it('reads a valid manifest', () => {
    const m = parseManifest(manifest());
    expect(m?.db).toEqual({ name: 'stash-data.json', size: 1000 });
    expect(m?.files['files/a.pdf']).toEqual({ size: 10, mtime: 5 });
    expect(m?.schema).toBe(6);
  });

  it('rejects other JSON, newer formats and bad database names', () => {
    expect(parseManifest('nope')).toBeNull();
    expect(parseManifest('{"app":"other"}')).toBeNull();
    expect(parseManifest(manifest({ format: 2 }))).toBeNull();
    expect(parseManifest(manifest({ db: { name: '../x.db', size: 1 } }))).toBeNull();
    expect(parseManifest(manifest({ savedAt: 'yesterday' }))).toBeNull();
  });

  it('drops unsafe file keys and malformed entries', () => {
    const m = parseManifest(
      manifest({
        files: {
          'files/ok.jpg': { size: 1, mtime: 1 },
          'files/../stash.db': { size: 1, mtime: 1 },
          'SQLite/stash.db': { size: 1, mtime: 1 },
          'thumbs/x.jpg': { size: -1, mtime: 1 },
        },
      }),
    );
    expect(Object.keys(m!.files)).toEqual(['files/ok.jpg']);
  });
});

describe('isSafeEntryKey', () => {
  it.each([
    ['files/0b6c-1.pdf', true],
    ['thumbs/abc.jpg', true],
    ['files/.hidden', false],
    ['files/a/b.pdf', false],
    ['files/..', false],
    ['other/a.pdf', false],
    ['a.pdf', false],
  ])('%s → %s', (key, ok) => expect(isSafeEntryKey(key)).toBe(ok));
});

describe('diffFiles', () => {
  const local = { 'files/a.pdf': { size: 10, mtime: 5 }, 'files/b.png': { size: 20, mtime: 9 }, 'thumbs/a.jpg': { size: 3, mtime: 5 } };

  it('copies everything on the first backup', () => {
    const d = diffFiles(local, {}, new Set());
    expect(d.copy).toEqual(['files/a.pdf', 'files/b.png', 'thumbs/a.jpg']);
    expect(d.remove).toEqual([]);
    expect(d.next).toEqual(local);
  });

  it('copies only new or changed files and removes deleted ones', () => {
    const recorded = { 'files/a.pdf': { size: 10, mtime: 5 }, 'files/b.png': { size: 20, mtime: 4 }, 'files/gone.pdf': { size: 1, mtime: 1 } };
    const present = new Set(['files/a.pdf', 'files/b.png', 'files/gone.pdf']);
    const d = diffFiles(local, recorded, present);
    expect(d.copy).toEqual(['files/b.png', 'thumbs/a.jpg']);
    expect(d.remove).toEqual(['files/gone.pdf']);
  });

  it('copies again a file someone deleted from the folder', () => {
    const d = diffFiles({ 'files/a.pdf': { size: 10, mtime: 5 } }, { 'files/a.pdf': { size: 10, mtime: 5 } }, new Set());
    expect(d.copy).toEqual(['files/a.pdf']);
  });

  it('never removes things that are not Stash files', () => {
    const d = diffFiles({}, {}, new Set(['files/a.pdf', 'files/.nomedia']));
    expect(d.remove).toEqual(['files/a.pdf']);
  });
});

describe('restoreList', () => {
  it('brings back files missing here or with another size, if they are in the folder', () => {
    const backup = { 'files/a.pdf': { size: 10, mtime: 1 }, 'files/b.pdf': { size: 5, mtime: 1 }, 'thumbs/c.jpg': { size: 2, mtime: 1 }, 'files/lost.pdf': { size: 1, mtime: 1 } };
    const present = new Set(['files/a.pdf', 'files/b.pdf', 'thumbs/c.jpg']);
    const local = new Map([['files/a.pdf', 10], ['files/b.pdf', 4]]);
    expect(restoreList(backup, present, local)).toEqual(['files/b.pdf', 'thumbs/c.jpg']);
  });
});

describe('rebasePath', () => {
  const roots = { files: 'file:///data/user/0/app/files/files/', thumbs: 'file:///data/user/0/app/files/thumbs' };
  it('moves own files under the current folders', () => {
    expect(rebasePath('file:///data/user/10/app/files/files/a.pdf', roots)).toBe('file:///data/user/0/app/files/files/a.pdf');
    expect(rebasePath('file:///old/thumbs/a.jpg', roots)).toBe('file:///data/user/0/app/files/thumbs/a.jpg');
  });
  it('leaves anything else alone', () => {
    expect(rebasePath(null, roots)).toBeNull();
    expect(rebasePath('https://x.test/files/a.pdf', roots)).toBeNull();
    expect(rebasePath('file:///data/SQLite/stash.db', roots)).toBeNull();
    expect(rebasePath('file:///x/files/..', roots)).toBeNull();
  });
});

describe('pickSettings', () => {
  it('keeps only appearance and reading preferences', () => {
    const persisted = JSON.stringify({ state: { themeMode: 'dark', readerMode: false, seedColor: null, appLock: true, onboarded: true, setThemeMode: 1 }, version: 0 });
    expect(pickSettings(persisted)).toEqual({ themeMode: 'dark', readerMode: false, seedColor: null });
  });
  it('handles nothing or junk', () => {
    expect(pickSettings(null)).toBeUndefined();
    expect(pickSettings('{')).toBeUndefined();
    expect(pickSettings('{"state":{"appLock":true}}')).toBeUndefined();
  });
});

describe('nextBackupDelay', () => {
  const base = { quiet: 30_000, maxWait: 120_000, minGap: 60_000 };
  it('waits for quiet after a change', () => {
    expect(nextBackupDelay({ ...base, firstChangeAt: 0, now: 0, lastSavedAt: null })).toBe(30_000);
  });
  it('does not wait past maxWait while changes keep coming', () => {
    expect(nextBackupDelay({ ...base, firstChangeAt: 0, now: 110_000, lastSavedAt: null })).toBe(10_000);
  });
  it('keeps a minimum gap between backups', () => {
    expect(nextBackupDelay({ ...base, firstChangeAt: 0, now: 0, lastSavedAt: -10_000 })).toBe(50_000);
  });
});

describe('describeCounts / backupSize', () => {
  it('summarises a backup', () => {
    const m = parseManifest(manifest())!;
    expect(describeCounts(m.counts)).toBe('3 items · 1 highlight');
    expect(backupSize(m)).toBe(1010);
  });
});

describe('folderLabel', () => {
  it('shows the path inside the storage volume', () => {
    expect(folderLabel('content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FStash')).toBe('Documents/Stash');
  });
  it('names the storage root', () => {
    expect(folderLabel('content://com.android.externalstorage.documents/tree/primary%3A')).toBe('Phone storage');
  });
  it('is empty without a folder', () => {
    expect(folderLabel(null)).toBe('');
  });
});
