import { useLocalSearchParams } from 'expo-router';
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';
import Animated from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { useDbQuery } from '@/db/hooks';
import { createBookmark, getBookmark, updateBookmark } from '@/db/repo';
import { OrganizeCard } from '@/features/detail/OrganizeCard';
import { MarkdownView } from '@/features/notes/MarkdownView';
import { MarkdownWriter } from '@/features/notes/MarkdownWriter';
import { tasksIn, toggleTask } from '@/features/stash/model';
import { haptic } from '@/motion/haptics';
import { enterFade, exitFade } from '@/motion/layout';
import { TransitionScreen, useTransitionClose } from '@/motion/transition/TransitionScreen';
import { LoadingIndicator } from '@/shapes/LoadingIndicator';
import { useAppTheme } from '@/theme/AppTheme';
import { FONT_FAMILY, Type } from '@/theme/type';
import { BackPill } from '@/ui/BackPill';
import { Button } from '@/ui/Button';
import { Ico } from '@/ui/Ico';
import { PressableSurface } from '@/ui/PressableSurface';
import { Text } from '@/ui/Text';
import { Input } from '@/ui/Input';

export default function EditNote() {
  return (
    <TransitionScreen kind="axisY">
      <Editor />
    </TransitionScreen>
  );
}

const SAVE_DELAY = 600;

function SaveStatus({ status }: { status: 'saving' | 'saved' }) {
  const { colors } = useAppTheme();
  return (
    <View style={styles.status} accessibilityLiveRegion="polite">
      {status === 'saving' ? (
        <LoadingIndicator size={22} accessibilityLabel="Saving" />
      ) : (
        <Animated.View entering={enterFade} exiting={exitFade}>
          <Ico name="cloudDone" size={18} color={colors.onSurfaceVariant} />
        </Animated.View>
      )}
      <Text variant="bodySmall" color="onSurfaceVariant" style={{ fontWeight: '600' }}>
        {status === 'saving' ? 'Saving…' : 'Saved'}
      </Text>
    </View>
  );
}

/**
 * Note editor (design: Editor artboard). The page holds the title, tags / collection and the
 * rendered body; tapping the body opens the full-screen Markdown writer (keyboard, toolbar,
 * Undo / Redo, Preview) with a "Back to note" button. Changes save automatically (debounced)
 * with a "Saving… / Saved" status.
 */
function Editor() {
  const { id, folderId } = useLocalSearchParams<{ id: string; folderId?: string }>();
  const { colors } = useAppTheme();
  const insets = useSafeAreaInsets();
  const close = useTransitionClose();
  const isNew = id === 'new';
  const [noteId, setNoteId] = useState<string | null>(isNew ? null : id);
  const { data: b, loading } = useDbQuery(() => (noteId ? getBookmark(noteId) : Promise.resolve(null)), [noteId], null);

  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [writing, setWriting] = useState(false);
  const [status, setStatus] = useState<'saving' | 'saved'>('saved');
  const ready = useRef(isNew);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
  // Latest values for saves that run after a render (timers, Back).
  const latest = useRef({ title: '', body: '' });
  useLayoutEffect(() => {
    latest.current = { title, body };
  });

  // Load the note once.
  useEffect(() => {
    if (ready.current || loading || !b) return;
    ready.current = true;
    setTitle(b.title);
    setBody(b.content ?? '');
  }, [b, loading]);

  const creating = useRef<Promise<string> | null>(null);
  const persist = useCallback(
    async (t: string, md: string) => {
      if (!t.trim() && !md.trim() && !noteId && !creating.current) return;
      const fields = { title: t.trim() || 'Untitled note', content: md };
      if (noteId) await updateBookmark(noteId, fields);
      else if (creating.current) await updateBookmark(await creating.current, fields);
      else {
        creating.current = createBookmark({ type: 'text', ...fields, folderId: folderId || null, fetchStatus: 'done' });
        setNoteId(await creating.current);
      }
      setStatus('saved');
    },
    [noteId, folderId],
  );

  const schedule = (t: string, md: string) => {
    setStatus('saving');
    clearTimeout(timer.current);
    timer.current = setTimeout(() => void persist(t, md), SAVE_DELAY);
  };

  useEffect(() => () => clearTimeout(timer.current), []);

  const flush = async () => {
    clearTimeout(timer.current);
    await persist(latest.current.title, latest.current.body);
  };

  const done = async () => {
    await flush();
    haptic.save();
    close();
  };

  return (
    <View style={{ flex: 1, backgroundColor: colors.surface }}>
      <View style={[styles.top, { paddingTop: insets.top + 12 }]}>
        <BackPill label="Back" onPress={() => void flush().then(close)} />
        <SaveStatus status={status} />
        <Button label="Done" size="s" height={48} onPress={() => void done()} />
      </View>

      <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ paddingHorizontal: 24, paddingTop: 16, paddingBottom: insets.bottom + 40 }}>
        <Input
          value={title}
          onChangeText={(t) => {
            setTitle(t);
            schedule(t, body);
          }}
          autoFocus={isNew}
          placeholder="Title"
          placeholderTextColor={colors.onSurfaceVariant}
          accessibilityLabel="Title"
          returnKeyType="next"
          submitBehavior="blurAndSubmit"
          onSubmitEditing={() => setWriting(true)}
          multiline
          style={[styles.title, Type.headlineMediumEmphasized, { color: colors.onSurface }]}
        />
        {b && (
          <View style={{ marginTop: 10 }}>
            <OrganizeCard b={b} compact />
          </View>
        )}

        <PressableSurface
          corner={28}
          pressedCorner={20}
          onPress={() => setWriting(true)}
          accessibilityLabel={body.trim() ? 'Edit note text' : 'Start writing'}
          style={[styles.bodyCard, { backgroundColor: colors.surfaceContainerLow, borderColor: colors.outlineVariant }]}
        >
          <View style={styles.bodyHead}>
            <Ico name="markdown" size={18} color={colors.primary} />
            <Text variant="labelLargeEmphasized" color="primary" style={{ flex: 1 }}>
              Note text
            </Text>
            <View style={[styles.writeChip, { backgroundColor: colors.secondaryContainer }]}>
              <Ico name="edit" size={16} color={colors.onSecondaryContainer} />
              <Text variant="labelLarge" color="onSecondaryContainer" style={{ fontWeight: '700' }}>
                {body.trim() ? 'Edit' : 'Write'}
              </Text>
            </View>
          </View>
          {body.trim() ? (
            <MarkdownView
              markdown={body}
              onToggleTask={(i) => {
                const t = tasksIn(body)[i];
                if (!t) return;
                const md = toggleTask(body, t.line);
                setBody(md);
                schedule(title, md);
              }}
            />
          ) : (
            <Text variant="bodyLarge" color="onSurfaceVariant" style={{ marginTop: 8 }}>
              Tap to start writing. Markdown works: headings, lists, checklists, links.
            </Text>
          )}
        </PressableSurface>
      </ScrollView>

      {writing && (
        <MarkdownWriter
          initial={body}
          heading={title.trim() || undefined}
          backLabel="Back to note"
          status={<SaveStatus status={status} />}
          onChange={(md) => {
            setBody(md);
            schedule(latest.current.title, md);
          }}
          onBack={(md) => {
            setBody(md);
            setWriting(false);
            clearTimeout(timer.current);
            void persist(latest.current.title, md);
          }}
        />
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  top: { flexDirection: 'row', alignItems: 'center', gap: 8, paddingHorizontal: 12 },
  status: { flex: 1, flexDirection: 'row', alignItems: 'center', gap: 6 },
  title: { fontFamily: FONT_FAMILY, padding: 0, includeFontPadding: false },
  bodyCard: { marginTop: 16, minHeight: 220, paddingHorizontal: 18, paddingTop: 14, paddingBottom: 20, borderWidth: StyleSheet.hairlineWidth },
  bodyHead: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  writeChip: { flexDirection: 'row', alignItems: 'center', gap: 4, height: 32, paddingHorizontal: 12, borderRadius: 16 },
});
