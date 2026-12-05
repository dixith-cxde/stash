import { type ComponentRef, type ReactNode, type RefObject, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { BackHandler, ScrollView, StyleSheet, TextInput, View } from 'react-native';
import { useReanimatedKeyboardAnimation } from 'react-native-keyboard-controller';
import Animated, { useAnimatedStyle } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { MarkdownView } from '@/features/notes/MarkdownView';
import { applyFormat, type MdFormat, type Selection, smartEdit, useCaretAfterEdit } from '@/features/notes/format';
import { tasksIn, toggleTask } from '@/features/stash/model';
import { enterFade, enterRise, exitFade } from '@/motion/layout';
import { useAppTheme } from '@/theme/AppTheme';
import type { IconName } from '@/theme/icons';
import { FONT_FAMILY, MONO_FAMILY } from '@/theme/type';
import { BackPill } from '@/ui/BackPill';
import { Button } from '@/ui/Button';
import { Ico } from '@/ui/Ico';
import { IconButton } from '@/ui/IconButton';
import { Portal } from '@/ui/Portal';
import { PressableSurface } from '@/ui/PressableSurface';
import { Text } from '@/ui/Text';
import { Input } from '@/ui/Input';

type Tool = { label: string; icon?: IconName; glyph?: string; format: MdFormat };

/** Formatting actions: wrap the selection, or start the current line with a marker. */
const TOOLS: Tool[] = [
  { label: 'Heading', glyph: 'H', format: { line: '## ' } },
  { label: 'Bold', icon: 'formatBold', format: { wrap: ['**', '**'] } },
  { label: 'Italic', icon: 'formatItalic', format: { wrap: ['_', '_'] } },
  { label: 'Bulleted list', icon: 'formatListBulleted', format: { line: '- ' } },
  { label: 'Numbered list', icon: 'formatListNumbered', format: { line: '1. ' } },
  { label: 'Checklist', icon: 'checklist', format: { line: '- [ ] ' } },
  { label: 'Quote', icon: 'formatQuote', format: { line: '> ' } },
  { label: 'Code', icon: 'code', format: { wrap: ['`', '`'] } },
  { label: 'Web link', icon: 'link', format: { wrap: ['[', '](https://)'] } },
  { label: 'Link a saved item', glyph: '[[ ]]', format: { wrap: ['[[', ']]'] } },
];

/** Typing pauses longer than this start a new undo step. */
const UNDO_PAUSE = 700;
const UNDO_MAX = 100;
/** The parent hears about typing at most this often (it may re-render a whole sheet). */
const REPORT_DELAY = 250;
/** Only called from edit handlers, never while rendering. */
const clock = () => Date.now();

type Props = {
  /** Text when the writer opens; afterwards the writer owns it and reports through onChange. */
  initial: string;
  onChange: (md: string) => void;
  /** Top-left button: says where it goes ("Back to note"). It gets the final text. */
  backLabel: string;
  onBack: (md: string) => void;
  /** Shown small above the text, so the page says what is being written. */
  heading?: string;
  /** Extra top-bar content on the right (a "Saved" status). */
  status?: ReactNode;
};

/**
 * Full-screen Markdown writer, opened from a note's body (capture sheet and note editor).
 * The text field fills the screen above the keyboard and scrolls itself, so the caret always
 * stays in view; the formatting bar sits right on top of the keyboard. Enter continues lists,
 * pasted text is tidied, Undo / Redo walk the edit history, Preview shows the rendered note.
 * Renders in the root portal above everything; Back (gesture or button) returns.
 */
export function MarkdownWriter({ initial, onChange, backLabel, onBack, heading, status }: Props) {
  const { colors } = useAppTheme();
  const insets = useSafeAreaInsets();
  const keyboard = useReanimatedKeyboardAnimation();

  const [text, setText] = useState(initial);
  const [preview, setPreview] = useState(false);
  const textRef = useRef(initial);
  const sel = useRef<Selection>({ start: initial.length, end: initial.length });
  const input = useRef<ComponentRef<typeof TextInput>>(null);
  const placeCaret = useCaretAfterEdit(input, text);

  const undoStack = useRef<string[]>([]);
  const redoStack = useRef<string[]>([]);
  const lastEdit = useRef(0);
  const [, bump] = useState(0);

  const report = useRef<ReturnType<typeof setTimeout>>(undefined);
  const onChangeRef = useRef(onChange);
  useLayoutEffect(() => {
    onChangeRef.current = onChange;
  });

  const commit = (next: string, opts: { step?: boolean } = {}) => {
    const prev = textRef.current;
    if (next === prev) return;
    const now = clock();
    if (opts.step || now - lastEdit.current > UNDO_PAUSE || !undoStack.current.length) {
      undoStack.current = [...undoStack.current, prev].slice(-UNDO_MAX);
    }
    lastEdit.current = opts.step ? 0 : now;
    redoStack.current = [];
    textRef.current = next;
    setText(next);
    clearTimeout(report.current);
    report.current = setTimeout(() => onChangeRef.current(textRef.current), REPORT_DELAY);
  };

  const back = () => {
    clearTimeout(report.current);
    onChangeRef.current(textRef.current);
    onBack(textRef.current);
  };
  const backRef = useRef(back);
  useLayoutEffect(() => {
    backRef.current = back;
  });

  useEffect(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      backRef.current();
      return true;
    });
    return () => {
      sub.remove();
      clearTimeout(report.current);
    };
  }, []);

  const onType = (next: string) => {
    const edit = smartEdit(textRef.current, next, sel.current);
    if (edit) {
      sel.current = edit.selection;
      placeCaret(edit.selection);
      commit(edit.text, { step: true });
    } else commit(next);
  };

  const apply = (tool: Tool) => {
    const next = applyFormat(textRef.current, sel.current, tool.format);
    sel.current = next.selection;
    placeCaret(next.selection);
    commit(next.text, { step: true });
    input.current?.focus();
  };

  const walk = (from: RefObject<string[]>, to: RefObject<string[]>) => {
    const prev = from.current.pop();
    if (prev === undefined) return;
    to.current.push(textRef.current);
    textRef.current = prev;
    lastEdit.current = 0;
    setText(prev);
    bump((n) => n + 1);
    clearTimeout(report.current);
    report.current = setTimeout(() => onChangeRef.current(textRef.current), REPORT_DELAY);
  };

  // Above the keyboard when it is up, above the gesture bar when it is not.
  const lift = useAnimatedStyle(() => ({ paddingBottom: Math.max(insets.bottom, -keyboard.height.get()) }));

  return (
    <Portal>
      <Animated.View
        entering={enterRise}
        exiting={exitFade}
        accessibilityViewIsModal
        style={[StyleSheet.absoluteFill, { backgroundColor: colors.surface }]}
      >
        <Animated.View style={[{ flex: 1 }, lift]}>
          <View style={[styles.top, { paddingTop: insets.top + 8 }]}>
            <BackPill label={backLabel} onPress={back} />
            <View style={styles.status}>{status}</View>
            <IconButton icon="undo" accessibilityLabel="Undo" onPress={() => walk(undoStack, redoStack)} />
            <IconButton icon="redo" accessibilityLabel="Redo" onPress={() => walk(redoStack, undoStack)} />
          </View>

          <View style={styles.modeRow}>
            {heading ? (
              <Text variant="titleMediumEmphasized" numberOfLines={1} style={{ flex: 1 }}>
                {heading}
              </Text>
            ) : (
              <View style={{ flex: 1, flexDirection: 'row', alignItems: 'center', gap: 6 }}>
                <Ico name="markdown" size={18} color={colors.onSurfaceVariant} />
                <Text variant="labelLarge" color="onSurfaceVariant">
                  Markdown
                </Text>
              </View>
            )}
            <Button
              label={preview ? 'Edit' : 'Preview'}
              icon={preview ? 'edit' : 'visibility'}
              variant="tonal"
              size="s"
              height={40}
              onPress={() => setPreview((v) => !v)}
            />
          </View>

          {preview ? (
            <Animated.View key="preview" entering={enterFade} style={{ flex: 1 }}>
              <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ paddingHorizontal: 24, paddingBottom: 40 }}>
                {text.trim() ? (
                  <MarkdownView
                    markdown={text}
                    onToggleTask={(i) => {
                      const t = tasksIn(textRef.current)[i];
                      if (t) commit(toggleTask(textRef.current, t.line), { step: true });
                    }}
                  />
                ) : (
                  <Text variant="bodyLarge" color="onSurfaceVariant" style={{ marginTop: 16 }}>
                    Nothing written yet.
                  </Text>
                )}
              </ScrollView>
            </Animated.View>
          ) : (
            <Animated.View key="write" entering={enterFade} style={{ flex: 1 }}>
              {/* The field scrolls itself (no outer ScrollView): Android keeps the caret in view. */}
              <Input
                ref={input}
                multiline
                autoFocus
                value={text}
                onChangeText={onType}
                onSelectionChange={(e) => (sel.current = e.nativeEvent.selection)}
                placeholder={'Start writing…\n\n## Headings, **bold**, _italic_\n- lists and - [ ] tasks continue on Enter'}
                placeholderTextColor={colors.onSurfaceVariant}
                accessibilityLabel="Note text, Markdown"
                textAlignVertical="top"
                scrollEnabled
                style={[styles.field, { color: colors.onSurface }]}
              />
            </Animated.View>
          )}

          {!preview && (
            <View style={[styles.toolbarWrap, { borderTopColor: colors.outlineVariant, backgroundColor: colors.surfaceContainer }]}>
              <ScrollView
                horizontal
                keyboardShouldPersistTaps="always"
                showsHorizontalScrollIndicator={false}
                accessibilityRole="toolbar"
                accessibilityLabel="Formatting"
                contentContainerStyle={styles.toolbar}
              >
                {TOOLS.map((t) => (
                  <PressableSurface
                    key={t.label}
                    kind="button"
                    corner={14}
                    pressedCorner={22}
                    onPress={() => apply(t)}
                    accessibilityLabel={t.label}
                    style={[styles.tool, t.glyph && t.glyph.length > 1 && { paddingHorizontal: 12 }]}
                  >
                    {t.icon ? (
                      <Ico name={t.icon} size={22} color={colors.onSurface} />
                    ) : (
                      <Text
                        style={{
                          fontSize: 17,
                          fontWeight: '800',
                          fontFamily: t.glyph === '[[ ]]' ? MONO_FAMILY : FONT_FAMILY,
                          color: t.glyph === '[[ ]]' ? colors.primary : colors.onSurface,
                        }}
                      >
                        {t.glyph}
                      </Text>
                    )}
                  </PressableSurface>
                ))}
              </ScrollView>
            </View>
          )}
        </Animated.View>
      </Animated.View>
    </Portal>
  );
}

const styles = StyleSheet.create({
  top: { flexDirection: 'row', alignItems: 'center', gap: 4, paddingHorizontal: 12 },
  status: { flex: 1, flexDirection: 'row', alignItems: 'center', justifyContent: 'flex-end', gap: 6, paddingRight: 4 },
  modeRow: { flexDirection: 'row', alignItems: 'center', gap: 12, paddingLeft: 24, paddingRight: 16, paddingTop: 12, paddingBottom: 4 },
  field: {
    flex: 1,
    fontFamily: FONT_FAMILY,
    fontSize: 17,
    lineHeight: 27,
    paddingHorizontal: 24,
    paddingTop: 8,
    paddingBottom: 24,
    includeFontPadding: false,
  },
  toolbarWrap: { borderTopWidth: StyleSheet.hairlineWidth },
  toolbar: { alignItems: 'center', gap: 2, paddingHorizontal: 8, paddingVertical: 6 },
  tool: { minWidth: 44, height: 44, alignItems: 'center', justifyContent: 'center' },
});
