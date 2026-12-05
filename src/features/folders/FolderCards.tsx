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
 * Folder card in the Home feed: a tonal card like the others (no fake tab), with the folder
 * icon tile, its collection, up to three cover thumbnails in a row, then name and counts.
 * Opens the folder with a container transform.
 */
export function FolderCard({ d }: { d: DirNode }) {
  const { dark } = useAppTheme();
  const tone = collectionTones(dirSeed(d), dark);
  return (
    <TransformCard
      href={`/folder/${d.id}`}
      color={tone.container}
      corner={28}
      accessibilityLabel={`Folder ${d.name}, ${dirSummary(d)}${d.collectionName ? `, in ${d.collectionName}` : ''}`}
      contentStyle={styles.card}
    >
      <View style={styles.cardTop}>
        <View style={[styles.iconTile, { backgroundColor: tone.onContainer }]}>
          <Ico name={dirIcon(d)} size={22} color={tone.container} />
        </View>
        {d.collectionName ? (
          <Text variant="labelMedium" color={tone.onContainer} numberOfLines={1} style={styles.collection}>
            {d.collectionName}
          </Text>
        ) : null}
      </View>
      {d.covers.length > 0 && (
        <View style={styles.covers} pointerEvents="none">
          {d.covers.slice(0, 3).map((uri) => (
            <Image key={uri} source={{ uri }} contentFit="cover" style={styles.cover} />
          ))}
        </View>
      )}
      <View>
        <Text variant="titleMediumEmphasized" color={tone.onContainer} numberOfLines={2}>
          {d.name}
        </Text>
        <Text variant="bodySmall" color={tone.onContainer} numberOfLines={1} style={{ marginTop: 2, opacity: 0.8 }}>
          {dirSummary(d)}
        </Text>
      </View>
    </TransformCard>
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

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 10 },
  rowArt: { width: 56, height: 56, borderRadius: 16, alignItems: 'center', justifyContent: 'center' },
  tileArt: { height: 96, alignItems: 'center', justifyContent: 'center' },
  card: { padding: 16, gap: 14, overflow: 'hidden' },
  cardTop: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  iconTile: { width: 44, height: 44, borderRadius: 14, alignItems: 'center', justifyContent: 'center' },
  collection: { flex: 1, textAlign: 'right', opacity: 0.8 },
  covers: { flexDirection: 'row', gap: 6 },
  cover: { flex: 1, maxWidth: 52, aspectRatio: 1, borderRadius: 12 },
});
