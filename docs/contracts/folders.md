# Contract: folders (branch `feat/folders`)

Work on folders happens on branch `feat/folders` in worktree `.claude/worktrees/folders`.
Other sessions currently edit the main checkout (settings split into `src/features/settings/`,
`src/ui/Input.tsx` / `TextField.tsx`, `BackPill.tsx`, input props in many screens). This
contract keeps the two from colliding.

## What folders are

- **Collections** stay as they are (table `folders`, `bookmarks.folder_id`). Naming is legacy.
- **Folders** are new: table `dirs`, column `bookmarks.dir_id`. UI calls them "Folder".
  - An item sits in at most one folder, independent of its collection, so one folder can hold
    items from several collections.
  - A folder may belong to a collection (`dirs.collection_id`, set null on collection delete)
    and may nest in another folder (`dirs.parent_id`).
  - Deleting a folder keeps its items (dir_id → null) and lifts its subfolders to its parent.
- Folders are listed among the items, like a file manager: Home's feed shows top-level
  folders first, next to links/notes/files; a collection's item list shows its folders; a
  folder page shows its subfolders. Items inside a listed folder show only inside it.
  Collections are unchanged (Home carousel, Library).

## Files owned by `feat/folders` (others: please don't edit)

- `src/db/schema.ts` (adds `dirs`, `bookmarks.dirId`, `SmartFilter.dirId`)
- `drizzle/0006_*` + `drizzle/meta/*` + `drizzle/migrations.js` (migration 0006 is taken)
- `src/db/repo.ts` "Folders (dirs)" section, `src/db/filters.ts` (`dirId` clause)
- `src/features/folders/**`, `src/app/folder/**`
- `src/features/stash/model.ts` + `queries.ts` (`FeedItem` kind `folder`, `useFeed` `folders` option)
- `src/app/(tabs)/index.tsx` (Home feed lists folders)
- `src/features/select/ItemSelection.tsx` (Move to folder action)
- `src/features/backup/backup.ts` (dumps/imports `dirs`)

## Small touches in files other sessions also edit (expect trivial merges)

- `src/app/_layout.tsx`: two `Stack.Screen` lines for `folder/[id]` and `folder/new`.
- `src/app/capture.tsx`: `dirId` param, and a "Put them in a new folder" switch when several
  files are picked (only in `FileFields` and `save()`; no input-component changes).
- `src/app/collection/[id].tsx`: folders listed in the item list; "New folder" in its menu.

## Rules for the others

- Don't add migration 0006 on another branch; take 0007 if one is needed, after rebasing.
- If you rename `TextField`/`Input` props, the folder screens use `TextField` the same way
  `collection/new.tsx` does on `main` today; update them when merging.
