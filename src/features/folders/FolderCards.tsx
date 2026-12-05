import { Image } from 'expo-image';
import { router } from 'expo-router';
import { StyleSheet, View } from 'react-native';
import { ScrollView as GHScrollView } from 'react-native-gesture-handler';

import type { DirNode } from '@/db/repo';
import { useAppTheme } from '@/theme/AppTheme';
import { collectionTones } from '@/theme/palette';
import { Layout } from '@/theme/tokens';
import { Ico } from '@/ui/Ico';
import { PressableSurface } from '@/ui/PressableSurface';
import { Text } from '@/ui/Text';
import { TransformCard } from '@/ui/TransformCard';

import { dirIcon, dirSeed, dirSummary } from './model';

/**
 * Folder card: tonal container with a folder tab on top, icon, name, counts and (when it has
 * one) the collection it belongs to. Up to three cover thumbnails peek in the corner.
 * Opens the folder with a container transform.
 */
export function FolderCard({ d, width, height = 132 }: { d: DirNode; width?: number; height?: number }) {
  const { dark } = useAppTheme();
  const tone = collectionTones(dirSeed(d), dark);
  return (
    <View style={[{ height: height + TAB_H }, width ? { width } : { flex: 1 }]}>
      {/* The folder tab: a short rounded strip above the card's top-left corner. */}
      <View style={[styles.tab, { backgroundColor: tone.container }]} />
      <TransformCard
        href={`/folder/${d.id}`}
        color={tone.container}
        corners={[8, 24, 24, 24]}
        accessibilityLabel={`Folder ${d.name}, ${dirSummary(d)}${d.collectionName ? `, in ${d.collectionName}` : ''}`}
        style={{ height }}
        contentStyle={styles.card}
      >
        {d.covers.length > 0 && (
          <View style={styles.covers} pointerEvents="none">
            {d.covers.slice(0, 3).map((uri, i) => (
              <Image
                key={uri}
                source={{ uri }}
                contentFit="cover"
                style={[styles.cover, { right: i * 18, top: i * 6, borderColor: tone.container, zIndex: 3 - i }]}
              />
            ))}
          </View>
        )}
        <Ico name={dirIcon(d)} size={26} color={tone.onContainer} />
        <View>
          <Text variant="titleMediumEmphasized" color={tone.onContainer} numberOfLines={1}>
            {d.name}
          </Text>
          <Text variant="bodySmall" color={tone.onContainer} numberOfLines={1} style={{ marginTop: 2, opacity: 0.85 }}>
            {d.collectionName ? `${dirSummary(d)} · ${d.collectionName}` : dirSummary(d)}
          </Text>
        </View>
      </TransformCard>
    </View>
  );
}

/** The dashed "New folder" tile at the end of a folder grid or rail. */
export function NewFolderTile({
  width,
  height = 132,
  params,
}: {
  width?: number;
  height?: number;
  params?: { parentId?: string; collectionId?: string };
}) {
  const { colors } = useAppTheme();
  return (
    <View style={[{ height: height + TAB_H, paddingTop: TAB_H }, width ? { width } : { flex: 1 }]}>
      <PressableSurface
        corner={24}
        accessibilityRole="button"
        accessibilityLabel="New folder"
        onPress={() => router.push({ pathname: '/folder/new', params: params ?? {} })}
        style={[styles.newTile, { height, borderColor: colors.outlineVariant }]}
      >
        <Ico name="createNewFolder" size={26} color={colors.primary} />
        <Text variant="labelLargeEmphasized" color="primary">
          New folder
        </Text>
      </PressableSurface>
    </View>
  );
}

/** Folders two to a row, with a New folder tile last (Home, folder pages). */
export function FolderGrid({ dirs, newParams }: { dirs: DirNode[]; newParams?: { parentId?: string; collectionId?: string } }) {
  const cells: (DirNode | 'new')[] = [...dirs, 'new'];
  const rows: (DirNode | 'new')[][] = [];
  for (let i = 0; i < cells.length; i += 2) rows.push(cells.slice(i, i + 2));
  return (
    <View style={{ gap: Layout.gridGap, paddingHorizontal: Layout.gutter }}>
      {rows.map((row) => (
        <View key={row.map((c) => (c === 'new' ? 'new' : c.id)).join('|')} style={{ flexDirection: 'row', gap: Layout.gridGap }}>
          {row.map((c) => (c === 'new' ? <NewFolderTile key="new" params={newParams} /> : <FolderCard key={c.id} d={c} />))}
          {row.length === 1 && <View style={{ flex: 1 }} />}
        </View>
      ))}
    </View>
  );
}

/** One horizontal rail of folders (collection pages), with New folder at the end. */
export function FolderRail({ dirs, newParams }: { dirs: DirNode[]; newParams?: { parentId?: string; collectionId?: string } }) {
  return (
    <GHScrollView
      horizontal
      showsHorizontalScrollIndicator={false}
      contentContainerStyle={{ gap: Layout.gridGap, paddingHorizontal: Layout.gutter }}
    >
      {dirs.map((d) => (
        <FolderCard key={d.id} d={d} width={168} height={112} />
      ))}
      <NewFolderTile width={128} height={112} params={newParams} />
    </GHScrollView>
  );
}

const TAB_H = 10;

const styles = StyleSheet.create({
  tab: { width: 56, height: TAB_H + 8, borderTopLeftRadius: 10, borderTopRightRadius: 10, marginBottom: -8 },
  card: { padding: 16, justifyContent: 'space-between', overflow: 'hidden' },
  covers: { position: 'absolute', right: 12, top: 12, width: 84, height: 52 },
  cover: { position: 'absolute', width: 44, height: 44, borderRadius: 12, borderWidth: 2 },
  newTile: {
    flex: 1,
    borderWidth: 1.5,
    borderStyle: 'dashed',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 6,
    backgroundColor: 'transparent',
  },
});
