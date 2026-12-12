import { Directory, File, Paths } from 'expo-file-system';
import { addDatabaseChangeListener } from 'expo-sqlite';
import Storage from 'expo-sqlite/kv-store';
import { AppState, Platform } from 'react-native';
import { create } from 'zustand';

import { invalidateQueries } from '@/db/hooks';
import { dumpTables, importData } from '@/features/backup/backup';
import { keepUnlocked } from '@/features/lock/lock';
import { appVersion } from '@/features/updates/updates';
import { devWarn } from '@/lib/log';
import { useSettings } from '@/state/settings';

import migrations from '../../../drizzle/migrations';
import {
  DB_NAME,
  diffFiles,
  entryKey,
  FILE_FOLDERS,
  type FileFolder,
  type FileIndex,
  type Manifest,
  MANIFEST_NAME,
  nextBackupDelay,
  parseManifest,
  pickSettings,
  rebasePath,
  RESTORABLE_SETTINGS,
  restoreList,
  splitKey,
  VAULT_APP,
  VAULT_DIR_NAME,
  VAULT_FORMAT,
} from './manifest';

/**
 * Backups that survive uninstalling Stash (the "vault"). Android deletes an app's own storage
 * on uninstall, so Stash keeps a copy in a folder the user picks through the system folder
 * picker (Storage Access Framework): every table as JSON, plus the saved files and thumbnails,
 * copied incrementally. After a reinstall the user picks the same folder again and restores.
 *
 * Automatic: a write to a user table schedules a backup (20 s of quiet, at most 2 min after
 * the first change, at least 1 min apart); leaving the app saves pending changes at once.
 * No polling, no work while nothing changes.
 */

const USER_TABLES = new Set([
  'folders', 'dirs', 'bookmarks', 'tags', 'bookmark_tags', 'lists', 'list_items', 'highlights', 'highlight_tags', 'feeds',
]);
const QUIET = 20_000;
const MAX_WAIT = 120_000;
const MIN_GAP = 60_000;
/** Files above this are only copied natively (never read into memory as a fallback). */
const MEMORY_COPY_MAX = 40 * 1024 * 1024;
const SCHEMA = migrations.journal.entries.length;

type VaultState = { busy: 'saving' | 'restoring' | null; error: string | null };
export const useVault = create<VaultState>(() => ({ busy: null, error: null }));

// --- Folder helpers ---------------------------------------------------------------------------

const localDir = (folder: FileFolder) => {
  const dir = new Directory(Paths.document, folder);
  if (!dir.exists) dir.create({ intermediates: true, idempotent: true });
  return dir;
};

const childOf = (dir: Directory, name: string) => dir.list().find((e) => e.name === name);

function subdir(dir: Directory, name: string): Directory {
  const found = childOf(dir, name);
  if (found instanceof Directory) return found;
  return dir.createDirectory(name);
}

/** The "Stash backup" folder inside what the user picked (or the picked folder itself). */
function vaultRoot(uri: string, create: boolean): Directory | null {
  const picked = new Directory(uri);
  if (picked.name === VAULT_DIR_NAME || readable(picked, MANIFEST_NAME)) return picked;
  const found = childOf(picked, VAULT_DIR_NAME);
  if (found instanceof Directory) return found;
  return create ? picked.createDirectory(VAULT_DIR_NAME) : null;
}

const fileNames = (dir: Directory) => dir.list().filter((e): e is File => e instanceof File);

/** Where a file is written before it replaces `name` (same extension, so providers keep it). */
const pendingName = (name: string) => `next-${name}`;

/**
 * `name`, or the fully written copy that was about to replace it if a save stopped between
 * deleting the old file and renaming the new one.
 */
function readable(dir: Directory, name: string) {
  const f = childOf(dir, name) ?? childOf(dir, pendingName(name));
  return f instanceof File ? f : undefined;
}

/**
 * Replaces `name` with `text` without a moment where neither exists: the new text is written
 * in full under a temporary name first, and the old file is deleted only after that.
 */
async function writeText(dir: Directory, name: string, text: string) {
  const tmpName = pendingName(name);
  childOf(dir, tmpName)?.delete();
  const tmp = dir.createFile(tmpName, 'application/json');
  await tmp.write(text);
  childOf(dir, name)?.delete();
  try {
    tmp.rename(name);
  } catch (e) {
    // Provider can't rename: write the final file too. The temp copy stays until then, and
    // `readable` falls back to it.
    devWarn('[vault rename]', e);
    await dir.createFile(name, 'application/json').write(text);
    tmp.delete();
  }
}

/**
 * Copies a file into a folder under the same name, replacing one already there. The old copy
 * is set aside first and put back if the copy fails, so a failed copy never loses it.
 */
async function copyInto(src: File, dir: Directory) {
  const old = childOf(dir, src.name);
  const asideName = `${src.name}.replaced`;
  let aside: File | undefined;
  if (old instanceof File) {
    childOf(dir, asideName)?.delete();
    try {
      old.rename(asideName);
      aside = old;
    } catch {
      old.delete();
    }
  }
  try {
    await copyFile(src, dir);
    aside?.delete();
  } catch (e) {
    if (aside && !childOf(dir, src.name)) aside.rename(src.name);
    throw e;
  }
}

async function copyFile(src: File, dir: Directory) {
  try {
    await src.copy(dir);
    if (childOf(dir, src.name)) return;
  } catch (e) {
    devWarn('[vault copy]', e);
  }
  // Some document providers refuse a direct copy: write the bytes instead (small files only).
  if ((src.size ?? 0) > MEMORY_COPY_MAX) throw new Error(`Couldn't copy ${src.name}`);
  const bytes = await src.bytes();
  childOf(dir, src.name)?.delete();
  await dir.createFile(src.name, null).write(bytes);
}

function localIndex(): FileIndex {
  const out: FileIndex = {};
  for (const folder of FILE_FOLDERS) {
    for (const f of fileNames(localDir(folder))) {
      const info = f.info();
      out[entryKey(folder, f.name)] = { size: info.size ?? 0, mtime: info.modificationTime ?? 0 };
    }
  }
  return out;
}

function presentKeys(root: Directory): Set<string> {
  const keys = new Set<string>();
  for (const folder of FILE_FOLDERS) {
    const dir = childOf(root, folder);
    if (dir instanceof Directory) for (const f of fileNames(dir)) keys.add(entryKey(folder, f.name));
  }
  return keys;
}

async function readManifest(root: Directory): Promise<Manifest | null> {
  const f = readable(root, MANIFEST_NAME);
  return f ? parseManifest(await f.text()) : null;
}

const errorText = (e: unknown) =>
  /permission|security|denied/i.test(String(e))
    ? "Stash can't write to the backup folder any more. Choose it again."
    : "Couldn't save the backup. Stash will try again after the next change.";

// --- Backup ---------------------------------------------------------------------------------

let running: Promise<void> | null = null;
let again = false;

/** Saves a backup now (incremental). Safe to call while one runs: it runs once more after. */
export function backupNow(): Promise<void> {
  if (running) {
    again = true;
    return running;
  }
  running = (async () => {
    try {
      do {
        again = false;
        await saveOnce();
      } while (again);
    } finally {
      running = null;
    }
  })();
  return running;
}

async function saveOnce() {
  const { vaultOn, vaultUri, setVaultSavedAt } = useSettings.getState();
  if (!vaultOn || !vaultUri || Platform.OS !== 'android') return;
  useVault.setState({ busy: 'saving' });
  try {
    const root = vaultRoot(vaultUri, true)!;
    const prev = await readManifest(root);
    const data = await dumpTables();
    // Never replace a backup that has items with an empty stash (a fresh install pointed at
    // its old folder before restoring).
    if (prev && prev.counts.items > 0 && data.bookmarks.length === 0 && data.highlights.length === 0) {
      useVault.setState({
        busy: null,
        error: `This folder has a backup with ${prev.counts.items} items. Restore it first, or choose another folder.`,
      });
      return;
    }
    const plan = diffFiles(localIndex(), prev?.files ?? {}, presentKeys(root));
    const next = { ...plan.next };
    const dirs = { files: subdir(root, 'files'), thumbs: subdir(root, 'thumbs') };
    for (const key of plan.copy) {
      const { folder, name } = splitKey(key);
      try {
        await copyInto(new File(localDir(folder), name), dirs[folder]);
      } catch (e) {
        devWarn('[vault]', key, e);
        delete next[key]; // not in the folder: tried again next time
      }
    }
    for (const key of plan.remove) {
      const { folder, name } = splitKey(key);
      childOf(dirs[folder], name)?.delete();
    }
    const json = JSON.stringify(data);
    await writeText(root, DB_NAME, json);
    const manifest: Manifest = {
      app: VAULT_APP,
      format: VAULT_FORMAT,
      savedAt: new Date().toISOString(),
      appVersion,
      schema: SCHEMA,
      counts: { items: data.bookmarks.length, highlights: data.highlights.length, feeds: data.feeds.length },
      db: { name: DB_NAME, size: json.length },
      files: next,
      settings: pickSettings(Storage.getItemSync('stash.settings')),
    };
    // Written last: a backup interrupted halfway still has the previous, complete manifest.
    await writeText(root, MANIFEST_NAME, JSON.stringify(manifest));
    setVaultSavedAt(Date.now());
    useVault.setState({ busy: null, error: null });
  } catch (e) {
    devWarn('[vault backup]', e);
    useVault.setState({ busy: null, error: errorText(e) });
  }
}

// --- Automatic backups ------------------------------------------------------------------------

let firstChangeAt: number | null = null;
let timer: ReturnType<typeof setTimeout> | undefined;
let started = false;

function active() {
  const s = useSettings.getState();
  return s.vaultOn && !!s.vaultUri && Platform.OS === 'android';
}

function flush() {
  clearTimeout(timer);
  if (firstChangeAt == null) return;
  firstChangeAt = null;
  void backupNow();
}

function changed() {
  if (!active()) return;
  const now = Date.now();
  firstChangeAt ??= now;
  clearTimeout(timer);
  const delay = nextBackupDelay({
    firstChangeAt,
    now,
    quiet: QUIET,
    maxWait: MAX_WAIT,
    lastSavedAt: useSettings.getState().vaultSavedAt,
    minGap: MIN_GAP,
  });
  timer = setTimeout(flush, delay);
}

/** Call once at startup: watches user tables and saves pending changes when the app leaves. */
export function startVault() {
  if (started) return;
  started = true;
  addDatabaseChangeListener((e) => {
    if (USER_TABLES.has(e.tableName)) changed();
  });
  AppState.addEventListener('change', (state) => {
    if (state === 'background') flush();
  });
}

// --- Choosing a folder and restoring --------------------------------------------------------

/** Folder picker. Returns the folder and the backup already in it, if any; null if cancelled. */
export async function chooseFolder(): Promise<{ uri: string; backup: Manifest | null } | null> {
  let picked: Directory;
  try {
    picked = await keepUnlocked(() => Directory.pickDirectoryAsync());
  } catch {
    return null; // cancelled
  }
  const root = vaultRoot(picked.uri, false);
  return { uri: picked.uri, backup: root ? await readManifest(root) : null };
}

/** Saves the folder as the backup place and starts backing up there. */
export function setBackupFolder(uri: string) {
  const s = useSettings.getState();
  s.setVaultUri(uri);
  s.setVaultOn(true);
  useVault.setState({ error: null });
  void backupNow();
}

/**
 * Restores the backup in a folder into this stash: files first (so items find them), then
 * the rows (existing items stay as they are), then the appearance settings. Returns the
 * number of items in the backup.
 */
export async function restoreFrom(uri: string): Promise<number> {
  const root = vaultRoot(uri, false);
  const manifest = root ? await readManifest(root) : null;
  if (!root || !manifest) throw new Error("There's no Stash backup in that folder.");
  if (manifest.schema > SCHEMA) throw new Error('This backup is from a newer Stash. Update the app first.');
  useVault.setState({ busy: 'restoring' });
  try {
    const local = new Map(Object.entries(localIndex()).map(([k, v]) => [k, v.size]));
    for (const key of restoreList(manifest.files, presentKeys(root), local)) {
      const { folder, name } = splitKey(key);
      const dir = childOf(root, folder);
      const src = dir instanceof Directory ? childOf(dir, name) : undefined;
      if (!(src instanceof File)) continue;
      try {
        await copyInto(src, localDir(folder));
      } catch (e) {
        devWarn('[vault restore file]', key, e);
      }
    }
    const dataFile = readable(root, DB_NAME);
    if (!dataFile) throw new Error('The backup is missing its data file.');
    const data = JSON.parse(await dataFile.text());
    // Rows store absolute paths; this install's folder can differ.
    const roots = { files: localDir('files').uri, thumbs: localDir('thumbs').uri };
    if (Array.isArray(data.bookmarks)) {
      data.bookmarks = data.bookmarks.map((b: Record<string, unknown>) => ({
        ...b,
        filePath: rebasePath(b.filePath as string | null, roots),
        thumbPath: rebasePath(b.thumbPath as string | null, roots),
      }));
    }
    const count = await importData(data);
    applySettings(manifest.settings);
    invalidateQueries();
    return count;
  } finally {
    useVault.setState({ busy: null });
  }
}

/** Puts back the appearance / reading preferences saved with a backup (type-checked). */
function applySettings(saved: Record<string, unknown> | undefined) {
  if (!saved) return;
  const current = useSettings.getState() as unknown as Record<string, unknown>;
  const patch: Record<string, unknown> = {};
  for (const k of RESTORABLE_SETTINGS) {
    const v = saved[k];
    if (v !== undefined && (typeof v === typeof current[k] || (k === 'seedColor' && (v === null || typeof v === 'string')))) patch[k] = v;
  }
  useSettings.setState(patch);
}
