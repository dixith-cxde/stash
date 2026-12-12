import * as DocumentPicker from 'expo-document-picker';
import { File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';

import { db } from '@/db/client';
import { isOwnFile } from '@/features/files/storage';
import {
  createBookmark,
  createFolder,
  ensureTag,
  findBookmarkByUrl,
  folderTree,
  queryBookmarks,
} from '@/db/repo';
import {
  bookmarks,
  dirs,
  bookmarkTags,
  feeds,
  folders,
  highlights,
  highlightTags,
  listItems,
  lists,
  tags,
} from '@/db/schema';
import { processPreviewQueue } from '@/features/preview/fetchPreview';

import { parseNetscapeBookmarks, toNetscapeHtml } from './netscape';
import { keepUnlocked } from '@/features/lock/lock';

const BACKUP_VERSION = 1;

async function shareTextFile(name: string, mimeType: string, contents: string) {
  const file = new File(Paths.cache, name);
  if (file.exists) file.delete();
  file.create();
  file.write(contents);
  await Sharing.shareAsync(file.uri, { mimeType, dialogTitle: name });
}

const stamp = () => new Date().toISOString().slice(0, 10);

/** Every user table as plain rows (feed articles are left out: they come back on refresh). */
export async function dumpTables() {
  return {
    app: 'stash',
    version: BACKUP_VERSION,
    exportedAt: new Date().toISOString(),
    folders: await db.select().from(folders),
    dirs: await db.select().from(dirs),
    bookmarks: await db.select().from(bookmarks),
    tags: await db.select().from(tags),
    bookmarkTags: await db.select().from(bookmarkTags),
    lists: await db.select().from(lists),
    listItems: await db.select().from(listItems),
    highlights: await db.select().from(highlights),
    highlightTags: await db.select().from(highlightTags),
    feeds: await db.select().from(feeds),
  };
}

/** Full JSON backup of every table (files themselves are not included). */
export async function exportJson() {
  await shareTextFile(`stash-backup-${stamp()}.json`, 'application/json', JSON.stringify(await dumpTables()));
}

export async function exportHtml() {
  const tree = await folderTree();
  const names = new Map(tree.map((f) => [f.id, f.path]));
  const items = (await queryBookmarks({}, 100_000)).filter((b) => b.url);
  const html = toNetscapeHtml(
    items.map((b) => ({
      url: b.url!,
      title: b.title,
      createdAt: b.createdAt,
      tags: b.tags.map((t) => t.name),
      folder: b.folderId ? names.get(b.folderId) : null,
      description: b.note ?? b.description,
    })),
  );
  await shareTextFile(`stash-bookmarks-${stamp()}.html`, 'text/html', html);
}

type Revive<T> = { [K in keyof T]: T[K] extends Date | null ? string | number | null : T[K] };
const reviveDates = <T extends Record<string, unknown>>(row: Revive<T>): T => {
  const out: Record<string, unknown> = { ...row };
  for (const k of ['createdAt', 'updatedAt', 'readAt', 'addedAt']) {
    if (out[k] != null) out[k] = new Date(out[k] as string);
  }
  return out as T;
};

const isWebUrl = (u: unknown) => typeof u === 'string' && /^https?:\/\//i.test(u);

/**
 * A backup file is untrusted input: keep only web links, and only file paths inside Stash's
 * own files/thumbs folders (anything else could point at the database, which Delete would
 * remove and Share would send out). Files from another phone don't exist here anyway.
 */
function sanitizeBookmark(row: Record<string, unknown>): Record<string, unknown> {
  return {
    ...row,
    url: isWebUrl(row.url) ? row.url : null,
    filePath: isOwnFile(row.filePath as string | null) ? row.filePath : null,
    thumbPath: isOwnFile(row.thumbPath as string | null) ? row.thumbPath : null,
  };
}

function sanitizeHighlight(row: Record<string, unknown>): Record<string, unknown> {
  return { ...row, sourceUrl: isWebUrl(row.sourceUrl) ? row.sourceUrl : null };
}

async function importJson(text: string) {
  return importData(JSON.parse(text));
}

/**
 * Adds a Stash backup's rows (from `dumpTables` or an exported JSON file). Rows already here
 * are kept as they are. Returns the number of items in the backup.
 */
export async function importData(data: Record<string, unknown[] | unknown> & { app?: unknown }): Promise<number> {
  if (data?.app !== 'stash') throw new Error('Not a Stash backup');
  const rows = (k: string) => (Array.isArray(data[k]) ? (data[k] as Record<string, unknown>[]) : undefined);
  let added = 0;
  await db.transaction(async (tx) => {
    const insert = async (table: Parameters<typeof tx.insert>[0], rows: Record<string, unknown>[] | undefined) => {
      if (!rows?.length) return;
      for (let i = 0; i < rows.length; i += 200) {
        await tx
          .insert(table)
          .values(rows.slice(i, i + 200).map((r) => reviveDates(r)) as never)
          .onConflictDoNothing();
      }
    };
    // Parents before children so foreign keys resolve.
    const sortedFolders = [...(rows('folders') ?? [])].sort((a, b) => (a.parentId ? 1 : 0) - (b.parentId ? 1 : 0));
    await insert(folders, sortedFolders);
    // Folders (dirs): parents first, so nested ones find theirs. A parent, collection or folder
    // that is in neither the backup nor this stash is dropped from the row (top level, no
    // collection, no folder) instead of failing the whole import on a foreign key.
    const dirRows = rows('dirs') ?? [];
    const knownDirs = new Set<unknown>([...(await tx.select({ id: dirs.id }).from(dirs)).map((d) => d.id), ...dirRows.map((d) => d.id)]);
    const knownCollections = new Set<unknown>((await tx.select({ id: folders.id }).from(folders)).map((f) => f.id));
    const placed = new Set<unknown>();
    const ordered: Record<string, unknown>[] = [];
    const place = (d: Record<string, unknown>, parentId: unknown) => {
      placed.add(d.id);
      ordered.push({
        ...d,
        parentId: parentId && knownDirs.has(parentId) ? parentId : null,
        collectionId: d.collectionId && knownCollections.has(d.collectionId) ? d.collectionId : null,
      });
    };
    const inBackup = new Set(dirRows.map((d) => d.id));
    let progressed = true;
    while (progressed) {
      progressed = false;
      for (const d of dirRows) {
        if (placed.has(d.id) || (d.parentId && inBackup.has(d.parentId) && !placed.has(d.parentId))) continue;
        place(d, d.parentId);
        progressed = true;
      }
    }
    // Whatever is left sits in a parent loop: break it by moving those folders to the top.
    for (const d of dirRows) if (!placed.has(d.id)) place(d, null);
    await insert(dirs, ordered);
    await insert(
      bookmarks,
      rows('bookmarks')?.map((b) => ({ ...sanitizeBookmark(b), dirId: b.dirId && knownDirs.has(b.dirId) ? b.dirId : null })),
    );
    await insert(bookmarkTags, rows('bookmarkTags'));
    await insert(listItems, rows('listItems'));
    await insert(highlights, rows('highlights')?.map(sanitizeHighlight));
    await insert(highlightTags, rows('highlightTags'));
    // Feeds come back without their fetch state, so the next refresh loads their articles.
    await insert(
      feeds,
      rows('feeds')
        ?.filter((f) => isWebUrl(f.url))
        .map((f) => ({ ...f, etag: null, lastModified: null, lastFetchedAt: null, lastError: null })),
    );
    added = rows('bookmarks')?.length ?? 0;
  });
  return added;
}

async function importHtml(text: string) {
  const items = parseNetscapeBookmarks(text);
  const folderIds = new Map<string, string>();
  const folderFor = async (path: string[]) => {
    let parentId: string | null = null;
    for (let i = 0; i < path.length; i++) {
      const key = path.slice(0, i + 1).join('/');
      let id = folderIds.get(key);
      if (!id) {
        id = await createFolder({ name: path[i], parentId });
        folderIds.set(key, id);
      }
      parentId = id;
    }
    return parentId;
  };
  let added = 0;
  for (const it of items) {
    if (await findBookmarkByUrl(it.url)) continue;
    const tagIds = [];
    for (const t of it.tags) tagIds.push(await ensureTag(t));
    await createBookmark({
      type: 'link',
      url: it.url,
      title: it.title,
      description: it.description,
      folderId: it.folderPath.length ? await folderFor(it.folderPath) : null,
      createdAt: it.addedAt,
      fetchStatus: 'pending',
      tagIds,
    });
    added++;
  }
  void processPreviewQueue();
  return added;
}

/** Imports a Stash JSON backup or any Netscape bookmarks HTML file. Returns items added. */
export async function importBackup(): Promise<number | null> {
  const res = await keepUnlocked(() => DocumentPicker.getDocumentAsync({
    type: ['application/json', 'text/html', 'text/plain', '*/*'],
    copyToCacheDirectory: true,
  }));
  if (res.canceled) return null;
  const text = await new File(res.assets[0].uri).text();
  return text.trimStart().startsWith('{') ? importJson(text) : importHtml(text);
}
