import { router, useLocalSearchParams } from 'expo-router';
import { useRef, useState } from 'react';
import { Keyboard, ScrollView, StyleSheet, TextInput, View } from 'react-native';

import { useDbQuery } from '@/db/hooks';
import { createDir, getDir, updateDir } from '@/db/repo';
import type { Dir } from '@/db/schema';
import { dirIcon, dirSeed } from '@/features/folders/model';
import { useCollections } from '@/features/stash/queries';
import { haptic } from '@/motion/haptics';
import { useAppTheme } from '@/theme/AppTheme';
import { COLLECTION_SEEDS, collectionTones } from '@/theme/palette';
import { FONT_FAMILY, Type } from '@/theme/type';
import { Button } from '@/ui/Button';
import { Chip } from '@/ui/Chip';
import { Ico } from '@/ui/Ico';
import { PressableSurface } from '@/ui/PressableSurface';
import { Sheet, SheetScrollView } from '@/ui/Sheet';
import { showSnackbar } from '@/ui/Snackbar';
import { Text } from '@/ui/Text';

/**
 * New folder (or edit one, with `?id=`). `parentId` makes it a subfolder; `collectionId`
 * starts it in that collection. A folder can sit in a collection or in none; its items can
 * come from any collection.
 */
export default function NewFolder() {
  const { id, parentId, collectionId } = useLocalSearchParams<{ id?: string; parentId?: string; collectionId?: string }>();
  const { data: dir, loading } = useDbQuery(() => (id ? getDir(id) : Promise.resolve(undefined)), [id], undefined);
  const { data: parent } = useDbQuery(() => (parentId ? getDir(parentId) : Promise.resolve(undefined)), [parentId], undefined);
  if (id && loading) return null;
  return (
    <Editor
      key={dir?.id ?? 'new'}
      dir={dir ?? null}
      parent={parent ?? null}
      initialCollection={dir ? dir.collectionId : (collectionId ?? parent?.collectionId ?? null)}
    />
  );
}

function Editor({ dir, parent, initialCollection }: { dir: Dir | null; parent: Dir | null; initialCollection: string | null }) {
  const { colors, dark } = useAppTheme();
  const { data: collections } = useCollections();
  const [name, setName] = useState(dir?.name ?? '');
  const [seed, setSeed] = useState<string | null>(dir?.color ?? null);
  const [collectionId, setCollectionId] = useState<string | null>(initialCollection);
  const tone = collectionTones(seed ?? dirSeed({ id: dir?.id ?? 'new', color: null }), dark);
  const editing = !!dir;
  const created = useRef<string | null>(null);
  const saving = useRef(false);

  const save = async (close: () => void) => {
    const n = name.trim();
    if (!n || saving.current) return;
    saving.current = true;
    Keyboard.dismiss();
    if (dir) {
      await updateDir(dir.id, { name: n, color: seed, collectionId });
      haptic.save();
      showSnackbar('Folder updated');
    } else {
      created.current = await createDir({ name: n, color: seed, parentId: parent?.id ?? null, collectionId });
      haptic.save();
    }
    close();
  };

  // Pop this sheet first, then open the new folder (see collection/new for why).
  const onDismiss = () => {
    Keyboard.dismiss();
    router.back();
    const newId = created.current;
    if (newId) setTimeout(() => router.push({ pathname: '/folder/[id]', params: { id: newId } }), 0);
  };

  return (
    <Sheet accessibilityLabel={editing ? 'Edit folder' : 'New folder'} onDismiss={onDismiss}>
      {(close) => (
        <View style={{ gap: 16, flexShrink: 1 }}>
          <View style={{ paddingHorizontal: 8 }}>
            <Text variant="headlineSmallEmphasized">{editing ? 'Edit folder' : parent ? 'New subfolder' : 'New folder'}</Text>
            {parent && !editing ? (
              <Text variant="bodyMedium" color="onSurfaceVariant" style={{ marginTop: 2 }}>
                {`Inside ${parent.name}`}
              </Text>
            ) : null}
          </View>

          <View style={[styles.field, { backgroundColor: colors.surfaceContainerHighest }]}>
            <View style={[styles.fieldIcon, { backgroundColor: tone.container }]}>
              <Ico name={dir ? dirIcon(dir) : 'folder'} size={20} color={tone.onContainer} />
            </View>
            <TextInput
              value={name}
              onChangeText={setName}
              autoFocus={!editing}
              placeholder="Folder name"
              placeholderTextColor={colors.onSurfaceVariant}
              returnKeyType="done"
              submitBehavior="blurAndSubmit"
              maxLength={60}
              accessibilityLabel="Folder name"
              style={{ flex: 1, color: colors.onSurface, fontFamily: FONT_FAMILY, ...Type.bodyLarge, paddingVertical: 0 }}
            />
          </View>

          <SheetScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ gap: 12 }}>
            <Text variant="titleSmallEmphasized" color="primary" style={{ paddingHorizontal: 8 }}>
              Collection
            </Text>
            <View style={styles.chips}>
              <Chip label="None" selected={collectionId === null} onPress={() => setCollectionId(null)} />
              {collections.map((c) => (
                <Chip key={c.id} label={c.name} selected={collectionId === c.id} onPress={() => setCollectionId(c.id)} />
              ))}
            </View>
            <Text variant="bodySmall" color="onSurfaceVariant" style={{ paddingHorizontal: 8 }}>
              The folder shows up in that collection. Items inside can still come from any collection.
            </Text>

            <Text variant="titleSmallEmphasized" color="primary" style={{ paddingHorizontal: 8, marginTop: 4 }}>
              Color
            </Text>
            <ScrollView
              horizontal
              showsHorizontalScrollIndicator={false}
              keyboardShouldPersistTaps="handled"
              style={{ flexGrow: 0, flexShrink: 0 }}
              contentContainerStyle={{ gap: 10, paddingHorizontal: 4, paddingVertical: 2 }}
            >
              {COLLECTION_SEEDS.map((s) => {
                const selected = s === seed;
                return (
                  <PressableSurface
                    key={s}
                    corner={selected ? 14 : 22}
                    pressedScale={0.9}
                    onPress={() => setSeed(selected ? null : s)}
                    accessibilityRole="radio"
                    accessibilityState={{ checked: selected }}
                    accessibilityLabel="Color"
                    style={[styles.swatch, { backgroundColor: collectionTones(s, dark).container, borderColor: selected ? colors.onSurface : 'transparent' }]}
                  >
                    {selected && <Ico name="check" size={20} color={colors.onSurface} />}
                  </PressableSurface>
                );
              })}
            </ScrollView>
          </SheetScrollView>

          <Button label={editing ? 'Save' : 'Create folder'} icon={editing ? 'check' : 'createNewFolder'} disabled={!name.trim()} onPress={() => void save(close)} />
        </View>
      )}
    </Sheet>
  );
}

const styles = StyleSheet.create({
  field: { height: 56, borderRadius: 28, paddingLeft: 8, paddingRight: 20, flexDirection: 'row', alignItems: 'center', gap: 12 },
  fieldIcon: { width: 40, height: 40, borderRadius: 20, alignItems: 'center', justifyContent: 'center' },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, paddingHorizontal: 4 },
  swatch: { width: 44, height: 44, borderWidth: 2, alignItems: 'center', justifyContent: 'center' },
});
