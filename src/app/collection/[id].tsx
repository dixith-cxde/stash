import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { Share, StyleSheet, View } from 'react-native';
import Animated, { useAnimatedScrollHandler, useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { useDbQuery } from '@/db/hooks';
import { deleteFolder, getFolder, listTags, queryHighlights } from '@/db/repo';
import type { Bookmark, Folder, SmartFilter } from '@/db/schema';
import { HighlightCard, ItemRow, ItemTile } from '@/features/collections/ItemViews';
import { FolderRow, FolderTile } from '@/features/folders/FolderCards';
import { bookmarkKey, highlightKey, ItemSelection } from '@/features/select/ItemSelection';
import { SelectionScope, useSelectionMode, useSelectionStore } from '@/features/select/store';
import { type FeedFilter, folderIcon, folderSeed, matchesFilter, seedFor, TYPE_COUNT_LABEL } from '@/features/stash/model';
import { useFeed } from '@/features/stash/queries';
import { haptic } from '@/motion/haptics';
import { enterRiseAt, exitShrink, reflow } from '@/motion/layout';
import { TransitionScreen, useTransitionClose } from '@/motion/transition/TransitionScreen';
import { Shape } from '@/shapes/Shape';
import { useAppTheme } from '@/theme/AppTheme';
import type { IconName } from '@/theme/icons';
import { collectionTones, roleTones, type ThemeRole } from '@/theme/palette';
import { Layout } from '@/theme/tokens';
import { ActionSheet } from '@/ui/ActionSheet';
import { BackPill, HeroIconButton } from '@/ui/BackPill';
import { Button } from '@/ui/Button';
import { ButtonGroup } from '@/ui/ButtonGroup';
import { EmptyState } from '@/ui/EmptyState';
import { TOOLBAR_CLEARANCE } from '@/ui/FloatingToolbar';
import { Ico } from '@/ui/Ico';
import { IconButton } from '@/ui/IconButton';
import { showSnackbar } from '@/ui/Snackbar';
import { SortButton } from '@/ui/SortButton';
import { Text } from '@/ui/Text';

type Scope = {
  title: string;
  /** Fixed hue (folders, tags, highlights), or… */
  seed?: string;
  /** …a theme role, so the page follows Stash, wallpaper and custom colors (smart views). */
  role?: ThemeRole;
  icon: IconName;
  filter: SmartFilter;
  folder?: Folder;
  highlightsOnly?: boolean;
};

/**
 * Smart views live at /collection/all|pdfs|notes|highlights; anything else is a folder id.
 * Their colors come from the theme roles (matching the Library tiles), not fixed seeds.
 * Highlights keep the yellow marker hue.
 */
const SMART: Record<string, Omit<Scope, 'folder'>> = {
  all: { title: 'All items', role: 'primary', icon: 'gridView', filter: {} },
  pdfs: { title: 'PDFs', role: 'tertiary', icon: 'pictureAsPdf', filter: { types: ['pdf'] } },
  notes: { title: 'Notes', role: 'secondary', icon: 'markdown', filter: { types: ['text'] } },
  highlights: { title: 'Highlights', seed: '#776500', icon: 'inkHighlighter', filter: {}, highlightsOnly: true },
};

const FILTERS: { key: FeedFilter; label: string }[] = [
  { key: 'all', label: 'All' },
  { key: 'links', label: 'Links' },
  { key: 'pdfs', label: 'PDFs' },
  { key: 'notes', label: 'Notes' },
];

type ItemSort = 'recent' | 'name' | 'size' | 'unread';
const byRecent = (a: Bookmark, b: Bookmark) => b.createdAt.getTime() - a.createdAt.getTime();
const ITEM_SORTS: Record<ItemSort, { label: string; icon: IconName; by: (a: Bookmark, b: Bookmark) => number }> = {
  recent: { label: 'Recent', icon: 'schedule', by: byRecent },
  name: { label: 'Name', icon: 'title', by: (a, b) => a.title.localeCompare(b.title) },
  // Files by size, largest first; links and notes (no size) after them, newest first.
  size: { label: 'Size', icon: 'layers', by: (a, b) => (b.fileSize ?? -1) - (a.fileSize ?? -1) || byRecent(a, b) },
  unread: { label: 'Unread first', icon: 'markEmailUnread', by: (a, b) => Number(!!a.readAt) - Number(!!b.readAt) || byRecent(a, b) },
};
const ITEM_SORT_OPTIONS = (Object.keys(ITEM_SORTS) as ItemSort[]).map((key) => ({ key, label: ITEM_SORTS[key].label, icon: ITEM_SORTS[key].icon }));

export default function CollectionScreen() {
  const { origin } = useLocalSearchParams<{ origin?: string }>();
  return (
    <TransitionScreen kind="container" origin={origin}>
      <CollectionBody />
    </TransitionScreen>
  );
}

/** Tag pages live at /collection/tag-<tagId>: everything with that tag, in its own tone. */
const TAG_PREFIX = 'tag-';

function useScope(id: string) {
  const tagId = id.startsWith(TAG_PREFIX) ? id.slice(TAG_PREFIX.length) : null;
  const { data: folder, loading } = useDbQuery(
    () => (SMART[id] || tagId ? Promise.resolve(undefined) : getFolder(id)),
    [id],
    undefined,
  );
  const { data: tag } = useDbQuery(
    () => (tagId ? listTags().then((ts) => ts.find((t) => t.id === tagId) ?? null) : Promise.resolve(null)),
    [tagId],
    null,
  );
  if (SMART[id]) return { scope: SMART[id] as Scope, loading: false };
  if (tagId) {
    if (!tag) return { scope: null, loading: true };
    return { scope: { title: `#${tag.name}`, seed: seedFor(`tag:${tag.name}`), icon: 'sell' as IconName, filter: { tagIds: [tag.id] } }, loading: false };
  }
  if (!folder) return { scope: null, loading };
  return {
    scope: { title: folder.name, seed: folderSeed(folder), icon: folderIcon(folder), filter: { folderId: folder.id }, folder },
    loading,
  };
}

function CollectionBody() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { colors, dark } = useAppTheme();
  const insets = useSafeAreaInsets();
  const close = useTransitionClose();
  const { scope } = useScope(id);
  const tone = scope?.seed ? collectionTones(scope.seed, dark) : roleTones(colors, scope?.role ?? 'primary', dark);
  // A collection lists its folders among its items; what's inside them shows in the folder.
  const { data: feed } = useFeed(scope?.filter ?? { folderId: '__none__' }, {
    highlights: 'none',
    folders: scope?.folder ? { collectionId: scope.folder.id } : undefined,
  });
  const { data: hls } = useDbQuery(() => (scope?.highlightsOnly ? queryHighlights({ standalone: true }) : Promise.resolve([])), [scope?.highlightsOnly], []);
  const [filter, setFilter] = useState<FeedFilter>('all');
  const [grid, setGrid] = useState(false);
  const [menu, setMenu] = useState(false);
  const [sort, setSort] = useState<ItemSort>('recent');

  const items = feed.flatMap((f) => (f.kind === 'bookmark' && matchesFilter(f, filter) ? [f.item] : [])).sort(ITEM_SORTS[sort].by);
  const all = feed.flatMap((f) => (f.kind === 'bookmark' ? [f.item] : []));
  // Folders come first, like in a file manager; type filters show items only.
  const dirs = filter === 'all' ? feed.flatMap((f) => (f.kind === 'folder' ? [f.dir] : [])) : [];
  type Entry = { kind: 'dir'; d: (typeof dirs)[number] } | { kind: 'item'; b: (typeof items)[number] };
  const entries: Entry[] = [...dirs.map((d): Entry => ({ kind: 'dir', d })), ...items.map((b): Entry => ({ kind: 'item', b }))];
  const entryKey = (e: Entry) => (e.kind === 'dir' ? `d:${e.d.id}` : e.b.id);
  // Long press an item (or highlight) to select; the selection bar floats at the bottom.
  const selection = useSelectionStore();
  const shownHighlights = scope?.highlightsOnly ? hls : [];
  const { active: selecting } = useSelectionMode(selection, [...items.map((b) => bookmarkKey(b.id)), ...shownHighlights.map((h) => highlightKey(h.id))]);
  const counts = all.reduce<Record<string, number>>((acc, b) => ({ ...acc, [b.type]: (acc[b.type] ?? 0) + 1 }), {});
  const summary = scope?.highlightsOnly
    ? `${hls.length} highlights`
    : [
        `${all.length} item${all.length === 1 ? '' : 's'}`,
        ...(['pdf', 'text'] as const).filter((t) => counts[t]).map((t) => `${counts[t]} ${TYPE_COUNT_LABEL[t][counts[t] === 1 ? 0 : 1]}`),
      ].join(' · ');

  // Hero decoration drifts at half the scroll speed (parallax).
  const scrollY = useSharedValue(0);
  const onScroll = useAnimatedScrollHandler((e) => scrollY.set(e.contentOffset.y));
  const decor = useAnimatedStyle(() => ({ transform: [{ translateY: scrollY.get() * 0.5 }, { rotate: `${scrollY.get() * 0.08}deg` }] }));

  const share = () => {
    const text = [scope?.title, ...all.map((b) => (b.url ? `${b.title}\n${b.url}` : b.title))].join('\n\n');
    void Share.share({ message: text, title: scope?.title });
  };

  return (
    <View style={{ flex: 1, backgroundColor: colors.surface }}>
      <Animated.ScrollView onScroll={onScroll} scrollEventThrottle={16} contentContainerStyle={{ paddingBottom: (selecting ? TOOLBAR_CLEARANCE : 48) + insets.bottom }}>
        <View style={[styles.hero, { backgroundColor: tone.container, paddingTop: insets.top }]}>
          <Animated.View style={[styles.decor, decor]} pointerEvents="none">
            <Shape name={scope?.folder ? 'cookie9Sided' : 'clover4Leaf'} size={300} color={tone.accent} />
          </Animated.View>
          <View style={styles.heroBar}>
            <BackPill label="Back" onPress={close} onHero={tone.onContainer} />
            {scope?.folder && <HeroIconButton icon="moreVert" label="Collection options" onPress={() => setMenu(true)} onHero={tone.onContainer} />}
          </View>
          <View style={styles.heroText}>
            <View style={[styles.heroIcon, { backgroundColor: tone.onContainer }]}>
              <Ico name={scope?.icon ?? 'folder'} size={26} color={tone.container} />
            </View>
            <Text variant="displaySmallEmphasized" color={tone.onContainer} numberOfLines={2} style={{ marginTop: 14 }} accessibilityRole="header">
              {scope?.title ?? ''}
            </Text>
            <Text variant="labelLarge" color={tone.onContainer} style={{ marginTop: 4 }}>
              {summary}
            </Text>
          </View>
        </View>

        {!scope?.highlightsOnly && (
          <>
            <View style={styles.actions}>
              <Button
                label="Add"
                icon="add"
                height={52}
                corners={[26, 10, 10, 26]}
                grow
                onPress={() => router.push({ pathname: '/capture', params: scope?.folder ? { folderId: scope.folder.id } : {} })}
              />
              <Button
                label="New note"
                icon="edit"
                variant="tonal"
                height={52}
                corners={[10, 10, 10, 10]}
                grow
                onPress={() => router.push({ pathname: '/note/[id]/edit', params: { id: 'new', folderId: scope?.folder?.id ?? '' } })}
              />
              <IconButton icon="share" accessibilityLabel="Share collection" variant="tonal" size={52} corners={[10, 26, 26, 10]} onPress={share} />
            </View>

            <View style={styles.filterRow}>
              <View style={{ flex: 1 }}>
                <ButtonGroup items={FILTERS} value={filter} onChange={setFilter} accessibilityLabel="Filter by type" />
              </View>
              <IconButton
                icon={grid ? 'viewAgenda' : 'gridView'}
                accessibilityLabel={grid ? 'Show as list' : 'Show as grid'}
                variant="tonal"
                size={40}
                onPress={() => setGrid((g) => !g)}
              />
            </View>
            {all.length > 1 && (
              <View style={styles.sortRow}>
                <SortButton options={ITEM_SORT_OPTIONS} value={sort} onChange={setSort} />
              </View>
            )}
          </>
        )}

        <SelectionScope value={selection}>
        <View style={{ paddingHorizontal: Layout.gutter, paddingTop: scope?.highlightsOnly ? 16 : 0 }}>
          {scope?.highlightsOnly ? (
            hls.length ? (
              <View style={{ gap: 8 }}>
                {hls.map((h, i) => (
                  <Animated.View key={h.id} layout={reflow} entering={enterRiseAt(i)} exiting={exitShrink}>
                    <HighlightCard h={h} showSource />
                  </Animated.View>
                ))}
              </View>
            ) : (
              <EmptyState title="No highlights yet" body="Select text in any app and choose “Save to Stash”." />
            )
          ) : entries.length === 0 ? (
            <EmptyState title="Nothing here yet" body="Tap Add to save a link, note or file into this collection." />
          ) : grid ? (
            <View style={{ gap: Layout.gridGap }}>
              {pairs(entries).map((row, i) => (
                <Animated.View key={row.map(entryKey).join('|')} layout={reflow} entering={enterRiseAt(i)} exiting={exitShrink} style={{ flexDirection: 'row', gap: Layout.gridGap }}>
                  {row.map((e) => (e.kind === 'dir' ? <FolderTile key={entryKey(e)} d={e.d} /> : <ItemTile key={e.b.id} b={e.b} />))}
                  {row.length === 1 && <View style={{ flex: 1 }} />}
                </Animated.View>
              ))}
            </View>
          ) : (
            <View style={{ gap: 4 }}>
              {entries.map((e, i) => (
                <Animated.View key={entryKey(e)} layout={reflow} entering={enterRiseAt(i)} exiting={exitShrink}>
                  {e.kind === 'dir' ? <FolderRow d={e.d} /> : <ItemRow b={e.b} />}
                </Animated.View>
              ))}
            </View>
          )}
        </View>
        </SelectionScope>
      </Animated.ScrollView>

      <ItemSelection store={selection} bookmarks={items} highlights={shownHighlights} folderId={scope?.folder?.id} />

      {menu && scope?.folder && (
        <ActionSheet
          title={scope.title}
          onDismiss={() => setMenu(false)}
          actions={[
            {
              label: 'New folder',
              icon: 'createNewFolder',
              onPress: () => router.push({ pathname: '/folder/new', params: { collectionId: scope.folder!.id } }),
            },
            {
              label: 'Edit collection',
              icon: 'edit',
              onPress: () => router.push({ pathname: '/collection/new', params: { id: scope.folder!.id } }),
            },
            {
              label: 'Delete collection',
              icon: 'delete',
              destructive: true,
              onPress: () => {
                const f = scope.folder!;
                void deleteFolder(f.id).then(() => {
                  haptic.remove();
                  showSnackbar(`Deleted ${f.name}. Its items stay in your stash.`);
                  close();
                });
              },
            },
          ]}
        />
      )}
    </View>
  );
}

function pairs<T>(xs: T[]): T[][] {
  const out: T[][] = [];
  for (let i = 0; i < xs.length; i += 2) out.push(xs.slice(i, i + 2));
  return out;
}

const styles = StyleSheet.create({
  hero: { minHeight: 268, borderBottomLeftRadius: 40, borderBottomRightRadius: 40, overflow: 'hidden' },
  decor: { position: 'absolute', right: -90, top: -60 },
  heroBar: { flexDirection: 'row', justifyContent: 'space-between', paddingHorizontal: 12, paddingTop: 12 },
  heroText: { paddingHorizontal: 24, paddingTop: 28, paddingBottom: 24 },
  heroIcon: { width: 52, height: 52, borderRadius: 16, alignItems: 'center', justifyContent: 'center' },
  actions: { flexDirection: 'row', gap: 4, paddingHorizontal: Layout.gutter, paddingTop: 16 },
  sortRow: { flexDirection: 'row', justifyContent: 'flex-end', paddingHorizontal: Layout.gutter, paddingBottom: 12 },
  filterRow: { flexDirection: 'row', alignItems: 'center', gap: 8, paddingHorizontal: Layout.gutter, paddingTop: 20, paddingBottom: 12 },
});
