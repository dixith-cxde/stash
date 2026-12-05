import { useDbQuery } from '@/db/hooks';
import { type DirNode, type DirOption, dirTree, listDirs } from '@/db/repo';
import type { Dir } from '@/db/schema';
import { seedFor } from '@/features/stash/model';
import { plural } from '@/lib/format';
import type { IconName } from '@/theme/icons';

/** A folder's seed hue: its own color, else one picked from its id. */
export const dirSeed = (d: Pick<Dir, 'id' | 'color'>) => d.color ?? seedFor(`dir:${d.id}`);

export const dirIcon = (d: Pick<Dir, 'icon'>): IconName => (d.icon as IconName | null) ?? 'folder';

/** "4 items · 2 folders" */
export function dirSummary(d: Pick<DirNode, 'itemCount' | 'childCount'>): string {
  const parts = [plural(d.itemCount, 'item')];
  if (d.childCount) parts.push(plural(d.childCount, 'folder'));
  return parts.join(' · ');
}

/** Folders under a parent (null = top level), or the top folders of one collection. */
export function useDirs(opts: { parentId?: string | null; collectionId?: string }) {
  return useDbQuery(() => listDirs(opts), [opts.parentId, opts.collectionId], [] as DirNode[]);
}

export function useDirTree() {
  return useDbQuery(dirTree, [], [] as DirOption[]);
}

/** Name for a folder made from a batch of files saved together. */
export function batchFolderName(names: string[], now = new Date()): string {
  const stems = names.map((n) => n.replace(/\.[^.]+$/, '').trim()).filter(Boolean);
  // Shared start of the file names ("Invoice 01", "Invoice 02" → "Invoice"), when it says something.
  let prefix = stems[0] ?? '';
  for (const s of stems.slice(1)) {
    let i = 0;
    while (i < prefix.length && i < s.length && prefix[i].toLowerCase() === s[i].toLowerCase()) i++;
    prefix = prefix.slice(0, i);
  }
  // Drop a half-shared counter and separators ("Invoice 0" of "Invoice 01", "Invoice 02").
  prefix = prefix.replace(/[\s._\-–—(#\d]+$/, '').trim();
  if (prefix.length >= 3) return prefix.slice(0, 60);
  const day = now.toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
  return `Files · ${day}`;
}
