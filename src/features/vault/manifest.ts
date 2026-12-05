/**
 * Pure parts of the backup folder ("vault"): the manifest format, which files to copy or
 * remove, path rebasing after a reinstall, and the settings that travel with a backup.
 * No native imports here, so it is unit-tested (src/__tests__/vault-manifest.test.ts).
 *
 * Folder layout (inside the folder the user picked, or its "Stash backup" child):
 *   stash-backup.json   this manifest, written last
 *   stash-data.json     every table as JSON (name recorded in manifest.db.name; JSON, not a
 *                       copy of the live SQLite file, so it is never caught mid-write)
 *   files/…             copies of Paths.document/files (PDFs, images, other files)
 *   thumbs/…            copies of Paths.document/thumbs
 */

export const VAULT_APP = 'stash';
export const VAULT_FORMAT = 1;
export const MANIFEST_NAME = 'stash-backup.json';
export const VAULT_DIR_NAME = 'Stash backup';
export const DB_NAME = 'stash-data.json';
export const FILE_FOLDERS = ['files', 'thumbs'] as const;
export type FileFolder = (typeof FILE_FOLDERS)[number];

/** A local file as it was when copied: size in bytes and modification time (ms). */
export type FileEntry = { size: number; mtime: number };
/** Keyed by "files/<name>" or "thumbs/<name>". */
export type FileIndex = Record<string, FileEntry>;

export type Manifest = {
  app: typeof VAULT_APP;
  format: number;
  savedAt: string;
  appVersion: string;
  /** Number of database migrations applied when saved; a newer backup can't open in an older app. */
  schema: number;
  counts: { items: number; highlights: number; feeds: number };
  db: { name: string; size: number };
  files: FileIndex;
  /** A few appearance/reading preferences (see RESTORABLE_SETTINGS). */
  settings?: Record<string, unknown>;
};

const isObj = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v);
const isNum = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v) && v >= 0;

/**
 * "files/abc.pdf" or "thumbs/abc.jpg" with a plain file name: no slashes, no dot segments,
 * nothing hidden. The manifest lives in a folder anyone can edit, so it is untrusted input.
 */
export function isSafeEntryKey(key: string): boolean {
  const slash = key.indexOf('/');
  if (slash < 0) return false;
  const folder = key.slice(0, slash);
  const name = key.slice(slash + 1);
  if (!(FILE_FOLDERS as readonly string[]).includes(folder)) return false;
  return /^[A-Za-z0-9][A-Za-z0-9._ -]{0,199}$/.test(name) && !name.includes('..');
}

export const entryKey = (folder: FileFolder, name: string) => `${folder}/${name}`;
export const splitKey = (key: string) => {
  const i = key.indexOf('/');
  return { folder: key.slice(0, i) as FileFolder, name: key.slice(i + 1) };
};

/** Parses and validates a manifest; null when it isn't a Stash backup. Unsafe file keys are dropped. */
export function parseManifest(text: string): Manifest | null {
  let raw: unknown;
  try {
    raw = JSON.parse(text);
  } catch {
    return null;
  }
  if (!isObj(raw) || raw.app !== VAULT_APP || !isNum(raw.format) || raw.format > VAULT_FORMAT) return null;
  if (typeof raw.savedAt !== 'string' || Number.isNaN(Date.parse(raw.savedAt))) return null;
  if (!isObj(raw.db) || typeof raw.db.name !== 'string' || raw.db.name !== DB_NAME) return null;
  const files: FileIndex = {};
  if (isObj(raw.files)) {
    for (const [k, v] of Object.entries(raw.files)) {
      if (isSafeEntryKey(k) && isObj(v) && isNum(v.size) && isNum(v.mtime)) files[k] = { size: v.size, mtime: v.mtime };
    }
  }
  const counts = isObj(raw.counts) ? raw.counts : {};
  return {
    app: VAULT_APP,
    format: raw.format,
    savedAt: raw.savedAt,
    appVersion: typeof raw.appVersion === 'string' ? raw.appVersion : '',
    schema: isNum(raw.schema) ? raw.schema : 0,
    counts: {
      items: isNum(counts.items) ? counts.items : 0,
      highlights: isNum(counts.highlights) ? counts.highlights : 0,
      feeds: isNum(counts.feeds) ? counts.feeds : 0,
    },
    db: { name: raw.db.name, size: isNum(raw.db.size) ? raw.db.size : 0 },
    files,
    settings: isObj(raw.settings) ? raw.settings : undefined,
  };
}

export type FileDiff = {
  /** Local files to copy to the folder (new, or changed since the last backup). */
  copy: string[];
  /** Files in the folder that no longer exist locally. */
  remove: string[];
  /** The index to record in the new manifest. */
  next: FileIndex;
};

/**
 * Incremental backup plan. `recorded` is the index from the last manifest (what was copied and
 * how the local file looked then); `present` is what is actually in the folder now, so a file
 * someone deleted from the folder is copied again. Changed = different size or newer mtime.
 */
export function diffFiles(local: FileIndex, recorded: FileIndex, present: ReadonlySet<string>): FileDiff {
  const copy: string[] = [];
  const next: FileIndex = {};
  for (const [key, cur] of Object.entries(local)) {
    if (!isSafeEntryKey(key)) continue;
    const was = recorded[key];
    const same = !!was && present.has(key) && was.size === cur.size && was.mtime >= cur.mtime;
    if (!same) copy.push(key);
    next[key] = cur;
  }
  const remove = [...present].filter((key) => !(key in local) && isSafeEntryKey(key));
  return { copy: copy.sort(), remove: remove.sort(), next };
}

/**
 * Files to bring back on restore: in the backup and present in the folder, but missing here
 * or a different size. `local` maps key → size.
 */
export function restoreList(backup: FileIndex, present: ReadonlySet<string>, local: ReadonlyMap<string, number>): string[] {
  return Object.keys(backup)
    .filter((key) => isSafeEntryKey(key) && present.has(key) && local.get(key) !== backup[key].size)
    .sort();
}

/**
 * Database rows store absolute file:// URIs. After a reinstall (or on another phone) the app's
 * folder can differ, so a path ending in /files/<name> or /thumbs/<name> is moved under the
 * current folder. Returns null for anything else.
 */
export function rebasePath(uri: string | null, roots: Record<FileFolder, string>): string | null {
  if (!uri?.startsWith('file://')) return null;
  const m = uri.match(/\/(files|thumbs)\/([^/]+)$/);
  if (!m) return null;
  const key = `${m[1]}/${decodeURIComponent(m[2])}`;
  if (!isSafeEntryKey(key)) return null;
  const root = roots[m[1] as FileFolder].replace(/\/?$/, '/');
  return root + m[2];
}

/** Preferences restored with a backup. Device things (app lock, notifications, onboarding) stay. */
export const RESTORABLE_SETTINGS = ['colorSource', 'seedColor', 'themeMode', 'homeLayout', 'readerMode'] as const;

/** Picks RESTORABLE_SETTINGS out of the persisted settings JSON (zustand persist: `{ state, version }`). */
export function pickSettings(persisted: string | null | undefined): Record<string, unknown> | undefined {
  if (!persisted) return undefined;
  try {
    const parsed: unknown = JSON.parse(persisted);
    const state = isObj(parsed) && isObj(parsed.state) ? parsed.state : null;
    if (!state) return undefined;
    const out: Record<string, unknown> = {};
    for (const k of RESTORABLE_SETTINGS) {
      const v = state[k];
      if (typeof v === 'string' || typeof v === 'boolean' || v === null) out[k] = v;
    }
    return Object.keys(out).length ? out : undefined;
  } catch {
    return undefined;
  }
}

/** Debounce for automatic backups: wait for quiet, but never more than `maxWait` after the first change. */
export function nextBackupDelay(opts: { firstChangeAt: number; now: number; quiet: number; maxWait: number; lastSavedAt: number | null; minGap: number }): number {
  const { firstChangeAt, now, quiet, maxWait, lastSavedAt, minGap } = opts;
  const byQuiet = quiet;
  const byMax = Math.max(0, firstChangeAt + maxWait - now);
  const byGap = lastSavedAt == null ? 0 : Math.max(0, lastSavedAt + minGap - now);
  return Math.max(Math.min(byQuiet, byMax), byGap);
}

/** "214 items · 12 highlights · 3 feeds" for the restore card. */
export function describeCounts(c: Manifest['counts']): string {
  const p = (n: number, one: string) => `${n.toLocaleString('en-US')} ${n === 1 ? one : `${one}s`}`;
  const parts = [p(c.items, 'item')];
  if (c.highlights) parts.push(p(c.highlights, 'highlight'));
  if (c.feeds) parts.push(p(c.feeds, 'feed'));
  return parts.join(' · ');
}

/** Total bytes in a backup (database + files). */
export const backupSize = (m: Manifest) => m.db.size + Object.values(m.files).reduce((n, f) => n + f.size, 0);

/**
 * Readable name of a picked folder from its tree URI:
 * content://…/tree/primary%3ADocuments%2FStash → "Documents/Stash" (storage root → "Phone storage").
 */
export function folderLabel(uri: string | null | undefined): string {
  if (!uri) return '';
  const tree = uri.split('/tree/')[1]?.split('/document/')[0];
  if (!tree) return decodeURIComponent(uri.split('/').pop() ?? uri);
  const id = decodeURIComponent(tree);
  const path = id.includes(':') ? id.slice(id.indexOf(':') + 1) : id;
  return path || 'Phone storage';
}
