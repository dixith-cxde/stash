import { Image } from 'expo-image';
import { StyleSheet, View } from 'react-native';

import type { DirNode } from '@/db/repo';
import { useAppTheme } from '@/theme/AppTheme';
import { collectionTones } from '@/theme/palette';
import { Ico } from '@/ui/Ico';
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

/** A folder as a row in an item list (same size as ItemRow, next to files and links). */
export function FolderRow({ d }: { d: DirNode }) {
  const { colors, dark } = useAppTheme();
  const tone = collectionTones(dirSeed(d), dark);
  return (
    <TransformCard
      href={`/folder/${d.id}`}
      color={colors.surfaceContainer}
      corner={20}
      accessibilityLabel={`Folder ${d.name}, ${dirSummary(d)}`}
      contentStyle={styles.row}
    >
      <View style={[styles.rowArt, { backgroundColor: tone.container }]}>
        <Ico name={dirIcon(d)} size={26} color={tone.onContainer} />
      </View>
      <View style={{ flex: 1, minWidth: 0 }}>
        <Text variant="labelMedium" color="onSurfaceVariant" numberOfLines={1}>
          {`Folder · ${dirSummary(d)}`}
        </Text>
        <Text variant="labelLargeEmphasized" numberOfLines={1} style={{ marginTop: 2 }}>
          {d.name}
        </Text>
      </View>
      <Ico name="chevronRight" size={22} color={colors.onSurfaceVariant} />
    </TransformCard>
  );
}

/** A folder as a grid tile (same size as ItemTile). */
export function FolderTile({ d }: { d: DirNode }) {
  const { colors, dark } = useAppTheme();
  const tone = collectionTones(dirSeed(d), dark);
  return (
    <TransformCard
      href={`/folder/${d.id}`}
      color={colors.surfaceContainer}
      corner={24}
      accessibilityLabel={`Folder ${d.name}, ${dirSummary(d)}`}
      style={{ flex: 1 }}
    >
      <View style={[styles.tileArt, { backgroundColor: tone.container }]}>
        <Ico name={dirIcon(d)} size={40} color={tone.onContainer} />
      </View>
      <View style={{ paddingHorizontal: 12, paddingTop: 10, paddingBottom: 14 }}>
        <Text variant="labelMedium" color="onSurfaceVariant" numberOfLines={1} style={{ fontSize: 11 }}>
          {`Folder · ${dirSummary(d)}`}
        </Text>
        <Text variant="labelLarge" numberOfLines={2} style={{ fontWeight: '700', marginTop: 4, minHeight: 36 }}>
          {d.name}
        </Text>
      </View>
    </TransformCard>
  );
}

const TAB_H = 10;

const styles = StyleSheet.create({
  tab: { width: 56, height: TAB_H + 8, borderTopLeftRadius: 10, borderTopRightRadius: 10, marginBottom: -8 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 10 },
  rowArt: { width: 56, height: 56, borderRadius: 16, alignItems: 'center', justifyContent: 'center' },
  tileArt: { height: 96, alignItems: 'center', justifyContent: 'center' },
  card: { padding: 16, justifyContent: 'space-between', overflow: 'hidden' },
  covers: { position: 'absolute', right: 12, top: 12, width: 84, height: 52 },
  cover: { position: 'absolute', width: 44, height: 44, borderRadius: 12, borderWidth: 2 },
});
