import { useState } from 'react';
import { TextInput, View } from 'react-native';

import { createDir, type DirOption } from '@/db/repo';
import { useAppTheme } from '@/theme/AppTheme';
import { collectionTones } from '@/theme/palette';
import { FONT_FAMILY, Type } from '@/theme/type';
import { Ico } from '@/ui/Ico';
import { IconButton } from '@/ui/IconButton';
import { PressableSurface } from '@/ui/PressableSurface';
import { Sheet, SheetScrollView } from '@/ui/Sheet';
import { Text } from '@/ui/Text';

import { dirIcon, dirSeed, useDirTree } from './model';

/**
 * Pick the folder for items (or for another folder): every folder as an indented tree, "No
 * folder" first, and a field to make a new folder right here and pick it.
 * `options` narrows the list (e.g. a folder can't move into its own subfolders).
 */
export function FolderPicker({
  title = 'Move to folder',
  current,
  options,
  noneLabel = 'No folder',
  onPick,
  onDismiss,
}: {
  title?: string;
  current: string | null;
  options?: DirOption[];
  noneLabel?: string;
  onPick: (dirId: string | null, name: string | null) => void;
  onDismiss: () => void;
}) {
  const { colors, dark } = useAppTheme();
  const { data: tree } = useDirTree();
  const list = options ?? tree;
  const [draft, setDraft] = useState('');

  return (
    <Sheet accessibilityLabel={title} onDismiss={onDismiss}>
      {(close) => {
        const pick = (id: string | null, name: string | null) => {
          onPick(id, name);
          close();
        };
        const create = async () => {
          const name = draft.trim();
          if (!name) return;
          const id = await createDir({ name });
          setDraft('');
          pick(id, name);
        };
        return (
          <View style={{ gap: 12, flexShrink: 1 }}>
            <Text variant="headlineSmallEmphasized" style={{ paddingHorizontal: 8 }}>
              {title}
            </Text>
            <View
              style={{
                height: 56,
                borderRadius: 28,
                paddingLeft: 20,
                paddingRight: 6,
                flexDirection: 'row',
                alignItems: 'center',
                backgroundColor: colors.surfaceContainerHighest,
              }}
            >
              <Ico name="createNewFolder" size={22} color={colors.onSurfaceVariant} />
              <TextInput
                value={draft}
                onChangeText={setDraft}
                placeholder="New folder"
                placeholderTextColor={colors.onSurfaceVariant}
                returnKeyType="done"
                onSubmitEditing={() => void create()}
                maxLength={60}
                accessibilityLabel="New folder name"
                style={{ flex: 1, marginLeft: 12, color: colors.onSurface, fontFamily: FONT_FAMILY, ...Type.bodyLarge, paddingVertical: 0 }}
              />
              {draft.trim() ? <IconButton icon="check" accessibilityLabel="Create folder" variant="filled" size={44} onPress={() => void create()} /> : null}
            </View>
            <SheetScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ gap: 4 }}>
              {[null, ...list].map((d) => {
                const selected = (d?.id ?? null) === current;
                const tone = d ? collectionTones(dirSeed(d), dark) : null;
                return (
                  <PressableSurface
                    key={d?.id ?? 'none'}
                    corner={20}
                    pressedScale={0.98}
                    onPress={() => pick(d?.id ?? null, d?.name ?? null)}
                    accessibilityState={{ selected }}
                    accessibilityLabel={d ? d.path : noneLabel}
                    style={{
                      height: 56,
                      flexDirection: 'row',
                      alignItems: 'center',
                      gap: 12,
                      paddingLeft: 10 + (d?.depth ?? 0) * 20,
                      paddingRight: 10,
                      backgroundColor: selected ? colors.secondaryContainer : 'transparent',
                    }}
                  >
                    <View
                      style={{
                        width: 40,
                        height: 40,
                        borderRadius: 14,
                        alignItems: 'center',
                        justifyContent: 'center',
                        backgroundColor: tone?.container ?? colors.surfaceContainerHighest,
                      }}
                    >
                      <Ico name={d ? dirIcon(d) : 'folderOpen'} size={20} color={tone?.onContainer ?? colors.onSurfaceVariant} />
                    </View>
                    <Text variant="labelLargeEmphasized" style={{ flex: 1 }} numberOfLines={1}>
                      {d ? d.name : noneLabel}
                    </Text>
                    {selected && <Ico name="check" size={22} color={colors.primary} />}
                  </PressableSurface>
                );
              })}
            </SheetScrollView>
          </View>
        );
      }}
    </Sheet>
  );
}
