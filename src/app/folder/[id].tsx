import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { Share, StyleSheet, View } from 'react-native';
import Animated, { useAnimatedScrollHandler, useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { useDbQuery } from '@/db/hooks';
import { deleteDir, dirMoveTargets, dirPath, type DirOption, updateDir } from '@/db/repo';
import { ItemRow, ItemTile } from '@/features/collections/ItemViews';
import { FolderRow, FolderTile } from '@/features/folders/FolderCards';
import { FolderPicker } from '@/features/folders/FolderPicker';
import { dirIcon, dirSeed } from '@/features/folders/model';
import { bookmarkKey, ItemSelection } from '@/features/select/ItemSelection';
import { SelectionScope, useSelectionMode, useSelectionStore } from '@/features/select/store';
import { type FeedFilter, matchesFilter } from '@/features/stash/model';
import { useCollections, useFeed } from '@/features/stash/queries';
import { plural } from '@/lib/format';
import { haptic } from '@/motion/haptics';
import { enterRiseAt, exitShrink, reflow } from '@/motion/layout';
import { TransitionScreen, useTransitionClose } from '@/motion/transition/TransitionScreen';
import { Shape } from '@/shapes/Shape';
import { useAppTheme } from '@/theme/AppTheme';
import { collectionTones } from '@/theme/palette';
import { Layout } from '@/theme/tokens';
import { ActionSheet } from '@/ui/ActionSheet';
import { BackPill, HeroIconButton } from '@/ui/BackPill';
import { Button } from '@/ui/Button';
import { ButtonGroup } from '@/ui/ButtonGroup';
import { EmptyState } from '@/ui/EmptyState';
import { TOOLBAR_CLEARANCE } from '@/ui/FloatingToolbar';
import { Ico } from '@/ui/Ico';
import { IconButton } from '@/ui/IconButton';
import { PressableSurface } from '@/ui/PressableSurface';
import { showSnackbar } from '@/ui/Snackbar';
import { Text } from '@/ui/Text';

const FILTERS: { key: FeedFilter; label: string }[] = [
  { key: 'all', label: 'All' },
  { key: 'links', label: 'Links' },
  { key: 'pdfs', label: 'PDFs' },
  { key: 'notes', label: 'Notes' },
];

export default function FolderScreen() {
  const { origin } = useLocalSearchParams<{ origin?: string }>();
  return (
    <TransitionScreen kind="container" origin={origin}>
      <FolderBody />
    </TransitionScreen>
  );
}

/**
 * A folder: its path, subfolders, and the items in it (from any collection). Add saves
 * straight into this folder; long-press items to move them out or elsewhere.
 */
function FolderBody() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { colors, dark } = useAppTheme();
  const insets = useSafeAreaInsets();
  const close = useTransitionClose();
  const { data: path, loading } = useDbQuery(() => dirPath(id), [id], []);
  const dir = path.at(-1);
  const { data: collections } = useCollections();
  // Subfolders are listed first among the items, like in a file manager.
  const { data: feed } = useFeed({ dirId: id }, { highlights: 'none', folders: { parentId: id } });
  const [filter, setFilter] = useState<FeedFilter>('all');
  const [grid, setGrid] = useState(false);
  const [menu, setMenu] = useState(false);
  const [moving, setMoving] = useState<DirOption[] | null>(null);
  const tone = collectionTones(dirSeed(dir ?? { id, color: null }), dark);

  const all = feed.flatMap((f) => (f.kind === 'bookmark' ? [f.item] : []));
  const items = feed.flatMap((f) => (f.kind === 'bookmark' && matchesFilter(f, filter) ? [f.item] : []));
  const subdirs = feed.flatMap((f) => (f.kind === 'folder' ? [f.dir] : []));
  type Entry = { kind: 'dir'; d: (typeof subdirs)[number] } | { kind: 'item'; b: (typeof items)[number] };
  const entries: Entry[] = [
    ...(filter === 'all' ? subdirs : []).map((d): Entry => ({ kind: 'dir', d })),
    ...items.map((b): Entry => ({ kind: 'item', b })),
  ];
  const entryKey = (e: Entry) => (e.kind === 'dir' ? `d:${e.d.id}` : e.b.id);
  const selection = useSelectionStore();
  const { active: selecting } = useSelectionMode(selection, items.map((b) => bookmarkKey(b.id)));
  const collection = dir?.collectionId ? collections.find((c) => c.id === dir.collectionId) : undefined;
  const fromCollections = new Set(all.map((b) => b.folderId).filter(Boolean)).size;
  const summary = [
    plural(all.length, 'item'),
    subdirs.length ? plural(subdirs.length, 'folder') : null,
    fromCollections > 1 ? `from ${fromCollections} collections` : null,
  ]
    .filter(Boolean)
    .join(' · ');

  const scrollY = useSharedValue(0);
  const onScroll = useAnimatedScrollHandler((e) => scrollY.set(e.contentOffset.y));
  const decor = useAnimatedStyle(() => ({ transform: [{ translateY: scrollY.get() * 0.5 }, { rotate: `${scrollY.get() * 0.08}deg` }] }));

  if (!dir) {
    return loading ? null : (
      <View style={{ flex: 1, backgroundColor: colors.surface, paddingTop: insets.top + 12 }}>
        <View style={{ paddingHorizontal: 12 }}>
          <BackPill label="Back" onPress={close} />
        </View>
        <EmptyState title="Folder not found" body="It may have been deleted." />
      </View>
    );
  }

  const share = () => {
    const text = [dir.name, ...all.map((b) => (b.url ? `${b.title}\n${b.url}` : b.title))].join('\n\n');
    void Share.share({ message: text, title: dir.name });
  };

  return (
    <View style={{ flex: 1, backgroundColor: colors.surface }}>
      <Animated.ScrollView
        onScroll={onScroll}
        scrollEventThrottle={16}
        contentContainerStyle={{ paddingBottom: (selecting ? TOOLBAR_CLEARANCE : 48) + insets.bottom }}
      >
        <View style={[styles.hero, { backgroundColor: tone.container, paddingTop: insets.top }]}>
          <Animated.View style={[styles.decor, decor]} pointerEvents="none">
            <Shape name="cookie9Sided" size={300} color={tone.accent} />
          </Animated.View>
          <View style={styles.heroBar}>
            <BackPill label="Back" onPress={close} onHero={tone.onContainer} />
            <HeroIconButton icon="moreVert" label="Folder options" onPress={() => setMenu(true)} onHero={tone.onContainer} />
          </View>
          <View style={styles.heroText}>
            <Crumbs
              path={path}
              collection={collection ? { id: collection.id, name: collection.name } : undefined}
              color={tone.onContainer}
            />
            <View style={[styles.heroIcon, { backgroundColor: tone.onContainer }]}>
              <Ico name={dirIcon(dir)} size={26} color={tone.container} />
            </View>
            <Text variant="displaySmallEmphasized" color={tone.onContainer} numberOfLines={2} style={{ marginTop: 14 }} accessibilityRole="header">
              {dir.name}
            </Text>
            <Text variant="labelLarge" color={tone.onContainer} style={{ marginTop: 4 }}>
              {summary}
            </Text>
          </View>
        </View>

        <View style={styles.actions}>
          <Button
            label="Add"
            icon="add"
            height={52}
            corners={[26, 10, 10, 26]}
            grow
            onPress={() => router.push({ pathname: '/capture', params: { dirId: dir.id, ...(dir.collectionId ? { folderId: dir.collectionId } : {}) } })}
          />
          <Button
            label="Subfolder"
            icon="createNewFolder"
            variant="tonal"
            height={52}
            corners={[10, 10, 10, 10]}
            grow
            onPress={() => router.push({ pathname: '/folder/new', params: { parentId: dir.id } })}
          />
          <IconButton icon="share" accessibilityLabel="Share folder" variant="tonal" size={52} corners={[10, 26, 26, 10]} onPress={share} />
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

        <SelectionScope value={selection}>
          <View style={{ paddingHorizontal: Layout.gutter }}>
            {entries.length === 0 ? (
              <EmptyState
                title="Nothing in this folder yet"
                body="Tap Add to save into it, or long-press items anywhere and choose Move to folder."
              />
            ) : grid ? (
              <View style={{ gap: Layout.gridGap }}>
                {pairs(entries).map((row, i) => (
                  <Animated.View
                    key={row.map(entryKey).join('|')}
                    layout={reflow}
                    entering={enterRiseAt(i)}
                    exiting={exitShrink}
                    style={{ flexDirection: 'row', gap: Layout.gridGap }}
                  >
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

      <ItemSelection store={selection} bookmarks={items} dirId={dir.id} />

      {menu && (
        <ActionSheet
          title={dir.name}
          onDismiss={() => setMenu(false)}
          actions={[
            { label: 'Edit folder', icon: 'edit', onPress: () => router.push({ pathname: '/folder/new', params: { id: dir.id } }) },
            {
              label: 'Move into another folder',
              icon: 'driveFileMove',
              onPress: () => void dirMoveTargets(dir.id).then(setMoving),
            },
            {
              label: 'Delete folder',
              icon: 'delete',
              destructive: true,
              onPress: () => {
                void deleteDir(dir.id).then(() => {
                  haptic.remove();
                  showSnackbar(`Deleted ${dir.name}. Its items stay in your stash.`);
                  close();
                });
              },
            },
          ]}
        />
      )}

      {moving && (
        <FolderPicker
          title="Move folder into"
          noneLabel="Top level (Home)"
          current={dir.parentId}
          options={moving}
          onDismiss={() => setMoving(null)}
          onPick={(to, name) => {
            const from = dir.parentId;
            void updateDir(dir.id, { parentId: to }).then(
              () =>
                showSnackbar(name ? `Moved into ${name}` : 'Moved to the top level', {
                  label: 'Undo',
                  onPress: () => void updateDir(dir.id, { parentId: from }),
                }),
              (e: unknown) => showSnackbar(e instanceof Error ? e.message : 'Couldn’t move the folder'),
            );
          }}
        />
      )}
    </View>
  );
}

/** "Collection › Parent › " above the title; each part opens its page. */
function Crumbs({
  path,
  collection,
  color,
}: {
  path: { id: string; name: string }[];
  collection?: { id: string; name: string };
  color: string;
}) {
  const parts: { key: string; label: string; href: string }[] = [
    ...(collection ? [{ key: `c:${collection.id}`, label: collection.name, href: `/collection/${collection.id}` }] : []),
    ...path.slice(0, -1).map((d) => ({ key: d.id, label: d.name, href: `/folder/${d.id}` })),
  ];
  if (!parts.length) return null;
  return (
    <View style={styles.crumbs}>
      {parts.map((p, i) => (
        <View key={p.key} style={{ flexDirection: 'row', alignItems: 'center' }}>
          {i > 0 && <Ico name="chevronRight" size={16} color={color} />}
          <PressableSurface
            corner={12}
            pressedScale={0.96}
            onPress={() => router.push(p.href as never)}
            accessibilityRole="link"
            accessibilityLabel={`Open ${p.label}`}
            style={{ paddingHorizontal: 6, paddingVertical: 4, backgroundColor: 'transparent' }}
          >
            <Text variant="labelLarge" color={color} numberOfLines={1} style={{ maxWidth: 140 }}>
              {p.label}
            </Text>
          </PressableSurface>
        </View>
      ))}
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
  heroText: { paddingHorizontal: 24, paddingTop: 20, paddingBottom: 24 },
  heroIcon: { width: 52, height: 52, borderRadius: 16, alignItems: 'center', justifyContent: 'center' },
  crumbs: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', marginLeft: -6, marginBottom: 12 },
  actions: { flexDirection: 'row', gap: 4, paddingHorizontal: Layout.gutter, paddingTop: 16 },
  filterRow: { flexDirection: 'row', alignItems: 'center', gap: 8, paddingHorizontal: Layout.gutter, paddingTop: 20, paddingBottom: 12 },
});
